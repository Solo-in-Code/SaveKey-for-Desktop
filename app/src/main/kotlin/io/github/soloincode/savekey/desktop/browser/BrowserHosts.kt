// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import io.github.soloincode.savekey.desktop.data.Json
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Tells the browsers where SaveKey's relay is: a native-messaging manifest named
 * [BrowserChannel.HOST_NAME] for each browser on this computer (on Windows, a registry value
 * pointing to it). The manifest starts a small script that runs `SaveKey --browser-proxy`.
 *
 * The extension only knows KeePassXC's name, so a manifest KeePassXC put there is kept aside while
 * SaveKey's is in place, and put back when browser integration is turned off.
 */
class BrowserHosts(
    private val os: Os,
    private val home: File,
    /** SaveKey's own launcher, or null when SaveKey isn't run from its package (then nothing can be set up). */
    private val launcher: String?,
    /** SaveKey's folder for the scripts, manifests (Windows) and kept-aside manifests. */
    private val dir: File,
    private val env: (String) -> String? = System::getenv,
    private val registry: Registry = Registry.Windows,
    /** SaveKey's Flatpak ID when it runs as a Flatpak: the browsers, outside, start it with `flatpak run`. */
    private val flatpakId: String? = null,
) {
    enum class Os { LINUX, MAC, WINDOWS }

    /** A browser family: where its manifest goes, and whether it is on this computer. */
    data class Browser(val name: String, val firefox: Boolean, val folders: List<File>, val manifest: File?, val registryKey: String?) {
        /** True if the browser's own folder exists: it is used on this computer. */
        val present: Boolean get() = folders.any(File::isDirectory)

        val slug: String get() = name.lowercase().replace(Regex("[^a-z]+"), "-").trim('-')
    }

    /** The registry, on Windows; tests use a map. */
    interface Registry {
        fun read(key: String): String?
        fun write(key: String, value: String): Boolean
        fun delete(key: String): Boolean

        object Windows : Registry {
            private fun reg(vararg args: String): Pair<Int, String>? = try {
                val p = ProcessBuilder(listOf("reg") + args).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText()
                if (!p.waitFor(10, TimeUnit.SECONDS)) { p.destroy(); null } else p.exitValue() to out
            } catch (_: IOException) {
                null
            }

            override fun read(key: String): String? {
                val (code, out) = reg("query", key, "/ve") ?: return null
                if (code != 0) return null
                // "    (Default)    REG_SZ    C:\path\file.json"
                return out.lines().firstOrNull { "REG_SZ" in it }?.substringAfter("REG_SZ")?.trim()?.takeIf { it.isNotEmpty() }
            }

            override fun write(key: String, value: String) = reg("add", key, "/ve", "/t", "REG_SZ", "/d", value, "/f")?.first == 0
            override fun delete(key: String) = reg("delete", key, "/f")?.first == 0
        }
    }

    val browsers: List<Browser> = when (os) {
        Os.LINUX -> {
            // In the Flatpak, XDG_CONFIG_HOME is SaveKey's own folder; the browsers use the computer's.
            val config = File(
                (if (flatpakId != null) env("HOST_XDG_CONFIG_HOME") else env("XDG_CONFIG_HOME"))?.takeIf { it.isNotBlank() }
                    ?: File(home, ".config").path,
            )
            fun chromium(name: String, folder: String) =
                File(config, folder).let { Browser(name, false, listOf(it), File(it, "NativeMessagingHosts/$HOST.json"), null) }
            listOf(
                File(home, ".mozilla").let { Browser("Firefox", true, listOf(it), File(it, "native-messaging-hosts/$HOST.json"), null) },
                File(home, ".librewolf").let { Browser("LibreWolf", true, listOf(it), File(it, "native-messaging-hosts/$HOST.json"), null) },
                chromium("Google Chrome", "google-chrome"),
                chromium("Chromium", "chromium"),
                chromium("Brave", "BraveSoftware/Brave-Browser"),
                chromium("Microsoft Edge", "microsoft-edge"),
                chromium("Vivaldi", "vivaldi"),
            )
        }
        Os.MAC -> {
            val support = File(home, "Library/Application Support")
            fun browser(name: String, folder: String, firefox: Boolean = false) =
                File(support, folder).let { Browser(name, firefox, listOf(it), File(it, "NativeMessagingHosts/$HOST.json"), null) }
            listOf(
                browser("Firefox", "Mozilla", firefox = true),
                browser("Google Chrome", "Google/Chrome"),
                browser("Chromium", "Chromium"),
                browser("Brave", "BraveSoftware/Brave-Browser"),
                browser("Microsoft Edge", "Microsoft Edge"),
                browser("Vivaldi", "Vivaldi"),
            )
        }
        Os.WINDOWS -> {
            val local = File(env("LOCALAPPDATA") ?: File(home, "AppData/Local").path)
            val roaming = File(env("APPDATA") ?: File(home, "AppData/Roaming").path)
            fun key(path: String) = "HKCU\\Software\\$path\\NativeMessagingHosts\\$HOST"
            listOf(
                Browser("Firefox", true, listOf(File(roaming, "Mozilla/Firefox")), null, key("Mozilla")),
                // Brave and Vivaldi read Chrome's key.
                Browser("Google Chrome", false, listOf(File(local, "Google/Chrome"), File(local, "BraveSoftware"), File(local, "Vivaldi")), null, key("Google\\Chrome")),
                Browser("Chromium", false, listOf(File(local, "Chromium")), null, key("Chromium")),
                Browser("Microsoft Edge", false, listOf(File(local, "Microsoft/Edge")), null, key("Microsoft\\Edge")),
            )
        }
    }

    /** False when SaveKey isn't run from its package, so the browsers would have nothing to start. */
    val canInstall: Boolean get() = launcher != null

    /** The browsers SaveKey is set up in. */
    fun installed(): List<Browser> = browsers.filter(::isOurs)

    /** True if KeePassXC's own manifest is kept aside (so KeePassXC's browser connection is off). */
    fun keptAside(): Boolean = browsers.any { backup(it).isFile }

    /** Sets SaveKey up in every browser on this computer. Returns the browsers it was set up in. */
    fun install(): List<Browser> {
        val launcher = launcher ?: return emptyList()
        dir.mkdirs()
        val script = writeScript(launcher, viaFlatpak = flatpakId != null) ?: return emptyList()
        return browsers.filter { it.present }.filter { b ->
            try {
                when {
                    b.manifest != null -> {
                        if (b.manifest.isFile && !isOurs(b)) b.manifest.copyTo(backup(b).also { it.parentFile.mkdirs() }, overwrite = true)
                        b.manifest.parentFile.mkdirs()
                        b.manifest.writeText(manifest(b, script))
                        true
                    }
                    else -> {
                        val file = File(dir, "${HOST}_${b.slug}.json")
                        file.writeText(manifest(b, script))
                        val current = registry.read(b.registryKey!!)
                        if (current != null && current != file.path) backup(b).also { it.parentFile.mkdirs() }.writeText(current)
                        registry.write(b.registryKey, file.path)
                    }
                }
            } catch (_: IOException) {
                false
            }
        }
    }

    /** Removes SaveKey from the browsers, and puts back what KeePassXC had there. */
    fun uninstall() {
        for (b in browsers) {
            try {
                val kept = backup(b)
                if (b.manifest != null) {
                    if (isOurs(b)) {
                        if (kept.isFile) kept.copyTo(b.manifest, overwrite = true) else b.manifest.delete()
                    }
                } else {
                    val current = registry.read(b.registryKey!!)
                    if (current != null && current.startsWith(dir.path)) {
                        if (kept.isFile) registry.write(b.registryKey, kept.readText().trim()) else registry.delete(b.registryKey)
                    }
                }
                kept.delete()
            } catch (_: IOException) {
            }
        }
        File(dir, scriptName).delete()
        File(dir, "kept-aside").delete()
        dir.listFiles { f -> f.name.startsWith(HOST) && f.name.endsWith(".json") }?.forEach(File::delete)
    }

    private fun isOurs(b: Browser): Boolean = try {
        val file = b.manifest ?: registry.read(b.registryKey!!)?.let(::File)
        file != null && file.isFile && MARKER in file.readText()
    } catch (_: IOException) {
        false
    }

    private fun backup(b: Browser) = File(dir, "kept-aside/${b.slug}.json")

    val scriptName get() = if (os == Os.WINDOWS) "savekey-browser.bat" else "savekey-browser"

    /**
     * The script the browsers start: `SaveKey --browser-proxy`, with the browser's arguments; for
     * the Flatpak, `flatpak run` starts it in its sandbox (which shares the socket's folder).
     */
    fun writeScript(launcher: String, viaFlatpak: Boolean = false): File? = try {
        val f = File(dir, scriptName)
        // A browser started from SaveKey (a link in it) inherits jpackage's _JPACKAGE_LAUNCHER, which
        // makes SaveKey's launcher pass its arguments to Java; the scripts clear it first.
        if (os == Os.WINDOWS) {
            f.writeText("@echo off\r\nset _JPACKAGE_LAUNCHER=\r\n\"$launcher\" --browser-proxy %*\r\n")
        } else {
            val run = if (viaFlatpak) "flatpak run --command=savekey $flatpakId" else "'${launcher.replace("'", "'\\''")}'"
            f.writeText("#!/bin/sh\n# $MARKER\nunset _JPACKAGE_LAUNCHER\nexec $run --browser-proxy \"\$@\"\n")
            f.setExecutable(true, true)
        }
        f
    } catch (_: IOException) {
        null
    }

    private fun manifest(b: Browser, script: File): String {
        val m = linkedMapOf<String, Any?>(
            "name" to HOST,
            "description" to MARKER,
            "path" to script.path,
            "type" to "stdio",
        )
        if (b.firefox) m["allowed_extensions"] = listOf(FIREFOX_EXTENSION) else m["allowed_origins"] = CHROMIUM_EXTENSIONS
        return Json.write(m) + "\n"
    }

    companion object {
        private const val HOST = BrowserChannel.HOST_NAME
        const val MARKER = "SaveKey: fills passwords with the KeePassXC-Browser extension"
        const val FIREFOX_EXTENSION = "keepassxc-browser@keepassxc.org"

        /** The extension in the Chrome Web Store and in Microsoft Edge Add-ons. */
        val CHROMIUM_EXTENSIONS = listOf(
            "chrome-extension://oboonakemofpalcgghocfoadofidjkkk/",
            "chrome-extension://pdffhmdngciaglkoonimfcmckehcpafo/",
        )

        fun forThisComputer(dir: File): BrowserHosts {
            val name = System.getProperty("os.name").lowercase()
            val os = when {
                name.startsWith("windows") -> Os.WINDOWS
                name.startsWith("mac") -> Os.MAC
                else -> Os.LINUX
            }
            // jpackage's launchers set this to their own path.
            val launcher = System.getProperty("jpackage.app-path")?.takeIf { File(it).isFile }
            val flatpak = System.getenv("FLATPAK_ID")?.takeIf { it.isNotBlank() && File("/.flatpak-info").isFile }
            return BrowserHosts(os, File(System.getProperty("user.home")), launcher, dir, flatpakId = flatpak)
        }
    }
}
