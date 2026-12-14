package com.findme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.findme.ui.theme.AppDimens

@Composable
fun ItemDetailScreen(
    item: LostItem,
    foldPosture: FoldPosture = FoldPosture.NORMAL,
    onBackClick: () -> Unit,
    onShareClick: () -> Unit,
    onContactClick: () -> Unit,
    onEditClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteClick()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete_item),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val contactButtonText = if (item.type == ItemType.FOUND) {
        stringResource(R.string.action_contact_finder)
    } else {
        stringResource(R.string.action_contact_owner)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(AppDimens.paddingMedium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            IconButton(onClick = onShareClick) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(R.string.cd_share),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = foldPosture == FoldPosture.TABLETOP),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(AppDimens.radiusLarge)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(AppDimens.paddingLarge)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.category,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (item.isVerified) {
                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = stringResource(R.string.badge_verified),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

                Text(
                    text = item.location,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

                Text(
                    text = stringResource(R.string.detail_created_at, item.formattedCreatedTime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                item.formattedUpdatedTime?.let { updatedTime ->
                    Text(
                        text = stringResource(R.string.detail_updated_at, updatedTime),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                item.changeNote?.let { note ->
                    Text(
                        text = stringResource(R.string.detail_change_note, note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (item.syncStatus == SyncStatus.PENDING) {
                    Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CloudQueue,
                            contentDescription = null,
                            modifier = Modifier.size(AppDimens.iconSmall),
                            tint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(AppDimens.radiusSmall))

                        Text(
                            text = stringResource(R.string.detail_sync_pending_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                val customPath = item.customPhotoPath
                if (item.type == ItemType.LOST && !customPath.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(AppDimens.paddingMedium))
                    LostItemAttachedPhotoView(filePath = customPath)
                } else if (item.photoAttachment != PhotoAttachment.NONE) {
                    Spacer(modifier = Modifier.height(AppDimens.paddingMedium))
                    PhotoAttachmentBanner(photoAttachment = item.photoAttachment)
                }

                val secretMarks = item.secretMarks
                if (!secretMarks.isNullOrBlank() && item.isMine) {
                    Spacer(modifier = Modifier.height(AppDimens.paddingMedium))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppDimens.radiusMedium))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(AppDimens.paddingBannerIcon),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(AppDimens.iconSmall)
                        )

                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                        Text(
                            text = stringResource(R.string.detail_secret_marks, secretMarks),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(AppDimens.paddingMedium))

                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (foldPosture == FoldPosture.TABLETOP) {
            Spacer(modifier = Modifier.height(AppDimens.paddingLarge))
        } else {
            Spacer(modifier = Modifier.height(AppDimens.paddingMedium))
        }

        if (item.isMine) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
            ) {
                OutlinedButton(
                    onClick = onEditClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(AppDimens.iconSmall)
                    )

                    Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                    Text(stringResource(R.string.action_edit_item))
                }

                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(AppDimens.iconSmall)
                    )

                    Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                    Text(stringResource(R.string.action_delete_item))
                }
            }
        } else {
            Button(
                onClick = onContactClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(
                    text = contactButtonText,
                    color = MaterialTheme.colorScheme.background
                )
            }
        }
    }
}

@Composable
private fun PhotoAttachmentBanner(photoAttachment: PhotoAttachment) {
    val (icon, labelRes) = when (photoAttachment) {
        PhotoAttachment.PHONE_PHOTO -> Icons.Default.PhoneAndroid to R.string.photo_phone
        PhotoAttachment.PET_PHOTO -> Icons.Default.Pets to R.string.photo_pet
        PhotoAttachment.DOCS_PHOTO -> Icons.Default.Description to R.string.photo_docs
        PhotoAttachment.KEYS_PHOTO -> Icons.Default.Key to R.string.photo_keys
        PhotoAttachment.CUSTOM_URI -> Icons.Default.Image to R.string.photo_attached_custom_label
        PhotoAttachment.NONE -> return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.radiusMedium))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
            .padding(AppDimens.paddingMedium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(AppDimens.iconTouchTarget)
        )

        Spacer(modifier = Modifier.width(AppDimens.paddingMedium))

        Text(
            text = stringResource(R.string.detail_photo_attached, stringResource(labelRes)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}