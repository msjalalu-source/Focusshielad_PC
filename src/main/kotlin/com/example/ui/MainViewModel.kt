package com.example.ui

import androidx.compose.runtime.Immutable
import com.example.data.AppRepository
import com.example.data.BlockedSearchKeyword
import com.example.data.LockedApp
import com.example.data.UnlockRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class ScreenDestination {
    TABS,
    REMEMBER_PROTECTION,
    SEARCH_KEYWORDS,
    NEW_INSTALL_APP_BLOCK,
    MANUAL_APP_BLOCK
}

@Immutable
data class MainUiState(
    val apps: List<LockedApp> = emptyList(),
    val unlockRequests: List<UnlockRequest> = emptyList(),
    val settingsMap: Map<String, String> = emptyMap(),
    val blockedKeywords: List<BlockedSearchKeyword> = emptyList(),
    val blockedNewApps: Set<String> = emptySet(),
    val isAccessibilityEnabled: Boolean = false,
    val isDeviceAdminActive: Boolean = false,
    val searchQuery: String = "",
    val activeTab: Int = 0,
    val currentScreen: ScreenDestination = ScreenDestination.TABS,
    val pendingUnlockDialogTarget: Pair<String, String>? = null,
    val selectedRememberTargetId: String? = null
)

class MainViewModel {

    val viewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val repository = AppRepository.getInstance()

    private val _searchQuery = MutableStateFlow("")
    private val _activeTab = MutableStateFlow(0)
    private val _currentScreen = MutableStateFlow(ScreenDestination.TABS)
    private val _pendingUnlockTarget = MutableStateFlow<Pair<String, String>?>(null)
    private val _selectedRememberTargetId = MutableStateFlow<String?>(null)
    private val _isAccessibilityEnabled = MutableStateFlow(true)
    private val _isDeviceAdminActive = MutableStateFlow(true)

    private val settingsMapFlow = repository.allSettingsFlow
        .map { list -> list.associate { it.key to it.value } }
        .distinctUntilChanged()

    private val pendingRequestsFlow = repository.allUnlockRequestsFlow
        .map { list -> list.filter { it.status == "PENDING" } }
        .distinctUntilChanged()

    private val filteredAppsFlow = combine(repository.allAppsFlow, _searchQuery) { apps, query ->
        val search = query.trim()
        val visible = apps.filter {
            !it.packageName.contains("Focus Shield", ignoreCase = true) &&
                !it.packageName.contains("FocusShield", ignoreCase = true)
        }
        if (search.isEmpty()) visible
        else visible.filter {
            it.appName.contains(search, ignoreCase = true) || it.packageName.contains(search, ignoreCase = true)
        }
    }.distinctUntilChanged()

    private data class DataCore(
        val apps: List<LockedApp>,
        val requests: List<UnlockRequest>,
        val settings: Map<String, String>,
        val newApps: Set<String>,
        val keywords: List<BlockedSearchKeyword>
    )

    private data class NavCore(
        val search: String,
        val tab: Int,
        val screen: ScreenDestination,
        val pending: Pair<String, String>?,
        val rememberId: String?
    )

    private val dataFlow = combine(
        filteredAppsFlow,
        pendingRequestsFlow,
        settingsMapFlow,
        repository.blockedNewAppsFlow,
        repository.allBlockedKeywordsFlow
    ) { apps, requests, settings, newApps, keywords ->
        DataCore(apps, requests, settings, newApps, keywords)
    }

    private val navFlow = combine(
        _searchQuery, _activeTab, _currentScreen, _pendingUnlockTarget, _selectedRememberTargetId
    ) { search, tab, screen, pending, rememberId ->
        NavCore(search, tab, screen, pending, rememberId)
    }

    private val statusFlow = combine(_isAccessibilityEnabled, _isDeviceAdminActive) { a, b -> a to b }

    val uiState: StateFlow<MainUiState> = combine(dataFlow, navFlow, statusFlow) { d, n, s ->
        MainUiState(
            apps = d.apps,
            unlockRequests = d.requests,
            settingsMap = d.settings,
            blockedKeywords = d.keywords,
            blockedNewApps = d.newApps,
            isAccessibilityEnabled = s.first,
            isDeviceAdminActive = s.second,
            searchQuery = n.search,
            activeTab = n.tab,
            currentScreen = n.screen,
            pendingUnlockDialogTarget = n.pending,
            selectedRememberTargetId = n.rememberId
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState())

    init {
        viewModelScope.launch {
            repository.initializeDefaultsIfEmpty()
            repository.checkAndProcessUnlockRequests()
        }
        viewModelScope.launch {
            pendingRequestsFlow.collectLatest { pendingList ->
                if (pendingList.isEmpty()) return@collectLatest
                while (isActive) {
                    val now = System.currentTimeMillis()
                    if (pendingList.any { it.unlockAtTime <= now }) {
                        try {
                            repository.checkAndProcessUnlockRequests()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    val remaining = pendingList.filter { it.unlockAtTime > now }
                    if (remaining.isEmpty()) break
                    val minWait = remaining.minOf { it.unlockAtTime - now }
                    delay(minWait.coerceIn(500L, 60_000L))
                }
            }
        }
    }

    fun navigateTo(destination: ScreenDestination) { _currentScreen.value = destination }

    fun navigateToRememberTarget(targetId: String) {
        _selectedRememberTargetId.value = targetId
        _currentScreen.value = ScreenDestination.REMEMBER_PROTECTION
    }

    fun clearSelectedRememberTarget() { _selectedRememberTargetId.value = null }

    fun navigateBack() {
        _selectedRememberTargetId.value = null
        _currentScreen.value = ScreenDestination.TABS
    }

    fun checkAndProcessUnlockRequests() {
        viewModelScope.launch { repository.checkAndProcessUnlockRequests() }
    }

    fun refreshAccessibilityStatus() { _isAccessibilityEnabled.value = true }

    fun refreshDeviceAdminStatus() { _isDeviceAdminActive.value = true }

    fun setUninstallProtection(enabled: Boolean) {
        viewModelScope.launch {
            repository.setSetting(AppRepository.KEY_UNINSTALL_PROTECTION, if (enabled) "true" else "false")
        }
    }

    fun toggleUninstallProtection(currentState: Boolean) {
        viewModelScope.launch {
            val existing = uiState.value.unlockRequests.find {
                it.targetType == "UNINSTALL_PROTECTION" || it.targetKey == AppRepository.KEY_UNINSTALL_PROTECTION
            }
            if (currentState) {
                if (existing == null) {
                    repository.createUnlockRequest("UNINSTALL_PROTECTION", AppRepository.KEY_UNINSTALL_PROTECTION)
                }
            } else {
                if (existing != null) repository.deleteUnlockRequest(existing.id)
                repository.setSetting(AppRepository.KEY_UNINSTALL_PROTECTION, "true")
                _isDeviceAdminActive.value = true
            }
        }
    }

    private var lastInstalledAppsSyncTime = 0L

    fun syncInstalledApps(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastInstalledAppsSyncTime < 30_000L) return
        lastInstalledAppsSyncTime = now
        viewModelScope.launch(Dispatchers.IO) { repository.syncInstalledApps() }
    }

    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun setActiveTab(tabIndex: Int) { _activeTab.value = tabIndex }
    fun setPendingUnlockTarget(target: Pair<String, String>?) { _pendingUnlockTarget.value = target }

    private fun handleProtectedToggle(featureKey: String, targetType: String, currentState: Boolean) {
        viewModelScope.launch {
            val pending = uiState.value.unlockRequests.find {
                it.targetKey == featureKey || it.targetType == targetType
            }
            if (currentState) {
                if (pending == null) repository.createUnlockRequest(targetType, featureKey)
            } else {
                if (pending != null) repository.deleteUnlockRequest(pending.id)
                repository.setSetting(featureKey, "true")
            }
        }
    }

    fun toggleFeatureSetting(key: String, currentState: Boolean) {
        if (key == AppRepository.KEY_UNINSTALL_PROTECTION) {
            toggleUninstallProtection(currentState)
            return
        }
        val targetType = when (key) {
            AppRepository.KEY_SEARCH_BLOCKING_YOUTUBE_ENABLED -> "SEARCH_BLOCKING_YOUTUBE"
            AppRepository.KEY_NEW_INSTALL_APP_BLOCKED -> "NEW_INSTALL_APP_BLOCK"
            else -> null
        }
        if (targetType != null) {
            handleProtectedToggle(key, targetType, currentState)
        } else {
            viewModelScope.launch { repository.setSetting(key, if (currentState) "false" else "true") }
        }
    }

    fun toggleSearchBlockingYouTube(currentState: Boolean) {
        toggleFeatureSetting(AppRepository.KEY_SEARCH_BLOCKING_YOUTUBE_ENABLED, currentState)
    }

    fun toggleNewInstallAppBlocked(currentState: Boolean) {
        toggleFeatureSetting(AppRepository.KEY_NEW_INSTALL_APP_BLOCKED, currentState)
    }

    fun setDelayHours() {
        viewModelScope.launch { repository.setSetting(AppRepository.KEY_UNLOCK_DELAY_HOURS, "10") }
    }

    fun cancelUnlockRequest(id: Int) {
        viewModelScope.launch { repository.deleteUnlockRequest(id) }
    }

    fun requestUnblockNewInstallApp(packageName: String) {
        viewModelScope.launch { repository.requestUnblockNewInstallApp(packageName) }
    }

    fun setAppLocked(packageName: String, locked: Boolean) {
        viewModelScope.launch { repository.setAppLocked(packageName, locked) }
    }

    fun toggleRememberTarget(id: String, currentlyEnabled: Boolean) {
        viewModelScope.launch {
            val existing = uiState.value.unlockRequests.find {
                it.targetType == "REMEMBER_TARGET_DISABLE" && it.targetKey == id
            }
            if (currentlyEnabled) {
                if (existing == null) repository.createUnlockRequest("REMEMBER_TARGET_DISABLE", id)
            } else {
                if (existing != null) repository.deleteUnlockRequest(existing.id)
                repository.setSetting("${AppRepository.KEY_REMEMBER_TARGET_ENABLED_PREFIX}$id", "true")
            }
        }
    }

    fun requestUnblockApp(packageName: String) {
        viewModelScope.launch { repository.requestUnblockApp(packageName) }
    }
}
