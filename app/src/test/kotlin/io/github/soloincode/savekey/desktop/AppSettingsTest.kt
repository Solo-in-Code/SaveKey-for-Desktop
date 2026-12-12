// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AppSettings.Appearance
import io.github.soloincode.savekey.desktop.data.AppSettings.EntrySort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppSettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun theIphoneDefaults() {
        val s = AppSettings(tmp.newFolder())
        assertEquals(60, s.clipboardTimeout)
        assertTrue(s.clearClipboardOnLock)
        assertEquals(60, s.lockTimeout)
        assertTrue(s.rememberKeyFiles)
        assertFalse(s.showPasswordsByDefault)
        assertEquals(Appearance.SYSTEM, s.appearance)
        assertTrue(s.showRecycleBin)
        assertEquals(EntrySort.TITLE, s.entrySort)
        assertNull(s.language)
    }

    @Test
    fun keptForNextTime() {
        val dir = tmp.newFolder()
        AppSettings(dir).apply {
            changeClipboardTimeout(10)
            changeClearClipboardOnLock(false)
            changeLockTimeout(-1)
            changeRememberKeyFiles(false)
            changeShowPasswordsByDefault(true)
            changeAppearance(Appearance.DARK)
            changeShowRecycleBin(false)
            changeEntrySort(EntrySort.USERNAME)
            changeLanguage("nn")
        }
        val s = AppSettings(dir)
        assertEquals(10, s.clipboardTimeout)
        assertFalse(s.clearClipboardOnLock)
        assertEquals(-1, s.lockTimeout)
        assertFalse(s.rememberKeyFiles)
        assertTrue(s.showPasswordsByDefault)
        assertEquals(Appearance.DARK, s.appearance)
        assertFalse(s.showRecycleBin)
        assertEquals(EntrySort.USERNAME, s.entrySort)
        assertEquals("nn", s.language)
        assertFalse("no temporary file is left", File(dir, "settings.properties.tmp").exists())
    }

    @Test
    fun valuesNotOfferedAreIgnored() {
        val dir = tmp.newFolder()
        File(dir, "settings.properties").writeText(
            "clipboardTimeout=7\nlockTimeout=abc\nappearance=PURPLE\nlanguage=xx\nshowRecycleBin=maybe\n")
        val s = AppSettings(dir)
        assertEquals(60, s.clipboardTimeout)
        assertEquals(60, s.lockTimeout)
        assertEquals(Appearance.SYSTEM, s.appearance)
        assertNull(s.language)
        assertTrue(s.showRecycleBin)
    }

    @Test
    fun sortOrders() {
        val db = Database.create("Home")
        val a = db.createEntry(db.root).apply { title = "beta"; userName = "zed" }
        val b = db.createEntry(db.root).apply { title = "Alpha"; userName = "" }
        val c = db.createEntry(db.root).apply { title = ""; userName = "amy" }
        val s = AppSettings(tmp.newFolder())
        assertEquals("untitled last", listOf(b, a, c), s.sort(listOf(a, b, c)))
        s.changeEntrySort(EntrySort.USERNAME)
        assertEquals("no username last", listOf(c, a, b), s.sort(listOf(a, b, c)))
    }

    @Test
    fun languagesAreNamedInTheirOwnWords() {
        assertEquals("Deutsch", AppSettings.languageName("de"))
        assertEquals("Português (Brasil)", AppSettings.languageName("pt-BR"))
        assertEquals("Norsk nynorsk", AppSettings.languageName("nn"))
    }
}
