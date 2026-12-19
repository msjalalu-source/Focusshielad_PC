package com.example.enforce

import com.example.data.AppRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
            ensureAutoStart()
            var paths = ProgramPaths.scan()
            var lastWall = System.currentTimeMillis()
            var lastMono = System.nanoTime() / 1_000_000
            var lastScan = lastMono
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

    private fun ensureAutoStart() {
        try {
            val exe = ProcessHandle.current().info().command().orElse(null) ?: return
            if (!exe.lowercase().endsWith("focusshield.exe")) return
            ProcessBuilder(
                "reg", "add", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run",
                "/v", "FocusShield", "/t", "REG_SZ", "/d", "\"$exe\"", "/f"
            ).redirectErrorStream(true).start().waitFor()
        } catch (_: Exception) {
        }
    }
}
