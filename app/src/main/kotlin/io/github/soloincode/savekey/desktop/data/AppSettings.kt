// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.KPEntry
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.Properties

/**
 * SaveKey's settings, with the iPhone and Android apps' defaults. Screens read them as Compose
 * state, so a change shows at once. Kept in settings.properties next to the database list (no
 * secrets in it).
 */
class AppSettings(private val dir: File = AppDirs.config) {
    enum class Appearance { SYSTEM, LIGHT, DARK }

    enum class EntrySort { TITLE, MODIFIED, CREATED, USERNAME }

    /** Links and buttons: SaveKey's blue, or the logo's orange. */
    enum class Colours { BLUE, ORANGE }

    companion object {
        /** Clipboard timeouts offered, in seconds; 0 = never. */
        val clipboardTimeouts = listOf(10, 30, 60, 120, 300, 0)

        /** Lock timeouts offered, in seconds; 0 = immediately, -1 = never. */
        val lockTimeouts = listOf(0, 30, 60, 300, 900, 3600, -1)

        /** The languages SaveKey is translated into: the iPhone app's, plus Norwegian Bokmål and Nynorsk. */
        val languages = listOf("en", "de", "es", "fr", "it", "nb", "nn", "pt-BR", "pt-PT")

        /** "Deutsch", "Português (Brasil)": each language in its own words. */
        fun languageName(tag: String): String {
            val locale = Locale.forLanguageTag(tag)
            return locale.getDisplayName(locale).replaceFirstChar { it.uppercase(locale) }
        }
    }

    private val file = File(dir, "settings.properties")

    /** The generator's last settings, kept in the same folder. */
    val generator = GeneratorSettings(dir)

    var clipboardTimeout by mutableIntStateOf(60)
        private set
    var clearClipboardOnLock by mutableStateOf(true)
        private set
    var lockTimeout by mutableIntStateOf(60)
        private set
    var rememberKeyFiles by mutableStateOf(true)
        private set
    var showPasswordsByDefault by mutableStateOf(false)
        private set
    var appearance by mutableStateOf(Appearance.SYSTEM)
        private set
    var showRecycleBin by mutableStateOf(true)
        private set
    var entrySort by mutableStateOf(EntrySort.TITLE)
        private set

    var colours by mutableStateOf(Colours.BLUE)
        private set

    /** Quick unlock starts by itself on the unlock screen, as on iPhone and Android. */
    var autoPromptQuickUnlock by mutableStateOf(true)
        private set

    /** Website logos instead of the standard icon; off by default, as on iPhone (it contacts the sites). */
    var showWebsiteIcons by mutableStateOf(false)
        private set

    /** Browser integration with the KeePassXC-Browser extension; off by default. */
    var browserIntegration by mutableStateOf(false)
        private set

    /** The chosen language, or null to follow the computer's. */
    var language by mutableStateOf<String?>(null)
        private set

    init {
        load()
    }

    fun changeClipboardTimeout(v: Int) { clipboardTimeout = v; persist() }
    fun changeClearClipboardOnLock(v: Boolean) { clearClipboardOnLock = v; persist() }
    fun changeLockTimeout(v: Int) { lockTimeout = v; persist() }
    fun changeRememberKeyFiles(v: Boolean) { rememberKeyFiles = v; persist() }
    fun changeShowPasswordsByDefault(v: Boolean) { showPasswordsByDefault = v; persist() }
    fun changeAppearance(v: Appearance) { appearance = v; persist() }
    fun changeShowRecycleBin(v: Boolean) { showRecycleBin = v; persist() }
    fun changeEntrySort(v: EntrySort) { entrySort = v; persist() }
    fun changeShowWebsiteIcons(v: Boolean) { showWebsiteIcons = v; persist() }
    fun changeAutoPromptQuickUnlock(v: Boolean) { autoPromptQuickUnlock = v; persist() }
    fun changeColours(v: Colours) { colours = v; persist() }
    fun changeBrowserIntegration(v: Boolean) { browserIntegration = v; persist() }
    fun changeLanguage(v: String?) { language = v?.takeIf { it in languages }; persist() }

    /** Entries in the chosen order; untitled entries last when sorting by title, as on iPhone. */
    fun sort(entries: List<KPEntry>): List<KPEntry> = when (entrySort) {
        EntrySort.TITLE -> entries.sortedWith(compareBy<KPEntry> { it.title.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        EntrySort.MODIFIED -> entries.sortedByDescending { it.times.lastModification }
        EntrySort.CREATED -> entries.sortedByDescending { it.times.creation }
        EntrySort.USERNAME -> entries.sortedWith(compareBy<KPEntry> { it.userName.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.userName })
    }

    private fun load() {
        if (!file.isFile) return
        val p = Properties()
        try {
            file.reader(Charsets.UTF_8).use { p.load(it) }
        } catch (_: IOException) {
            return
        }
        fun int(key: String, offered: List<Int>, default: Int) = p.getProperty(key)?.toIntOrNull()?.takeIf { it in offered } ?: default
        fun bool(key: String, default: Boolean) = p.getProperty(key)?.toBooleanStrictOrNull() ?: default
        clipboardTimeout = int("clipboardTimeout", clipboardTimeouts, 60)
        clearClipboardOnLock = bool("clearClipboardOnLock", true)
        lockTimeout = int("lockTimeout", lockTimeouts, 60)
        rememberKeyFiles = bool("rememberKeyFiles", true)
        showPasswordsByDefault = bool("showPasswords", false)
        appearance = Appearance.entries.firstOrNull { it.name == p.getProperty("appearance") } ?: Appearance.SYSTEM
        showRecycleBin = bool("showRecycleBin", true)
        entrySort = EntrySort.entries.firstOrNull { it.name == p.getProperty("entrySort") } ?: EntrySort.TITLE
        showWebsiteIcons = bool("showWebsiteIcons", false)
        autoPromptQuickUnlock = bool("autoPromptQuickUnlock", true)
        colours = Colours.entries.firstOrNull { it.name == p.getProperty("colours") } ?: Colours.BLUE
        browserIntegration = bool("browserIntegration", false)
        language = p.getProperty("language")?.takeIf { it in languages }
    }

    private fun persist() {
        val p = Properties()
        p.setProperty("clipboardTimeout", clipboardTimeout.toString())
        p.setProperty("clearClipboardOnLock", clearClipboardOnLock.toString())
        p.setProperty("lockTimeout", lockTimeout.toString())
        p.setProperty("rememberKeyFiles", rememberKeyFiles.toString())
        p.setProperty("showPasswords", showPasswordsByDefault.toString())
        p.setProperty("appearance", appearance.name)
        p.setProperty("showRecycleBin", showRecycleBin.toString())
        p.setProperty("entrySort", entrySort.name)
        p.setProperty("showWebsiteIcons", showWebsiteIcons.toString())
        p.setProperty("autoPromptQuickUnlock", autoPromptQuickUnlock.toString())
        p.setProperty("colours", colours.name)
        p.setProperty("browserIntegration", browserIntegration.toString())
        language?.let { p.setProperty("language", it) }
        try {
            dir.mkdirs()
            val tmp = File(dir, "settings.properties.tmp")
            tmp.writer(Charsets.UTF_8).use { p.store(it, "SaveKey settings") }
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: IOException) {
            // The change still applies until SaveKey is closed.
        }
    }
}
