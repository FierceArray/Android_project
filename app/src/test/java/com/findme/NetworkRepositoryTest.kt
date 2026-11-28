package com.findme

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.Url
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var client: HttpClient
    private lateinit var repository: ReportsRepository
    private val extraClients = mutableListOf<HttpClient>()
    private val clock = NetworkClock { 1_762_516_800_000L }

    private val defaultParams = SearchRequest(
        role = AppRole.LOST_SOMETHING,
        query = "Бауманская",
        category = IconCategory.ELECTRONICS,
        onlyMine = false,
        sortOrder = SortOrder.NEWEST_FIRST
    )

    private val firstPageJson = """
        {
          "items": [
            {
              "id": "found_1",
              "type": "found",
              "category_title": "Найдена электроника",
              "description": "Смартфон",
              "location_area": "Район ст. м. Бауманская",
              "created_at_millis": 1762516800000,
              "is_mine": false,
              "is_verified": true,
              "photo_attachment": "PHONE_PHOTO",
              "icon_category": "ELECTRONICS"
            }
          ],
          "next_cursor": "page-2",
          "total_in_section": 2,
          "metadata_available": true
        }
    """.trimIndent()

    private val secondPageJson = """
        {
          "items": [
            {
              "id": "found_4",
              "type": "found",
              "category_title": "Найдена электроника",
              "description": "Наушники",
              "location_area": "Район ст. м. Китай-город",
              "created_at_millis": 1762510000000,
              "is_mine": false,
              "is_verified": false,
              "photo_attachment": "NONE",
              "icon_category": "ELECTRONICS"
            }
          ],
          "next_cursor": null,
          "total_in_section": 2,
          "metadata_available": true
        }
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = createHttpClient(
            baseUrl = Url(server.url("/api/").toString()),
            tokens = TokenProvider { "test-token" }
        )
        repository = repositoryFor(client)
    }

    @After
    fun tearDown() {
        extraClients.forEach { it.close() }
        extraClients.clear()
        client.close()
        server.close()
    }

    private fun repositoryFor(httpClient: HttpClient): ReportsRepository {
        val api = FindMeApiService(httpClient)
        val remote = RemoteLostItemsDataSource(api, clock)
        return NetworkReportsRepository(remote)
    }

    private fun remoteFor(httpClient: HttpClient): RemoteLostItemsDataSource {
        val api = FindMeApiService(httpClient)
        return RemoteLostItemsDataSource(api, clock)
    }

    private fun jsonResponse(body: String, code: Int = 200): MockResponse =
        MockResponse.Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)
            .build()

    @Test
    fun mapsPageAndChecksRequest() = runTest {
        server.enqueue(jsonResponse(firstPageJson))

        val result = repository.search(defaultParams) as LoadResult.Success
        assertEquals("Найдена электроника", result.value.items.single().category)
        assertEquals("page-2", result.value.nextCursor)

        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("GET", request.method)
        assertEquals("/api/reports", request.url.encodedPath)
        assertEquals("Бауманская", request.url.queryParameter("q"))
        assertEquals("Bearer test-token", request.headers["Authorization"])
    }

    @Test
    fun mapsHttpErrors() = runTest {
        val cases = listOf(
            401 to NetworkError.Unauthorized,
            404 to NetworkError.NotFound,
            500 to NetworkError.Unavailable
        )
        for ((code, expected) in cases) {
            server.enqueue(jsonResponse("{}", code))
            assertEquals(LoadResult.Failure(expected), repository.search(defaultParams))
        }

        server.enqueue(jsonResponse("""{"code":"VERSION_CONFLICT"}""", 409))
        assertEquals(
            LoadResult.Failure(NetworkError.Conflict(reloadAllowed = true)),
            repository.search(defaultParams)
        )

        server.enqueue(
            MockResponse.Builder()
                .code(429)
                .addHeader("Content-Type", "application/json")
                .addHeader("Retry-After", "15")
                .body("{}")
                .build()
        )
        assertEquals(
            LoadResult.Failure(NetworkError.RateLimited(15.seconds)),
            repository.search(defaultParams)
        )
    }

    @Test
    fun handlesInvalidJson() = runTest {
        server.enqueue(jsonResponse("{"))
        assertEquals(
            LoadResult.Failure(NetworkError.InvalidData),
            repository.search(defaultParams)
        )
    }

    @Test
    fun handlesTimeout() = runTest {
        val fastClient = client.config {
            install(HttpTimeout) {
                socketTimeoutMillis = 100
            }
        }.also { extraClients += it }

        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body(firstPageJson)
                .bodyDelay(500, TimeUnit.MILLISECONDS)
                .build()
        )

        val result = repositoryFor(fastClient).search(defaultParams)
        assertEquals(LoadResult.Failure(NetworkError.Unavailable), result)
    }

    @Test
    fun cancelsHttpCall() = runTest {
        val observedRequest = AtomicReference<Job>()
        val observePlugin = createClientPlugin("ObserveRequest") {
            onRequest { request, _ ->
                observedRequest.set(request.executionContext)
            }
        }
        val observedClient = client.config {
            install(observePlugin)
        }.also { extraClients += it }

        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body(firstPageJson)
                .bodyDelay(500, TimeUnit.MILLISECONDS)
                .build()
        )

        var result: LoadResult<LostItemPage>? = null
        val job = launch {
            result = repositoryFor(observedClient).search(defaultParams)
        }
        withContext(Dispatchers.IO) {
            requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        }
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertTrue(observedRequest.get().isCancelled)
        assertNull(result)
    }

    @Test
    fun retriesSelectedGet() = runTest {
        server.enqueue(MockResponse.Builder().code(503).build())
        server.enqueue(jsonResponse(firstPageJson))

        remoteFor(client).searchWithRetry(defaultParams, null)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun loadsNextPage() = runTest {
        server.enqueue(jsonResponse(firstPageJson))
        server.enqueue(jsonResponse(secondPageJson))

        val first = repository.search(defaultParams) as LoadResult.Success
        repository.search(defaultParams, first.value.nextCursor)

        server.takeRequest(1, TimeUnit.SECONDS)
        val secondRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("page-2", secondRequest.url.queryParameter("cursor"))
    }
}