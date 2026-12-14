package com.findme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.findme.ui.theme.AppDimens

@Composable
fun ChatScreen(
    item: LostItem?,
    currentUserName: String,
    currentUserEmail: String,
    currentUserAvatar: AvatarPreset = AvatarPreset.DEFAULT_CAT_EARS,
    resolveAvatarForEmail: (String) -> AvatarPreset = { AvatarPreset.DEFAULT_CAT_EARS },
    isPeerBanned: Boolean = false,
    onModeratorTogglePeerBan: (targetEmail: String, shouldBan: Boolean) -> Unit = { _, _ -> },
    messages: List<ChatMessage>,
    dealStage: DealStage = DealStage.ACTIVE,
    onSendMessage: (String) -> Unit,
    onRetryMessage: (String) -> Unit = {},
    onProposeOrConfirmDeal: () -> Unit = {},
    onReportUser: () -> Unit = {},
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draftText by rememberSaveable { mutableStateOf("") }
    var ownSendTrigger by remember { mutableIntStateOf(0) }
    var showCompleteDealDialog by rememberSaveable { mutableStateOf(false) }
    var showComplaintDialog by rememberSaveable { mutableStateOf(false) }
    val chatListState = rememberLazyListState()

    val isModerator = currentUserEmail.equals("moderator@findme.ru", ignoreCase = true)
    val isOwner = item?.ownerEmail?.equals(currentUserEmail, ignoreCase = true) == true
    val isPeerProposed = (dealStage == DealStage.PROPOSED_BY_OWNER && !isOwner) ||
            (dealStage == DealStage.PROPOSED_BY_PEER && isOwner)
    val isSelfProposed = (dealStage == DealStage.PROPOSED_BY_OWNER && isOwner) ||
            (dealStage == DealStage.PROPOSED_BY_PEER && !isOwner)

    val peerEmailInChat = remember(messages, item, currentUserEmail, isModerator) {
        if (item?.id == CatalogMemoryStore.SUPPORT_APPEAL_ITEM_ID) {
            "fraud_suspect@mephi.ru"
        } else {
            messages.lastOrNull { !it.senderEmail.equals(currentUserEmail, ignoreCase = true) }?.senderEmail
                ?: if (!isOwner && item != null) item.ownerEmail else "a.smirnov@mephi.ru"
        }
    }
    val peerAvatar = resolveAvatarForEmail(peerEmailInChat)

    if (showCompleteDealDialog) {
        AlertDialog(
            onDismissRequest = { showCompleteDealDialog = false },
            title = { Text(stringResource(R.string.deal_dialog_title)) },
            text = { Text(stringResource(R.string.deal_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCompleteDealDialog = false
                        onProposeOrConfirmDeal()
                    }
                ) {
                    Text(stringResource(R.string.deal_action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCompleteDealDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showComplaintDialog) {
        AlertDialog(
            onDismissRequest = { showComplaintDialog = false },
            title = { Text(stringResource(R.string.complaint_dialog_title)) },
            text = { Text(stringResource(R.string.complaint_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showComplaintDialog = false
                        onReportUser()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.complaint_action_submit),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showComplaintDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    LaunchedEffect(ownSendTrigger, messages.size) {
        if (ownSendTrigger > 0 && messages.isNotEmpty()) {
            val lastMessage = messages.last()
            if (lastMessage.senderEmail.equals(currentUserEmail, ignoreCase = true)) {
                chatListState.animateScrollToItem(messages.lastIndex)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(AppDimens.paddingMedium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            UserAvatarBadge(
                preset = peerAvatar,
                size = AppDimens.iconTouchTarget
            )

            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item?.category ?: stringResource(R.string.chat_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )

                Text(
                    text = stringResource(R.string.chat_blind_search_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!isModerator) {
                IconButton(onClick = { showComplaintDialog = true }) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = stringResource(R.string.complaint_dialog_title),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

        if (isModerator) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                ),
                shape = RoundedCornerShape(AppDimens.radiusMedium),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppDimens.paddingBannerIcon),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Gavel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )

                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                        Text(
                            text = peerEmailInChat,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            onModeratorTogglePeerBan(peerEmailInChat, !isPeerBanned)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPeerBanned) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    ) {
                        Text(
                            text = if (isPeerBanned) {
                                stringResource(R.string.moderator_action_unban)
                            } else {
                                stringResource(R.string.complaint_action_submit)
                            },
                            color = MaterialTheme.colorScheme.background
                        )
                    }
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ),
                shape = RoundedCornerShape(AppDimens.radiusMedium),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                    Text(
                        text = stringResource(R.string.chat_security_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

            DealStageControlBanner(
                dealStage = dealStage,
                isPeerProposed = isPeerProposed,
                isSelfProposed = isSelfProposed,
                onOpenConfirmDialog = { showCompleteDealDialog = true }
            )
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

        LazyColumn(
            state = chatListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isOwn = msg.senderEmail.equals(currentUserEmail, ignoreCase = true)
                val senderAvatar = if (isOwn) {
                    currentUserAvatar
                } else {
                    resolveAvatarForEmail(msg.senderEmail)
                }
                ChatMessageBubble(
                    msg = msg,
                    isOwn = isOwn,
                    senderAvatar = senderAvatar,
                    onRetryMessage = onRetryMessage
                )
            }
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
        ) {
            OutlinedTextField(
                value = draftText,
                onValueChange = { draftText = it },
                placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.weight(1f)
            )

            FilledIconButton(
                onClick = {
                    if (draftText.isNotBlank()) {
                        onSendMessage(draftText)
                        draftText = ""
                        ownSendTrigger++
                    }
                },
                enabled = draftText.isNotBlank(),
                modifier = Modifier.size(AppDimens.iconTouchTarget)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.chat_send)
                )
            }
        }
    }
}

@Composable
private fun DealStageControlBanner(
    dealStage: DealStage,
    isPeerProposed: Boolean,
    isSelfProposed: Boolean,
    onOpenConfirmDialog: () -> Unit
) {
    if (dealStage == DealStage.ARCHIVED_374FZ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(AppDimens.radiusMedium),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                Text(
                    text = stringResource(R.string.deal_archived_banner),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    } else if (isPeerProposed) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            ),
            shape = RoundedCornerShape(AppDimens.radiusMedium),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppDimens.paddingBannerIcon),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.deal_peer_proposed_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = stringResource(R.string.deal_peer_proposed_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                Button(onClick = onOpenConfirmDialog) {
                    Text(stringResource(R.string.deal_action_confirm))
                }
            }
        }
    } else {
        OutlinedButton(
            onClick = onOpenConfirmDialog,
            enabled = !isSelfProposed,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Handshake,
                contentDescription = null,
                modifier = Modifier.size(AppDimens.iconSmall)
            )

            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

            Text(
                text = if (isSelfProposed) {
                    stringResource(R.string.deal_waiting_peer_label)
                } else {
                    stringResource(R.string.deal_action_propose)
                }
            )
        }
    }
}

@Composable
private fun ChatMessageBubble(
    msg: ChatMessage,
    isOwn: Boolean,
    senderAvatar: AvatarPreset,
    onRetryMessage: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isOwn) {
            UserAvatarBadge(
                preset = senderAvatar,
                size = AppDimens.paddingLarge + AppDimens.paddingSmall
            )

            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))
        }

        Surface(
            shape = RoundedCornerShape(AppDimens.radiusLarge),
            color = when {
                !msg.isDelivered -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                isOwn -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier
                .widthIn(max = AppDimens.skeletonWidthLong * 2)
                .clip(RoundedCornerShape(AppDimens.radiusLarge))
                .clickable(enabled = !msg.isDelivered) {
                    onRetryMessage(msg.id)
                }
        ) {
            Column(modifier = Modifier.padding(AppDimens.paddingBannerIcon)) {
                Text(
                    text = msg.senderName,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (!msg.isDelivered) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )

                Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

                if (msg.isDelivered) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.radiusSmall)
                    ) {
                        Text(
                            text = formatMillisToUserTime(msg.timestampMillis),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isOwn) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(AppDimens.iconSmall),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.radiusSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(AppDimens.iconSmall),
                            tint = MaterialTheme.colorScheme.error
                        )

                        Text(
                            text = stringResource(R.string.chat_not_sent_retry),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )

                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(AppDimens.iconSmall),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (isOwn) {
            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

            UserAvatarBadge(
                preset = senderAvatar,
                size = AppDimens.paddingLarge + AppDimens.paddingSmall
            )
        }
    }
}