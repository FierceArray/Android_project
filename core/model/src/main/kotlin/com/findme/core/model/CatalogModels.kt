package com.findme.core.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppRole {
    LOST_SOMETHING,
    FOUND_SOMETHING
}

enum class ItemType(val pathSegment: String) {
    LOST("lost"),
    FOUND("found")
}

enum class IconCategory {
    ELECTRONICS, PET, DOCUMENT, OTHER
}

enum class SortOrder {
    NEWEST_FIRST,
    OLDEST_FIRST
}

enum class PhotoAttachment {
    NONE, PHONE_PHOTO, PET_PHOTO, DOCS_PHOTO, KEYS_PHOTO, CUSTOM_URI
}

enum class AvatarPreset(val drawableName: String) {
    DEFAULT_CAT_EARS("avatar_default_cat"),
    JAGUAR_AGENT("avatar_jaguar"),
    RACCOON_SHERLOCK("avatar_raccoon"),
    DOG_DETECTIVE("avatar_dog"),
    DEER_GENTLEMAN("avatar_deer")
}

enum class SyncStatus {
    SYNCED,
    PENDING,
    FAILED
}

enum class DealStage {
    ACTIVE,
    PROPOSED_BY_OWNER,
    PROPOSED_BY_PEER,
    ARCHIVED_374FZ
}

data class LostItem(
    val id: String,
    val type: ItemType,
    val category: String,
    val description: String,
    val location: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long? = null,
    val changeNote: String? = null,
    val secretMarks: String? = null,
    val ownerEmail: String = "nz.vitro@gmail.com",
    val isMine: Boolean = false,
    val isVerified: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.SYNCED,
    val photoAttachment: PhotoAttachment = PhotoAttachment.NONE,
    val customPhotoPath: String? = null,
    val iconType: IconCategory,
    val dealStage: DealStage = DealStage.ACTIVE
) {
    val deepLink: String
        get() = "findme://app/${type.pathSegment}/$id"

    val formattedCreatedTime: String
        get() = formatMillisToUserTime(createdAtMillis)

    val formattedUpdatedTime: String?
        get() = updatedAtMillis?.let { formatMillisToUserTime(it) }
}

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

fun formatMillisToUserTime(millis: Long): String {
    val formatter = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    return formatter.format(Date(millis))
}