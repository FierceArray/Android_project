package com.findme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.findme.ui.theme.AppDimens

@Composable
fun FloatingOvalBottomBar(
    isMyReportsTab: Boolean,
    onSelectFeedTab: () -> Unit,
    onSelectMyReportsTab: () -> Unit,
    onNotificationsClick: () -> Unit,
    onProfileClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = AppDimens.paddingSmall,
        shadowElevation = AppDimens.paddingSmall
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppDimens.paddingSmall, vertical = AppDimens.radiusSmall),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OvalBarItem(
                icon = Icons.AutoMirrored.Filled.List,
                label = stringResource(R.string.nav_feed),
                selected = !isMyReportsTab,
                onClick = onSelectFeedTab,
                modifier = Modifier.weight(1f)
            )

            OvalBarItem(
                icon = Icons.AutoMirrored.Filled.Assignment,
                label = stringResource(R.string.nav_my_reports),
                selected = isMyReportsTab,
                onClick = onSelectMyReportsTab,
                modifier = Modifier.weight(1f)
            )

            OvalBarItem(
                icon = Icons.Default.Notifications,
                label = stringResource(R.string.nav_notifications),
                selected = false,
                onClick = onNotificationsClick,
                modifier = Modifier.weight(1f)
            )

            OvalBarItem(
                icon = Icons.Default.Person,
                label = stringResource(R.string.nav_profile),
                selected = false,
                onClick = onProfileClick,
                modifier = Modifier.weight(1f)
            )

            OvalBarItem(
                icon = Icons.Default.Settings,
                label = stringResource(R.string.nav_settings),
                selected = false,
                onClick = onSettingsClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OvalBarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Tab }
            .padding(vertical = AppDimens.radiusSmall, horizontal = AppDimens.radiusSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(AppDimens.iconSmall)
        )

        Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DetailPlaceholderPane() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(AppDimens.paddingLarge),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.TouchApp,
                contentDescription = null,
                modifier = Modifier.size(AppDimens.iconEmptyState),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            )

            Spacer(modifier = Modifier.height(AppDimens.paddingMedium))

            Text(
                text = stringResource(R.string.detail_select_placeholder),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun networkErrorToUserText(error: NetworkError): String = when (error) {
    NetworkError.Unauthorized -> stringResource(R.string.error_unauthorized)
    NetworkError.NotFound -> stringResource(R.string.error_not_found)
    is NetworkError.Conflict -> stringResource(R.string.error_conflict)
    is NetworkError.RateLimited -> stringResource(R.string.error_rate_limited)
    NetworkError.Unavailable -> stringResource(R.string.error_network)
    NetworkError.InvalidData -> stringResource(R.string.error_invalid_data)
}

@Composable
fun OfflineCacheBanner(
    isFromOfflineCache: Boolean,
    lastSyncMillis: Long,
    onRefreshClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        ),
        shape = RoundedCornerShape(AppDimens.radiusMedium),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppDimens.paddingBannerIcon),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )

            Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isFromOfflineCache) {
                        stringResource(R.string.cache_offline_banner_title)
                    } else {
                        stringResource(R.string.cache_stale_banner_title)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (lastSyncMillis > 0L) {
                    Text(
                        text = stringResource(
                            R.string.cache_last_sync_subtitle,
                            formatMillisToUserTime(lastSyncMillis)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(onClick = onRefreshClick) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.action_retry),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SearchInputCapsule(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSearchFocusChanged: (Boolean) -> Unit = {}
) {
    var allowSearchFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(allowSearchFocus) {
        if (allowSearchFocus) {
            focusRequester.requestFocus()
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .focusProperties { canFocus = allowSearchFocus }
                .onFocusChanged { focusState ->
                    onSearchFocusChanged(focusState.isFocused)
                    if (!focusState.isFocused) {
                        allowSearchFocus = false
                    }
                },
            singleLine = true,
            shape = CircleShape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    allowSearchFocus = false
                    focusManager.clearFocus()
                }
            ),
            placeholder = {
                Text(
                    text = stringResource(R.string.search_label),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(imageVector = Icons.Default.Search, contentDescription = null)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(R.string.search_clear)
                        )
                    }
                }
            }
        )

        if (!allowSearchFocus) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                allowSearchFocus = true
                            }
                        )
                    }
            )
        }
    }
}

@Composable
fun SearchAndFilterBar(
    query: String,
    selectedCategory: IconCategory?,
    sortOrder: SortOrder,
    onQueryChange: (String) -> Unit,
    onCategorySelect: (IconCategory?) -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    modifier: Modifier = Modifier,
    onSearchFocusChanged: (Boolean) -> Unit = {}
) {
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val hasFilter = selectedCategory != null

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
    ) {
        SearchInputCapsule(
            query = query,
            onQueryChange = onQueryChange,
            onSearchFocusChanged = onSearchFocusChanged,
            modifier = Modifier.weight(1f)
        )

        Box {
            FilledTonalIconButton(
                onClick = { categoryMenuExpanded = true },
                modifier = Modifier.size(AppDimens.iconTouchTarget),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (hasFilter) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Icon(
                    imageVector = Icons.Default.FilterList,
                    contentDescription = stringResource(R.string.cd_filter_category),
                    tint = if (hasFilter) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            DropdownMenu(
                expanded = categoryMenuExpanded,
                onDismissRequest = { categoryMenuExpanded = false }
            ) {
                CategoryMenuItem(
                    title = stringResource(R.string.filter_all),
                    selected = selectedCategory == null,
                    onClick = {
                        onCategorySelect(null)
                        categoryMenuExpanded = false
                    }
                )

                CategoryMenuItem(
                    title = stringResource(R.string.filter_electronics),
                    selected = selectedCategory == IconCategory.ELECTRONICS,
                    onClick = {
                        onCategorySelect(IconCategory.ELECTRONICS)
                        categoryMenuExpanded = false
                    }
                )

                CategoryMenuItem(
                    title = stringResource(R.string.filter_pets),
                    selected = selectedCategory == IconCategory.PET,
                    onClick = {
                        onCategorySelect(IconCategory.PET)
                        categoryMenuExpanded = false
                    }
                )

                CategoryMenuItem(
                    title = stringResource(R.string.filter_documents),
                    selected = selectedCategory == IconCategory.DOCUMENT,
                    onClick = {
                        onCategorySelect(IconCategory.DOCUMENT)
                        categoryMenuExpanded = false
                    }
                )

                CategoryMenuItem(
                    title = stringResource(R.string.filter_other),
                    selected = selectedCategory == IconCategory.OTHER,
                    onClick = {
                        onCategorySelect(IconCategory.OTHER)
                        categoryMenuExpanded = false
                    }
                )
            }
        }

        Box {
            FilledTonalIconButton(
                onClick = { sortMenuExpanded = true },
                modifier = Modifier.size(AppDimens.iconTouchTarget),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = stringResource(R.string.cd_sort_time),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false }
            ) {
                CategoryMenuItem(
                    title = stringResource(R.string.sort_newest),
                    selected = sortOrder == SortOrder.NEWEST_FIRST,
                    onClick = {
                        onSortOrderChange(SortOrder.NEWEST_FIRST)
                        sortMenuExpanded = false
                    }
                )

                CategoryMenuItem(
                    title = stringResource(R.string.sort_oldest),
                    selected = sortOrder == SortOrder.OLDEST_FIRST,
                    onClick = {
                        onSortOrderChange(SortOrder.OLDEST_FIRST)
                        sortMenuExpanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun CategoryMenuItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(title) },
        onClick = onClick,
        trailingIcon = {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}