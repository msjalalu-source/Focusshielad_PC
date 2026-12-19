package com.example.enforce

import com.example.data.AppRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

internal object Sys {
    fun run(vararg args: String): Int = try {
        ProcessBuilder(*args)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
            .waitFor()
    } catch (_: Exception) {
        -1
    }

    fun cmd(line: String): Int = run("cmd.exe", "/c", line)
}

object RememberTargets {
    data class Target(
        val id: String,
        val title: String,
        val description: String,
        val regKey: String,
        val valueName: String,
        val data: Int = 1
    )

    private const val SYSTEM_POLICY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Policies\\System"
    private const val EXPLORER_POLICY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Policies\\Explorer"
    private const val CMD_POLICY = "HKCU\\Software\\Policies\\Microsoft\\Windows\\System"

    val all = listOf(
        Target("task_manager", "Task Manager", "Stops Task Manager from opening, so Focus Shield cannot be ended from there", SYSTEM_POLICY, "DisableTaskMgr"),
        Target("registry_editor", "Registry Editor", "Blocks Registry Editor, which can be used to remove protections", SYSTEM_POLICY, "DisableRegistryTools"),
        Target("control_panel", "Settings and Control Panel", "Blocks Windows Settings and Control Panel (Apps list and uninstall)", EXPLORER_POLICY, "NoControlPanel"),
        Target("command_prompt", "Command Prompt", "Blocks Command Prompt (PowerShell is not blocked)", CMD_POLICY, "DisableCMD", 2),
        Target("run_dialog", "Run Dialog (Win+R)", "Blocks the Run box used to open tools quickly", EXPLORER_POLICY, "NoRun")
    )

    fun apply(t: Target) {
        Sys.run("reg", "add", t.regKey, "/v", t.valueName, "/t", "REG_DWORD", "/d", t.data.toString(), "/f")
    }

    fun remove(t: Target) {
        Sys.run("reg", "delete", t.regKey, "/v", t.valueName, "/f")
    }
}

object Hardening {
    private const val UNINSTALL_ROOT = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall"
    private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"

    fun exe(): String? {
        val c = ProcessHandle.current().info().command().orElse(null) ?: return null
        return if (c.lowercase().endsWith("focusshield.exe")) c else null
    }

    private fun user(): String = System.getProperty("user.name") ?: ""

    private fun findOwnUninstallKey(): String? {
        return try {
            val p = ProcessBuilder("reg", "query", UNINSTALL_ROOT, "/s", "/v", "DisplayName")
                .redirectErrorStream(true).start()
            var currentKey: String? = null
            var found: String? = null
            p.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.startsWith("HKEY_")) {
                        currentKey = line.trim()
                    } else {
                        val t = line.trim()
                        if (t.startsWith("DisplayName") && t.contains("REG_SZ")) {
                            val name = t.substringAfter("REG_SZ").trim()
                            if (name.equals("FocusShield", ignoreCase = true) || name.equals("Focus Shield", ignoreCase = true)) {
                                found = currentKey
                            }
                        }
                    }
                }
            }
            p.waitFor()
            found
        } catch (_: Exception) {
            null
        }
    }

    fun ensureAutoStart() {
        val e = exe() ?: return
        Sys.cmd("reg add \"$RUN_KEY\" /v FocusShield /t REG_SZ /d \"\\\"$e\\\" --tray\" /f")
    }

    fun applyUninstallProtection(full: Boolean) {
        val e = exe() ?: return
        val key = findOwnUninstallKey()
        if (key != null) {
            Sys.run("reg", "add", key, "/v", "NoRemove", "/t", "REG_DWORD", "/d", "1", "/f")
            Sys.run("reg", "add", key, "/v", "NoModify", "/t", "REG_DWORD", "/d", "1", "/f")
            Sys.run("reg", "add", key, "/v", "SystemComponent", "/t", "REG_DWORD", "/d", "1", "/f")
        }
        Sys.cmd("schtasks /create /tn FocusShieldGuard /tr \"\\\"$e\\\" --tray\" /sc minute /mo 1 /f")
        if (full) {
            val dir = File(e).parentFile?.path
            if (dir != null) {
                Sys.run("icacls", dir, "/deny", "${user()}:(DE,DC)", "/T", "/C", "/Q")
            }
        }
    }

    fun removeUninstallProtection() {
        val e = exe() ?: return
        val dir = File(e).parentFile?.path
        if (dir != null) {
            Sys.run("icacls", dir, "/remove:d", user(), "/T", "/C", "/Q")
        }
        val key = findOwnUninstallKey()
        if (key != null) {
            Sys.run("reg", "delete", key, "/v", "NoRemove", "/f")
            Sys.run("reg", "delete", key, "/v", "NoModify", "/f")
            Sys.run("reg", "delete", key, "/v", "SystemComponent", "/f")
        }
        Sys.cmd("schtasks /delete /tn FocusShieldGuard /f")
    }
}

object ProgramPaths {

    private fun sane(folder: String): Boolean {
        val f = folder.lowercase().trimEnd('\\', '/')
        if (f.length < 8) return false
        if (f.startsWith("c:\\windows")) return false
        if (f == "c:\\program files" || f == "c:\\program files (x86)" || f == "c:\\programdata") return false
        return true
    }

    private fun folderOf(location: String, icon: String): String? {
        val loc = location.trim().trim('"').trimEnd('\\', '/')
        if (loc.isNotEmpty() && sane(loc)) return loc
        var ic = icon.trim()
        ic = if (ic.startsWith("\"")) ic.substring(1).substringBefore("\"") else ic.substringBefore(",")
        val idx = ic.lastIndexOf('\\')
        if (idx <= 0) return null
        val dir = ic.substring(0, idx)
        return if (sane(dir)) dir else null
    }

    fun scan(): Map<String, String> {
        val keys = listOf(
            "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKLM\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
            "HKCU\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall"
        )
        val result = HashMap<String, String>()
        for (key in keys) {
            try {
                val p = ProcessBuilder("reg", "query", key, "/s").redirectErrorStream(true).start()
                var name = ""
                var loc = ""
                var icon = ""
                fun flush() {
                    if (name.isNotBlank() &&
                        !name.contains("FocusShield", ignoreCase = true) &&
                        !name.contains("Focus Shield", ignoreCase = true)
                    ) {
                        val folder = folderOf(loc, icon)
                        if (folder != null) result.putIfAbsent(name, folder)
                    }
                    name = ""
                    loc = ""
                    icon = ""
                }
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.startsWith("HKEY_")) {
                            flush()
                            continue
                        }
                        val parts = line.trim().split("    ", limit = 3)
                        if (parts.size < 3) continue
                        val v = parts[2].trim()
                        when (parts[0].trim()) {
                            "DisplayName" -> name = v
                            "InstallLocation" -> loc = v
                            "DisplayIcon" -> icon = v
                        }
                    }
                }
                flush()
                p.waitFor()
            } catch (_: Exception) {
            }
        }
        return result
    }
}

class Enforcer(private val repo: AppRepository, private val scope: CoroutineScope) {

    fun start() {
        scope.launch(Dispatchers.IO) {
            Hardening.ensureAutoStart()
            var paths = ProgramPaths.scan()
            var lastWall = System.currentTimeMillis()
            var lastMono = System.nanoTime() / 1_000_000
            var lastScan = lastMono
            var lastProtect = 0L
            while (isActive) {
                try {
                    val wall = System.currentTimeMillis()
                    val mono = System.nanoTime() / 1_000_000
                    val jump = (wall - lastWall) - (mono - lastMono)
                    if (jump > 120_000L) repo.shiftPendingRequests(jump)
                    lastWall = wall
                    lastMono = mono

                    if (mono - lastScan >= 30_000L) {
                        lastScan = mono
                        repo.syncInstalledApps()
                        val fresh = ProgramPaths.scan()
                        if (fresh.isNotEmpty()) paths = fresh
                    }

                    repo.checkAndProcessUnlockRequests()
                    repo.ensureStateFile()

                    if (mono - lastProtect >= 20_000L) {
                        lastProtect = mono
                        syncProtections()
                    }

                    val locked = repo.getAllAppsList().filter { it.isAppLocked }
                    if (locked.isNotEmpty() && paths.isNotEmpty()) {
                        killLocked(locked.map { it.packageName }, paths)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                delay(1500)
            }
        }
    }

    private suspend fun syncProtections() {
        for (t in RememberTargets.all) {
            val s = repo.getSettingDirect("${AppRepository.KEY_REMEMBER_TARGET_ENABLED_PREFIX}${t.id}")
            if (s == "true") RememberTargets.apply(t)
            else if (s == "false") RememberTargets.remove(t)
        }
        val wanted = repo.getSettingDirect(AppRepository.KEY_UNINSTALL_PROTECTION) == "true"
        val applied = repo.getSettingDirect("up_applied") == "true"
        if (wanted) {
            Hardening.applyUninstallProtection(full = !applied)
            if (!applied) repo.setSetting("up_applied", "true")
        } else if (applied) {
            Hardening.removeUninstallProtection()
            repo.setSetting("up_applied", "false")
        }
    }

    private fun killLocked(names: List<String>, paths: Map<String, String>) {
        val folders = names.mapNotNull { paths[it] }.map { it.lowercase().trimEnd('\\') + "\\" }
        if (folders.isEmpty()) return
        val self = ProcessHandle.current().pid()
        val iter = ProcessHandle.allProcesses().iterator()
        while (iter.hasNext()) {
            val ph = iter.next()
            if (ph.pid() == self) continue
            val cmd = ph.info().command().orElse(null) ?: continue
            val c = cmd.lowercase()
            if (folders.any { c.startsWith(it) }) {
                try {
                    ph.destroyForcibly()
                } catch (_: Exception) {
                }
            }
        }
    }
}
