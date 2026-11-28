package com.findme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.findme.ui.theme.AppDimens

@Composable
fun AuthScreen(
    initialEmail: String = "nz.vitro@gmail.com",
    initialName: String = "Анастасия Зотова",
    initialNickname: String = "nz_vitro",
    onAuthSuccess: (fullName: String, nickname: String, email: String, token: String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isRegisterMode by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    var password by rememberSaveable { mutableStateOf("findme2026") }
    var fullName by rememberSaveable { mutableStateOf(initialName) }
    var nickname by rememberSaveable { mutableStateOf(initialNickname) }

    val canSubmit = email.isNotBlank() && password.length >= 4 &&
            (!isRegisterMode || fullName.isNotBlank())

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AppDimens.paddingLarge),
        verticalArrangement = Arrangement.spacedBy(AppDimens.paddingMedium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCancel) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = if (isRegisterMode) {
                    stringResource(R.string.auth_register_title)
                } else {
                    stringResource(R.string.auth_login_title)
                },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
        ) {
            FilterChip(
                selected = !isRegisterMode,
                onClick = { isRegisterMode = false },
                label = { Text(stringResource(R.string.auth_tab_login)) }
            )

            FilterChip(
                selected = isRegisterMode,
                onClick = { isRegisterMode = true },
                label = { Text(stringResource(R.string.auth_tab_register)) }
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AppDimens.radiusLarge),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(AppDimens.paddingLarge),
                verticalArrangement = Arrangement.spacedBy(AppDimens.paddingMedium)
            ) {
                if (isRegisterMode) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text(stringResource(R.string.profile_field_name)) },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(AppDimens.radiusMedium)
                    )

                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = { Text(stringResource(R.string.profile_field_nickname)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(AppDimens.radiusMedium)
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.profile_field_email)) },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.auth_field_password)) },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                )

                Button(
                    onClick = {
                        val trimmedEmail = email.trim()
                        val resolvedName = if (isRegisterMode) {
                            fullName.trim()
                        } else if (trimmedEmail.equals("a.smirnov@mephi.ru", ignoreCase = true)) {
                            "Алексей Смирнов"
                        } else {
                            "Анастасия Зотова"
                        }
                        val resolvedNick = if (isRegisterMode) {
                            nickname.trim().ifEmpty { trimmedEmail.substringBefore("@") }
                        } else if (trimmedEmail.equals("a.smirnov@mephi.ru", ignoreCase = true)) {
                            "sherlock_mephi"
                        } else {
                            "nz_vitro"
                        }
                        val token = "token_${resolvedNick}_${System.currentTimeMillis()}"
                        onAuthSuccess(resolvedName, resolvedNick, trimmedEmail, token)
                    },
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text(
                        text = if (isRegisterMode) {
                            stringResource(R.string.auth_action_register)
                        } else {
                            stringResource(R.string.auth_action_login)
                        },
                        color = MaterialTheme.colorScheme.background
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AppDimens.radiusMedium),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
        ) {
            Column(
                modifier = Modifier.padding(AppDimens.paddingMedium),
                verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
            ) {
                Text(
                    text = stringResource(R.string.auth_quick_switch_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    OutlinedButton(
                        onClick = {
                            email = "nz.vitro@gmail.com"
                            fullName = "Анастасия Зотова"
                            nickname = "nz_vitro"
                            password = "findme2026"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("nz_vitro")
                    }

                    OutlinedButton(
                        onClick = {
                            email = "a.smirnov@mephi.ru"
                            fullName = "Алексей Смирнов"
                            nickname = "sherlock_mephi"
                            password = "findme2026"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("sherlock_mephi")
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(
    item: LostItem?,
    currentUserName: String,
    currentUserEmail: String,
    messages: List<ChatMessage>,
    onSendMessage: (String) -> Unit,
    onRetryMessage: (String) -> Unit = {},
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draftText by rememberSaveable { mutableStateOf("") }
    var ownSendTrigger by remember { mutableIntStateOf(0) }
    val chatListState = rememberLazyListState()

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
        }

        Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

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

        LazyColumn(
            state = chatListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isOwn = msg.senderEmail.equals(currentUserEmail, ignoreCase = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start
                ) {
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
                }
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