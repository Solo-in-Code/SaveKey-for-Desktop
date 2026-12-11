// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlMatcherTest {
    private fun entry(db: Database, title: String, url: String): KPEntry =
        db.createEntry(db.root).also {
            it.title = title
            it.url = url
        }

    /** The same cases as the iPhone app's test. */
    @Test
    fun websitesLikeIphone() {
        val db = Database.create("Test", groups = emptyList())
        entry(db, "Google", "https://accounts.google.com/signin")
        entry(db, "BBC", "bbc.co.uk")
        entry(db, "Other", "https://example.org")
        assertEquals(listOf("Google"), UrlMatcher.matchingEntries(db, listOf("https://mail.google.com")).map { it.title })
        assertEquals(listOf("BBC"), UrlMatcher.matchingEntries(db, listOf("www.bbc.co.uk")).map { it.title })
        assertEquals(listOf("Other"), UrlMatcher.matchingEntries(db, listOf("example.org")).map { it.title })
        assertTrue(UrlMatcher.matchingEntries(db, listOf("google.co.uk")).isEmpty())
    }

    @Test
    fun bestMatchFirst() {
        val db = Database.create("Test", groups = emptyList())
        entry(db, "A base", "https://google.com")
        entry(db, "B exact", "https://mail.google.com/mail")
        entry(db, "C other sub", "https://drive.google.com")
        val titles = UrlMatcher.matchingEntries(db, listOf("mail.google.com")).map { it.title }
        assertEquals(listOf("B exact", "A base", "C other sub"), titles)
    }

    @Test
    fun hosts() {
        assertEquals("example.com", UrlMatcher.host("https://user:pw@www.Example.com:8443/path?q=1#x"))
        assertEquals("example.com", UrlMatcher.host("example.com/login"))
        assertEquals("192.168.1.1", UrlMatcher.host("http://192.168.1.1:8080"))
        assertNull(UrlMatcher.host(""))
        assertNull(UrlMatcher.host("androidapp://com.example.app"))
        assertNull(UrlMatcher.host("not a url"))
        assertEquals("192.168.1.1", UrlMatcher.baseDomain("192.168.1.1"))
        assertEquals("example.co.uk", UrlMatcher.baseDomain("login.example.co.uk"))
    }

    @Test
    fun androidApps() {
        val db = Database.create("Test", groups = emptyList())
        entry(db, "Kp2a link", "androidapp://com.example.bank")
        entry(db, "Extra URL", "https://bank.example").also { it.setValue("androidapp://com.example.bank/", "KP2A_URL_1") }
        entry(db, "KeePassDX field", "").also { it.setValue("com.example.bank", "AndroidApp") }
        entry(db, "Look-alike", "androidapp://com.example.bank.fake")
        entry(db, "Website only", "https://www.example.com")
        assertEquals(
            listOf("Extra URL", "KeePassDX field", "Kp2a link"),
            UrlMatcher.matchingEntries(db, "com.example.bank").map { it.title },
        )
        assertFalse(UrlMatcher.matchesApp(db.root.entries.last(), "com.example.bank"))
        // App links never match websites.
        assertTrue(UrlMatcher.matchingEntries(db, listOf("com.example.bank")).none { it.title == "Kp2a link" })
    }
}
