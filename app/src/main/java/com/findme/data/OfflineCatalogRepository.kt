package com.findme

import com.findme.domain.BackgroundTaskStatus
import com.findme.domain.CatalogRepository
import com.findme.domain.ChatThreadSummary
import com.findme.domain.UserProfileStats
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
        LostItemsRepository.bindDataSources(local, preferencesManager, tokens)
    }

    override val allItems: StateFlow<List<LostItem>>
        get() = LostItemsRepository.allItems

    override val chatMessages: StateFlow<List<ChatMessage>>
        get() = LostItemsRepository.chatMessages

    override val currentUserEmail: StateFlow<String>
        get() = LostItemsRepository.currentUserEmail

    override val isOnline: StateFlow<Boolean>
        get() = LostItemsRepository.isOnline

    override val lastSyncMillis: StateFlow<Long>
        get() = LostItemsRepository.lastSyncMillis

    override val dealStages: StateFlow<Map<String, DealStage>>
        get() = LostItemsRepository.dealStages

    override val bannedEmails: StateFlow<Set<String>>
        get() = LostItemsRepository.bannedEmails

    override val complaintCounts: StateFlow<Map<String, Int>>
        get() = LostItemsRepository.complaintCounts

    override val reportedItemIds: StateFlow<Set<String>>
        get() = LostItemsRepository.reportedItemIds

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
            LostItemsRepository.itemsWithMessages,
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
        LostItemsRepository.backgroundTaskState.map { entity ->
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
        LostItemsRepository.searchOfflineFirst(request, cursor, forceRefresh = false)

    override suspend fun searchOfflineFirst(
        request: SearchRequest,
        cursor: String?,
        forceRefresh: Boolean
    ): LoadResult<LostItemPage> =
        LostItemsRepository.searchOfflineFirst(request, cursor, forceRefresh)

    override fun getItemByLink(typeSegment: String?, itemId: String?): LostItem? =
        LostItemsRepository.getItemByLink(typeSegment, itemId)

    override fun getItemById(itemId: String?): LostItem? =
        LostItemsRepository.getItemById(itemId)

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
    ): LostItem = LostItemsRepository.saveItem(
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
        LostItemsRepository.deleteOwnItem(itemId)

    override fun sendChatMessage(itemId: String, senderName: String, text: String) {
        LostItemsRepository.sendChatMessage(itemId, senderName, text)
    }

    override fun sendSupportAppealMessage(bannedEmail: String, senderName: String, text: String) {
        LostItemsRepository.sendSupportAppealMessage(bannedEmail, senderName, text)
    }

    override fun retryChatMessage(messageId: String) {
        LostItemsRepository.retryChatMessage(messageId)
    }

    override fun setOnlineStatus(online: Boolean) {
        LostItemsRepository.setOnlineStatus(online)
    }

    override fun setAuthenticatedUser(email: String, token: String?) {
        LostItemsRepository.setAuthenticatedUser(email, token)
    }

    override fun clearAuthToken() {
        tokens.update(null)
        LostItemsRepository.tokenProvider.update(null)
    }

    override fun ensureAuthToken(fallbackNickname: String) {
        if (tokens.token().isNullOrBlank()) {
            val restored = "token_$fallbackNickname"
            tokens.update(restored)
            LostItemsRepository.tokenProvider.update(restored)
        }
    }

    override fun getDealStage(itemId: String): DealStage =
        LostItemsRepository.getDealStage(itemId)

    override fun updateDealStage(itemId: String, stage: DealStage) {
        LostItemsRepository.updateDealStage(itemId, stage)
    }

    override fun markItemReported(itemId: String, targetEmail: String): Int =
        LostItemsRepository.markItemReported(itemId, targetEmail)

    override fun isAccountBanned(email: String): Boolean =
        LostItemsRepository.isAccountBanned(email)

    override fun setAccountBanned(email: String, banned: Boolean) {
        LostItemsRepository.setAccountBanned(email, banned)
    }

    override fun getProfileStatsForUser(email: String): UserProfileStats =
        LostItemsRepository.getProfileStatsForUser(email)

    override fun setAvatarPresetForUser(email: String, preset: AvatarPreset): UserProfileStats =
        LostItemsRepository.setAvatarPresetForUser(email, preset)

    override fun awardDealCompletionStats(email: String): UserProfileStats =
        LostItemsRepository.awardDealCompletionStats(email)

    override fun verifyAccountPassword(email: String, plainPassword: String): Boolean =
        LostItemsRepository.verifyAccountPassword(email, plainPassword)

    override fun resetAccountPasswordByEmail(email: String, newPlainPassword: String) {
        LostItemsRepository.resetAccountPasswordByEmail(email, newPlainPassword)
    }

    override suspend fun clearLocalCache() {
        LostItemsRepository.clearLocalCache()
    }
}