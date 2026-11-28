package com.findme

import io.ktor.serialization.ContentConvertException
import io.ktor.util.reflect.TypeInfo
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException

data class SearchRequest(
    val role: AppRole,
    val query: String,
    val category: IconCategory?,
    val onlyMine: Boolean,
    val sortOrder: SortOrder
)

data class ChatMessage(
    val id: String,
    val itemId: String,
    val senderName: String,
    val senderEmail: String,
    val text: String,
    val timestampMillis: Long,
    val isDelivered: Boolean = true
)

interface ReportsRepository {
    suspend fun search(
        request: SearchRequest,
        cursor: String? = null
    ): LoadResult<LostItemPage>
}

class NetworkReportsRepository(
    private val remote: RemoteLostItemsDataSource
) : ReportsRepository {
    override suspend fun search(
        request: SearchRequest,
        cursor: String?
    ): LoadResult<LostItemPage> = try {
        LoadResult.Success(remote.search(request, cursor).toDomain())
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        val failure = when (error) {
            is CancellationException -> throw error
            is ApiFailure -> error.error
            is IOException -> NetworkError.Unavailable
            is SerializationException,
            is ContentConvertException,
            is io.ktor.client.call.NoTransformationFoundException,
            is InvalidPayloadException -> NetworkError.InvalidData
            else -> throw error
        }
        LoadResult.Failure(failure)
    }
}

object LostItemsRepository : ReportsRepository {
    private val baseTimeMillis = System.currentTimeMillis()
    private val mutex = Mutex()

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val cpuDispatcher: CoroutineDispatcher = Dispatchers.Default

    val tokenProvider = MemoryTokenProvider("token_nz_vitro")

    private val _currentUserEmail = MutableStateFlow("nz.vitro@gmail.com")
    val currentUserEmail: StateFlow<String> = _currentUserEmail.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val verifiedReportIds = setOf("found_1", "found_3", "found_5", "lost_1", "lost_2")

    private val itemOwners = mutableMapOf(
        "found_1" to "a.smirnov@mephi.ru",
        "found_2" to "m.ivanova@mephi.ru",
        "found_3" to "d.petrov@mephi.ru",
        "found_4" to "k.sokolov@mephi.ru",
        "found_5" to "nz.vitro@gmail.com",
        "lost_1" to "nz.vitro@gmail.com",
        "lost_2" to "a.smirnov@mephi.ru",
        "lost_3" to "e.volkova@mephi.ru",
        "lost_4" to "p.morozov@mephi.ru"
    )

    private val initialItems = listOf(
        LostItem(
            id = "found_1",
            type = ItemType.FOUND,
            category = "Найдена электроника",
            description = "Смартфон (детали скрыты слепым поиском). Подтвердите модель и приметы в чате.",
            location = "Район ст. м. Бауманская",
            createdAtMillis = baseTimeMillis - 15 * 60 * 1000L - 342L,
            isMine = false,
            photoAttachment = PhotoAttachment.PHONE_PHOTO,
            iconType = IconCategory.ELECTRONICS
        ),
        LostItem(
            id = "found_2",
            type = ItemType.FOUND,
            category = "Найден питомец",
            description = "Собака в ошейнике без адресника. Очень напугана, ждёт хозяина.",
            location = "Район ст. м. Сокольники",
            createdAtMillis = baseTimeMillis - 2 * 3600 * 1000L - 819L,
            isMine = false,
            photoAttachment = PhotoAttachment.PET_PHOTO,
            iconType = IconCategory.PET
        ),
        LostItem(
            id = "found_3",
            type = ItemType.FOUND,
            category = "Найдены документы",
            description = "Папка с документами формата А4 (ФИО скрыто системой безопасности).",
            location = "Район ст. м. Курская",
            createdAtMillis = baseTimeMillis - 4 * 3600 * 1000L - 124L,
            isMine = false,
            photoAttachment = PhotoAttachment.DOCS_PHOTO,
            iconType = IconCategory.DOCUMENT
        ),
        LostItem(
            id = "found_4",
            type = ItemType.FOUND,
            category = "Найдена электроника",
            description = "Беспроводные наушники в кейсе. Найдены на скамейке в парке.",
            location = "Район ст. м. Китай-город",
            createdAtMillis = baseTimeMillis - 20 * 3600 * 1000L - 551L,
            isMine = false,
            iconType = IconCategory.ELECTRONICS
        ),
        LostItem(
            id = "found_5",
            type = ItemType.FOUND,
            category = "Найдены вещи",
            description = "Связка ключей с брелоком (точное число ключей скрыто).",
            location = "Район ВДНХ",
            createdAtMillis = baseTimeMillis - 26 * 3600 * 1000L - 908L,
            isMine = true,
            photoAttachment = PhotoAttachment.KEYS_PHOTO,
            iconType = IconCategory.OTHER
        ),
        LostItem(
            id = "lost_1",
            type = ItemType.LOST,
            category = "Потеряна электроника",
            description = "Ищу серый смартфон в темном чехле. На экране небольшая царапина снизу.",
            location = "Район ст. м. Каширская (МИФИ)",
            createdAtMillis = baseTimeMillis - 10 * 60 * 1000L - 117L,
            updatedAtMillis = baseTimeMillis - 5 * 60 * 1000L - 409L,
            changeNote = "Добавил примету про царапину на экране и фото",
            isMine = true,
            photoAttachment = PhotoAttachment.PHONE_PHOTO,
            iconType = IconCategory.ELECTRONICS
        ),
        LostItem(
            id = "lost_2",
            type = ItemType.LOST,
            category = "Потерян питомец",
            description = "Убежал рыжий кот в зеленом ошейнике, откликается на кличку Персик.",
            location = "Район ст. м. Чистые пруды",
            createdAtMillis = baseTimeMillis - 5 * 3600 * 1000L - 612L,
            isMine = false,
            photoAttachment = PhotoAttachment.PET_PHOTO,
            iconType = IconCategory.PET
        ),
        LostItem(
            id = "lost_3",
            type = ItemType.LOST,
            category = "Потеряны документы",
            description = "Утерян студенческий билет и пропуск в синей обложке.",
            location = "Район ст. м. Университет",
            createdAtMillis = baseTimeMillis - 22 * 3600 * 1000L - 205L,
            isMine = false,
            photoAttachment = PhotoAttachment.DOCS_PHOTO,
            iconType = IconCategory.DOCUMENT
        ),
        LostItem(
            id = "lost_4",
            type = ItemType.LOST,
            category = "Потеряны вещи",
            description = "Оставлен черный городской рюкзак со спортивной формой.",
            location = "Парк Горького",
            createdAtMillis = baseTimeMillis - 48 * 3600 * 1000L - 773L,
            isMine = false,
            photoAttachment = PhotoAttachment.KEYS_PHOTO,
            iconType = IconCategory.OTHER
        )
    )

    private val _allItems = MutableStateFlow(initialItems)
    val allItems: StateFlow<List<LostItem>> = _allItems.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                id = "msg_1",
                itemId = "found_1",
                senderName = "Алексей Смирнов",
                senderEmail = "a.smirnov@mephi.ru",
                text = "Здравствуйте! Нашёл смартфон у метро Бауманская. Опишите чехол и заставку на экране для подтверждения.",
                timestampMillis = baseTimeMillis - 10 * 60 * 1000L
            ),
            ChatMessage(
                id = "msg_2",
                itemId = "lost_1",
                senderName = "Алексей Смирнов",
                senderEmail = "a.smirnov@mephi.ru",
                text = "Привет! Видел похожий серый телефон на проходной МИФИ, передал охране.",
                timestampMillis = baseTimeMillis - 4 * 60 * 1000L
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    fun setOnlineStatus(online: Boolean) {
        _isOnline.value = online
    }

    fun setAuthenticatedUser(email: String, token: String?) {
        val normalized = email.trim().lowercase()
        _currentUserEmail.value = normalized
        tokenProvider.update(token)
        _allItems.update { list ->
            list.map { item ->
                val owner = itemOwners[item.id] ?: "nz.vitro@gmail.com"
                item.copy(isMine = owner.equals(normalized, ignoreCase = true))
            }
        }
    }

    fun sendChatMessage(itemId: String, senderName: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val delivered = _isOnline.value && !tokenProvider.token().isNullOrBlank()
        val msg = ChatMessage(
            id = "msg_${System.currentTimeMillis()}",
            itemId = itemId,
            senderName = senderName,
            senderEmail = _currentUserEmail.value,
            text = trimmed,
            timestampMillis = System.currentTimeMillis(),
            isDelivered = delivered
        )
        _chatMessages.update { it + msg }
    }

    fun retryChatMessage(messageId: String) {
        if (!_isOnline.value || tokenProvider.token().isNullOrBlank()) return
        _chatMessages.update { list ->
            list.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(
                        isDelivered = true,
                        timestampMillis = System.currentTimeMillis()
                    )
                } else {
                    msg
                }
            }
        }
    }

    override suspend fun search(
        request: SearchRequest,
        cursor: String?
    ): LoadResult<LostItemPage> = try {
        val page = searchItemsPageAsync(request, cursor)
        LoadResult.Success(page)
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        val failure = when (error) {
            is CancellationException -> throw error
            is ApiFailure -> error.error
            is IOException -> NetworkError.Unavailable
            is SerializationException,
            is InvalidPayloadException -> NetworkError.InvalidData
            else -> NetworkError.Unavailable
        }
        LoadResult.Failure(failure)
    }

    private suspend fun searchItemsPageAsync(
        request: SearchRequest,
        cursor: String?
    ): LostItemPage = supervisorScope {
        if (!_isOnline.value) {
            delay(200.milliseconds)
            throw IOException("No network connection")
        }
        if (tokenProvider.token().isNullOrBlank()) {
            delay(150.milliseconds)
            throw ApiFailure(401, NetworkError.Unauthorized)
        }

        val rawItemsDeferred = async(ioDispatcher) {
            loadSectionItemsFromSource(request)
        }
        val verifiedIdsDeferred = async(ioDispatcher) {
            loadVerifiedIdsFromSource(request.query)
        }

        val sectionItems = rawItemsDeferred.await()

        val verifiedIds: Set<String>? = try {
            verifiedIdsDeferred.await()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            null
        }

        withContext(cpuDispatcher) {
            val trimmedQuery = request.query.trim()
            val queryForFilter = if (trimmedQuery.equals("partial", ignoreCase = true)) "" else trimmedQuery
            val filtered = mutableListOf<LostItemDto>()
            val activeEmail = _currentUserEmail.value

            for (item in sectionItems) {
                ensureActive()
                val matchesCategory = request.category == null || item.iconType == request.category
                val matchesQuery = queryForFilter.isEmpty() ||
                        item.category.contains(queryForFilter, ignoreCase = true) ||
                        item.description.contains(queryForFilter, ignoreCase = true) ||
                        item.location.contains(queryForFilter, ignoreCase = true)

                if (matchesCategory && matchesQuery) {
                    val owner = itemOwners[item.id] ?: "nz.vitro@gmail.com"
                    val isMineForUser = owner.equals(activeEmail, ignoreCase = true)
                    val isItemVerified = verifiedIds?.contains(item.id) == true
                    filtered.add(
                        LostItemDto(
                            id = item.id,
                            type = item.type.pathSegment,
                            category = item.category,
                            description = item.description,
                            location = item.location,
                            createdAtMillis = item.createdAtMillis,
                            updatedAtMillis = item.updatedAtMillis,
                            changeNote = item.changeNote,
                            isMine = isMineForUser,
                            isVerified = isItemVerified,
                            photoAttachment = item.photoAttachment.name,
                            iconCategory = item.iconType.name
                        )
                    )
                }
            }

            val sortedDtos = when (request.sortOrder) {
                SortOrder.NEWEST_FIRST -> filtered.sortedByDescending { it.createdAtMillis }
                SortOrder.OLDEST_FIRST -> filtered.sortedBy { it.createdAtMillis }
            }

            val pageSize = 3
            val startIndex = when (cursor) {
                null, "page-1" -> 0
                "page-2" -> pageSize
                "page-3" -> pageSize * 2
                else -> sortedDtos.size
            }
            val pageSlice = if (startIndex < sortedDtos.size) {
                sortedDtos.subList(startIndex, minOf(startIndex + pageSize, sortedDtos.size))
            } else {
                emptyList()
            }
            val nextCursor = when {
                startIndex + pageSize < sortedDtos.size && (cursor == null || cursor == "page-1") -> "page-2"
                startIndex + pageSize < sortedDtos.size && cursor == "page-2" -> "page-3"
                else -> null
            }

            val jsonPayload = apiJson.encodeToString(
                LostItemPageDto.serializer(),
                LostItemPageDto(
                    items = pageSlice,
                    nextCursor = nextCursor,
                    totalInSectionCount = sectionItems.size,
                    isMetadataAvailable = verifiedIds != null
                )
            )
            val decodedPageDto = apiJson.decodeFromString(LostItemPageDto.serializer(), jsonPayload)
            decodedPageDto.toDomain()
        }
    }

    private suspend fun loadSectionItemsFromSource(request: SearchRequest): List<LostItem> {
        delay(250.milliseconds)
        val snapshot = mutex.withLock { _allItems.value }
        val activeEmail = _currentUserEmail.value
        val targetType = if (request.role == AppRole.LOST_SOMETHING) ItemType.FOUND else ItemType.LOST
        return snapshot.filter { item ->
            val owner = itemOwners[item.id] ?: "nz.vitro@gmail.com"
            val isMineForUser = owner.equals(activeEmail, ignoreCase = true)
            if (request.onlyMine) {
                isMineForUser
            } else {
                !isMineForUser && item.type == targetType
            }
        }
    }

    private suspend fun loadVerifiedIdsFromSource(query: String): Set<String> {
        delay(180.milliseconds)
        if (query.trim().equals("partial", ignoreCase = true)) {
            throw IOException("Verification metadata service unavailable")
        }
        return mutex.withLock { verifiedReportIds.toSet() }
    }

    fun getItemByLink(typeSegment: String?, itemId: String?): LostItem? {
        if (itemId.isNullOrBlank()) return null
        val list = _allItems.value
        val found = when (typeSegment) {
            ItemType.FOUND.pathSegment -> list.find { it.type == ItemType.FOUND && it.id == itemId }
            ItemType.LOST.pathSegment -> list.find { it.type == ItemType.LOST && it.id == itemId }
            else -> list.find { it.id == itemId }
        }
        val activeEmail = _currentUserEmail.value
        return found?.let {
            val owner = itemOwners[it.id] ?: "nz.vitro@gmail.com"
            it.copy(
                isMine = owner.equals(activeEmail, ignoreCase = true),
                isVerified = verifiedReportIds.contains(it.id)
            )
        }
    }

    fun getItemById(itemId: String?): LostItem? {
        if (itemId.isNullOrBlank()) return null
        val found = _allItems.value.find { it.id == itemId }
        val activeEmail = _currentUserEmail.value
        return found?.let {
            val owner = itemOwners[it.id] ?: "nz.vitro@gmail.com"
            it.copy(
                isMine = owner.equals(activeEmail, ignoreCase = true),
                isVerified = verifiedReportIds.contains(it.id)
            )
        }
    }

    fun saveItem(
        existingId: String?,
        type: ItemType,
        categoryTitle: String,
        description: String,
        location: String,
        iconType: IconCategory,
        photoAttachment: PhotoAttachment,
        changeNote: String
    ): LostItem {
        val nowMillis = System.currentTimeMillis()
        val existing = existingId?.let { getItemById(it) }
        val activeEmail = _currentUserEmail.value

        val savedItem = if (existing != null) {
            existing.copy(
                type = type,
                category = categoryTitle.trim(),
                description = description.trim(),
                location = location.trim(),
                iconType = iconType,
                photoAttachment = photoAttachment,
                updatedAtMillis = nowMillis,
                changeNote = changeNote.trim().ifEmpty { null },
                isMine = true
            )
        } else {
            val newId = "${type.pathSegment}_${nowMillis % 100000}"
            itemOwners[newId] = activeEmail
            LostItem(
                id = newId,
                type = type,
                category = categoryTitle.trim(),
                description = description.trim(),
                location = location.trim(),
                createdAtMillis = nowMillis,
                updatedAtMillis = null,
                changeNote = null,
                isMine = true,
                isVerified = true,
                photoAttachment = photoAttachment,
                iconType = iconType
            )
        }

        _allItems.update { currentList ->
            if (existing != null) {
                currentList.map { if (it.id == existing.id) savedItem else it }
            } else {
                listOf(savedItem) + currentList
            }
        }
        return savedItem
    }

    fun deleteOwnItem(itemId: String): Boolean {
        val item = getItemById(itemId) ?: return false
        if (!item.isMine) return false
        _allItems.update { list -> list.filterNot { it.id == itemId } }
        return true
    }
}