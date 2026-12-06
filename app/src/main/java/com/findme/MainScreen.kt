package com.findme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.findme.ui.theme.AppDimens
import com.findme.ui.theme.FindMeTheme

private data class ChatThreadUiModel(
    val itemId: String,
    val peerDisplayName: String,
    val itemTitleAndLocation: String,
    val lastMessagePreview: String,
    val lastMessageTimestamp: Long
)

private fun resolvePeerDisplayName(peerEmail: String, fallbackName: String?): String {
    val cleanEmail = peerEmail.trim().lowercase()
    return when {
        cleanEmail == "nz.vitro@gmail.com" -> "Анастасия Зотова (@nz_vitro)"
        cleanEmail == "a.smirnov@mephi.ru" -> "Алексей Смирнов (@sherlock_mephi)"
        !fallbackName.isNullOrBlank() -> "$fallbackName (@${cleanEmail.substringBefore("@")})"
        else -> "@${cleanEmail.substringBefore("@")}"
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun MainScreenContainer(
    deepLinkType: String?,
    deepLinkItemId: String?,
    deepLinkEventId: Int = 0,
    onShareItem: (LostItem) -> Unit,
    onOpenLanguageSettings: () -> Unit,
    viewModel: MainViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allRepoItems by LostItemsRepository.allItems.collectAsStateWithLifecycle()
    val allChatMessages by LostItemsRepository.chatMessages.collectAsStateWithLifecycle()
    val itemsWithMessages by LostItemsRepository.itemsWithMessages.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val context = LocalContext.current
    val connectivityObserver = remember(context) { ConnectivityObserver(context) }
    val isNetworkAvailable by connectivityObserver
        .observe()
        .collectAsStateWithLifecycle(initialValue = connectivityObserver.isCurrentlyConnected())

    LaunchedEffect(isNetworkAvailable) {
        LostItemsRepository.setOnlineStatus(isNetworkAvailable)
    }

    val foldInfo = rememberFoldUiInfo(context.findActivity())
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var isSearchFocused by remember { mutableStateOf(false) }
    var showChatsDialog by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    val initialRoutes = remember {
        if (!deepLinkItemId.isNullOrBlank()) {
            val typeSeg = deepLinkType ?: ItemType.FOUND.pathSegment
            viewModel.syncRoleFromDeepLink(typeSeg, deepLinkItemId)
            arrayOf<NavKey>(
                RoleSelectionRoute,
                FeedListRoute,
                ItemDetailRoute(typeSegment = typeSeg, itemId = deepLinkItemId)
            )
        } else if (uiState.selectedRole != null && !uiState.activeItemId.isNullOrBlank()) {
            val typeSeg = uiState.activeItemType ?: ItemType.FOUND.pathSegment
            arrayOf<NavKey>(
                RoleSelectionRoute,
                FeedListRoute,
                ItemDetailRoute(typeSegment = typeSeg, itemId = uiState.activeItemId!!)
            )
        } else if (uiState.selectedRole != null) {
            arrayOf<NavKey>(RoleSelectionRoute, FeedListRoute)
        } else {
            arrayOf<NavKey>(RoleSelectionRoute)
        }
    }

    val backStack = rememberNavBackStack(*initialRoutes)
    var handledDeepLinkEventId by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(uiState.selectedRole, uiState.activeItemId) {
        if (uiState.selectedRole != null && backStack.size == 1 && backStack.lastOrNull() is RoleSelectionRoute) {
            backStack.add(FeedListRoute)
            if (!uiState.activeItemId.isNullOrBlank()) {
                val typeSeg = uiState.activeItemType ?: ItemType.FOUND.pathSegment
                backStack.add(ItemDetailRoute(typeSegment = typeSeg, itemId = uiState.activeItemId!!))
            }
        }
    }

    LaunchedEffect(deepLinkEventId, deepLinkType, deepLinkItemId) {
        if (deepLinkEventId > handledDeepLinkEventId && !deepLinkItemId.isNullOrBlank()) {
            handledDeepLinkEventId = deepLinkEventId
            val typeSeg = deepLinkType ?: ItemType.FOUND.pathSegment
            viewModel.syncRoleFromDeepLink(typeSeg, deepLinkItemId)
            backStack.clear()
            backStack.add(RoleSelectionRoute)
            backStack.add(FeedListRoute)
            backStack.add(ItemDetailRoute(typeSegment = typeSeg, itemId = deepLinkItemId))
        }
    }

    val currentMessage = uiState.userMessage
    val messageText = when (currentMessage) {
        is UserMessage.OpenChat -> stringResource(R.string.toast_chat, currentMessage.itemId)
        UserMessage.ReportSaved -> stringResource(R.string.toast_create)
        UserMessage.ReportDeleted -> stringResource(R.string.toast_deleted)
        UserMessage.Notifications -> stringResource(R.string.toast_notifications)
        UserMessage.BlacklistOpened -> stringResource(R.string.toast_blacklist)
        UserMessage.ProfileSaved -> stringResource(R.string.toast_profile_saved)
        UserMessage.SyncFailedUsingCache -> stringResource(R.string.toast_sync_failed_using_cache)
        UserMessage.CacheCleared -> stringResource(R.string.toast_cache_cleared)
        null -> null
    }

    LaunchedEffect(currentMessage, messageText) {
        if (currentMessage != null && messageText != null) {
            snackbarHostState.showSnackbar(message = messageText)
            viewModel.onAction(MainAction.UserMessageShown)
        }
    }

    val adaptiveInfo = currentWindowAdaptiveInfo()
    val directive = calculatePaneScaffoldDirective(adaptiveInfo)
    val isMultiPane = directive.maxHorizontalPartitions > 1
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
        directive = directive,
        backNavigationBehavior = BackNavigationBehavior.PopLatest
    )

    val topRoute = backStack.lastOrNull()
    val isFeedVisible = topRoute is FeedListRoute || (isMultiPane && topRoute is ItemDetailRoute)
    val showFeedBottomControls = isFeedVisible && !isSearchFocused && !isImeVisible

    LaunchedEffect(isImeVisible) {
        if (!isImeVisible && isSearchFocused) {
            isSearchFocused = false
            focusManager.clearFocus()
        }
    }

    FindMeTheme(
        themeMode = uiState.settings.themeMode,
        appFont = uiState.settings.appFont
    ) {
        if (showChatsDialog) {
            val activeUserEmail = uiState.profile.email
            val chatThreads = remember(itemsWithMessages, allChatMessages, activeUserEmail) {
                itemsWithMessages
                    .distinctBy { it.item.id }
                    .mapNotNull { relation ->
                        val sortedMsgs = relation.messages.sortedBy { it.timestampMillis }
                        val lastMsg = sortedMsgs.lastOrNull() ?: return@mapNotNull null
                        val isOwner = relation.item.ownerEmail.equals(activeUserEmail, ignoreCase = true)
                        val hasMyMessages = sortedMsgs.any {
                            it.senderEmail.equals(activeUserEmail, ignoreCase = true)
                        }
                        if (!isOwner && !hasMyMessages) return@mapNotNull null

                        val peerMsg = sortedMsgs.lastOrNull {
                            !it.senderEmail.equals(activeUserEmail, ignoreCase = true)
                        }
                        val peerEmail = when {
                            peerMsg != null -> peerMsg.senderEmail
                            !isOwner -> relation.item.ownerEmail
                            activeUserEmail.equals("a.smirnov@mephi.ru", ignoreCase = true) -> "nz.vitro@gmail.com"
                            else -> "a.smirnov@mephi.ru"
                        }
                        val peerDisplay = resolvePeerDisplayName(peerEmail, peerMsg?.senderName)
                        val lastSenderPrefix = if (lastMsg.senderEmail.equals(activeUserEmail, ignoreCase = true)) {
                            "${uiState.profile.fullName}: "
                        } else {
                            "${lastMsg.senderName}: "
                        }

                        ChatThreadUiModel(
                            itemId = relation.item.id,
                            peerDisplayName = peerDisplay,
                            itemTitleAndLocation = "${relation.item.category} • ${relation.item.location}",
                            lastMessagePreview = "$lastSenderPrefix${lastMsg.text}",
                            lastMessageTimestamp = lastMsg.timestampMillis
                        )
                    }
                    .sortedByDescending { it.lastMessageTimestamp }
            }

            AlertDialog(
                onDismissRequest = { showChatsDialog = false },
                title = {
                    Text(
                        text = stringResource(R.string.alerts_dialog_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    if (chatThreads.isEmpty()) {
                        Text(
                            text = stringResource(R.string.toast_notifications),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = AppDimens.dialogListMaxHeight),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                        ) {
                            items(chatThreads, key = { it.itemId }) { thread ->
                                Surface(
                                    shape = RoundedCornerShape(AppDimens.radiusMedium),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(AppDimens.radiusMedium))
                                        .clickable {
                                            showChatsDialog = false
                                            backStack.add(ChatRoute(itemId = thread.itemId))
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Chat,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )

                                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = thread.peerDisplayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )

                                            Text(
                                                text = thread.itemTitleAndLocation,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(AppDimens.radiusSmall))

                                            Text(
                                                text = thread.lastMessagePreview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showChatsDialog = false }) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        ) { innerPadding ->
            val bottomInset = innerPadding.calculateBottomPadding()
            val layoutDirection = LocalLayoutDirection.current

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        end = innerPadding.calculateEndPadding(layoutDirection)
                    )
            ) {
                NavDisplay(
                    backStack = backStack,
                    modifier = Modifier.fillMaxSize(),
                    onBack = {
                        isSearchFocused = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        if (backStack.size > 1) {
                            val popped = backStack.removeLastOrNull()
                            if (popped is ItemDetailRoute) {
                                viewModel.onAction(MainAction.SetActiveItem(null, null))
                            } else if (popped is FeedListRoute) {
                                viewModel.onAction(MainAction.NavigateBackToRoles)
                            }
                        }
                    },
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith
                                fadeOut(animationSpec = tween(220))
                    },
                    popTransitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith
                                fadeOut(animationSpec = tween(220))
                    },
                    predictivePopTransitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith
                                fadeOut(animationSpec = tween(220))
                    },
                    sceneStrategies = listOf(listDetailStrategy),
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator()
                    ),
                    entryProvider = entryProvider {
                        entry<RoleSelectionRoute> {
                            RoleSelectionScreen(
                                trustRating = uiState.profile.trustRating,
                                onRoleSelected = { selectedRole ->
                                    LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                    viewModel.onAction(MainAction.SelectRole(selectedRole))
                                    if (backStack.lastOrNull() != FeedListRoute) {
                                        backStack.add(FeedListRoute)
                                    }
                                },
                                onOpenProfile = {
                                    backStack.add(ProfileRoute)
                                },
                                modifier = Modifier.padding(bottom = bottomInset)
                            )
                        }

                        entry<FeedListRoute>(
                            metadata = ListDetailSceneStrategy.listPane(
                                sceneKey = "findme_catalog",
                                detailPlaceholder = {
                                    DetailPlaceholderPane()
                                }
                            )
                        ) {
                            FeedListPane(
                                state = uiState,
                                bottomInset = bottomInset,
                                showBottomBar = showFeedBottomControls,
                                showFabInsidePane = !isMultiPane,
                                onSearchFocusChanged = { focused ->
                                    isSearchFocused = focused
                                },
                                onAction = { action ->
                                    when (action) {
                                        MainAction.NavigateBackToRoles -> {
                                            isSearchFocused = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            if (uiState.isMyReportsTab) {
                                                LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                                viewModel.onAction(MainAction.SetMyReportsTab(false))
                                            } else {
                                                viewModel.onAction(MainAction.NavigateBackToRoles)
                                                if (backStack.size > 1) backStack.removeLastOrNull()
                                            }
                                        }
                                        is MainAction.ContactUserClicked -> {
                                            isSearchFocused = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            backStack.add(ChatRoute(itemId = action.itemId))
                                        }
                                        MainAction.NotificationsClicked -> {
                                            isSearchFocused = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            showChatsDialog = true
                                        }
                                        MainAction.PullToRefresh,
                                        MainAction.RetryLoad,
                                        MainAction.LoadMore,
                                        is MainAction.SetMyReportsTab,
                                        is MainAction.SelectCategory,
                                        is MainAction.ChangeSortOrder -> {
                                            LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                            viewModel.onAction(action)
                                        }
                                        else -> viewModel.onAction(action)
                                    }
                                },
                                onItemClick = { item ->
                                    isSearchFocused = false
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    viewModel.onAction(MainAction.SetActiveItem(item.type.pathSegment, item.id))
                                    backStack.selectItemInPane(item.type.pathSegment, item.id)
                                },
                                onCreateClick = {
                                    isSearchFocused = false
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    val defaultCreateType = if (uiState.selectedRole == AppRole.LOST_SOMETHING) {
                                        ItemType.LOST.pathSegment
                                    } else {
                                        ItemType.FOUND.pathSegment
                                    }
                                    backStack.add(
                                        EditItemRoute(
                                            itemId = null,
                                            defaultTypeSegment = defaultCreateType
                                        )
                                    )
                                },
                                onOpenProfile = {
                                    isSearchFocused = false
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    if (backStack.lastOrNull() != ProfileRoute) {
                                        backStack.add(ProfileRoute)
                                    }
                                },
                                onOpenSettings = {
                                    isSearchFocused = false
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    if (backStack.lastOrNull() != SettingsRoute) {
                                        backStack.add(SettingsRoute)
                                    }
                                },
                                onOpenAuth = {
                                    isSearchFocused = false
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    if (backStack.lastOrNull() != AuthRoute) {
                                        backStack.add(AuthRoute)
                                    }
                                },
                                onShareItem = onShareItem
                            )
                        }

                        entry<ItemDetailRoute>(
                            metadata = ListDetailSceneStrategy.detailPane(sceneKey = "findme_catalog")
                        ) { route ->
                            val isMetadataAvailable = (uiState.feedState as? FeedState.Content)?.isMetadataAvailable ?: true
                            val item = remember(route.typeSegment, route.itemId, allRepoItems, isMetadataAvailable) {
                                LostItemsRepository.getItemByLink(route.typeSegment, route.itemId)
                                    ?.let { if (isMetadataAvailable) it else it.copy(isVerified = false) }
                            }
                            if (item != null) {
                                ItemDetailScreen(
                                    item = item,
                                    foldPosture = foldInfo.posture,
                                    onBackClick = {
                                        viewModel.onAction(MainAction.SetActiveItem(null, null))
                                        if (backStack.size > 1) backStack.removeLastOrNull()
                                    },
                                    onShareClick = { onShareItem(item) },
                                    onContactClick = {
                                        backStack.add(ChatRoute(itemId = item.id))
                                    },
                                    onEditClick = {
                                        backStack.add(
                                            EditItemRoute(
                                                itemId = item.id,
                                                defaultTypeSegment = item.type.pathSegment
                                            )
                                        )
                                    },
                                    onDeleteClick = {
                                        viewModel.onAction(MainAction.DeleteItem(item.id))
                                        if (backStack.size > 1) backStack.removeLastOrNull()
                                    },
                                    modifier = Modifier.padding(bottom = bottomInset)
                                )
                            } else {
                                ErrorScreen(
                                    onBackClick = {
                                        viewModel.onAction(MainAction.SetActiveItem(null, null))
                                        if (backStack.size > 1) backStack.removeLastOrNull()
                                    },
                                    modifier = Modifier.padding(bottom = bottomInset)
                                )
                            }
                        }

                        entry<EditItemRoute>(
                            metadata = ListDetailSceneStrategy.extraPane(sceneKey = "findme_catalog")
                        ) { route ->
                            EditItemRouteScreen(
                                itemId = route.itemId,
                                defaultTypeSegment = route.defaultTypeSegment,
                                foldPosture = foldInfo.posture,
                                onSaved = { savedItem ->
                                    LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                    viewModel.onAction(MainAction.NotifyReportSaved)
                                    viewModel.onAction(MainAction.SetActiveItem(savedItem.type.pathSegment, savedItem.id))
                                    backStack.removeLastOrNull()
                                    backStack.selectItemInPane(savedItem.type.pathSegment, savedItem.id)
                                },
                                onCancel = {
                                    if (backStack.size > 1) backStack.removeLastOrNull()
                                },
                                modifier = Modifier.padding(bottom = bottomInset)
                            )
                        }

                        entry<ChatRoute>(
                            metadata = ListDetailSceneStrategy.extraPane(sceneKey = "findme_catalog")
                        ) { route ->
                            val item = remember(route.itemId, allRepoItems) {
                                LostItemsRepository.getItemById(route.itemId)
                            }
                            val itemMessages = remember(route.itemId, allChatMessages) {
                                allChatMessages
                                    .filter { it.itemId == route.itemId }
                                    .sortedBy { it.timestampMillis }
                            }
                            ChatScreen(
                                item = item,
                                currentUserName = uiState.profile.fullName,
                                currentUserEmail = uiState.profile.email,
                                messages = itemMessages,
                                onSendMessage = { text ->
                                    LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                    LostItemsRepository.sendChatMessage(
                                        itemId = route.itemId,
                                        senderName = uiState.profile.fullName,
                                        text = text
                                    )
                                },
                                onRetryMessage = { messageId ->
                                    LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                    LostItemsRepository.retryChatMessage(messageId)
                                },
                                onBackClick = {
                                    if (backStack.size > 1) backStack.removeLastOrNull()
                                },
                                modifier = Modifier.padding(bottom = bottomInset)
                            )
                        }

                        entry<AuthRoute> {
                            AuthScreen(
                                initialEmail = uiState.profile.email,
                                initialName = uiState.profile.fullName,
                                initialNickname = uiState.profile.nickname,
                                onAuthSuccess = { fullName, nickname, email, token ->
                                    LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                    viewModel.onAction(
                                        MainAction.CompleteAuth(
                                            fullName = fullName,
                                            nickname = nickname,
                                            email = email,
                                            token = token
                                        )
                                    )
                                    if (backStack.size > 1) backStack.removeLastOrNull()
                                },
                                onCancel = {
                                    if (backStack.size > 1) backStack.removeLastOrNull()
                                },
                                modifier = Modifier.padding(bottom = bottomInset)
                            )
                        }

                        entry<ProfileRoute> {
                            ProfileScreen(
                                profile = uiState.profile,
                                onAction = { action ->
                                    when (action) {
                                        MainAction.CloseProfile -> {
                                            viewModel.onAction(MainAction.CancelEditProfile)
                                            if (backStack.size > 1) backStack.removeLastOrNull()
                                        }
                                        MainAction.OpenSettings -> backStack.add(SettingsRoute)
                                        MainAction.Logout -> {
                                            viewModel.onAction(MainAction.Logout)
                                            if (backStack.size > 1) backStack.removeLastOrNull()
                                        }
                                        else -> viewModel.onAction(action)
                                    }
                                },
                                onOpenAuth = {
                                    backStack.add(AuthRoute)
                                },
                                modifier = Modifier.padding(bottom = bottomInset)
                            )
                        }

                        entry<SettingsRoute> {
                            SettingsScreen(
                                settings = uiState.settings,
                                onAction = { action ->
                                    when (action) {
                                        MainAction.CloseSettings -> {
                                            if (backStack.size > 1) backStack.removeLastOrNull()
                                        }
                                        MainAction.ClearLocalCache -> {
                                            LostItemsRepository.setOnlineStatus(connectivityObserver.isCurrentlyConnected())
                                            viewModel.onAction(MainAction.ClearLocalCache)
                                        }
                                        else -> viewModel.onAction(action)
                                    }
                                },
                                onOpenSystemLanguageSettings = onOpenLanguageSettings,
                                modifier = Modifier.padding(bottom = bottomInset)
                            )
                        }
                    }
                )

                AnimatedVisibility(
                    visible = showFeedBottomControls && isMultiPane,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = AppDimens.paddingMedium,
                            bottom = bottomInset + AppDimens.paddingMedium
                        )
                ) {
                    val defaultCreateType = if (uiState.selectedRole == AppRole.LOST_SOMETHING) {
                        ItemType.LOST.pathSegment
                    } else {
                        ItemType.FOUND.pathSegment
                    }
                    FloatingActionButton(
                        onClick = {
                            isSearchFocused = false
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            backStack.add(
                                EditItemRoute(
                                    itemId = null,
                                    defaultTypeSegment = defaultCreateType
                                )
                            )
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.background
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add))
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingOvalBottomBar(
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
private fun DetailPlaceholderPane() {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedListPane(
    state: MainUiState,
    onAction: (MainAction) -> Unit,
    onItemClick: (LostItem) -> Unit,
    onShareItem: (LostItem) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = AppDimens.radiusSmall,
    showBottomBar: Boolean = true,
    showFabInsidePane: Boolean = true,
    onSearchFocusChanged: (Boolean) -> Unit = {},
    onCreateClick: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAuth: () -> Unit = {}
) {
    val role = state.selectedRole ?: AppRole.LOST_SOMETHING
    val screenTitle = when {
        state.isMyReportsTab -> stringResource(R.string.feed_my_title)
        role == AppRole.LOST_SOMETHING -> stringResource(R.string.feed_lost_title)
        else -> stringResource(R.string.feed_found_title)
    }
    val bannerTitle = when {
        state.isMyReportsTab -> stringResource(R.string.banner_my_title)
        role == AppRole.LOST_SOMETHING -> stringResource(R.string.banner_lost_title)
        else -> stringResource(R.string.banner_found_title)
    }
    val bannerSubtitle = when {
        state.isMyReportsTab -> stringResource(R.string.banner_my_desc)
        role == AppRole.LOST_SOMETHING -> stringResource(R.string.banner_lost_desc)
        else -> stringResource(R.string.banner_found_desc)
    }

    val listState = rememberLazyListState()
    var isSearchFocusedLocal by remember { mutableStateOf(false) }

    val isScrolledPastSearchBar by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }

    LaunchedEffect(isSearchFocusedLocal) {
        if (isSearchFocusedLocal && !isScrolledPastSearchBar) {
            listState.animateScrollToItem(index = 2)
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { onAction(MainAction.PullToRefresh) },
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = PaddingValues(
                start = AppDimens.paddingMedium,
                end = AppDimens.paddingMedium,
                top = AppDimens.paddingSmall,
                bottom = if (showBottomBar) {
                    bottomInset + AppDimens.fabBottomSpace + AppDimens.iconEmptyState
                } else {
                    AppDimens.paddingLarge
                }
            ),
            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingBannerIcon)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onAction(MainAction.NavigateBackToRoles) },
                        modifier = Modifier.padding(end = AppDimens.radiusSmall)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = screenTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    ),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                ) {
                    Row(modifier = Modifier.padding(AppDimens.paddingBannerIcon)) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(AppDimens.paddingBannerIcon))

                        Column {
                            Text(
                                text = bannerTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Text(
                                text = bannerSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                SearchAndFilterBar(
                    query = state.searchQuery,
                    selectedCategory = state.selectedCategory,
                    sortOrder = state.sortOrder,
                    onQueryChange = { onAction(MainAction.SearchQueryChanged(it)) },
                    onCategorySelect = { onAction(MainAction.SelectCategory(it)) },
                    onSortOrderChange = { onAction(MainAction.ChangeSortOrder(it)) },
                    onSearchFocusChanged = { focused ->
                        isSearchFocusedLocal = focused
                        onSearchFocusChanged(focused)
                    }
                )
            }

            when (val feed = state.feedState) {
                is FeedState.Loading -> {
                    items(3) { SkeletonCard() }
                }

                is FeedState.Empty -> {
                    item {
                        EmptyStateView(
                            isSearchResultEmpty = false,
                            hasActiveFilters = state.hasActiveFilters,
                            onResetFilters = { onAction(MainAction.ResetFilters) }
                        )
                    }
                }

                is FeedState.EmptySearch -> {
                    item {
                        EmptyStateView(
                            isSearchResultEmpty = true,
                            hasActiveFilters = true,
                            onResetFilters = { onAction(MainAction.ResetFilters) }
                        )
                    }
                }

                is FeedState.Error -> {
                    item {
                        ErrorStateView(
                            message = networkErrorToUserText(feed.error),
                            onRetry = {
                                if (feed.error is NetworkError.Unauthorized) {
                                    onOpenAuth()
                                } else {
                                    onAction(MainAction.RetryLoad)
                                }
                            }
                        )
                    }
                }

                is FeedState.Content -> {
                    if (feed.isFromOfflineCache || feed.isCacheStale) {
                        item {
                            OfflineCacheBanner(
                                isFromOfflineCache = feed.isFromOfflineCache,
                                lastSyncMillis = if (feed.lastSyncMillis > 0L) feed.lastSyncMillis else state.lastSyncMillis,
                                onRefreshClick = { onAction(MainAction.PullToRefresh) }
                            )
                        }
                    } else if (feed.lastSyncMillis > 0L || state.lastSyncMillis > 0L) {
                        item {
                            val syncMillis = if (feed.lastSyncMillis > 0L) feed.lastSyncMillis else state.lastSyncMillis
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.radiusSmall)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = null,
                                    modifier = Modifier.size(AppDimens.iconSmall),
                                    tint = MaterialTheme.colorScheme.primary
                                )

                                Text(
                                    text = stringResource(
                                        R.string.cache_synced_at,
                                        formatMillisToUserTime(syncMillis)
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!feed.isMetadataAvailable) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                ),
                                shape = RoundedCornerShape(AppDimens.radiusMedium)
                            ) {
                                Row(
                                    modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )

                                    Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                                    Text(
                                        text = stringResource(R.string.warning_metadata_partial),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = stringResource(R.string.found_count_label, state.itemCount),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    items(
                        items = feed.items,
                        key = { it.id },
                        contentType = { "lost_item_card" }
                    ) { item ->
                        LostItemCard(
                            item = item,
                            onItemClick = { onItemClick(item) },
                            onShareClick = { onShareItem(item) },
                            onContactClick = {
                                onAction(MainAction.ContactUserClicked(item.id))
                            }
                        )
                    }

                    if (feed.appendLoading) {
                        item {
                            SkeletonCard()
                        }
                    }

                    if (feed.appendError != null) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(AppDimens.radiusMedium),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(AppDimens.paddingMedium),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = networkErrorToUserText(feed.appendError),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )

                                    Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

                                    Button(onClick = { onAction(MainAction.LoadMore) }) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }
                    } else if (feed.nextCursor != null && !feed.appendLoading) {
                        item {
                            OutlinedButton(
                                onClick = { onAction(MainAction.LoadMore) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.action_load_more))
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isScrolledPastSearchBar,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(
                    start = AppDimens.paddingMedium,
                    end = AppDimens.paddingMedium,
                    top = AppDimens.paddingSmall
                )
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = AppDimens.paddingSmall,
                shadowElevation = AppDimens.paddingSmall
            ) {
                SearchInputCapsule(
                    query = state.searchQuery,
                    onQueryChange = { onAction(MainAction.SearchQueryChanged(it)) },
                    onSearchFocusChanged = { focused ->
                        isSearchFocusedLocal = focused
                        onSearchFocusChanged(focused)
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = showBottomBar,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = AppDimens.paddingMedium,
                    end = AppDimens.paddingMedium,
                    bottom = bottomInset + AppDimens.paddingSmall
                )
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                FloatingOvalBottomBar(
                    isMyReportsTab = state.isMyReportsTab,
                    onSelectFeedTab = {
                        onAction(MainAction.SetMyReportsTab(false))
                    },
                    onSelectMyReportsTab = {
                        onAction(MainAction.SetMyReportsTab(true))
                    },
                    onNotificationsClick = {
                        onAction(MainAction.NotificationsClicked)
                    },
                    onProfileClick = onOpenProfile,
                    onSettingsClick = onOpenSettings,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                if (showFabInsidePane) {
                    FloatingActionButton(
                        onClick = onCreateClick,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = AppDimens.fabBottomSpace)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add))
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineCacheBanner(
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

private val previewFoundItems = listOf(
    LostItem(
        id = "found_1",
        type = ItemType.FOUND,
        category = "Найдена электроника",
        description = "Серый смартфон (детали скрыты слепым поиском).",
        location = "Район ст. м. Бауманская",
        createdAtMillis = 1762516800000L,
        isMine = false,
        isVerified = true,
        photoAttachment = PhotoAttachment.PHONE_PHOTO,
        iconType = IconCategory.ELECTRONICS
    )
)

@Preview(showBackground = true, name = "1. FeedListPane - Content")
@Composable
private fun MainScreenContentPreview() {
    FindMeTheme(dynamicColor = false) {
        Surface {
            FeedListPane(
                state = MainUiState(
                    selectedRole = AppRole.LOST_SOMETHING,
                    feedState = FeedState.Content(previewFoundItems)
                ),
                onAction = {},
                onItemClick = {},
                onShareItem = {}
            )
        }
    }
}

@Preview(showBackground = true, name = "2. FeedListPane - Loading")
@Composable
private fun MainScreenLoadingPreview() {
    FindMeTheme(dynamicColor = false) {
        Surface {
            FeedListPane(
                state = MainUiState(
                    selectedRole = AppRole.LOST_SOMETHING,
                    feedState = FeedState.Loading
                ),
                onAction = {},
                onItemClick = {},
                onShareItem = {}
            )
        }
    }
}

@Preview(showBackground = true, name = "3. FeedListPane - Empty")
@Composable
private fun MainScreenEmptyPreview() {
    FindMeTheme(dynamicColor = false) {
        Surface {
            FeedListPane(
                state = MainUiState(
                    selectedRole = AppRole.LOST_SOMETHING,
                    feedState = FeedState.Empty
                ),
                onAction = {},
                onItemClick = {},
                onShareItem = {}
            )
        }
    }
}

@Preview(showBackground = true, name = "4. FeedListPane - EmptySearch")
@Composable
private fun MainScreenEmptySearchPreview() {
    FindMeTheme(dynamicColor = false) {
        Surface {
            FeedListPane(
                state = MainUiState(
                    selectedRole = AppRole.LOST_SOMETHING,
                    searchQuery = "Ключи",
                    feedState = FeedState.EmptySearch
                ),
                onAction = {},
                onItemClick = {},
                onShareItem = {}
            )
        }
    }
}

@Preview(showBackground = true, name = "5. FeedListPane - Error")
@Composable
private fun MainScreenErrorPreview() {
    FindMeTheme(dynamicColor = false) {
        Surface {
            FeedListPane(
                state = MainUiState(
                    selectedRole = AppRole.LOST_SOMETHING,
                    feedState = FeedState.Error(NetworkError.Unavailable)
                ),
                onAction = {},
                onItemClick = {},
                onShareItem = {}
            )
        }
    }
}