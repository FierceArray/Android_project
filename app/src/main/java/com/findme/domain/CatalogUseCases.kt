package com.findme.domain

import com.findme.AvatarPreset
import com.findme.ChatMessage
import com.findme.DealStage
import com.findme.IconCategory
import com.findme.ItemType
import com.findme.LoadResult
import com.findme.LostItem
import com.findme.LostItemPage
import com.findme.PhotoAttachment
import com.findme.ReportsRepository
import com.findme.SearchRequest
import com.findme.SortOrder
import com.findme.StoredAppPreferences
import com.findme.feature.search.domain.BlindMatchCatalogReader
import com.findme.ui.theme.AppFont
import com.findme.ui.theme.ThemeMode
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class UserProfileStats(
    val trustRating: String,
    val trustPoints: Int,
    val returnedCount: Int,
    val lostReportsCount: Int,
    val avatarPreset: AvatarPreset = AvatarPreset.DEFAULT_CAT_EARS,
    val emailVerified: Boolean = true
)

data class ChatThreadSummary(
    val itemId: String,
    val item: LostItem,
    val messages: List<ChatMessage>,
    val isReportedToModerator: Boolean = false,
    val isSupportAppeal: Boolean = false
)

data class BackgroundTaskStatus(
    val status: String,
    val progressPercent: Int,
    val matchedPairsCount: Int,
    val summaryText: String,
    val exportFileName: String? = null
)

enum class DealTransitionOutcome {
    PROPOSED_WAITING_PEER,
    COMPLETED_AND_ARCHIVED,
    NOT_FOUND
}

interface CatalogRepository : ReportsRepository, BlindMatchCatalogReader {
    val allItems: StateFlow<List<LostItem>>
    val chatMessages: StateFlow<List<ChatMessage>>
    val currentUserEmail: StateFlow<String>
    val isOnline: StateFlow<Boolean>
    val lastSyncMillis: StateFlow<Long>
    val dealStages: StateFlow<Map<String, DealStage>>
    val bannedEmails: StateFlow<Set<String>>
    val complaintCounts: StateFlow<Map<String, Int>>
    val reportedItemIds: StateFlow<Set<String>>

    fun observeChatThreads(): Flow<List<ChatThreadSummary>>
    fun observeBackgroundTaskStatus(): Flow<BackgroundTaskStatus?>
    fun observePreferences(): Flow<StoredAppPreferences>

    suspend fun searchOfflineFirst(
        request: SearchRequest,
        cursor: String? = null,
        forceRefresh: Boolean = false
    ): LoadResult<LostItemPage>

    fun getItemByLink(typeSegment: String?, itemId: String?): LostItem?
    fun getItemById(itemId: String?): LostItem?

    fun saveItem(
        existingId: String?,
        type: ItemType,
        categoryTitle: String,
        description: String,
        location: String,
        iconType: IconCategory,
        photoAttachment: PhotoAttachment,
        customPhotoPath: String? = null,
        changeNote: String,
        secretMarks: String = ""
    ): LostItem

    fun deleteOwnItem(itemId: String): Boolean
    fun sendChatMessage(itemId: String, senderName: String, text: String)
    fun sendSupportAppealMessage(bannedEmail: String, senderName: String, text: String)
    fun retryChatMessage(messageId: String)

    fun setOnlineStatus(online: Boolean)
    fun setAuthenticatedUser(email: String, token: String?)
    fun clearAuthToken()
    fun ensureAuthToken(fallbackNickname: String)

    fun getDealStage(itemId: String): DealStage
    fun updateDealStage(itemId: String, stage: DealStage)
    fun markItemReported(itemId: String, targetEmail: String): Int
    fun isAccountBanned(email: String): Boolean
    fun setAccountBanned(email: String, banned: Boolean)
    fun getProfileStatsForUser(email: String): UserProfileStats
    fun setAvatarPresetForUser(email: String, preset: AvatarPreset): UserProfileStats
    fun awardDealCompletionStats(email: String): UserProfileStats
    fun verifyAccountPassword(email: String, plainPassword: String): Boolean
    fun resetAccountPasswordByEmail(email: String, newPlainPassword: String)

    suspend fun updateAppFontPreference(font: AppFont)
    suspend fun updateThemeModePreference(themeMode: ThemeMode)
    suspend fun updateSortOrderPreference(sortOrder: SortOrder)
    suspend fun updateNotificationsPreference(enabled: Boolean)
    suspend fun updateMessageNotificationsPreference(enabled: Boolean)
    suspend fun updateHideLastSeenPreference(hide: Boolean)
    suspend fun updateAutoDeleteMessagesPreference(enabled: Boolean)
    suspend fun saveUserProfilePreference(fullName: String, nickname: String, email: String)
    suspend fun saveUserAvatarPreference(email: String, preset: AvatarPreset)

    suspend fun clearLocalCache()
}

class UserPreferencesUseCase @Inject constructor(
    private val repository: CatalogRepository
) {
    fun observe(): Flow<StoredAppPreferences> = repository.observePreferences()

    suspend fun setAppFont(font: AppFont) = repository.updateAppFontPreference(font)
    suspend fun setThemeMode(themeMode: ThemeMode) = repository.updateThemeModePreference(themeMode)
    suspend fun setSortOrder(sortOrder: SortOrder) = repository.updateSortOrderPreference(sortOrder)
    suspend fun setNotificationsEnabled(enabled: Boolean) = repository.updateNotificationsPreference(enabled)
    suspend fun setMessageNotificationsEnabled(enabled: Boolean) = repository.updateMessageNotificationsPreference(enabled)
    suspend fun setHideLastSeen(hide: Boolean) = repository.updateHideLastSeenPreference(hide)
    suspend fun setAutoDeleteMessages(enabled: Boolean) = repository.updateAutoDeleteMessagesPreference(enabled)

    suspend fun saveUserProfile(fullName: String, nickname: String, email: String) =
        repository.saveUserProfilePreference(fullName, nickname, email)

    suspend fun saveUserAvatar(email: String, preset: AvatarPreset) =
        repository.saveUserAvatarPreference(email, preset)
}

class SearchCatalogUseCase @Inject constructor(
    private val repository: CatalogRepository
) {
    suspend operator fun invoke(
        request: SearchRequest,
        cursor: String? = null,
        forceRefresh: Boolean = false
    ): LoadResult<LostItemPage> {
        val rawResult = repository.searchOfflineFirst(
            request = request,
            cursor = cursor,
            forceRefresh = forceRefresh
        )
        if (rawResult !is LoadResult.Success) return rawResult

        val activeUser = repository.currentUserEmail.value
        val isModerator = activeUser.equals("moderator@findme.ru", ignoreCase = true)
        val stages = repository.dealStages.value
        val reportedIds = repository.reportedItemIds.value

        val visibleItems = rawResult.value.items.mapNotNull { item ->
            if (item.id.startsWith("support_appeal_")) {
                return@mapNotNull null
            }
            val currentStage = stages[item.id] ?: item.dealStage
            val isArchived = currentStage == DealStage.ARCHIVED_374FZ
            if (isArchived && !(isModerator && reportedIds.contains(item.id))) {
                null
            } else {
                item.copy(dealStage = currentStage)
            }
        }

        return LoadResult.Success(
            rawResult.value.copy(items = visibleItems)
        )
    }
}

class SaveReportUseCase @Inject constructor(
    private val repository: CatalogRepository
) {
    operator fun invoke(
        existingId: String?,
        type: ItemType,
        categoryTitle: String,
        description: String,
        location: String,
        iconType: IconCategory,
        photoAttachment: PhotoAttachment,
        customPhotoPath: String? = null,
        changeNote: String,
        secretMarks: String
    ): LostItem {
        require(categoryTitle.isNotBlank())
        require(location.isNotBlank())
        require(description.isNotBlank())

        val safePhoto = if (type == ItemType.LOST) photoAttachment else PhotoAttachment.NONE
        val safeCustomPath = if (type == ItemType.LOST) customPhotoPath else null

        return repository.saveItem(
            existingId = existingId,
            type = type,
            categoryTitle = categoryTitle.trim(),
            description = description.trim(),
            location = location.trim(),
            iconType = iconType,
            photoAttachment = safePhoto,
            customPhotoPath = safeCustomPath,
            changeNote = changeNote.trim(),
            secretMarks = if (type == ItemType.LOST) secretMarks.trim() else ""
        )
    }
}

class ConfirmDealCompletionUseCase @Inject constructor(
    private val repository: CatalogRepository
) {
    operator fun invoke(
        itemId: String,
        actingUserEmail: String,
        actingUserName: String
    ): DealTransitionOutcome {
        val item = repository.getItemById(itemId) ?: return DealTransitionOutcome.NOT_FOUND
        val isOwner = item.ownerEmail.equals(actingUserEmail, ignoreCase = true)
        val currentStage = repository.getDealStage(itemId)

        val nextStage = when {
            currentStage == DealStage.ACTIVE && isOwner -> DealStage.PROPOSED_BY_OWNER
            currentStage == DealStage.ACTIVE && !isOwner -> DealStage.PROPOSED_BY_PEER
            currentStage == DealStage.PROPOSED_BY_OWNER && !isOwner -> DealStage.ARCHIVED_374FZ
            currentStage == DealStage.PROPOSED_BY_PEER && isOwner -> DealStage.ARCHIVED_374FZ
            currentStage == DealStage.PROPOSED_BY_OWNER && isOwner -> DealStage.ARCHIVED_374FZ
            currentStage == DealStage.PROPOSED_BY_PEER && !isOwner -> DealStage.ARCHIVED_374FZ
            else -> DealStage.ARCHIVED_374FZ
        }

        repository.updateDealStage(itemId, nextStage)

        return if (nextStage == DealStage.ARCHIVED_374FZ) {
            val otherEmail = if (isOwner) {
                val peerMsg = repository.chatMessages.value
                    .filter { it.itemId == itemId }
                    .lastOrNull { !it.senderEmail.equals(actingUserEmail, ignoreCase = true) }?.senderEmail
                peerMsg ?: if (actingUserEmail.equals("nz.vitro@gmail.com", ignoreCase = true)) {
                    "a.smirnov@mephi.ru"
                } else {
                    "nz.vitro@gmail.com"
                }
            } else {
                item.ownerEmail
            }
            repository.awardDealCompletionStats(actingUserEmail)
            if (!otherEmail.equals(actingUserEmail, ignoreCase = true)) {
                repository.awardDealCompletionStats(otherEmail)
            }
            DealTransitionOutcome.COMPLETED_AND_ARCHIVED
        } else {
            DealTransitionOutcome.PROPOSED_WAITING_PEER
        }
    }
}

class SubmitUserComplaintUseCase @Inject constructor(
    private val repository: CatalogRepository
) {
    operator fun invoke(itemId: String, reporterEmail: String): Boolean {
        val item = repository.getItemById(itemId) ?: return false
        val messages = repository.chatMessages.value.filter { it.itemId == itemId }
        val peerInChat = messages.lastOrNull {
            !it.senderEmail.equals(reporterEmail, ignoreCase = true)
        }?.senderEmail

        val targetEmail = when {
            !peerInChat.isNullOrBlank() -> peerInChat
            !item.ownerEmail.equals(reporterEmail, ignoreCase = true) -> item.ownerEmail
            else -> "fraud_suspect@mephi.ru"
        }

        val totalComplaints = repository.markItemReported(itemId, targetEmail)
        if (totalComplaints >= 5) {
            repository.setAccountBanned(targetEmail, true)
            return true
        }
        return false
    }
}

class VerifyPasswordUseCase @Inject constructor(
    private val repository: CatalogRepository
) {
    fun verifyLogin(email: String, password: String): Boolean =
        repository.verifyAccountPassword(email.trim(), password)

    fun resetPasswordWithEmailConfirmation(email: String, newPassword: String): Boolean {
        if (email.isBlank() || newPassword.length < 4) return false
        repository.resetAccountPasswordByEmail(email.trim(), newPassword)
        return true
    }

    companion object {
        fun hashPasswordWithSalt(password: String, salt: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest("$salt:$password".toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}