// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import io.github.soloincode.savekey.desktop.data.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Setting SaveKey up in the browsers, and putting KeePassXC's set-up back. */
class BrowserHostsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val launcher = "/opt/save key/bin/SaveKey"

    @Suppress("UNCHECKED_CAST")
    private fun json(f: File) = Json.parse(f.readText()) as Map<String, Any?>

    @Test
    fun linuxSetsUpInstalledBrowsersAndPutsKeePassXcBack() {
        val home = tmp.newFolder("home")
        File(home, ".mozilla").mkdirs()
        val chrome = File(home, ".config/google-chrome/NativeMessagingHosts").apply { mkdirs() }
        val keepassxc = """{"name":"org.keepassxc.keepassxc_browser","path":"/usr/bin/keepassxc-proxy"}"""
        File(chrome, "org.keepassxc.keepassxc_browser.json").writeText(keepassxc)
        val dir = File(home, ".config/savekey/browser")
        val hosts = BrowserHosts(BrowserHosts.Os.LINUX, home, launcher, dir, { null })

        assertEquals(listOf("Firefox", "Google Chrome"), hosts.install().map { it.name })
        assertTrue(hosts.keptAside())
        val firefox = json(File(home, ".mozilla/native-messaging-hosts/org.keepassxc.keepassxc_browser.json"))
        assertEquals(listOf("keepassxc-browser@keepassxc.org"), firefox["allowed_extensions"])
        assertEquals("stdio", firefox["type"])
        val script = File(firefox["path"] as String)
        assertEquals(File(dir, "savekey-browser"), script)
        assertTrue(script.canExecute())
        assertTrue(script.readText().contains("unset _JPACKAGE_LAUNCHER\nexec '/opt/save key/bin/SaveKey' --browser-proxy \"\$@\""))
        val google = json(File(chrome, "org.keepassxc.keepassxc_browser.json"))
        assertEquals(BrowserHosts.CHROMIUM_EXTENSIONS, google["allowed_origins"])
        assertEquals(listOf("Firefox", "Google Chrome"), hosts.installed().map { it.name })
        // Browsers that aren't on this computer are left alone.
        assertFalse(File(home, ".config/chromium").exists())

        // Again (SaveKey starting): KeePassXC's copy is kept, not replaced by SaveKey's.
        hosts.install()
        hosts.uninstall()
        assertEquals(keepassxc, File(chrome, "org.keepassxc.keepassxc_browser.json").readText())
        assertFalse(File(home, ".mozilla/native-messaging-hosts/org.keepassxc.keepassxc_browser.json").exists())
        assertFalse(script.exists())
        assertFalse(hosts.keptAside())
        assertTrue(hosts.installed().isEmpty())
    }

    @Test
    fun inTheFlatpakBrowsersStartSaveKeyWithFlatpakRun() {
        val home = tmp.newFolder("home")
        File(home, ".config/chromium").mkdirs()
        // The sandbox's own config folder is not where the browsers look.
        val sandboxConfig = File(home, ".var/app/io.github.soloincode.SaveKey/config")
        val env = mapOf("XDG_CONFIG_HOME" to sandboxConfig.path)
        val dir = File(sandboxConfig, "savekey/browser")
        val hosts = BrowserHosts(BrowserHosts.Os.LINUX, home, "/app/lib/savekey/bin/SaveKey", dir, env::get, flatpakId = "io.github.soloincode.SaveKey")
        assertEquals(listOf("Chromium"), hosts.install().map { it.name })
        val manifest = json(File(home, ".config/chromium/NativeMessagingHosts/org.keepassxc.keepassxc_browser.json"))
        val script = File(manifest["path"] as String)
        assertEquals(File(dir, "savekey-browser"), script)
        assertTrue(script.readText().contains("exec flatpak run --command=savekey io.github.soloincode.SaveKey --browser-proxy \"\$@\""))
    }

    @Test
    fun macUsesApplicationSupport() {
        val home = tmp.newFolder("home")
        File(home, "Library/Application Support/Microsoft Edge").mkdirs()
        val hosts = BrowserHosts(BrowserHosts.Os.MAC, home, "/Applications/SaveKey.app/Contents/MacOS/SaveKey", File(home, "sk"), { null })
        assertEquals(listOf("Microsoft Edge"), hosts.install().map { it.name })
        assertTrue(File(home, "Library/Application Support/Microsoft Edge/NativeMessagingHosts/org.keepassxc.keepassxc_browser.json").isFile)
    }

    private class FakeRegistry : BrowserHosts.Registry {
        val values = mutableMapOf<String, String>()
        override fun read(key: String) = values[key]
        override fun write(key: String, value: String): Boolean { values[key] = value; return true }
        override fun delete(key: String) = values.remove(key) != null
    }

    @Test
    fun windowsUsesTheRegistry() {
        val home = tmp.newFolder("home")
        val local = File(home, "AppData/Local").apply { File(this, "Google/Chrome").mkdirs(); File(this, "Microsoft/Edge").mkdirs() }
        val roaming = File(home, "AppData/Roaming")
        val env = mapOf("LOCALAPPDATA" to local.path, "APPDATA" to roaming.path)
        val registry = FakeRegistry()
        val chromeKey = "HKCU\\Software\\Google\\Chrome\\NativeMessagingHosts\\org.keepassxc.keepassxc_browser"
        val edgeKey = "HKCU\\Software\\Microsoft\\Edge\\NativeMessagingHosts\\org.keepassxc.keepassxc_browser"
        val keepassxc = File(tmp.newFolder("kpxc"), "org.keepassxc.keepassxc_browser_chrome.json").apply { writeText("{}") }
        registry.values[chromeKey] = keepassxc.path
        val dir = File(local, "SaveKey/browser")
        val hosts = BrowserHosts(BrowserHosts.Os.WINDOWS, home, "C:\\Program Files\\SaveKey\\SaveKey.exe", dir, env::get, registry)

        assertEquals(listOf("Google Chrome", "Microsoft Edge"), hosts.install().map { it.name })
        val manifest = File(registry.values.getValue(chromeKey))
        assertEquals(dir, manifest.parentFile)
        val script = File(json(manifest)["path"] as String)
        assertEquals("@echo off\r\nset _JPACKAGE_LAUNCHER=\r\n\"C:\\Program Files\\SaveKey\\SaveKey.exe\" --browser-proxy %*\r\n", script.readText())
        assertTrue(registry.values.getValue(edgeKey).startsWith(dir.path))

        hosts.uninstall()
        assertEquals(keepassxc.path, registry.values[chromeKey])
        assertNull(registry.values[edgeKey])
        assertFalse(manifest.exists())
    }

    @Test
    fun withoutItsPackageNothingIsSetUp() {
        val home = tmp.newFolder("home")
        File(home, ".mozilla").mkdirs()
        val hosts = BrowserHosts(BrowserHosts.Os.LINUX, home, null, File(home, "sk"), { null })
        assertFalse(hosts.canInstall)
        assertTrue(hosts.install().isEmpty())
        assertFalse(File(home, ".mozilla/native-messaging-hosts").exists())
    }
}
