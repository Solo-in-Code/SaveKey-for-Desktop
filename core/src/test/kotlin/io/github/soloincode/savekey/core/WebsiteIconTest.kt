// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iPhone app's WebsiteIconTests. */
class WebsiteIconTest {
    private fun entry(title: String = "", url: String = "") = KPEntry().apply {
        this.title = title
        this.url = url
    }

    @Test
    fun hostForEntries() {
        assertEquals("netflix.com", WebsiteIcon.host(entry(url = "https://www.netflix.com/login?next=/browse&token=secret")))
        assertEquals("accounts.google.com", WebsiteIcon.host(entry(url = "accounts.google.com")))
        assertEquals("known service by title", "netflix.com", WebsiteIcon.host(entry(title = "Netflix")))
        assertEquals("disneyplus.com", WebsiteIcon.host(entry(title = "Disney+")))
        assertNull("unknown titles are never guessed", WebsiteIcon.host(entry(title = "My bank")))
        assertNull("local addresses are never contacted", WebsiteIcon.host(entry(url = "http://192.168.1.1")))
        assertNull(WebsiteIcon.host(entry(url = "https://nas.local:5001")))
        assertNull(WebsiteIcon.host(entry(url = "ssh://server.example.com")))
        assertNull(WebsiteIcon.host(entry(url = "androidapp://com.netflix.mediaclient")))
        assertEquals("netflix.com", WebsiteIcon.host(entry(title = "Netflix", url = "https://netflix.com")))
    }

    @Test
    fun publicHostRules() {
        assertTrue(WebsiteIcon.isPublicHost("netflix.com"))
        assertTrue(WebsiteIcon.isPublicHost("bbc.co.uk"))
        assertTrue(WebsiteIcon.isPublicHost("xn--80ak6aa92e.com"))
        assertFalse(WebsiteIcon.isPublicHost("localhost"))
        assertFalse(WebsiteIcon.isPublicHost("10.0.0.1"))
        assertFalse(WebsiteIcon.isPublicHost("router.lan"))
        assertFalse(WebsiteIcon.isPublicHost("intranet"))
        assertFalse(WebsiteIcon.isPublicHost("my server.com"))
    }

    @Test
    fun findsBestIconInHtml() {
        val html = """
            <!doctype html><html><head>
            <meta charset="utf-8"><title>Netflix</title>
            <link rel="shortcut icon" href="https://assets.example.net/icons/favicon.ico">
            <LINK REL="apple-touch-icon" HREF="/icons/touch-180.png">
            <link rel='icon' type='image/png' sizes='32x32' href='//cdn.example.net/icon-32.png'>
            <link rel="icon" type="image/svg+xml" href="/icon.svg">
            <link rel="mask-icon" href="/safari-pinned.svg" color="#e50914">
            <link rel="icon" sizes="192x192" href="/icon-192.png?v=2&amp;x=1">
            <link rel="stylesheet" href="/style.css">
            </head><body><link rel="icon" href="/not-in-head.png"></body></html>
        """.trimIndent()
        assertEquals(
            listOf(
                "https://www.example.com/icon-192.png?v=2&x=1",
                "https://www.example.com/icons/touch-180.png",
                "https://cdn.example.net/icon-32.png",
                "https://assets.example.net/icons/favicon.ico",
            ),
            WebsiteIcon.iconCandidates(html, "https://www.example.com/en/"),
        )
    }

    @Test
    fun upgradesHttpAndSkipsDataUris() {
        val html = """<head><link rel="icon" href="http://example.com/a.png"><link rel="icon" href="data:image/png;base64,AAAA"></head>"""
        assertEquals(listOf("https://example.com/a.png"), WebsiteIcon.iconCandidates(html, "https://example.com/"))
        // A base without a path still resolves relative links under the site, not glued to its name.
        assertEquals(listOf("https://example.com/b.png"), WebsiteIcon.iconCandidates("""<link rel="icon" href="b.png">""", "https://example.com"))
    }
}
