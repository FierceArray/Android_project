package com.findme

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.findme.domain.BackgroundTaskStatus
import com.findme.domain.CatalogRepository
import com.findme.domain.ChatThreadSummary
import com.findme.domain.ConfirmDealCompletionUseCase
import com.findme.domain.DealTransitionOutcome
import com.findme.domain.SearchCatalogUseCase
import com.findme.domain.SubmitUserComplaintUseCase
import com.findme.domain.UserPreferencesUseCase
import com.findme.domain.VerifyPasswordUseCase
import com.findme.ui.theme.AppFont
import com.findme.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface FeedState {
    data object Loading : FeedState
    data object Empty : FeedState
    data object EmptySearch : FeedState
    data class Error(val error: NetworkError = NetworkError.Unavailable) : FeedState
    data class Content(
        val items: List<LostItem>,
        val nextCursor: String? = null,
        val appendLoading: Boolean = false,
        val appendError: NetworkError? = null,
        val isMetadataAvailable: Boolean = true,
        val isFromOfflineCache: Boolean = false,
        val isCacheStale: Boolean = false,
        val lastSyncMillis: Long = 0L,
        val syncError: NetworkError? = null
    ) : FeedState
}

sealed interface UserMessage {
    data class OpenChat(val itemId: String) : UserMessage
    data object ReportSaved : UserMessage
    data object ReportDeleted : UserMessage
    data object Notifications : UserMessage
    data object BlacklistOpened : UserMessage
    data object ProfileSaved : UserMessage
    data object SyncFailedUsingCache : UserMessage
    data object CacheCleared : UserMessage
    data object DealProposedWaitingPeer : UserMessage
    data object DealCompletedAndArchived : UserMessage
    data object ComplaintSubmitted : UserMessage
    data object ComplaintTriggeredBan : UserMessage
    data object AccountUnbannedByModerator : UserMessage
}

data class ProfileUiState(
    val fullName: String = "Анастасия Зотова",
    val nickname: String = "nz_vitro",
    val email: String = "nz.vitro@gmail.com",
    val avatarPreset: AvatarPreset = AvatarPreset.DEFAULT_CAT_EARS,
    val isEditing: Boolean = false,
    val draftName: String = "Анастасия Зотова",
    val draftNickname: String = "nz_vitro",
    val draftEmail: String = "nz.vitro@gmail.com",
    val trustRating: String = "4.9",
    val trustPoints: Int = 145,
    val returnedCount: Int = 5,
    val lostReportsCount: Int = 2
)

data class SettingsUiState(
    val appFont: AppFont = AppFont.OPEN_SANS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true,
    val messageNotificationsEnabled: Boolean = true,
    val hideLastSeen: Boolean = false,
    val autoDeleteMessages: Boolean = true
)

data class MainUiState(
    val selectedRole: AppRole? = null,
    val activeItemType: String? = null,
    val activeItemId: String? = null,
    val isRefreshing: Boolean = false,
    val profile: ProfileUiState = ProfileUiState(),
    val settings: SettingsUiState = SettingsUiState(),
    val searchQuery: String = "",
    val selectedCategory: IconCategory? = null,
    val isMyReportsTab: Boolean = false,
    val sortOrder: SortOrder = SortOrder.NEWEST_FIRST,
    val lastSyncMillis: Long = 0L,
    val feedState: FeedState = FeedState.Loading,
    val userMessage: UserMessage? = null
) {
    val itemCount: Int
        get() = (feedState as? FeedState.Content)?.items?.size ?: 0

    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank() || selectedCategory != null
}

sealed interface MainAction {
    data class SelectRole(val role: AppRole) : MainAction
    data object NavigateBackToRoles : MainAction
    data class SetActiveItem(val typeSegment: String?, val itemId: String?) : MainAction
    data object OpenProfile : MainAction
    data object CloseProfile : MainAction
    data object StartEditProfile : MainAction
    data object CancelEditProfile : MainAction
    data object SaveProfile : MainAction
    data class SelectAvatarPreset(val preset: AvatarPreset) : MainAction
    data class UpdateDraftName(val name: String) : MainAction
    data class UpdateDraftNickname(val nickname: String) : MainAction
    data class UpdateDraftEmail(val email: String) : MainAction
    data class CompleteAuth(
        val fullName: String,
        val nickname: String,
        val email: String,
        val token: String
    ) : MainAction
    data object Logout : MainAction
    data object OpenSettings : MainAction
    data object CloseSettings : MainAction
    data class ChangeFont(val font: AppFont) : MainAction
    data class ChangeTheme(val themeMode: ThemeMode) : MainAction
    data class ToggleNotifications(val enabled: Boolean) : MainAction
    data class ToggleMessageNotifications(val enabled: Boolean) : MainAction
    data class ToggleHideLastSeen(val hide: Boolean) : MainAction
    data class ToggleAutoDeleteMessages(val enabled: Boolean) : MainAction
    data object ClearLocalCache : MainAction
    data object OpenBlacklistClicked : MainAction
    data class SearchQueryChanged(val query: String) : MainAction
    data class SelectCategory(val category: IconCategory?) : MainAction
    data class SetMyReportsTab(val isMyReports: Boolean) : MainAction
    data class ChangeSortOrder(val sortOrder: SortOrder) : MainAction
    data object LoadMore : MainAction
    data object PullToRefresh : MainAction
    data object ResetFilters : MainAction
    data object RetryLoad : MainAction
    data class ContactUserClicked(val itemId: String) : MainAction
    data class DeleteItem(val itemId: String) : MainAction
    data class ProposeOrConfirmDeal(val itemId: String) : MainAction
    data class SubmitComplaint(val itemId: String) : MainAction
    data class ModeratorSetBan(val targetEmail: String, val banned: Boolean) : MainAction
    data object NotifyReportSaved : MainAction
    data object NotificationsClicked : MainAction
    data object UserMessageShown : MainAction
}

@OptIn(FlowPreview::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: CatalogRepository,
    private val searchCatalogUseCase: SearchCatalogUseCase,
    private val confirmDealCompletionUseCase: ConfirmDealCompletionUseCase,
    private val submitUserComplaintUseCase: SubmitUserComplaintUseCase,
    private val verifyPasswordUseCase: VerifyPasswordUseCase,
    private val userPreferencesUseCase: UserPreferencesUseCase? = null
) : ViewModel() {

    private val timeSource: TimeSource = TimeSource.Monotonic

    companion object {
        private const val KEY_ROLE = "saved_role"
        private const val KEY_ACTIVE_TYPE = "saved_active_type"
        private const val KEY_ACTIVE_ID = "saved_active_id"
        private const val KEY_QUERY = "saved_search_query"
        private const val KEY_CATEGORY = "saved_category"
        private const val KEY_MY_REPORTS_TAB = "saved_my_reports_tab"
        private const val KEY_SORT = "saved_sort_order"
        private const val KEY_PROFILE_EDITING = "saved_profile_editing"
        private const val KEY_USER_NAME = "saved_user_name"
        private const val KEY_USER_NICK = "saved_user_nick"
        private const val KEY_USER_EMAIL = "saved_user_email"
        private const val KEY_DRAFT_NAME = "saved_draft_name"
        private const val KEY_DRAFT_NICK = "saved_draft_nick"
        private const val KEY_DRAFT_EMAIL = "saved_draft_email"
        private const val KEY_FONT = "saved_font"
        private const val KEY_THEME = "saved_theme"
        private const val KEY_NOTIF = "saved_notif"
        private const val KEY_MSG_NOTIF = "saved_msg_notif"
        private const val KEY_HIDE_SEEN = "saved_hide_seen"
        private const val KEY_AUTO_DELETE = "saved_auto_delete"
    }

    val catalogItems: StateFlow<List<LostItem>> = repository.allItems
    val chatMessages: StateFlow<List<ChatMessage>> = repository.chatMessages
    val dealStages: StateFlow<Map<String, DealStage>> = repository.dealStages
    val bannedEmails: StateFlow<Set<String>> = repository.bannedEmails

    val chatThreads: StateFlow<List<ChatThreadSummary>> = repository.observeChatThreads()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val backgroundTaskStatus: StateFlow<BackgroundTaskStatus?> = repository.observeBackgroundTaskStatus()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    val query: StateFlow<String> = savedStateHandle.getStateFlow(KEY_QUERY, "")
    private val roleFlow: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_ROLE, null)
    private val categoryFlow: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_CATEGORY, null)
    private val isMyReportsTabFlow: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_MY_REPORTS_TAB, false)
    private val sortOrderFlow: StateFlow<String> = savedStateHandle.getStateFlow(KEY_SORT, SortOrder.NEWEST_FIRST.name)
    private val retry = MutableStateFlow(0)

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var appendJob: Job? = null
    private var prefsJob: Job? = null
    private var stalenessWatcherJob: Job? = null
    private var retryNotBefore: TimeMark? = null
    private var currentLoadedParams: SearchRequest? = null
    private var isPullRefreshingRequest: Boolean = false
    private var forceNetworkRefreshNext: Boolean = false

    init {
        startObservingDataStorePreferences()
        startObservingSearch()
        startCacheStalenessWatcher()
    }

    fun cancelStalenessWatcher() {
        stalenessWatcherJob?.cancel()
    }

    fun getItemByLink(typeSegment: String?, itemId: String?): LostItem? =
        repository.getItemByLink(typeSegment, itemId)

    fun getItemById(itemId: String?): LostItem? =
        repository.getItemById(itemId)

    fun resolveAvatarForEmail(email: String): AvatarPreset =
        repository.getProfileStatsForUser(email).avatarPreset

    fun setOnlineStatus(online: Boolean) {
        repository.setOnlineStatus(online)
    }

    fun sendChatMessage(itemId: String, senderName: String, text: String) {
        repository.sendChatMessage(itemId, senderName, text)
    }

    fun sendSupportAppealMessage(bannedEmail: String, senderName: String, text: String) {
        repository.sendSupportAppealMessage(bannedEmail, senderName, text)
    }

    fun retryChatMessage(messageId: String) {
        repository.retryChatMessage(messageId)
    }

    fun verifyLoginPassword(email: String, password: String): Boolean =
        verifyPasswordUseCase.verifyLogin(email, password)

    fun resetPasswordByEmail(email: String, newPassword: String): Boolean =
        verifyPasswordUseCase.resetPasswordWithEmailConfirmation(email, newPassword)

    fun isAccountBanned(email: String): Boolean =
        repository.isAccountBanned(email)

    private fun startCacheStalenessWatcher() {
        if (stalenessWatcherJob?.isActive == true) return
        stalenessWatcherJob = viewModelScope.launch {
            while (isActive) {
                delay(15.seconds)
                val lastSync = repository.lastSyncMillis.value
                val isStaleNow = lastSync > 0L &&
                        (System.currentTimeMillis() - lastSync) > StoredAppPreferences.CACHE_MAX_AGE_MILLIS
                val isOfflineNow = !repository.isOnline.value
                _uiState.update { current ->
                    val content = current.feedState as? FeedState.Content ?: return@update current
                    if (content.isCacheStale != (isStaleNow || isOfflineNow) ||
                        content.isFromOfflineCache != isOfflineNow
                    ) {
                        current.copy(
                            feedState = content.copy(
                                isCacheStale = isStaleNow || isOfflineNow,
                                isFromOfflineCache = isOfflineNow
                            )
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    private fun startObservingDataStorePreferences() {
        if (prefsJob?.isActive == true) return
        prefsJob = viewModelScope.launch {
            repository.observePreferences().collect { stored ->
                savedStateHandle[KEY_FONT] = stored.appFont.name
                savedStateHandle[KEY_THEME] = stored.themeMode.name
                savedStateHandle[KEY_SORT] = stored.sortOrder.name
                savedStateHandle[KEY_NOTIF] = stored.notificationsEnabled
                savedStateHandle[KEY_MSG_NOTIF] = stored.messageNotificationsEnabled
                savedStateHandle[KEY_HIDE_SEEN] = stored.hideLastSeen
                savedStateHandle[KEY_AUTO_DELETE] = stored.autoDeleteMessages

                for ((emailKey, savedPreset) in stored.avatarByEmail) {
                    repository.setAvatarPresetForUser(emailKey, savedPreset)
                }

                val stats = repository.getProfileStatsForUser(stored.userEmail)
                val resolvedAvatar = stored.avatarByEmail[stored.userEmail.trim().lowercase()]
                    ?: stats.avatarPreset

                _uiState.update { current ->
                    val updatedProfile = if (!current.profile.isEditing) {
                        current.profile.copy(
                            fullName = stored.userFullName,
                            nickname = stored.userNickname,
                            email = stored.userEmail,
                            avatarPreset = resolvedAvatar,
                            draftName = stored.userFullName,
                            draftNickname = stored.userNickname,
                            draftEmail = stored.userEmail,
                            trustRating = stats.trustRating,
                            trustPoints = stats.trustPoints,
                            returnedCount = stats.returnedCount,
                            lostReportsCount = stats.lostReportsCount
                        )
                    } else {
                        current.profile.copy(avatarPreset = resolvedAvatar)
                    }
                    current.copy(
                        profile = updatedProfile,
                        settings = SettingsUiState(
                            appFont = stored.appFont,
                            themeMode = stored.themeMode,
                            notificationsEnabled = stored.notificationsEnabled,
                            messageNotificationsEnabled = stored.messageNotificationsEnabled,
                            hideLastSeen = stored.hideLastSeen,
                            autoDeleteMessages = stored.autoDeleteMessages
                        ),
                        sortOrder = stored.sortOrder,
                        lastSyncMillis = stored.lastSyncMillis
                    )
                }
            }
        }
    }

    private fun createInitialState(): MainUiState {
        val role = savedStateHandle.get<String>(KEY_ROLE)?.let {
            runCatching { AppRole.valueOf(it) }.getOrNull()
        }
        val activeType = savedStateHandle.get<String>(KEY_ACTIVE_TYPE)
        val activeId = savedStateHandle.get<String>(KEY_ACTIVE_ID)
        val initialQuery = savedStateHandle.get<String>(KEY_QUERY) ?: ""
        val category = savedStateHandle.get<String>(KEY_CATEGORY)?.let {
            runCatching { IconCategory.valueOf(it) }.getOrNull()
        }
        val isMyReportsTab = savedStateHandle.get<Boolean>(KEY_MY_REPORTS_TAB) ?: false
        val sortOrder = savedStateHandle.get<String>(KEY_SORT)?.let {
            runCatching { SortOrder.valueOf(it) }.getOrNull()
        } ?: SortOrder.NEWEST_FIRST

        val savedName = savedStateHandle.get<String>(KEY_USER_NAME) ?: "Анастасия Зотова"
        val savedNick = savedStateHandle.get<String>(KEY_USER_NICK) ?: "nz_vitro"
        val savedEmail = savedStateHandle.get<String>(KEY_USER_EMAIL) ?: "nz.vitro@gmail.com"
        val stats = repository.getProfileStatsForUser(savedEmail)

        val profile = ProfileUiState(
            fullName = savedName,
            nickname = savedNick,
            email = savedEmail,
            avatarPreset = stats.avatarPreset,
            isEditing = savedStateHandle.get<Boolean>(KEY_PROFILE_EDITING) ?: false,
            draftName = savedStateHandle.get<String>(KEY_DRAFT_NAME) ?: savedName,
            draftNickname = savedStateHandle.get<String>(KEY_DRAFT_NICK) ?: savedNick,
            draftEmail = savedStateHandle.get<String>(KEY_DRAFT_EMAIL) ?: savedEmail,
            trustRating = stats.trustRating,
            trustPoints = stats.trustPoints,
            returnedCount = stats.returnedCount,
            lostReportsCount = stats.lostReportsCount
        )

        val font = savedStateHandle.get<String>(KEY_FONT)?.let {
            runCatching { AppFont.valueOf(it) }.getOrNull()
        } ?: AppFont.OPEN_SANS

        val theme = savedStateHandle.get<String>(KEY_THEME)?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.SYSTEM

        val settings = SettingsUiState(
            appFont = font,
            themeMode = theme,
            notificationsEnabled = savedStateHandle.get<Boolean>(KEY_NOTIF) ?: true,
            messageNotificationsEnabled = savedStateHandle.get<Boolean>(KEY_MSG_NOTIF) ?: true,
            hideLastSeen = savedStateHandle.get<Boolean>(KEY_HIDE_SEEN) ?: false,
            autoDeleteMessages = savedStateHandle.get<Boolean>(KEY_AUTO_DELETE) ?: true
        )

        return MainUiState(
            selectedRole = role,
            activeItemType = activeType,
            activeItemId = activeId,
            profile = profile,
            settings = settings,
            searchQuery = initialQuery,
            selectedCategory = category,
            isMyReportsTab = isMyReportsTab,
            sortOrder = sortOrder,
            lastSyncMillis = repository.lastSyncMillis.value,
            feedState = FeedState.Loading
        )
    }

    private fun startObservingSearch() {
        if (searchJob?.isActive == true) return
        val debouncedQuery = query
            .map { it.trim() }
            .debounce(300.milliseconds)
            .distinctUntilChanged()

        val filterFlow = combine(
            roleFlow,
            categoryFlow,
            isMyReportsTabFlow,
            sortOrderFlow
        ) { roleName, categoryName, isMyTab, sortName ->
            val role = roleName?.let { runCatching { AppRole.valueOf(it) }.getOrNull() } ?: AppRole.LOST_SOMETHING
            val category = categoryName?.let { runCatching { IconCategory.valueOf(it) }.getOrNull() }
            val sort = runCatching { SortOrder.valueOf(sortName) }.getOrDefault(SortOrder.NEWEST_FIRST)
            SearchRequest(
                role = role,
                query = "",
                category = category,
                onlyMine = isMyTab,
                sortOrder = sort
            )
        }

        val dataTriggerFlow = combine(
            retry,
            repository.allItems,
            repository.currentUserEmail,
            repository.isOnline,
            repository.dealStages
        ) { retryCount, items, email, online, stages ->
            "$retryCount|${items.size}|${items.hashCode()}|$email|$online|${stages.hashCode()}"
        }

        searchJob = viewModelScope.launch {
            combine(
                debouncedQuery,
                filterFlow,
                dataTriggerFlow
            ) { text, baseRequest, _ ->
                baseRequest.copy(query = text)
            }.collectLatest { params ->
                loadFirst(params)
            }
        }
    }

    private suspend fun loadFirst(params: SearchRequest) {
        appendJob?.cancelAndJoin()
        retryNotBefore = null
        currentLoadedParams = params
        val forceSync = forceNetworkRefreshNext
        forceNetworkRefreshNext = false

        val existingContent = _uiState.value.feedState as? FeedState.Content
        if (isPullRefreshingRequest || existingContent != null) {
            _uiState.update { it.copy(isRefreshing = isPullRefreshingRequest) }
        } else {
            _uiState.update { it.copy(feedState = FeedState.Loading, isRefreshing = false) }
        }

        try {
            when (val result = searchCatalogUseCase(params, cursor = null, forceRefresh = forceSync)) {
                is LoadResult.Success -> {
                    val page = result.value
                    val syncMillis = repository.lastSyncMillis.value
                    val nextFeedState = when {
                        page.items.isNotEmpty() -> FeedState.Content(
                            items = page.items,
                            nextCursor = page.nextCursor,
                            appendLoading = false,
                            appendError = null,
                            isMetadataAvailable = page.isMetadataAvailable,
                            isFromOfflineCache = page.isFromOfflineCache,
                            isCacheStale = page.isCacheStale,
                            lastSyncMillis = syncMillis,
                            syncError = page.syncError
                        )
                        page.totalInSectionCount == 0 && params.query.isEmpty() && params.category == null -> {
                            FeedState.Empty
                        }
                        else -> FeedState.EmptySearch
                    }
                    _uiState.update { state ->
                        val msg = if (forceSync && page.syncError != null) {
                            UserMessage.SyncFailedUsingCache
                        } else {
                            state.userMessage
                        }
                        state.copy(
                            feedState = nextFeedState,
                            lastSyncMillis = syncMillis,
                            userMessage = msg
                        )
                    }
                }
                is LoadResult.Failure -> {
                    postponeRetry(result.error)
                    _uiState.update { it.copy(feedState = FeedState.Error(result.error)) }
                }
            }
        } finally {
            isPullRefreshingRequest = false
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    fun onLoadMore() {
        if (retryNotBefore?.hasNotPassedNow() == true) return
        val currentFeed = _uiState.value.feedState as? FeedState.Content ?: return
        val cursor = currentFeed.nextCursor ?: return
        if (currentFeed.appendLoading || appendJob?.isActive == true) return
        val activeParams = currentLoadedParams ?: return
        if (activeParams.query != query.value.trim()) return

        appendJob = viewModelScope.launch {
            _uiState.update { state ->
                val content = state.feedState as? FeedState.Content ?: return@update state
                state.copy(feedState = content.copy(appendLoading = true, appendError = null))
            }
            try {
                appendPage(activeParams, cursor)
            } finally {
                _uiState.update { state ->
                    val content = state.feedState as? FeedState.Content ?: return@update state
                    state.copy(feedState = content.copy(appendLoading = false))
                }
            }
        }
    }

    private suspend fun appendPage(params: SearchRequest, cursor: String) {
        when (val result = searchCatalogUseCase(params, cursor = cursor, forceRefresh = false)) {
            is LoadResult.Success -> {
                _uiState.update { state ->
                    val current = state.feedState as? FeedState.Content ?: return@update state
                    if (result.value.nextCursor == cursor) {
                        state.copy(
                            feedState = current.copy(appendError = NetworkError.InvalidData)
                        )
                    } else {
                        state.copy(
                            feedState = current.copy(
                                items = (current.items + result.value.items).distinctBy { it.id },
                                nextCursor = result.value.nextCursor,
                                appendError = null
                            )
                        )
                    }
                }
            }
            is LoadResult.Failure -> {
                postponeRetry(result.error)
                _uiState.update { state ->
                    val current = state.feedState as? FeedState.Content ?: return@update state
                    state.copy(
                        feedState = current.copy(appendError = result.error)
                    )
                }
            }
        }
    }

    private fun postponeRetry(error: NetworkError) {
        retryNotBefore = (error as? NetworkError.RateLimited)?.let {
            timeSource.markNow() + (it.retryAfter ?: 3.seconds)
        }
    }

    fun syncRoleFromDeepLink(typeSegment: String?, itemId: String? = null) {
        if (typeSegment.isNullOrBlank()) return
        val inferredRole = if (typeSegment == ItemType.LOST.pathSegment) {
            AppRole.FOUND_SOMETHING
        } else {
            AppRole.LOST_SOMETHING
        }
        savedStateHandle[KEY_ROLE] = inferredRole.name
        savedStateHandle[KEY_ACTIVE_TYPE] = typeSegment
        savedStateHandle[KEY_ACTIVE_ID] = itemId
        savedStateHandle[KEY_MY_REPORTS_TAB] = false
        _uiState.update {
            it.copy(
                selectedRole = inferredRole,
                activeItemType = typeSegment,
                activeItemId = itemId,
                isMyReportsTab = false
            )
        }
    }

    fun refreshFeed() {
        forceNetworkRefreshNext = true
        retry.update { it + 1 }
    }

    fun onAction(action: MainAction) {
        when (action) {
            is MainAction.SelectRole -> {
                savedStateHandle[KEY_ROLE] = action.role.name
                savedStateHandle[KEY_ACTIVE_TYPE] = null
                savedStateHandle[KEY_ACTIVE_ID] = null
                savedStateHandle[KEY_MY_REPORTS_TAB] = false
                _uiState.update {
                    it.copy(
                        selectedRole = action.role,
                        activeItemType = null,
                        activeItemId = null,
                        isMyReportsTab = false
                    )
                }
            }
            MainAction.NavigateBackToRoles -> {
                savedStateHandle[KEY_ROLE] = null
                savedStateHandle[KEY_ACTIVE_TYPE] = null
                savedStateHandle[KEY_ACTIVE_ID] = null
                savedStateHandle[KEY_MY_REPORTS_TAB] = false
                _uiState.update {
                    it.copy(
                        selectedRole = null,
                        activeItemType = null,
                        activeItemId = null,
                        isMyReportsTab = false
                    )
                }
            }
            is MainAction.SetActiveItem -> {
                savedStateHandle[KEY_ACTIVE_TYPE] = action.typeSegment
                savedStateHandle[KEY_ACTIVE_ID] = action.itemId
                _uiState.update {
                    it.copy(
                        activeItemType = action.typeSegment,
                        activeItemId = action.itemId
                    )
                }
            }
            MainAction.OpenProfile, MainAction.CloseProfile,
            MainAction.OpenSettings, MainAction.CloseSettings -> Unit
            MainAction.StartEditProfile -> {
                savedStateHandle[KEY_PROFILE_EDITING] = true
                _uiState.update { current ->
                    val p = current.profile
                    savedStateHandle[KEY_DRAFT_NAME] = p.fullName
                    savedStateHandle[KEY_DRAFT_NICK] = p.nickname
                    savedStateHandle[KEY_DRAFT_EMAIL] = p.email
                    current.copy(
                        profile = p.copy(
                            isEditing = true,
                            draftName = p.fullName,
                            draftNickname = p.nickname,
                            draftEmail = p.email
                        )
                    )
                }
            }
            MainAction.CancelEditProfile -> {
                savedStateHandle[KEY_PROFILE_EDITING] = false
                _uiState.update { current ->
                    val p = current.profile
                    current.copy(
                        profile = p.copy(
                            isEditing = false,
                            draftName = p.fullName,
                            draftNickname = p.nickname,
                            draftEmail = p.email
                        )
                    )
                }
            }
            MainAction.SaveProfile -> {
                val p = _uiState.value.profile
                val newName = p.draftName.trim().ifEmpty { p.fullName }
                val newNick = p.draftNickname.trim().removePrefix("@").ifEmpty { p.nickname }
                val newEmail = p.draftEmail.trim().ifEmpty { p.email }
                savedStateHandle[KEY_USER_NAME] = newName
                savedStateHandle[KEY_USER_NICK] = newNick
                savedStateHandle[KEY_USER_EMAIL] = newEmail
                savedStateHandle[KEY_PROFILE_EDITING] = false
                repository.setAuthenticatedUser(newEmail, "token_$newNick")
                val stats = repository.getProfileStatsForUser(newEmail)
                viewModelScope.launch {
                    userPreferencesUseCase?.saveUserProfile(newName, newNick, newEmail)
                }
                _uiState.update { current ->
                    current.copy(
                        profile = current.profile.copy(
                            fullName = newName,
                            nickname = newNick,
                            email = newEmail,
                            avatarPreset = stats.avatarPreset,
                            isEditing = false,
                            draftName = newName,
                            draftNickname = newNick,
                            draftEmail = newEmail,
                            trustRating = stats.trustRating,
                            trustPoints = stats.trustPoints,
                            returnedCount = stats.returnedCount,
                            lostReportsCount = stats.lostReportsCount
                        ),
                        userMessage = UserMessage.ProfileSaved
                    )
                }
            }
            is MainAction.SelectAvatarPreset -> {
                val email = _uiState.value.profile.email
                val updatedStats = repository.setAvatarPresetForUser(email, action.preset)
                viewModelScope.launch {
                    userPreferencesUseCase?.saveUserAvatar(email, action.preset)
                }
                _uiState.update { current ->
                    current.copy(
                        profile = current.profile.copy(
                            avatarPreset = updatedStats.avatarPreset
                        )
                    )
                }
            }
            is MainAction.UpdateDraftName -> {
                savedStateHandle[KEY_DRAFT_NAME] = action.name
                _uiState.update { current ->
                    current.copy(profile = current.profile.copy(draftName = action.name))
                }
            }
            is MainAction.UpdateDraftNickname -> {
                savedStateHandle[KEY_DRAFT_NICK] = action.nickname
                _uiState.update { current ->
                    current.copy(profile = current.profile.copy(draftNickname = action.nickname))
                }
            }
            is MainAction.UpdateDraftEmail -> {
                savedStateHandle[KEY_DRAFT_EMAIL] = action.email
                _uiState.update { current ->
                    current.copy(profile = current.profile.copy(draftEmail = action.email))
                }
            }
            is MainAction.CompleteAuth -> {
                val cleanNick = action.nickname.trim().removePrefix("@")
                savedStateHandle[KEY_USER_NAME] = action.fullName
                savedStateHandle[KEY_USER_NICK] = cleanNick
                savedStateHandle[KEY_USER_EMAIL] = action.email
                savedStateHandle[KEY_PROFILE_EDITING] = false
                repository.setAuthenticatedUser(action.email, action.token)
                val stats = repository.getProfileStatsForUser(action.email)
                viewModelScope.launch {
                    userPreferencesUseCase?.saveUserProfile(
                        action.fullName,
                        cleanNick,
                        action.email
                    )
                }
                _uiState.update { current ->
                    current.copy(
                        profile = current.profile.copy(
                            fullName = action.fullName,
                            nickname = cleanNick,
                            email = action.email,
                            avatarPreset = stats.avatarPreset,
                            isEditing = false,
                            draftName = action.fullName,
                            draftNickname = cleanNick,
                            draftEmail = action.email,
                            trustRating = stats.trustRating,
                            trustPoints = stats.trustPoints,
                            returnedCount = stats.returnedCount,
                            lostReportsCount = stats.lostReportsCount
                        ),
                        userMessage = UserMessage.ProfileSaved
                    )
                }
                forceNetworkRefreshNext = true
                retry.update { it + 1 }
            }
            MainAction.Logout -> {
                repository.clearAuthToken()
                forceNetworkRefreshNext = true
                retry.update { it + 1 }
            }
            is MainAction.ChangeFont -> {
                savedStateHandle[KEY_FONT] = action.font.name
                viewModelScope.launch {
                    userPreferencesUseCase?.setAppFont(action.font)
                }
                _uiState.update { current ->
                    current.copy(settings = current.settings.copy(appFont = action.font))
                }
            }
            is MainAction.ChangeTheme -> {
                savedStateHandle[KEY_THEME] = action.themeMode.name
                viewModelScope.launch {
                    userPreferencesUseCase?.setThemeMode(action.themeMode)
                }
                _uiState.update { current ->
                    current.copy(settings = current.settings.copy(themeMode = action.themeMode))
                }
            }
            is MainAction.ToggleNotifications -> {
                savedStateHandle[KEY_NOTIF] = action.enabled
                viewModelScope.launch {
                    userPreferencesUseCase?.setNotificationsEnabled(action.enabled)
                }
                _uiState.update { current ->
                    current.copy(settings = current.settings.copy(notificationsEnabled = action.enabled))
                }
            }
            is MainAction.ToggleMessageNotifications -> {
                savedStateHandle[KEY_MSG_NOTIF] = action.enabled
                viewModelScope.launch {
                    userPreferencesUseCase?.setMessageNotificationsEnabled(action.enabled)
                }
                _uiState.update { current ->
                    current.copy(settings = current.settings.copy(messageNotificationsEnabled = action.enabled))
                }
            }
            is MainAction.ToggleHideLastSeen -> {
                savedStateHandle[KEY_HIDE_SEEN] = action.hide
                viewModelScope.launch {
                    userPreferencesUseCase?.setHideLastSeen(action.hide)
                }
                _uiState.update { current ->
                    current.copy(settings = current.settings.copy(hideLastSeen = action.hide))
                }
            }
            is MainAction.ToggleAutoDeleteMessages -> {
                savedStateHandle[KEY_AUTO_DELETE] = action.enabled
                viewModelScope.launch {
                    userPreferencesUseCase?.setAutoDeleteMessages(action.enabled)
                }
                _uiState.update { current ->
                    current.copy(settings = current.settings.copy(autoDeleteMessages = action.enabled))
                }
            }
            MainAction.ClearLocalCache -> {
                viewModelScope.launch {
                    repository.clearLocalCache()
                    _uiState.update {
                        it.copy(
                            lastSyncMillis = 0L,
                            userMessage = UserMessage.CacheCleared
                        )
                    }
                    retry.update { it + 1 }
                }
            }
            MainAction.OpenBlacklistClicked -> {
                _uiState.update { it.copy(userMessage = UserMessage.BlacklistOpened) }
            }
            is MainAction.SearchQueryChanged -> {
                savedStateHandle[KEY_QUERY] = action.query
                _uiState.update { it.copy(searchQuery = action.query) }
            }
            is MainAction.SelectCategory -> {
                savedStateHandle[KEY_CATEGORY] = action.category?.name
                _uiState.update { it.copy(selectedCategory = action.category) }
            }
            is MainAction.SetMyReportsTab -> {
                savedStateHandle[KEY_MY_REPORTS_TAB] = action.isMyReports
                _uiState.update { it.copy(isMyReportsTab = action.isMyReports) }
            }
            is MainAction.ChangeSortOrder -> {
                savedStateHandle[KEY_SORT] = action.sortOrder.name
                viewModelScope.launch {
                    userPreferencesUseCase?.setSortOrder(action.sortOrder)
                }
                _uiState.update { it.copy(sortOrder = action.sortOrder) }
            }
            MainAction.LoadMore -> {
                onLoadMore()
            }
            MainAction.PullToRefresh -> {
                if (retryNotBefore?.hasNotPassedNow() == true) return
                isPullRefreshingRequest = true
                forceNetworkRefreshNext = true
                retry.update { it + 1 }
            }
            MainAction.ResetFilters -> {
                savedStateHandle[KEY_QUERY] = ""
                savedStateHandle[KEY_CATEGORY] = null
                _uiState.update {
                    it.copy(
                        searchQuery = "",
                        selectedCategory = null
                    )
                }
            }
            MainAction.RetryLoad -> {
                if (_uiState.value.feedState is FeedState.Loading) return
                if (retryNotBefore?.hasNotPassedNow() == true) return
                repository.ensureAuthToken(_uiState.value.profile.nickname)
                forceNetworkRefreshNext = true
                retry.update { it + 1 }
            }
            is MainAction.ContactUserClicked -> {
                _uiState.update { it.copy(userMessage = UserMessage.OpenChat(action.itemId)) }
            }
            is MainAction.DeleteItem -> {
                val deleted = repository.deleteOwnItem(action.itemId)
                if (deleted) {
                    savedStateHandle[KEY_ACTIVE_TYPE] = null
                    savedStateHandle[KEY_ACTIVE_ID] = null
                    _uiState.update {
                        it.copy(
                            activeItemType = null,
                            activeItemId = null,
                            userMessage = UserMessage.ReportDeleted
                        )
                    }
                }
            }
            is MainAction.ProposeOrConfirmDeal -> {
                val profile = _uiState.value.profile
                val outcome = confirmDealCompletionUseCase(
                    itemId = action.itemId,
                    actingUserEmail = profile.email,
                    actingUserName = profile.fullName
                )
                when (outcome) {
                    DealTransitionOutcome.PROPOSED_WAITING_PEER -> {
                        _uiState.update {
                            it.copy(userMessage = UserMessage.DealProposedWaitingPeer)
                        }
                    }
                    DealTransitionOutcome.COMPLETED_AND_ARCHIVED -> {
                        val updatedStats = repository.getProfileStatsForUser(profile.email)
                        _uiState.update { current ->
                            current.copy(
                                profile = current.profile.copy(
                                    trustPoints = updatedStats.trustPoints,
                                    returnedCount = updatedStats.returnedCount,
                                    trustRating = updatedStats.trustRating,
                                    lostReportsCount = updatedStats.lostReportsCount
                                ),
                                userMessage = UserMessage.DealCompletedAndArchived
                            )
                        }
                        retry.update { it + 1 }
                    }
                    DealTransitionOutcome.NOT_FOUND -> Unit
                }
            }
            is MainAction.SubmitComplaint -> {
                val banned = submitUserComplaintUseCase(
                    itemId = action.itemId,
                    reporterEmail = _uiState.value.profile.email
                )
                _uiState.update {
                    it.copy(
                        userMessage = if (banned) {
                            UserMessage.ComplaintTriggeredBan
                        } else {
                            UserMessage.ComplaintSubmitted
                        }
                    )
                }
            }
            is MainAction.ModeratorSetBan -> {
                repository.setAccountBanned(action.targetEmail, action.banned)
                _uiState.update {
                    it.copy(
                        userMessage = if (action.banned) {
                            UserMessage.ComplaintTriggeredBan
                        } else {
                            UserMessage.AccountUnbannedByModerator
                        }
                    )
                }
            }
            MainAction.NotifyReportSaved -> {
                savedStateHandle[KEY_MY_REPORTS_TAB] = true
                val updatedStats = repository.getProfileStatsForUser(_uiState.value.profile.email)
                _uiState.update { current ->
                    current.copy(
                        isMyReportsTab = true,
                        profile = current.profile.copy(
                            lostReportsCount = updatedStats.lostReportsCount
                        ),
                        userMessage = UserMessage.ReportSaved
                    )
                }
            }
            MainAction.NotificationsClicked -> {
                _uiState.update { it.copy(userMessage = UserMessage.Notifications) }
            }
            MainAction.UserMessageShown -> {
                _uiState.update { it.copy(userMessage = null) }
            }
        }
    }
}