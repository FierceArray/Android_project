package com.findme

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.findme.domain.BackgroundTaskStatus
import com.findme.ui.theme.AppDimens
import com.findme.ui.theme.AppFont
import com.findme.ui.theme.FindMeTheme
import com.findme.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    settings: SettingsUiState,
    persistedTask: BackgroundTaskStatus? = null,
    onAction: (MainAction) -> Unit,
    onOpenSystemLanguageSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val chainFlow = remember(context) {
        BackgroundSyncScheduler.observeChainExecutionState(context)
    }
    val chainState by chainFlow.collectAsStateWithLifecycle(
        initialValue = ChainExecutionState(isRunning = false, activePercent = null)
    )

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        BackgroundSyncScheduler.startUniqueBlindSearchChain(context)
    }

    val isActuallyRunning = chainState.isRunning
    val isPersistedInterrupted = !isActuallyRunning && persistedTask?.status == "RUNNING"
    val displayPercent = when {
        isActuallyRunning -> chainState.activePercent ?: persistedTask?.progressPercent ?: 15
        persistedTask?.status == "SUCCEEDED" -> 100
        else -> 0
    }

    val summary = when {
        isActuallyRunning -> persistedTask?.summaryText ?: stringResource(R.string.worker_step_syncing)
        isPersistedInterrupted -> stringResource(R.string.worker_status_cancelled)
        persistedTask != null -> persistedTask.summaryText
        else -> stringResource(R.string.worker_status_idle)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AppDimens.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppDimens.paddingMedium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onAction(MainAction.CloseSettings) }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_bg_sync_title),
            subtitle = stringResource(R.string.settings_bg_sync_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudSync,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (isActuallyRunning || persistedTask?.status == "SUCCEEDED") {
                    LinearProgressIndicator(
                        progress = { (displayPercent.coerceIn(0, 100)) / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = stringResource(R.string.worker_progress_percent, displayPercent),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (persistedTask?.status == "SUCCEEDED") {
                    persistedTask.exportFileName?.let { fileName ->
                        Text(
                            text = stringResource(R.string.worker_exported_file_label, fileName),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                BackgroundSyncScheduler.startUniqueBlindSearchChain(context)
                            }
                        },
                        enabled = !isActuallyRunning,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.worker_action_start),
                            color = MaterialTheme.colorScheme.background
                        )
                    }

                    if (isActuallyRunning) {
                        OutlinedButton(
                            onClick = {
                                BackgroundSyncScheduler.cancelBlindSearchChain(context)
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            }
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_font_title),
            subtitle = stringResource(R.string.settings_font_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.FontDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
            ) {
                FilterChip(
                    selected = settings.appFont == AppFont.OPEN_SANS,
                    onClick = { onAction(MainAction.ChangeFont(AppFont.OPEN_SANS)) },
                    label = { Text(stringResource(R.string.font_open_sans)) }
                )

                FilterChip(
                    selected = settings.appFont == AppFont.MONTSERRAT,
                    onClick = { onAction(MainAction.ChangeFont(AppFont.MONTSERRAT)) },
                    label = { Text(stringResource(R.string.font_montserrat)) }
                )

                FilterChip(
                    selected = settings.appFont == AppFont.LATO,
                    onClick = { onAction(MainAction.ChangeFont(AppFont.LATO)) },
                    label = { Text(stringResource(R.string.font_lato)) }
                )

                FilterChip(
                    selected = settings.appFont == AppFont.INTER,
                    onClick = { onAction(MainAction.ChangeFont(AppFont.INTER)) },
                    label = { Text(stringResource(R.string.font_inter)) }
                )
            }
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_theme_title),
            subtitle = stringResource(R.string.settings_theme_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.DarkMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
            ) {
                FilterChip(
                    selected = settings.themeMode == ThemeMode.SYSTEM,
                    onClick = { onAction(MainAction.ChangeTheme(ThemeMode.SYSTEM)) },
                    label = { Text(stringResource(R.string.theme_system)) }
                )

                FilterChip(
                    selected = settings.themeMode == ThemeMode.LIGHT,
                    onClick = { onAction(MainAction.ChangeTheme(ThemeMode.LIGHT)) },
                    label = { Text(stringResource(R.string.theme_light)) }
                )

                FilterChip(
                    selected = settings.themeMode == ThemeMode.DARK,
                    onClick = { onAction(MainAction.ChangeTheme(ThemeMode.DARK)) },
                    label = { Text(stringResource(R.string.theme_dark)) }
                )
            }
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_language_title),
            subtitle = stringResource(R.string.settings_language_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Button(
                onClick = onOpenSystemLanguageSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.settings_language_button))
            }
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_notif_title),
            subtitle = stringResource(R.string.settings_notif_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)) {
                SettingsCheckboxRow(
                    title = stringResource(R.string.settings_notif_toggle),
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { onAction(MainAction.ToggleNotifications(it)) }
                )

                SettingsCheckboxRow(
                    title = stringResource(R.string.settings_notif_messages_toggle),
                    checked = settings.messageNotificationsEnabled,
                    onCheckedChange = { onAction(MainAction.ToggleMessageNotifications(it)) }
                )
            }
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_storage_title),
            subtitle = stringResource(R.string.settings_storage_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            OutlinedButton(
                onClick = { onAction(MainAction.ClearLocalCache) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    modifier = Modifier.size(AppDimens.iconSmall)
                )

                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                Text(stringResource(R.string.settings_clear_cache_button))
            }
        }

        SettingsSectionCard(
            title = stringResource(R.string.settings_privacy_title),
            subtitle = stringResource(R.string.settings_privacy_desc),
            icon = {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)) {
                SettingsCheckboxRow(
                    title = stringResource(R.string.settings_privacy_hide_seen),
                    checked = settings.hideLastSeen,
                    onCheckedChange = { onAction(MainAction.ToggleHideLastSeen(it)) }
                )

                SettingsCheckboxRow(
                    title = stringResource(R.string.settings_privacy_auto_delete),
                    checked = settings.autoDeleteMessages,
                    onCheckedChange = { onAction(MainAction.ToggleAutoDeleteMessages(it)) }
                )

                Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

                Button(
                    onClick = { onAction(MainAction.OpenBlacklistClicked) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.background
                    )

                    Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                    Text(
                        text = stringResource(R.string.settings_privacy_blacklist),
                        color = MaterialTheme.colorScheme.background
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.radiusLarge),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(AppDimens.paddingMedium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()

                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(AppDimens.paddingMedium))

            content()
        }
    }
}

@Composable
fun SettingsCheckboxRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .semantics(mergeDescendants = true) { role = Role.Checkbox }
            .padding(vertical = AppDimens.paddingSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )

        Checkbox(
            checked = checked,
            onCheckedChange = null
        )
    }
}

@Preview(showBackground = true, name = "SettingsScreen Preview")
@Composable
private fun SettingsScreenPreview() {
    FindMeTheme(dynamicColor = false) {
        Surface {
            SettingsScreen(
                settings = SettingsUiState(),
                onAction = {},
                onOpenSystemLanguageSettings = {}
            )
        }
    }
}