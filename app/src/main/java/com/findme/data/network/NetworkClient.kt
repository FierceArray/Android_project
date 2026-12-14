package com.findme

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.accept
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicApi

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AccountApi

val apiJson = Json {
    ignoreUnknownKeys = true
    isLenient = false
    coerceInputValues = false
}

fun interface TokenProvider {
    fun token(): String?
}

@Singleton
class MemoryTokenProvider(initialToken: String? = "token_nz_vitro") : TokenProvider {
    @Inject
    constructor() : this("token_nz_vitro")

    private val current = AtomicReference<String?>(initialToken)

    override fun token(): String? = current.get()

    fun update(token: String?) {
        current.set(token)
    }
}

fun interface NetworkClock {
    fun millis(): Long
}

class SystemNetworkClock @Inject constructor() : NetworkClock {
    override fun millis(): Long = System.currentTimeMillis()
}

class ApiAuthConfig {
    lateinit var origin: Url
    lateinit var tokens: TokenProvider
}

val ApiAuth = createClientPlugin("ApiAuth", ::ApiAuthConfig) {
    val origin = pluginConfig.origin
    val tokens = pluginConfig.tokens
    onRequest { request, _ ->
        val url = request.url
        if (url.protocol == origin.protocol &&
            url.host == origin.host &&
            url.port == origin.port
        ) {
            tokens.token()?.takeIf { it.isNotBlank() }?.let {
                request.headers[HttpHeaders.Authorization] = "Bearer $it"
            }
        }
    }
}

val TimestampPlugin = createClientPlugin("TimestampPlugin") {
    onRequest { request, _ ->
        request.headers["X-Timestamp"] = System.currentTimeMillis().toString()
    }
}

fun createHttpClient(
    baseUrl: Url,
    tokens: TokenProvider,
    engineFactory: HttpClientEngineFactory<*> = CIO
): HttpClient = HttpClient(engineFactory) {
    expectSuccess = false
    defaultRequest {
        url(baseUrl.toString())
        contentType(ContentType.Application.Json)
        accept(ContentType.Application.Json)
    }
    install(ContentNegotiation) {
        json(apiJson)
    }
    install(ApiAuth) {
        origin = baseUrl
        this.tokens = tokens
    }
    install(TimestampPlugin)
    install(HttpTimeout) {
        connectTimeoutMillis = 5_000
        socketTimeoutMillis = 10_000
        requestTimeoutMillis = 20_000
    }
}

fun createHttpClientWithEngine(
    baseUrl: Url,
    tokens: TokenProvider,
    engine: HttpClientEngine
): HttpClient = HttpClient(engine) {
    expectSuccess = false
    defaultRequest {
        url(baseUrl.toString())
        contentType(ContentType.Application.Json)
        accept(ContentType.Application.Json)
    }
    install(ContentNegotiation) {
        json(apiJson)
    }
    install(ApiAuth) {
        origin = baseUrl
        this.tokens = tokens
    }
    install(TimestampPlugin)
    install(HttpTimeout) {
        connectTimeoutMillis = 5_000
        socketTimeoutMillis = 10_000
        requestTimeoutMillis = 20_000
    }
}

class FindMeApiService @Inject constructor(
    @AccountApi private val client: HttpClient
) {
    suspend fun search(
        query: String,
        role: String,
        category: String? = null,
        onlyMine: Boolean = false,
        sort: String,
        cursor: String? = null,
        limit: Int = 4
    ): HttpResponse = client.get("reports") {
        parameter("q", query)
        parameter("role", role)
        if (category != null) parameter("category", category)
        parameter("only_mine", onlyMine)
        parameter("sort", sort)
        if (cursor != null) parameter("cursor", cursor)
        parameter("limit", limit)
    }

    suspend fun getById(id: String): HttpResponse =
        client.get("reports/$id")

    suspend fun create(body: CreateLostItemDto): HttpResponse =
        client.post("reports") {
            setBody(body)
        }

    suspend fun update(id: String, body: UpdateLostItemDto): HttpResponse =
        client.put("reports/$id") {
            setBody(body)
        }

    suspend fun delete(id: String): HttpResponse =
        client.delete("reports/$id")
}

suspend fun decodeError(response: HttpResponse): ApiErrorDto? = try {
    apiJson.decodeFromString<ApiErrorDto>(response.bodyAsText())
} catch (error: CancellationException) {
    throw error
} catch (error: SerializationException) {
    null
} catch (error: IOException) {
    currentCoroutineContext().ensureActive()
    null
}

fun parseRetryAfter(value: String?, clock: NetworkClock): Duration? {
    if (value == null) return null
    value.trim().toLongOrNull()?.takeIf { it >= 0L }?.let { return it.seconds }
    return try {
        val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        val parsedDate = format.parse(value) ?: return null
        (parsedDate.time - clock.millis()).coerceAtLeast(0L).milliseconds
    } catch (error: Exception) {
        null
    }
}

suspend fun httpFailure(response: HttpResponse, clock: NetworkClock): ApiFailure {
    val body = decodeError(response)
    val error = when (response.status.value) {
        401 -> NetworkError.Unauthorized
        404 -> NetworkError.NotFound
        409 -> NetworkError.Conflict(body?.code == "VERSION_CONFLICT")
        429 -> NetworkError.RateLimited(
            parseRetryAfter(response.headers[HttpHeaders.RetryAfter], clock)
        )
        else -> NetworkError.Unavailable
    }
    return ApiFailure(response.status.value, error)
}

class RemoteLostItemsDataSource @Inject constructor(
    private val api: FindMeApiService,
    private val clock: NetworkClock = SystemNetworkClock()
) {
    suspend fun search(request: SearchRequest, cursor: String?): LostItemPageDto {
        val response = api.search(
            query = request.query,
            role = request.role.name,
            category = request.category?.name,
            onlyMine = request.onlyMine,
            sort = request.sortOrder.name,
            cursor = cursor
        )
        if (!response.status.isSuccess()) {
            throw httpFailure(response, clock)
        }
        return response.body<LostItemPageDto>()
    }

    suspend fun getById(id: String): LostItemDto {
        val response = api.getById(id)
        if (!response.status.isSuccess()) {
            throw httpFailure(response, clock)
        }
        return response.body<LostItemDto>()
    }

    suspend fun create(dto: CreateLostItemDto): LostItemDto {
        val response = api.create(dto)
        if (!response.status.isSuccess()) {
            throw httpFailure(response, clock)
        }
        return response.body<LostItemDto>()
    }

    suspend fun update(id: String, dto: UpdateLostItemDto): LostItemDto {
        val response = api.update(id, dto)
        if (!response.status.isSuccess()) {
            throw httpFailure(response, clock)
        }
        return response.body<LostItemDto>()
    }

    suspend fun delete(id: String) {
        val response = api.delete(id)
        if (!response.status.isSuccess()) {
            throw httpFailure(response, clock)
        }
    }
}

suspend fun RemoteLostItemsDataSource.searchWithRetry(
    request: SearchRequest,
    cursor: String?
): LostItemPageDto {
    var retries = 0
    while (true) {
        try {
            return search(request, cursor)
        } catch (failure: ApiFailure) {
            if (failure.statusCode !in setOf(502, 503, 504) || retries >= 2) {
                throw failure
            }
            val backoff = 250L shl retries++
            delay((backoff + Random.nextLong(100)).milliseconds)
        }
    }
}

fun NetworkCapabilities?.hasPhysicalInternet(): Boolean {
    if (this == null) return false
    val hasInternetCap = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val hasPhysicalTransport = hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    val isValidatedOrNotVpn = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
            hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    return hasInternetCap && hasPhysicalTransport && isValidatedOrNotVpn
}

@Singleton
class ConnectivityObserver @Inject constructor(
    @ApplicationContext context: Context
) {
    private val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun isCurrentlyConnected(): Boolean {
        val activeCaps = manager.getNetworkCapabilities(manager.activeNetwork)
        return activeCaps.hasPhysicalInternet()
    }

    fun observe(): Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(isCurrentlyConnected())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(caps.hasPhysicalInternet())
            }

            override fun onLost(network: Network) {
                trySend(isCurrentlyConnected())
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        trySend(isCurrentlyConnected())
        awaitClose {
            manager.unregisterNetworkCallback(callback)
        }
    }.distinctUntilChanged()
}