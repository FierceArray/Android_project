package com.findme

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    appealMessages: List<ChatMessage> = emptyList(),
    onSendAppealMessage: (bannedEmail: String, senderName: String, text: String) -> Unit = { _, _, _ -> },
    onVerifyPassword: (email: String, password: String) -> Boolean = { _, _ -> true },
    onResetPassword: (email: String, newPassword: String) -> Boolean = { _, _ -> true },
    isAccountBanned: (email: String) -> Boolean = { false },
    onUnbanByModerator: (email: String) -> Unit = {},
    onAuthSuccess: (fullName: String, nickname: String, email: String, token: String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isRegisterMode by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    var password by rememberSaveable { mutableStateOf("findme2026") }
    var fullName by rememberSaveable { mutableStateOf(initialName) }
    var nickname by rememberSaveable { mutableStateOf(initialNickname) }

    var passwordErrorVisible by rememberSaveable { mutableStateOf(false) }
    var bannedScreenEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var showSupportChat by rememberSaveable { mutableStateOf(false) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var resetCode by rememberSaveable { mutableStateOf("2026") }
    var newResetPassword by rememberSaveable { mutableStateOf("") }
    var resetSuccessBanner by rememberSaveable { mutableStateOf(false) }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.auth_reset_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)) {
                    Text(
                        text = stringResource(
                            R.string.auth_reset_dialog_desc,
                            email.ifBlank { initialEmail }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = resetCode,
                        onValueChange = { resetCode = it },
                        label = { Text(stringResource(R.string.auth_reset_code_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = newResetPassword,
                        onValueChange = { newResetPassword = it },
                        label = { Text(stringResource(R.string.auth_reset_new_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = resetCode.isNotBlank() && newResetPassword.length >= 4,
                    onClick = {
                        val targetEmail = email.trim().ifEmpty { initialEmail }
                        if (onResetPassword(targetEmail, newResetPassword)) {
                            password = newResetPassword
                            passwordErrorVisible = false
                            resetSuccessBanner = true
                            showResetDialog = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val activeBannedEmail = bannedScreenEmail
    if (activeBannedEmail != null) {
        BannedAccountAppealCard(
            bannedEmail = activeBannedEmail,
            bannedUserName = fullName.ifBlank { activeBannedEmail.substringBefore("@") },
            showSupportChat = showSupportChat,
            appealMessages = appealMessages,
            onOpenSupportChat = { showSupportChat = true },
            onSendAppealMessage = { text ->
                onSendAppealMessage(
                    activeBannedEmail,
                    fullName.ifBlank { activeBannedEmail.substringBefore("@") },
                    text
                )
            },
            onSwitchAccount = {
                bannedScreenEmail = null
                showSupportChat = false
            },
            modifier = modifier
        )
        return
    }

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
                onClick = {
                    isRegisterMode = false
                    passwordErrorVisible = false
                },
                label = { Text(stringResource(R.string.auth_tab_login)) }
            )

            FilterChip(
                selected = isRegisterMode,
                onClick = {
                    isRegisterMode = true
                    passwordErrorVisible = false
                },
                label = { Text(stringResource(R.string.auth_tab_register)) }
            )
        }

        if (resetSuccessBanner) {
            Card(
                shape = RoundedCornerShape(AppDimens.radiusMedium),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.auth_password_reset_done),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(AppDimens.paddingBannerIcon)
                )
            }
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
                    onValueChange = {
                        email = it
                        passwordErrorVisible = false
                    },
                    label = { Text(stringResource(R.string.profile_field_email)) },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        passwordErrorVisible = false
                    },
                    label = { Text(stringResource(R.string.auth_field_password)) },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = passwordErrorVisible,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                )

                if (passwordErrorVisible) {
                    Text(
                        text = stringResource(R.string.auth_error_wrong_password),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                TextButton(
                    onClick = { showResetDialog = true },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.auth_forgot_password))
                }

                Button(
                    onClick = {
                        val trimmedEmail = email.trim()
                        if (isAccountBanned(trimmedEmail)) {
                            bannedScreenEmail = trimmedEmail
                            return@Button
                        }
                        if (!isRegisterMode && !onVerifyPassword(trimmedEmail, password)) {
                            passwordErrorVisible = true
                            return@Button
                        }
                        if (isRegisterMode) {
                            onResetPassword(trimmedEmail, password)
                        }
                        val resolvedName = when {
                            isRegisterMode -> fullName.trim()
                            trimmedEmail.equals("a.smirnov@mephi.ru", ignoreCase = true) -> "Алексей Смирнов"
                            trimmedEmail.equals("moderator@findme.ru", ignoreCase = true) -> "Модератор Безопасности"
                            trimmedEmail.equals("fraud_suspect@mephi.ru", ignoreCase = true) -> "Игорь Власов"
                            else -> "Анастасия Зотова"
                        }
                        val resolvedNick = when {
                            isRegisterMode -> nickname.trim().ifEmpty { trimmedEmail.substringBefore("@") }
                            trimmedEmail.equals("a.smirnov@mephi.ru", ignoreCase = true) -> "sherlock_mephi"
                            trimmedEmail.equals("moderator@findme.ru", ignoreCase = true) -> "moderator_support"
                            trimmedEmail.equals("fraud_suspect@mephi.ru", ignoreCase = true) -> "igor_vlasov"
                            else -> "nz_vitro"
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
                            passwordErrorVisible = false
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
                            passwordErrorVisible = false
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("sherlock_mephi")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    OutlinedButton(
                        onClick = {
                            email = "moderator@findme.ru"
                            fullName = "Модератор Безопасности"
                            nickname = "moderator_support"
                            password = "findme2026"
                            passwordErrorVisible = false
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.auth_demo_moderator))
                    }

                    OutlinedButton(
                        onClick = {
                            email = "fraud_suspect@mephi.ru"
                            fullName = "Игорь Власов"
                            nickname = "igor_vlasov"
                            password = "findme2026"
                            passwordErrorVisible = false
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.auth_demo_banned))
                    }
                }

                if (initialEmail.equals("moderator@findme.ru", ignoreCase = true) &&
                    isAccountBanned("fraud_suspect@mephi.ru")
                ) {
                    Button(
                        onClick = { onUnbanByModerator("fraud_suspect@mephi.ru") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.moderator_action_unban))
                    }
                }
            }
        }
    }
}

@Composable
private fun BannedAccountAppealCard(
    bannedEmail: String,
    bannedUserName: String,
    showSupportChat: Boolean,
    appealMessages: List<ChatMessage>,
    onOpenSupportChat: () -> Unit,
    onSendAppealMessage: (String) -> Unit,
    onSwitchAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    var appealDraft by rememberSaveable { mutableStateOf("") }

    Card(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(AppDimens.paddingMedium),
        shape = RoundedCornerShape(AppDimens.radiusLarge),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(AppDimens.paddingMedium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Gavel,
                    contentDescription = null,
                    modifier = Modifier.size(AppDimens.iconTouchTarget),
                    tint = MaterialTheme.colorScheme.error
                )

                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.auth_banned_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = bannedUserName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

            Text(
                text = stringResource(R.string.auth_banned_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(AppDimens.paddingMedium))

            if (!showSupportChat) {
                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = onOpenSupportChat,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.SupportAgent,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.background
                    )

                    Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                    Text(
                        text = stringResource(R.string.auth_action_contact_support),
                        color = MaterialTheme.colorScheme.background
                    )
                }

                Spacer(modifier = Modifier.height(AppDimens.paddingSmall))
            } else {
                Surface(
                    shape = RoundedCornerShape(AppDimens.radiusMedium),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(AppDimens.paddingSmall)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                        ) {
                            items(appealMessages, key = { it.id }) { msg ->
                                val isMine = msg.senderEmail.equals(bannedEmail, ignoreCase = true)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(AppDimens.radiusLarge),
                                        color = if (isMine) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        modifier = Modifier.widthIn(max = AppDimens.skeletonWidthLong * 2)
                                    ) {
                                        Column(modifier = Modifier.padding(AppDimens.paddingBannerIcon)) {
                                            Text(
                                                text = msg.senderName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )

                                            Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

                                            Text(
                                                text = msg.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )

                                            Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

                                            Text(
                                                text = formatMillisToUserTime(msg.timestampMillis),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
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
                                value = appealDraft,
                                onValueChange = { appealDraft = it },
                                placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
                                singleLine = true,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            )

                            FilledIconButton(
                                onClick = {
                                    if (appealDraft.isNotBlank()) {
                                        onSendAppealMessage(appealDraft)
                                        appealDraft = ""
                                    }
                                },
                                enabled = appealDraft.isNotBlank(),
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

                Spacer(modifier = Modifier.height(AppDimens.paddingSmall))
            }

            OutlinedButton(
                onClick = onSwitchAccount,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.auth_switch_account))
            }
        }
    }
}