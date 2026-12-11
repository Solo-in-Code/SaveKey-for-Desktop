// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.file_unreachable
import io.github.soloincode.savekey.desktop.resources.remove_from_list_text
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The app shows the language of the computer, with the iPhone app's words. */
class TranslationsTest {
    private val original = Locale.getDefault()

    @After
    fun restore() = Locale.setDefault(original)

    private fun text(locale: Locale, block: suspend () -> String): String {
        Locale.setDefault(locale)
        return runBlocking { block() }
    }

    @Test
    fun followsTheSystemLanguage() {
        assertEquals("Cancel", text(Locale.ENGLISH) { getString(Res.string.cancel) })
        assertEquals("Abbrechen", text(Locale.GERMAN) { getString(Res.string.cancel) })
        assertEquals("Annuler", text(Locale.FRENCH) { getString(Res.string.cancel) })
        assertEquals("Avbryt", text(Locale.forLanguageTag("nb-NO")) { getString(Res.string.cancel) })
    }

    @Test
    fun brazilAndPortugalHaveTheirOwnPortuguese() {
        assertTrue(text(Locale.forLanguageTag("pt-BR")) { getString(Res.string.file_unreachable) }.contains("arquivo"))
        assertTrue(text(Locale.forLanguageTag("pt-PT")) { getString(Res.string.file_unreachable) }.contains("ficheiro"))
    }

    @Test
    fun placeholdersAndQuotesSurvive() {
        assertEquals("“Work” will be removed from SaveKey. The file itself is not deleted.",
            text(Locale.ENGLISH) { getString(Res.string.remove_from_list_text, "Work") })
        assertEquals("« Work » sera retiré de SaveKey. Le fichier lui-même n'est pas supprimé.",
            text(Locale.FRENCH) { getString(Res.string.remove_from_list_text, "Work") })
    }
}
