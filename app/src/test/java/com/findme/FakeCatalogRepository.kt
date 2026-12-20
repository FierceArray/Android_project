package com.findme

import com.findme.domain.BackgroundTaskStatus
import com.findme.domain.CatalogRepository
import com.findme.domain.ChatThreadSummary
import com.findme.domain.UserProfileStats
import com.findme.ui.theme.AppFont
import com.findme.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

class FakeCatalogRepository(
    initialItems: List<LostItem> = emptyList(),
    initialUserEmail: String = "nz.vitro@gmail.com"
) : CatalogRepository {

    private val _allItems = MutableStateFlow(initialItems)
    override val allItems: StateFlow<List<LostItem>> = _allItems.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _currentUserEmail = MutableStateFlow(initialUserEmail)
    override val currentUserEmail: StateFlow<String> = _currentUserEmail.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _lastSyncMillis = MutableStateFlow(1_762_516_800_000L)
    override val lastSyncMillis: StateFlow<Long> = _lastSyncMillis.asStateFlow()

    private val _dealStages = MutableStateFlow<Map<String, DealStage>>(emptyMap())
    override val dealStages: StateFlow<Map<String, DealStage>> = _dealStages.asStateFlow()

    private val _bannedEmails = MutableStateFlow<Set<String>>(emptySet())
    override val bannedEmails: StateFlow<Set<String>> = _bannedEmails.asStateFlow()

    private val _complaintCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    override val complaintCounts: StateFlow<Map<String, Int>> = _complaintCounts.asStateFlow()

    private val _reportedItemIds = MutableStateFlow<Set<String>>(emptySet())
    override val reportedItemIds: StateFlow<Set<String>> = _reportedItemIds.asStateFlow()

    private val statsByEmail = mutableMapOf(
        "nz.vitro@gmail.com" to UserProfileStats("4.9", 145, 5, 2),
        "a.smirnov@mephi.ru" to UserProfileStats("5.0", 520, 9, 5)
    )

    var searchDelayMillis: Long = 0L
    var nextSearchError: NetworkError? = null
    var searchCallsCount: Int = 0

    override fun observeCatalogItems(): Flow<List<LostItem>> = allItems

    override fun observeChatThreads(): Flow<List<ChatThreadSummary>> = flowOf(emptyList())

    override fun observeBackgroundTaskStatus(): Flow<BackgroundTaskStatus?> = flowOf(null)

    override fun observePreferences(): Flow<StoredAppPreferences> = flowOf(StoredAppPreferences())

    override suspend fun search(
        request: SearchRequest,
        cursor: String?
    ): LoadResult<LostItemPage> = searchOfflineFirst(request, cursor, false)

    override suspend fun searchOfflineFirst(
        request: SearchRequest,
        cursor: String?,
        forceRefresh: Boolean
    ): LoadResult<LostItemPage> {
        searchCallsCount++
        if (searchDelayMillis > 0L) {
            delay(searchDelayMillis)
        }
        val error = nextSearchError
        if (error != null) {
            return LoadResult.Failure(error)
        }
        val filtered = _allItems.value.filter { item ->
            val matchesQuery = request.query.isBlank() ||
                    item.category.contains(request.query, ignoreCase = true) ||
                    item.location.contains(request.query, ignoreCase = true) ||
                    item.description.contains(request.query, ignoreCase = true)
            val matchesCategory = request.category == null || item.iconType == request.category
            matchesQuery && matchesCategory
        }
        return LoadResult.Success(
            LostItemPage(
                items = filtered,
                nextCursor = null,
                totalInSectionCount = filtered.size
            )
        )
    }

    override fun getItemByLink(typeSegment: String?, itemId: String?): LostItem? =
        _allItems.value.find { it.id == itemId }

    override fun getItemById(itemId: String?): LostItem? =
        _allItems.value.find { it.id == itemId }

    override fun saveItem(
        existingId: String?,
        type: ItemType,
        categoryTitle: String,
        description: String,
        location: String,
        iconType: IconCategory,
        photoAttachment: PhotoAttachment,
        customPhotoPath: String?,
        changeNote: String,
        secretMarks: String
    ): LostItem {
        val item = LostItem(
            id = existingId ?: "saved_1",
            type = type,
            category = categoryTitle,
            description = description,
            location = location,
            createdAtMillis = 1_762_516_800_000L,
            secretMarks = secretMarks.ifBlank { null },
            ownerEmail = _currentUserEmail.value,
            isMine = true,
            photoAttachment = photoAttachment,
            customPhotoPath = customPhotoPath,
            iconType = iconType
        )
        _allItems.update { list -> list.filterNot { it.id == item.id } + item }
        return item
    }

    override fun deleteOwnItem(itemId: String): Boolean {
        val before = _allItems.value.size
        _allItems.update { list -> list.filterNot { it.id == itemId } }
        return _allItems.value.size < before
    }

    override fun sendChatMessage(itemId: String, senderName: String, text: String) {
        val msg = ChatMessage(
            id = "msg_${_chatMessages.value.size + 1}",
            itemId = itemId,
            senderName = senderName,
            senderEmail = _currentUserEmail.value,
            text = text,
            timestampMillis = 1_762_516_800_000L
        )
        _chatMessages.update { it + msg }
    }

    override fun sendSupportAppealMessage(bannedEmail: String, senderName: String, text: String) = Unit

    override fun retryChatMessage(messageId: String) = Unit

    override fun setOnlineStatus(online: Boolean) {
        _isOnline.value = online
    }

    override fun setAuthenticatedUser(email: String, token: String?) {
        _currentUserEmail.value = email.trim().lowercase()
    }

    override fun clearAuthToken() = Unit

    override fun ensureAuthToken(fallbackNickname: String) = Unit

    override fun getDealStage(itemId: String): DealStage =
        _dealStages.value[itemId] ?: DealStage.ACTIVE

    override fun updateDealStage(itemId: String, stage: DealStage) {
        _dealStages.update { it + (itemId to stage) }
    }

    override fun markItemReported(itemId: String, targetEmail: String): Int {
        _reportedItemIds.update { it + itemId }
        val key = targetEmail.trim().lowercase()
        val count = (_complaintCounts.value[key] ?: 0) + 1
        _complaintCounts.update { it + (key to count) }
        return count
    }

    override fun isAccountBanned(email: String): Boolean =
        _bannedEmails.value.contains(email.trim().lowercase())

    override fun setAccountBanned(email: String, banned: Boolean) {
        val key = email.trim().lowercase()
        _bannedEmails.update { if (banned) it + key else it - key }
    }

    override fun getProfileStatsForUser(email: String): UserProfileStats =
        statsByEmail.getOrPut(email.trim().lowercase()) {
            UserProfileStats("4.5", 50, 0, 0)
        }

    override fun setAvatarPresetForUser(email: String, preset: AvatarPreset): UserProfileStats {
        val updated = getProfileStatsForUser(email).copy(avatarPreset = preset)
        statsByEmail[email.trim().lowercase()] = updated
        return updated
    }

    override fun awardDealCompletionStats(email: String): UserProfileStats {
        val current = getProfileStatsForUser(email)
        val updated = current.copy(
            trustPoints = current.trustPoints + 25,
            returnedCount = current.returnedCount + 1
        )
        statsByEmail[email.trim().lowercase()] = updated
        return updated
    }

    override fun verifyAccountPassword(email: String, plainPassword: String): Boolean =
        plainPassword == "findme2026"

    override fun resetAccountPasswordByEmail(email: String, newPlainPassword: String) = Unit

    override suspend fun updateAppFontPreference(font: AppFont) = Unit
    override suspend fun updateThemeModePreference(themeMode: ThemeMode) = Unit
    override suspend fun updateSortOrderPreference(sortOrder: SortOrder) = Unit
    override suspend fun updateNotificationsPreference(enabled: Boolean) = Unit
    override suspend fun updateMessageNotificationsPreference(enabled: Boolean) = Unit
    override suspend fun updateHideLastSeenPreference(hide: Boolean) = Unit
    override suspend fun updateAutoDeleteMessagesPreference(enabled: Boolean) = Unit
    override suspend fun saveUserProfilePreference(fullName: String, nickname: String, email: String) = Unit
    override suspend fun saveUserAvatarPreference(email: String, preset: AvatarPreset) = Unit
    override suspend fun clearLocalCache() = Unit
}