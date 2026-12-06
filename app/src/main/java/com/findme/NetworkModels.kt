package com.findme

import kotlin.time.Duration
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface NetworkError {
    data object Unauthorized : NetworkError
    data object NotFound : NetworkError
    data class Conflict(val reloadAllowed: Boolean) : NetworkError
    data class RateLimited(val retryAfter: Duration?) : NetworkError
    data object Unavailable : NetworkError
    data object InvalidData : NetworkError
}

sealed interface LoadResult<out T> {
    data class Success<T>(val value: T) : LoadResult<T>
    data class Failure(val error: NetworkError) : LoadResult<Nothing>
}

@Serializable
data class ApiErrorDto(
    @SerialName("code") val code: String? = null
)

class ApiFailure(
    val statusCode: Int,
    val error: NetworkError
) : Exception()

class InvalidPayloadException : Exception()

@Serializable
data class LostItemDto(
    @SerialName("id") val id: String,
    @SerialName("type") val type: String,
    @SerialName("category_title") val category: String,
    @SerialName("description") val description: String? = null,
    @SerialName("location_area") val location: String,
    @SerialName("created_at_millis") val createdAtMillis: Long,
    @SerialName("updated_at_millis") val updatedAtMillis: Long? = null,
    @SerialName("change_note") val changeNote: String? = null,
    @SerialName("secret_marks") val secretMarks: String? = null,
    @SerialName("owner_email") val ownerEmail: String? = null,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("photo_attachment") val photoAttachment: String? = null,
    @SerialName("icon_category") val iconCategory: String
)

@Serializable
data class LostItemPageDto(
    @SerialName("items") val items: List<LostItemDto>,
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("total_in_section") val totalInSectionCount: Int = 0,
    @SerialName("metadata_available") val isMetadataAvailable: Boolean = true
)

@Serializable
data class CreateLostItemDto(
    @SerialName("type") val type: String,
    @SerialName("category_title") val category: String,
    @SerialName("description") val description: String,
    @SerialName("location_area") val location: String,
    @SerialName("icon_category") val iconCategory: String,
    @SerialName("photo_attachment") val photoAttachment: String,
    @SerialName("secret_marks") val secretMarks: String? = null
)

@Serializable
data class UpdateLostItemDto(
    @SerialName("category_title") val category: String,
    @SerialName("description") val description: String,
    @SerialName("location_area") val location: String,
    @SerialName("icon_category") val iconCategory: String,
    @SerialName("photo_attachment") val photoAttachment: String,
    @SerialName("change_note") val changeNote: String? = null,
    @SerialName("secret_marks") val secretMarks: String? = null,
    @SerialName("version") val version: Long = 1L
)

data class LostItemPage(
    val items: List<LostItem>,
    val nextCursor: String?,
    val totalInSectionCount: Int,
    val isMetadataAvailable: Boolean = true,
    val isFromOfflineCache: Boolean = false,
    val isCacheStale: Boolean = false,
    val syncError: NetworkError? = null
)

fun LostItemDto.toDomain(): LostItem {
    if (id.isBlank() || category.isBlank() || location.isBlank() || createdAtMillis <= 0L) {
        throw InvalidPayloadException()
    }
    val parsedType = when (type.lowercase()) {
        ItemType.LOST.pathSegment, "lost" -> ItemType.LOST
        ItemType.FOUND.pathSegment, "found" -> ItemType.FOUND
        else -> throw InvalidPayloadException()
    }
    val parsedIcon = runCatching { IconCategory.valueOf(iconCategory) }
        .getOrDefault(IconCategory.OTHER)
    val parsedPhoto = photoAttachment?.let {
        runCatching { PhotoAttachment.valueOf(it) }.getOrNull()
    } ?: PhotoAttachment.NONE

    return LostItem(
        id = id,
        type = parsedType,
        category = category,
        description = description.orEmpty(),
        location = location,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        changeNote = changeNote,
        secretMarks = secretMarks,
        ownerEmail = ownerEmail ?: if (isMine) "nz.vitro@gmail.com" else "a.smirnov@mephi.ru",
        isMine = isMine,
        isVerified = isVerified,
        syncStatus = SyncStatus.SYNCED,
        photoAttachment = parsedPhoto,
        iconType = parsedIcon
    )
}

fun LostItemDto.toEntity(): LostItemEntity = toDomain().toEntity()

fun LostItemPageDto.toDomain(): LostItemPage = LostItemPage(
    items = items.map { it.toDomain() },
    nextCursor = nextCursor,
    totalInSectionCount = maxOf(totalInSectionCount, items.size),
    isMetadataAvailable = isMetadataAvailable
)