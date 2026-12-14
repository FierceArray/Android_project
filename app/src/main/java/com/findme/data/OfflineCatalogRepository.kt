package com.findme

import com.findme.domain.BackgroundTaskStatus
import com.findme.domain.CatalogRepository
import com.findme.domain.ChatThreadSummary
import com.findme.domain.UserProfileStats
import com.findme.ui.theme.AppFont
import com.findme.ui.theme.ThemeMode
import io.ktor.serialization.ContentConvertException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException

typealias SearchRequest = com.findme.core.model.SearchRequest
typealias ChatMessage = com.findme.core.model.ChatMessage

interface ReportsRepository {
    suspend fun search(
        request: SearchRequest,
        cursor: String? = null
    ): LoadResult<LostItemPage>
}

class NetworkReportsRepository @Inject constructor(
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

@Singleton
class OfflineCatalogRepository @Inject constructor(
    private val local: LostItemsLocalDataSource,
    private val remote: RemoteLostItemsDataSource,
    private val preferencesManager: UserPreferencesManager,
    private val tokens: MemoryTokenProvider
) : CatalogRepository {

    init {
        CatalogMemoryStore.bindDataSources(local, preferencesManager, tokens)
    }

    override val allItems: StateFlow<List<LostItem>>
        get() = CatalogMemoryStore.allItems

    override val chatMessages: StateFlow<List<ChatMessage>>
        get() = CatalogMemoryStore.chatMessages

    override val currentUserEmail: StateFlow<String>
        get() = CatalogMemoryStore.currentUserEmail

    override val isOnline: StateFlow<Boolean>
        get() = CatalogMemoryStore.isOnline

    override val lastSyncMillis: StateFlow<Long>
        get() = CatalogMemoryStore.lastSyncMillis

    override val dealStages: StateFlow<Map<String, DealStage>>
        get() = CatalogMemoryStore.dealStages

    override val bannedEmails: StateFlow<Set<String>>
        get() = CatalogMemoryStore.bannedEmails

    override val complaintCounts: StateFlow<Map<String, Int>>
        get() = CatalogMemoryStore.complaintCounts

    override val reportedItemIds: StateFlow<Set<String>>
        get() = CatalogMemoryStore.reportedItemIds

    override fun observeCatalogItems(): Flow<List<LostItem>> =
        combine(allItems, dealStages) { items, stages ->
            items
                .filterNot { it.id.startsWith("support_appeal_") }
                .map { item ->
                    val stage = stages[item.id] ?: item.dealStage
                    item.copy(dealStage = stage)
                }
        }

    override fun observeChatThreads(): Flow<List<ChatThreadSummary>> =
        combine(
            CatalogMemoryStore.itemsWithMessages,
            currentUserEmail,
            dealStages,
            reportedItemIds
        ) { relations, activeEmail, stages, reportedIds ->
            relations.map { rel ->
                val domainItem = rel.item.toDomain(activeEmail).let { item ->
                    item.copy(dealStage = stages[item.id] ?: item.dealStage)
                }
                val domainMessages = rel.messages.map { it.toDomain() }
                val isSupport = domainItem.id.startsWith("support_appeal_")
                ChatThreadSummary(
                    itemId = domainItem.id,
                    item = domainItem,
                    messages = domainMessages,
                    isReportedToModerator = reportedIds.contains(domainItem.id),
                    isSupportAppeal = isSupport
                )
            }
        }

    override fun observeBackgroundTaskStatus(): Flow<BackgroundTaskStatus?> =
        CatalogMemoryStore.backgroundTaskState.map { entity ->
            entity?.let {
                BackgroundTaskStatus(
                    status = it.status,
                    progressPercent = it.progressPercent,
                    matchedPairsCount = it.matchedPairsCount,
                    summaryText = it.summaryText,
                    exportFileName = it.exportFileName
                )
            }
        }

    override fun observePreferences(): Flow<StoredAppPreferences> =
        preferencesManager.preferencesFlow

    override suspend fun search(
        request: SearchRequest,
        cursor: String?
    ): LoadResult<LostItemPage> =
        CatalogMemoryStore.searchOfflineFirst(request, cursor, forceRefresh = false)

    override suspend fun searchOfflineFirst(
        request: SearchRequest,
        cursor: String?,
        forceRefresh: Boolean
    ): LoadResult<LostItemPage> =
        CatalogMemoryStore.searchOfflineFirst(request, cursor, forceRefresh)

    override fun getItemByLink(typeSegment: String?, itemId: String?): LostItem? =
        CatalogMemoryStore.getItemByLink(typeSegment, itemId)

    override fun getItemById(itemId: String?): LostItem? =
        CatalogMemoryStore.getItemById(itemId)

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
    ): LostItem = CatalogMemoryStore.saveItem(
        existingId = existingId,
        type = type,
        categoryTitle = categoryTitle,
        description = description,
        location = location,
        iconType = iconType,
        photoAttachment = photoAttachment,
        customPhotoPath = customPhotoPath,
        changeNote = changeNote,
        secretMarks = secretMarks
    )

    override fun deleteOwnItem(itemId: String): Boolean =
        CatalogMemoryStore.deleteOwnItem(itemId)

    override fun sendChatMessage(itemId: String, senderName: String, text: String) {
        CatalogMemoryStore.sendChatMessage(itemId, senderName, text)
    }

    override fun sendSupportAppealMessage(bannedEmail: String, senderName: String, text: String) {
        CatalogMemoryStore.sendSupportAppealMessage(bannedEmail, senderName, text)
    }

    override fun retryChatMessage(messageId: String) {
        CatalogMemoryStore.retryChatMessage(messageId)
    }

    override fun setOnlineStatus(online: Boolean) {
        CatalogMemoryStore.setOnlineStatus(online)
    }

    override fun setAuthenticatedUser(email: String, token: String?) {
        CatalogMemoryStore.setAuthenticatedUser(email, token)
    }

    override fun clearAuthToken() {
        tokens.update(null)
        CatalogMemoryStore.tokenProvider.update(null)
    }

    override fun ensureAuthToken(fallbackNickname: String) {
        if (tokens.token().isNullOrBlank()) {
            val restored = "token_$fallbackNickname"
            tokens.update(restored)
            CatalogMemoryStore.tokenProvider.update(restored)
        }
    }

    override fun getDealStage(itemId: String): DealStage =
        CatalogMemoryStore.getDealStage(itemId)

    override fun updateDealStage(itemId: String, stage: DealStage) {
        CatalogMemoryStore.updateDealStage(itemId, stage)
    }

    override fun markItemReported(itemId: String, targetEmail: String): Int =
        CatalogMemoryStore.markItemReported(itemId, targetEmail)

    override fun isAccountBanned(email: String): Boolean =
        CatalogMemoryStore.isAccountBanned(email)

    override fun setAccountBanned(email: String, banned: Boolean) {
        CatalogMemoryStore.setAccountBanned(email, banned)
    }

    override fun getProfileStatsForUser(email: String): UserProfileStats =
        CatalogMemoryStore.getProfileStatsForUser(email)

    override fun setAvatarPresetForUser(email: String, preset: AvatarPreset): UserProfileStats =
        CatalogMemoryStore.setAvatarPresetForUser(email, preset)

    override fun awardDealCompletionStats(email: String): UserProfileStats =
        CatalogMemoryStore.awardDealCompletionStats(email)

    override fun verifyAccountPassword(email: String, plainPassword: String): Boolean =
        CatalogMemoryStore.verifyAccountPassword(email, plainPassword)

    override fun resetAccountPasswordByEmail(email: String, newPlainPassword: String) {
        CatalogMemoryStore.resetAccountPasswordByEmail(email, newPlainPassword)
    }

    override suspend fun updateAppFontPreference(font: AppFont) {
        preferencesManager.setAppFont(font)
    }

    override suspend fun updateThemeModePreference(themeMode: ThemeMode) {
        preferencesManager.setThemeMode(themeMode)
    }

    override suspend fun updateSortOrderPreference(sortOrder: SortOrder) {
        preferencesManager.setSortOrder(sortOrder)
    }

    override suspend fun updateNotificationsPreference(enabled: Boolean) {
        preferencesManager.setNotificationsEnabled(enabled)
    }

    override suspend fun updateMessageNotificationsPreference(enabled: Boolean) {
        preferencesManager.setMessageNotificationsEnabled(enabled)
    }

    override suspend fun updateHideLastSeenPreference(hide: Boolean) {
        preferencesManager.setHideLastSeen(hide)
    }

    override suspend fun updateAutoDeleteMessagesPreference(enabled: Boolean) {
        preferencesManager.setAutoDeleteMessages(enabled)
    }

    override suspend fun saveUserProfilePreference(
        fullName: String,
        nickname: String,
        email: String
    ) {
        preferencesManager.saveUserProfile(fullName, nickname, email)
    }

    override suspend fun saveUserAvatarPreference(email: String, preset: AvatarPreset) {
        preferencesManager.setUserAvatarPreset(email, preset)
    }

    override suspend fun clearLocalCache() {
        CatalogMemoryStore.clearLocalCache()
    }
}