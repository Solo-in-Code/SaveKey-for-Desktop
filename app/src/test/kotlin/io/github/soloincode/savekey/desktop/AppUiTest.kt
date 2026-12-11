// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import io.github.soloincode.savekey.core.Argon2Variant
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdfParameters
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

/** The whole way through the window: list → unlock → find an entry → copy its password → lock. */
@OptIn(ExperimentalTestApi::class)
class AppUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()

    @Before
    fun english() = Locale.setDefault(Locale.ENGLISH)

    @After
    fun restore() = Locale.setDefault(original)

    /** A small database that opens quickly (Argon2id with 1 MiB). */
    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        val banking = db.root.groups.first { it.name == "Banking" }
        db.createEntry(banking).apply { title = "Bank"; userName = "alice"; password = "correct horse" }
        db.createEntry(db.root).apply { title = "Mail"; userName = "alice@example.org"; password = "m4il" }
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, CompositeKey.of("secret", null))) }
    }

    @Test
    fun unlockFindCopyLock() = runComposeUiTest {
        val fake = FakeClipboard()
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(database())!!
        val state = AppState(store, SecureClipboard(CoroutineScope(Dispatchers.Default), fake))
        setContent { App(state) }

        onNodeWithText("Home").performClick()
        onNodeWithTag("password").performTextInput("wrong")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodes(hasText("Wrong password or key file.")).fetchSemanticsNodes().isNotEmpty() }

        onNodeWithTag("password").performTextClearance()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.Open }

        onNodeWithText("Mail").assertExists()
        onNodeWithTag("search").performTextInput("bank")
        onNodeWithText("1 result").assertExists()
        onNode(hasText("Bank") and hasTestTag("entries").not()).assertExists()
        onNodeWithText("Bank", useUnmergedTree = true).performClick()
        onNodeWithTag("copy Password").performClick()
        assertEquals("correct horse", fake.text)
        onNodeWithTag("copied").assertExists()

        onNodeWithText("Lock").performClick()
        assertEquals("", fake.text)
        assertNull(state.database)
        assertEquals(Screen.Databases, state.screen)
    }
}
