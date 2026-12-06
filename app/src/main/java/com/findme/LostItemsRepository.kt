package com.findme

import android.content.Context
import io.ktor.serialization.ContentConvertException
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    val isDelivered: Boolean = true,
    val syncStatus: SyncStatus = SyncStatus.SYNCED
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
    private const val FIXED_DEMO_BASE_TIME_MILLIS = 1_764_940_000_000L
    private val mutex = Mutex()

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
    private val repositoryScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private var localSource: LostItemsLocalDataSource? = null
    private var preferencesManager: UserPreferencesManager? = null

    val tokenProvider = MemoryTokenProvider("token_nz_vitro")

    private val _currentUserEmail = MutableStateFlow("nz.vitro@gmail.com")
    val currentUserEmail: StateFlow<String> = _currentUserEmail.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _lastSyncMillis = MutableStateFlow(0L)
    val lastSyncMillis: StateFlow<Long> = _lastSyncMillis.asStateFlow()

    private val _backgroundTaskState = MutableStateFlow<BackgroundTaskEntity?>(null)
    val backgroundTaskState: StateFlow<BackgroundTaskEntity?> = _backgroundTaskState.asStateFlow()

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

    private val initialServerItems = listOf(
        LostItem(
            id = "found_1",
            type = ItemType.FOUND,
            category = "Найдена электроника",
            description = "Смартфон (детали скрыты слепым поиском). Подтвердите модель и приметы в чате.",
            location = "Район ст. м. Бауманская",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 15 * 60 * 1000L - 342L,
            ownerEmail = "a.smirnov@mephi.ru",
            isMine = false,
            isVerified = true,
            photoAttachment = PhotoAttachment.PHONE_PHOTO,
            iconType = IconCategory.ELECTRONICS
        ),
        LostItem(
            id = "found_2",
            type = ItemType.FOUND,
            category = "Найден питомец",
            description = "Собака в ошейнике без адресника. Очень напугана, ждёт хозяина.",
            location = "Район ст. м. Сокольники",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 2 * 3600 * 1000L - 819L,
            ownerEmail = "m.ivanova@mephi.ru",
            isMine = false,
            isVerified = false,
            photoAttachment = PhotoAttachment.PET_PHOTO,
            iconType = IconCategory.PET
        ),
        LostItem(
            id = "found_3",
            type = ItemType.FOUND,
            category = "Найдены документы",
            description = "Папка с документами формата А4 (ФИО скрыто системой безопасности).",
            location = "Район ст. м. Курская",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 4 * 3600 * 1000L - 124L,
            ownerEmail = "d.petrov@mephi.ru",
            isMine = false,
            isVerified = true,
            photoAttachment = PhotoAttachment.DOCS_PHOTO,
            iconType = IconCategory.DOCUMENT
        ),
        LostItem(
            id = "found_4",
            type = ItemType.FOUND,
            category = "Найдена электроника",
            description = "Беспроводные наушники в кейсе. Найдены на скамейке в парке.",
            location = "Район ст. м. Китай-город",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 20 * 3600 * 1000L - 551L,
            ownerEmail = "k.sokolov@mephi.ru",
            isMine = false,
            isVerified = false,
            iconType = IconCategory.ELECTRONICS
        ),
        LostItem(
            id = "found_5",
            type = ItemType.FOUND,
            category = "Найдены вещи",
            description = "Связка ключей с брелоком (точное число ключей скрыто).",
            location = "Район ВДНХ",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 26 * 3600 * 1000L - 908L,
            ownerEmail = "nz.vitro@gmail.com",
            isMine = true,
            isVerified = true,
            photoAttachment = PhotoAttachment.KEYS_PHOTO,
            iconType = IconCategory.OTHER
        ),
        LostItem(
            id = "lost_1",
            type = ItemType.LOST,
            category = "Потеряна электроника",
            description = "Ищу серый смартфон в темном чехле. На экране небольшая царапина снизу.",
            location = "Район ст. м. Каширская (МИФИ)",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 10 * 60 * 1000L - 117L,
            updatedAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 5 * 60 * 1000L - 409L,
            changeNote = "Добавил примету про царапину на экране и фото",
            secretMarks = "Заставка с котом в худи МИФИ, трещина у кнопки громкости",
            ownerEmail = "nz.vitro@gmail.com",
            isMine = true,
            isVerified = true,
            photoAttachment = PhotoAttachment.PHONE_PHOTO,
            iconType = IconCategory.ELECTRONICS
        ),
        LostItem(
            id = "lost_2",
            type = ItemType.LOST,
            category = "Потерян питомец",
            description = "Убежал рыжий кот в зеленом ошейнике, откликается на кличку Персик.",
            location = "Район ст. м. Чистые пруды",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 5 * 3600 * 1000L - 612L,
            secretMarks = "Белое пятнышко на левом ухе",
            ownerEmail = "a.smirnov@mephi.ru",
            isMine = false,
            isVerified = true,
            photoAttachment = PhotoAttachment.PET_PHOTO,
            iconType = IconCategory.PET
        ),
        LostItem(
            id = "lost_3",
            type = ItemType.LOST,
            category = "Потеряны документы",
            description = "Утерян студенческий билет и пропуск в синей обложке.",
            location = "Район ст. м. Университет",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 22 * 3600 * 1000L - 205L,
            ownerEmail = "e.volkova@mephi.ru",
            isMine = false,
            isVerified = false,
            photoAttachment = PhotoAttachment.DOCS_PHOTO,
            iconType = IconCategory.DOCUMENT
        ),
        LostItem(
            id = "lost_4",
            type = ItemType.LOST,
            category = "Потеряны вещи",
            description = "Оставлен черный городской рюкзак со спортивной формой.",
            location = "Парк Горького",
            createdAtMillis = FIXED_DEMO_BASE_TIME_MILLIS - 48 * 3600 * 1000L - 773L,
            ownerEmail = "p.morozov@mephi.ru",
            isMine = false,
            isVerified = false,
            photoAttachment = PhotoAttachment.KEYS_PHOTO,
            iconType = IconCategory.OTHER
        )
    )

    private val initialServerMessages = listOf(
        ChatMessage(
            id = "msg_1",
            itemId = "found_1",
            senderName = "Алексей Смирнов",
            senderEmail = "a.smirnov@mephi.ru",
            text = "Здравствуйте! Нашёл смартфон у метро Бауманская. Опишите чехол и заставку на экране для подтверждения.",
            timestampMillis = FIXED_DEMO_BASE_TIME_MILLIS - 10 * 60 * 1000L,
            isDelivered = true,
            syncStatus = SyncStatus.SYNCED
        ),
        ChatMessage(
            id = "msg_2",
            itemId = "lost_1",
            senderName = "Алексей Смирнов",
            senderEmail = "a.smirnov@mephi.ru",
            text = "Привет! Видел похожий серый телефон на проходной МИФИ, передал охране.",
            timestampMillis = FIXED_DEMO_BASE_TIME_MILLIS - 4 * 60 * 1000L,
            isDelivered = true,
            syncStatus = SyncStatus.SYNCED
        )
    )

    private val remoteServerItems = MutableStateFlow(initialServerItems)
    private val remoteServerMessages = MutableStateFlow(initialServerMessages)

    private val _allItems = MutableStateFlow<List<LostItem>>(emptyList())
    val allItems: StateFlow<List<LostItem>> = _allItems.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _itemsWithMessages = MutableStateFlow<List<LostItemWithMessages>>(emptyList())
    val itemsWithMessages: StateFlow<List<LostItemWithMessages>> = _itemsWithMessages.asStateFlow()

    fun initializeOfflineStorage(context: Context) {
        if (localSource != null) return
        synchronized(this) {
            if (localSource != null) return
            val appCtx = context.applicationContext
            val database = FindMeDatabase.getInstance(appCtx)
            val roomSource = RoomLostItemsLocalDataSource(database.lostItemDao())
            val prefs = UserPreferencesManager(appCtx)
            localSource = roomSource
            preferencesManager = prefs

            createOperationsChannel(appCtx)
            BackgroundSyncScheduler.schedulePeriodicCatalogSync(appCtx)

            repositoryScope.launch {
                prefs.preferencesFlow.collect { stored ->
                    _lastSyncMillis.value = stored.lastSyncMillis
                    if (stored.userEmail.isNotBlank()) {
                        _currentUserEmail.value = stored.userEmail.lowercase()
                    }
                }
            }

            repositoryScope.launch {
                combine(
                    roomSource.observeAllItems(),
                    _currentUserEmail
                ) { entities, activeEmail ->
                    entities.map { entity ->
                        itemOwners[entity.id] = entity.ownerEmail
                        entity.toDomain(activeEmail)
                    }
                }.collect { domainItems ->
                    _allItems.value = domainItems
                }
            }

            repositoryScope.launch {
                roomSource.observeAllMessages()
                    .map { entities -> entities.map { it.toDomain() } }
                    .collect { domainMessages ->
                        _chatMessages.value = domainMessages
                    }
            }

            repositoryScope.launch {
                roomSource.observeItemsWithMessages().collect { relations ->
                    _itemsWithMessages.value = relations
                }
            }

            repositoryScope.launch {
                roomSource.observeBackgroundTask(BACKGROUND_TASK_DB_KEY).collect { task ->
                    _backgroundTaskState.value = task
                }
            }
        }
    }

    fun observePreferences(): Flow<StoredAppPreferences>? =
        preferencesManager?.preferencesFlow

    fun getPreferencesManager(): UserPreferencesManager? =
        preferencesManager

    suspend fun clearLocalCache() {
        localSource?.clearAllCache()
        _allItems.value = emptyList()
        _chatMessages.value = emptyList()
        _itemsWithMessages.value = emptyList()
        _lastSyncMillis.value = 0L
        preferencesManager?.updateLastSyncTimestamp(0L)
    }

    fun setOnlineStatus(online: Boolean) {
        _isOnline.value = online
    }

    fun setAuthenticatedUser(email: String, token: String?) {
        val normalized = email.trim().lowercase()
        _currentUserEmail.value = normalized
        tokenProvider.update(token)
        _allItems.update { list ->
            list.map { item ->
                val owner = itemOwners[item.id] ?: item.ownerEmail
                item.copy(isMine = owner.equals(normalized, ignoreCase = true))
            }
        }
    }

    fun sendChatMessage(itemId: String, senderName: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val delivered = _isOnline.value && !tokenProvider.token().isNullOrBlank()
        val syncStatus = if (delivered) SyncStatus.SYNCED else SyncStatus.PENDING
        val msg = ChatMessage(
            id = "msg_${System.currentTimeMillis()}",
            itemId = itemId,
            senderName = senderName,
            senderEmail = _currentUserEmail.value,
            text = trimmed,
            timestampMillis = System.currentTimeMillis(),
            isDelivered = delivered,
            syncStatus = syncStatus
        )
        _chatMessages.update { (it + msg).sortedBy { m -> m.timestampMillis } }
        if (delivered) {
            remoteServerMessages.update { (it + msg).sortedBy { m -> m.timestampMillis } }
        }
        val source = localSource
        if (source != null) {
            repositoryScope.launch {
                source.upsertMessage(msg.toEntity())
            }
        }
    }

    fun retryChatMessage(messageId: String) {
        if (!_isOnline.value || tokenProvider.token().isNullOrBlank()) return
        val now = System.currentTimeMillis()
        _chatMessages.update { list ->
            list.map { msg ->
                if (msg.id == messageId) {
                    val synced = msg.copy(
                        isDelivered = true,
                        syncStatus = SyncStatus.SYNCED,
                        timestampMillis = now
                    )
                    remoteServerMessages.update { serverList ->
                        if (serverList.any { it.id == messageId }) serverList else serverList + synced
                    }
                    synced
                } else {
                    msg
                }
            }.sortedBy { it.timestampMillis }
        }
        val source = localSource
        if (source != null) {
            repositoryScope.launch {
                source.updateMessageSyncStatus(messageId, SyncStatus.SYNCED, now)
            }
        }
    }

    override suspend fun search(
        request: SearchRequest,
        cursor: String?
    ): LoadResult<LostItemPage> = searchOfflineFirst(
        request = request,
        cursor = cursor,
        forceRefresh = false
    )

    suspend fun searchOfflineFirst(
        request: SearchRequest,
        cursor: String? = null,
        forceRefresh: Boolean = false
    ): LoadResult<LostItemPage> = try {
        val page = executeOfflineFirstQuery(request, cursor, forceRefresh)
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

    private suspend fun executeOfflineFirstQuery(
        request: SearchRequest,
        cursor: String?,
        forceRefresh: Boolean
    ): LostItemPage {
        val source = localSource
        val nowMillis = System.currentTimeMillis()
        val lastSync = _lastSyncMillis.value
        val cacheStale = lastSync <= 0L || (nowMillis - lastSync) > StoredAppPreferences.CACHE_MAX_AGE_MILLIS
        val localCount = source?.getItemsCount() ?: _allItems.value.size
        val hasLocalCache = localCount > 0

        val isFirstPage = cursor == null || cursor == "page-1"
        val shouldSyncWithRemote = isFirstPage && (forceRefresh || !hasLocalCache || cacheStale)

        var syncFailure: NetworkError? = null
        var metadataAvailable = true

        if (shouldSyncWithRemote) {
            try {
                metadataAvailable = synchronizeRemoteWithLocalRoom(request.query)
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiFailure) {
                if (!hasLocalCache || error.error is NetworkError.Unauthorized) {
                    throw error
                }
                syncFailure = error.error
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                if (!hasLocalCache) {
                    throw error
                }
                syncFailure = NetworkError.Unavailable
            }
        } else if (!_isOnline.value && !hasLocalCache) {
            throw IOException("Offline and local cache is empty")
        }

        val updatedLastSync = _lastSyncMillis.value
        val isTimeStale = updatedLastSync <= 0L ||
                (System.currentTimeMillis() - updatedLastSync) > StoredAppPreferences.CACHE_MAX_AGE_MILLIS
        val finalIsStale = isTimeStale || !_isOnline.value || syncFailure != null

        return readFilteredPageFromLocalCache(
            request = request,
            cursor = cursor,
            isMetadataAvailable = metadataAvailable,
            isFromOfflineCache = !_isOnline.value || syncFailure != null,
            isCacheStale = finalIsStale,
            syncError = syncFailure
        )
    }

    private suspend fun synchronizeRemoteWithLocalRoom(query: String): Boolean = supervisorScope {
        if (!_isOnline.value) {
            delay(180.milliseconds)
            throw IOException("No network connection")
        }
        if (tokenProvider.token().isNullOrBlank()) {
            delay(150.milliseconds)
            throw ApiFailure(401, NetworkError.Unauthorized)
        }

        val unsyncedLocalItems = _allItems.value.filter { it.syncStatus != SyncStatus.SYNCED }
        if (unsyncedLocalItems.isNotEmpty()) {
            mutex.withLock {
                val currentRemote = remoteServerItems.value.associateBy { it.id }.toMutableMap()
                for (pending in unsyncedLocalItems) {
                    currentRemote[pending.id] = pending.copy(syncStatus = SyncStatus.SYNCED)
                }
                remoteServerItems.value = currentRemote.values.toList()
            }
        }

        val unsyncedLocalMessages = _chatMessages.value.filter { it.syncStatus != SyncStatus.SYNCED }
        if (unsyncedLocalMessages.isNotEmpty()) {
            mutex.withLock {
                val currentRemoteMsgs = remoteServerMessages.value.associateBy { it.id }.toMutableMap()
                for (pendingMsg in unsyncedLocalMessages) {
                    currentRemoteMsgs[pendingMsg.id] = pendingMsg.copy(
                        isDelivered = true,
                        syncStatus = SyncStatus.SYNCED
                    )
                }
                remoteServerMessages.value = currentRemoteMsgs.values.toList()
            }
        }

        val remoteItemsDeferred = async(ioDispatcher) {
            delay(220.milliseconds)
            mutex.withLock { remoteServerItems.value }
        }
        val verifiedIdsDeferred = async(ioDispatcher) {
            loadVerifiedIdsFromSource(query)
        }

        val serverItems = remoteItemsDeferred.await()
        val verifiedIds: Set<String>? = try {
            verifiedIdsDeferred.await()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            null
        }

        val serverDtos = serverItems.map { item ->
            val owner = itemOwners[item.id] ?: item.ownerEmail
            val isItemVerified = verifiedIds?.contains(item.id) ?: item.isVerified
            LostItemDto(
                id = item.id,
                type = item.type.pathSegment,
                category = item.category,
                description = item.description,
                location = item.location,
                createdAtMillis = item.createdAtMillis,
                updatedAtMillis = item.updatedAtMillis,
                changeNote = item.changeNote,
                secretMarks = item.secretMarks,
                ownerEmail = owner,
                isMine = owner.equals(_currentUserEmail.value, ignoreCase = true),
                isVerified = isItemVerified,
                photoAttachment = item.photoAttachment.name,
                iconCategory = item.iconType.name
            )
        }

        val encodedJson = apiJson.encodeToString(
            LostItemPageDto.serializer(),
            LostItemPageDto(
                items = serverDtos,
                nextCursor = null,
                totalInSectionCount = serverDtos.size,
                isMetadataAvailable = verifiedIds != null
            )
        )
        val decodedPage = apiJson.decodeFromString(LostItemPageDto.serializer(), encodedJson)
        val entitiesToSave = decodedPage.items.map { dto ->
            dto.toEntity().copy(syncStatus = SyncStatus.SYNCED)
        }

        val existingLocalMessagesById = _chatMessages.value.associateBy { it.id }
        val messagesToSave = mutex.withLock {
            val mergedMap = LinkedHashMap<String, ChatMessageEntity>()
            for (srvMsg in remoteServerMessages.value) {
                mergedMap[srvMsg.id] = srvMsg.toEntity().copy(syncStatus = SyncStatus.SYNCED)
            }
            for ((id, localMsg) in existingLocalMessagesById) {
                if (!mergedMap.containsKey(id)) {
                    mergedMap[id] = localMsg.toEntity().copy(syncStatus = SyncStatus.SYNCED)
                }
            }
            mergedMap.values.sortedBy { it.timestampMillis }
        }

        val source = localSource
        val activeEmail = _currentUserEmail.value
        if (source != null) {
            source.saveServerSnapshotInTransaction(entitiesToSave, messagesToSave)
            _allItems.value = entitiesToSave.map { it.toDomain(activeEmail) }
            _chatMessages.value = messagesToSave.map { it.toDomain() }
        } else {
            _allItems.value = entitiesToSave.map { it.toDomain(activeEmail) }
            _chatMessages.value = messagesToSave.map { it.toDomain() }
        }

        val syncTime = System.currentTimeMillis()
        _lastSyncMillis.value = syncTime
        preferencesManager?.updateLastSyncTimestamp(syncTime)

        verifiedIds != null
    }

    private suspend fun readFilteredPageFromLocalCache(
        request: SearchRequest,
        cursor: String?,
        isMetadataAvailable: Boolean,
        isFromOfflineCache: Boolean,
        isCacheStale: Boolean,
        syncError: NetworkError?
    ): LostItemPage = withContext(cpuDispatcher) {
        val activeEmail = _currentUserEmail.value
        val sourceItems = if (_allItems.value.isNotEmpty() || localSource != null) {
            _allItems.value
        } else {
            remoteServerItems.value
        }

        val snapshot = sourceItems.map { item ->
            val owner = itemOwners[item.id] ?: item.ownerEmail
            val verified = if (isMetadataAvailable) {
                item.isVerified || verifiedReportIds.contains(item.id)
            } else {
                false
            }
            item.copy(
                ownerEmail = owner,
                isMine = owner.equals(activeEmail, ignoreCase = true),
                isVerified = verified
            )
        }

        val targetType = if (request.role == AppRole.LOST_SOMETHING) ItemType.FOUND else ItemType.LOST
        val sectionItems = snapshot.filter { item ->
            if (request.onlyMine) {
                item.isMine
            } else {
                !item.isMine && item.type == targetType
            }
        }

        val trimmedQuery = request.query.trim()
        val queryForFilter = if (trimmedQuery.equals("partial", ignoreCase = true)) "" else trimmedQuery
        val filtered = mutableListOf<LostItem>()

        for (item in sectionItems) {
            ensureActive()
            val matchesCategory = request.category == null || item.iconType == request.category
            val matchesQuery = queryForFilter.isEmpty() ||
                    item.category.contains(queryForFilter, ignoreCase = true) ||
                    item.description.contains(queryForFilter, ignoreCase = true) ||
                    item.location.contains(queryForFilter, ignoreCase = true)

            if (matchesCategory && matchesQuery) {
                filtered.add(item)
            }
        }

        val sortedItems = when (request.sortOrder) {
            SortOrder.NEWEST_FIRST -> filtered.sortedByDescending { it.createdAtMillis }
            SortOrder.OLDEST_FIRST -> filtered.sortedBy { it.createdAtMillis }
        }

        val pageSize = 3
        val startIndex = when (cursor) {
            null, "page-1" -> 0
            "page-2" -> pageSize
            "page-3" -> pageSize * 2
            else -> sortedItems.size
        }
        val pageSlice = if (startIndex < sortedItems.size) {
            sortedItems.subList(startIndex, minOf(startIndex + pageSize, sortedItems.size))
        } else {
            emptyList()
        }
        val nextCursor = when {
            startIndex + pageSize < sortedItems.size && (cursor == null || cursor == "page-1") -> "page-2"
            startIndex + pageSize < sortedItems.size && cursor == "page-2" -> "page-3"
            else -> null
        }

        LostItemPage(
            items = pageSlice,
            nextCursor = nextCursor,
            totalInSectionCount = sectionItems.size,
            isMetadataAvailable = isMetadataAvailable,
            isFromOfflineCache = isFromOfflineCache,
            isCacheStale = isCacheStale,
            syncError = syncError
        )
    }

    private suspend fun loadVerifiedIdsFromSource(query: String): Set<String> {
        delay(150.milliseconds)
        if (query.trim().equals("partial", ignoreCase = true)) {
            throw IOException("Verification metadata service unavailable")
        }
        return mutex.withLock { verifiedReportIds.toSet() }
    }

    fun getItemByLink(typeSegment: String?, itemId: String?): LostItem? {
        if (itemId.isNullOrBlank()) return null
        val list = if (_allItems.value.isNotEmpty() || localSource != null) {
            _allItems.value
        } else {
            remoteServerItems.value
        }
        val found = when (typeSegment) {
            ItemType.FOUND.pathSegment -> list.find { it.type == ItemType.FOUND && it.id == itemId }
            ItemType.LOST.pathSegment -> list.find { it.type == ItemType.LOST && it.id == itemId }
            else -> list.find { it.id == itemId }
        }
        val activeEmail = _currentUserEmail.value
        return found?.let {
            val owner = itemOwners[it.id] ?: it.ownerEmail
            it.copy(
                ownerEmail = owner,
                isMine = owner.equals(activeEmail, ignoreCase = true),
                isVerified = it.isVerified || verifiedReportIds.contains(it.id)
            )
        }
    }

    fun getItemById(itemId: String?): LostItem? {
        if (itemId.isNullOrBlank()) return null
        val list = if (_allItems.value.isNotEmpty() || localSource != null) {
            _allItems.value
        } else {
            remoteServerItems.value
        }
        val found = list.find { it.id == itemId }
        val activeEmail = _currentUserEmail.value
        return found?.let {
            val owner = itemOwners[it.id] ?: it.ownerEmail
            it.copy(
                ownerEmail = owner,
                isMine = owner.equals(activeEmail, ignoreCase = true),
                isVerified = it.isVerified || verifiedReportIds.contains(it.id)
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
        changeNote: String,
        secretMarks: String = ""
    ): LostItem {
        val nowMillis = System.currentTimeMillis()
        val existing = existingId?.let { getItemById(it) }
        val activeEmail = _currentUserEmail.value
        val isSyncedNow = _isOnline.value && !tokenProvider.token().isNullOrBlank()
        val status = if (isSyncedNow) SyncStatus.SYNCED else SyncStatus.PENDING
        val cleanSecretMarks = secretMarks.trim().ifEmpty { null }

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
                secretMarks = cleanSecretMarks,
                ownerEmail = activeEmail,
                isMine = true,
                syncStatus = status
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
                secretMarks = cleanSecretMarks,
                ownerEmail = activeEmail,
                isMine = true,
                isVerified = true,
                syncStatus = status,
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

        if (isSyncedNow) {
            remoteServerItems.update { serverList ->
                if (existing != null) {
                    serverList.map { if (it.id == existing.id) savedItem else it }
                } else {
                    listOf(savedItem) + serverList
                }
            }
        }

        val source = localSource
        if (source != null) {
            repositoryScope.launch {
                source.upsertItem(savedItem.toEntity())
            }
        }

        return savedItem
    }

    fun deleteOwnItem(itemId: String): Boolean {
        val item = getItemById(itemId) ?: return false
        if (!item.isMine) return false
        _allItems.update { list -> list.filterNot { it.id == itemId } }
        remoteServerItems.update { list -> list.filterNot { it.id == itemId } }
        val source = localSource
        if (source != null) {
            repositoryScope.launch {
                source.deleteItemWithMessages(itemId)
            }
        }
        return true
    }
}