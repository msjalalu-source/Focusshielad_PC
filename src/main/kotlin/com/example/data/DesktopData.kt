package com.example.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Immutable
@Serializable
data class LockedApp(
    val packageName: String,
    val appName: String,
    val isAppLocked: Boolean = false,
    val isSystemApp: Boolean = false,
    val lockedAt: Long = System.currentTimeMillis()
)

@Immutable
@Serializable
data class UnlockRequest(
    val id: Int = 0,
    val targetType: String,
    val targetKey: String,
    val requestedAt: Long = System.currentTimeMillis(),
    val unlockAtTime: Long,
    val unlockDurationHours: Int = 10,
    val status: String = "PENDING"
)

@Immutable
@Serializable
data class AppSetting(val key: String, val value: String)

@Immutable
@Serializable
data class BlockedSearchKeyword(
    val id: Long = 0,
    val keyword: String,
    val normalizedKeyword: String = "",
    val enabled: Boolean = true,
    val matchMode: String = "CONTAINS",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
private data class StoreData(
    val apps: List<LockedApp> = emptyList(),
    val requests: List<UnlockRequest> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    val blockedNewApps: Set<String> = emptySet(),
    val nextRequestId: Int = 1,
    val firstSyncDone: Boolean = false
)

class AppRepository private constructor() {

    private val json = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }
    private val file: File = run {
        val base = System.getenv("APPDATA") ?: System.getProperty("user.home")
        val dir = File(base, "FocusShield")
        dir.mkdirs()
        File(dir, "state.json")
    }
    private val backupFile: File = run {
        val base = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
        val dir = File(base, "FocusShield")
        dir.mkdirs()
        File(dir, "state.bak")
    }
    private val mutex = Mutex()
    private val state = MutableStateFlow(load())

    private fun readStore(f: File): StoreData? = try {
        if (f.exists()) json.decodeFromString(StoreData.serializer(), f.readText()) else null
    } catch (_: Exception) {
        null
    }

    private fun load(): StoreData {
        readStore(file)?.let { return it }
        if (file.exists()) {
            try { file.copyTo(File(file.path + ".corrupt"), overwrite = true) } catch (_: Exception) {}
        }
        return readStore(backupFile) ?: StoreData()
    }

    private fun persist(data: StoreData) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(StoreData.serializer(), data))
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        try { file.copyTo(backupFile, overwrite = true) } catch (_: Exception) {}
    }

    private suspend fun update(block: (StoreData) -> StoreData) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val next = block(state.value)
                persist(next)
                state.value = next
            }
        }
    }

    val allAppsFlow: Flow<List<LockedApp>> = state.map { it.apps }.distinctUntilChanged()
    val allUnlockRequestsFlow: Flow<List<UnlockRequest>> = state.map { it.requests }.distinctUntilChanged()
    val allSettingsFlow: Flow<List<AppSetting>> =
        state.map { s -> s.settings.map { AppSetting(it.key, it.value) } }.distinctUntilChanged()
    val allBlockedKeywordsFlow: Flow<List<BlockedSearchKeyword>> = flowOf(emptyList())
    val blockedNewAppsFlow: Flow<Set<String>> = state.map { it.blockedNewApps }.distinctUntilChanged()

    suspend fun getAllAppsList(): List<LockedApp> = state.value.apps
    suspend fun getSetting(key: String): String? = state.value.settings[key]
    fun getSettingDirect(key: String): String? = state.value.settings[key]

    suspend fun setSetting(key: String, value: String) {
        val v = if (key == KEY_REMEMBER_PROTECTION_ENABLED) "true" else value
        if (state.value.settings[key] == v) return
        update { it.copy(settings = it.settings + (key to v)) }
    }

    suspend fun setSettings(map: Map<String, String>) {
        if (map.isEmpty()) return
        update { s ->
            val fixed = map.mapValues { (k, v) -> if (k == KEY_REMEMBER_PROTECTION_ENABLED) "true" else v }
            s.copy(settings = s.settings + fixed)
        }
    }

    suspend fun initializeDefaultsIfEmpty() {
        val s = state.value.settings
        val d = mutableMapOf<String, String>()
        if (s[KEY_UNLOCK_DELAY_HOURS] == null) d[KEY_UNLOCK_DELAY_HOURS] = DELAYED_UNLOCK_HOURS.toString()
        if (s["defaults_reset_v4"] == null) {
            d[KEY_CONTROL_CENTER_EDIT_LOCKED] = "false"
            d[KEY_NEW_INSTALL_APP_BLOCKED] = "true"
            d[KEY_UNINSTALL_PROTECTION] = "false"
            d["defaults_reset_v4"] = "true"
        }
        if (s[KEY_SEARCH_BLOCKING_YOUTUBE_ENABLED] == null) d[KEY_SEARCH_BLOCKING_YOUTUBE_ENABLED] = "false"
        d[KEY_REMEMBER_PROTECTION_ENABLED] = "true"
        setSettings(d)
        syncInstalledApps()
    }

    suspend fun createUnlockRequest(targetType: String, targetKey: String): UnlockRequest {
        val now = System.currentTimeMillis()
        val unlockAt = now + DELAYED_UNLOCK_HOURS * 3600_000L
        var created: UnlockRequest? = null
        update { s ->
            val r = UnlockRequest(
                id = s.nextRequestId,
                targetType = targetType,
                targetKey = targetKey,
                requestedAt = now,
                unlockAtTime = unlockAt,
                unlockDurationHours = DELAYED_UNLOCK_HOURS,
                status = "PENDING"
            )
            created = r
            s.copy(requests = s.requests + r, nextRequestId = s.nextRequestId + 1)
        }
        return created!!
    }

    suspend fun checkAndProcessUnlockRequests() {
        val now = System.currentTimeMillis()
        val anyDue = state.value.requests.any { it.status == "PENDING" && now >= it.unlockAtTime }
        if (!anyDue) return
        update { s ->
            var apps = s.apps
            var settings = s.settings
            var newApps = s.blockedNewApps
            for (req in s.requests.filter { it.status == "PENDING" && now >= it.unlockAtTime }) {
                when (req.targetType) {
                    "NEW_INSTALL_APP" -> newApps = newApps - req.targetKey
                    "APP_LOCK", "LOCKED_APP" ->
                        apps = apps.map { if (it.packageName == req.targetKey) it.copy(isAppLocked = false) else it }
                    "NEW_INSTALL_APP_BLOCK" -> settings = settings + (KEY_NEW_INSTALL_APP_BLOCKED to "false")
                    "CONTROL_CENTER_EDIT_LOCK", "CONTROL_CENTER_EDIT_LOCKED" ->
                        settings = settings + (KEY_CONTROL_CENTER_EDIT_LOCKED to "false")
                    "UNINSTALL_PROTECTION" -> settings = settings + (KEY_UNINSTALL_PROTECTION to "false")
                    "SEARCH_BLOCKING_YOUTUBE", "SEARCH_BLOCKING_YOUTUBE_ENABLED" ->
                        settings = settings + (KEY_SEARCH_BLOCKING_YOUTUBE_ENABLED to "false")
                    "REMEMBER_TARGET_DISABLE" ->
                        settings = settings + ("$KEY_REMEMBER_TARGET_ENABLED_PREFIX${req.targetKey}" to "false")
                    "REMEMBER_PROTECTION_MASTER" ->
                        settings = settings + (KEY_REMEMBER_PROTECTION_ENABLED to "true")
                    else -> {}
                }
            }
            s.copy(
                apps = apps,
                settings = settings,
                blockedNewApps = newApps,
                requests = s.requests.map {
                    if (it.status == "PENDING" && now >= it.unlockAtTime) it.copy(status = "COMPLETED") else it
                }
            )
        }
    }

    suspend fun deleteUnlockRequest(id: Int) {
        update { s -> s.copy(requests = s.requests.filter { it.id != id }) }
    }

    suspend fun setAppLocked(packageName: String, locked: Boolean) {
        if (packageName.isBlank()) return
        update { s ->
            val existing = s.apps.find { it.packageName == packageName }
            val apps = if (existing != null) {
                s.apps.map {
                    if (it.packageName == packageName)
                        it.copy(isAppLocked = locked, lockedAt = if (locked) System.currentTimeMillis() else it.lockedAt)
                    else it
                }
            } else if (locked) {
                s.apps + LockedApp(packageName, packageName, isAppLocked = true)
            } else s.apps
            val requests = if (locked) {
                s.requests.filter { !(it.targetKey == packageName && it.targetType == "APP_LOCK") }
            } else s.requests
            s.copy(apps = apps, requests = requests)
        }
    }

    suspend fun requestUnblockApp(packageName: String): UnlockRequest? {
        if (packageName.isBlank()) return null
        val existing = state.value.requests.find {
            it.status == "PENDING" && (it.targetType == "APP_LOCK" || it.targetType == "LOCKED_APP") && it.targetKey == packageName
        }
        return existing ?: createUnlockRequest("APP_LOCK", packageName)
    }

    suspend fun requestUnblockNewInstallApp(packageName: String) {
        val existing = state.value.requests.find {
            it.status == "PENDING" && it.targetType == "NEW_INSTALL_APP" && it.targetKey == packageName
        }
        if (existing == null) createUnlockRequest("NEW_INSTALL_APP", packageName)
    }

    suspend fun unblockNewInstallApp(packageName: String) = requestUnblockNewInstallApp(packageName)

    private fun scanInstalledProgramNames(): Set<String> {
        val keys = listOf(
            "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKLM\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKCU\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall"
        )
        val names = sortedSetOf<String>()
        for (key in keys) {
            try {
                val p = ProcessBuilder("reg", "query", key, "/s", "/v", "DisplayName")
                    .redirectErrorStream(true).start()
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val t = line.trim()
                        if (t.startsWith("DisplayName") && t.contains("REG_SZ")) {
                            val name = t.substringAfter("REG_SZ").trim()
                            if (name.isNotEmpty()) names.add(name)
                        }
                    }
                }
                p.waitFor()
            } catch (_: Exception) {}
        }
        return names
    }

    suspend fun syncInstalledApps(force: Boolean = false) {
        val found = withContext(Dispatchers.IO) { scanInstalledProgramNames() }
        if (found.isEmpty()) return
        update { s ->
            val known = s.apps.map { it.packageName }.toSet()
            val blockNew = s.settings[KEY_NEW_INSTALL_APP_BLOCKED] == "true"
            val added = found.filter {
                it !in known && !it.contains("FocusShield", ignoreCase = true) && !it.contains("Focus Shield", ignoreCase = true)
            }
            if (added.isEmpty()) {
                s.copy(firstSyncDone = true)
            } else {
                val treatAsNew = s.firstSyncDone && blockNew
                s.copy(
                    apps = s.apps + added.map { LockedApp(it, it, isAppLocked = treatAsNew) },
                    blockedNewApps = if (treatAsNew) s.blockedNewApps + added else s.blockedNewApps,
                    firstSyncDone = true
                )
            }
        }
    }

    suspend fun shiftPendingRequests(deltaMs: Long) {
        if (deltaMs <= 0) return
        update { s ->
            s.copy(requests = s.requests.map {
                if (it.status == "PENDING") it.copy(unlockAtTime = it.unlockAtTime + deltaMs) else it
            })
        }
    }

    fun ensureStateFile() {
        if (!file.exists()) {
            try { persist(state.value) } catch (_: Exception) {}
        }
    }

    companion object {
        @Volatile private var instance: AppRepository? = null
        fun getInstance(context: Any?): AppRepository = getInstance()
        fun getInstance(): AppRepository =
            instance ?: synchronized(this) { instance ?: AppRepository().also { instance = it } }

        const val DELAYED_UNLOCK_HOURS = 10
        const val KEY_UNLOCK_DELAY_HOURS = "unlock_delay_hours"
        const val KEY_CONTROL_CENTER_EDIT_LOCKED = "control_center_edit_locked"
        const val KEY_SEARCH_BLOCKING_YOUTUBE_ENABLED = "search_blocking_youtube_enabled"
        const val KEY_NEW_INSTALL_APP_BLOCKED = "new_install_app_blocked"
        const val KEY_UNINSTALL_PROTECTION = "uninstall_protection"
        const val KEY_REMEMBER_PROTECTION_ENABLED = "remember_protection_enabled"
        const val KEY_REMEMBER_TARGET_ENABLED_PREFIX = "remember_target_enabled_"
        const val KEY_SAVED_PROTECTION_TARGET = "saved_protection_target"
        const val KEY_PROTECTION_ENABLED = "protection_enabled"
    }
}
