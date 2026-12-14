// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.desktop.data.WebsiteIcon
import io.github.soloincode.savekey.desktop.data.WebsiteIconFetcher
import io.github.soloincode.savekey.desktop.data.WebsiteIconFetcher.Http
import io.github.soloincode.savekey.desktop.data.WebsiteIconStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI

/** The iPhone engine's WebsiteIconTests, and the Desktop downloader and cache, without a network. */
class WebsiteIconTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun entry(title: String = "", url: String = "") = KPEntry().also {
        it.title = title
        it.url = url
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
        val urls = WebsiteIcon.iconCandidates(html, URI("https://www.example.com/en/"))
        assertEquals(
            listOf(
                "https://www.example.com/icon-192.png?v=2&x=1",
                "https://www.example.com/icons/touch-180.png",
                "https://cdn.example.net/icon-32.png",
                "https://assets.example.net/icons/favicon.ico",
            ),
            urls.map { it.toString() },
        )
    }

    @Test
    fun upgradesHttpAndSkipsDataUris() {
        val html = """<head><link rel="icon" href="http://example.com/a.png"><link rel="icon" href="data:image/png;base64,AAAA"></head>"""
        assertEquals(listOf("https://example.com/a.png"), WebsiteIcon.iconCandidates(html, URI("https://example.com/")).map { it.toString() })
    }

    /** A square picture, opaque to its corners or a small dot in the middle. */
    private fun png(side: Int, opaque: Boolean): ByteArray {
        val surface = Surface.makeRasterN32Premul(side, side)
        val canvas: Canvas = surface.canvas
        val paint = Paint().apply { color = 0xFFE50914.toInt() }
        if (opaque) canvas.drawRect(Rect.makeWH(side.toFloat(), side.toFloat()), paint)
        else canvas.drawCircle(side / 2f, side / 2f, side / 4f, paint)
        return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
    }

    /** A pretend internet: address → (status, Location, body). Records the addresses asked for. */
    private class FakeHttp(val pages: Map<String, Triple<Int, String?, ByteArray>>) : Http {
        val asked = mutableListOf<String>()
        override fun get(url: URI): Http.Response? {
            asked += url.toString()
            val (status, location, body) = pages[url.toString()] ?: return Http.Response(404, null, ByteArray(0).inputStream())
            return Http.Response(status, location, body.inputStream())
        }
    }

    @Test
    fun fetchesTheDeclaredIconAndNormalizesIt() {
        val http = FakeHttp(mapOf(
            "https://netflix.com/" to Triple(301, "https://www.netflix.com/en/", ByteArray(0)),
            "https://www.netflix.com/en/" to Triple(200, null,
                """<html><head><link rel="apple-touch-icon" href="/touch.png"></head><body>…""".toByteArray()),
            "https://www.netflix.com/touch.png" to Triple(200, null, png(180, opaque = true)),
        ))
        val icon = WebsiteIconFetcher(http).fetch("netflix.com")
        assertNotNull(icon)
        assertTrue("an opaque touch icon fills its square", icon!!.fullBleed)
        val image = Image.makeFromEncoded(icon.png)
        assertEquals(128, image.width)
        assertEquals(128, image.height)
        assertEquals("https://www.netflix.com/touch.png", http.asked.last())
    }

    @Test
    fun smallTransparentLogoIsNotFullBleed() {
        val http = FakeHttp(mapOf("https://example.com/favicon.ico" to Triple(200, null, png(64, opaque = false))))
        val icon = WebsiteIconFetcher(http).fetch("example.com")
        assertNotNull(icon)
        assertFalse(icon!!.fullBleed)
    }

    @Test
    fun neverFollowsARedirectToPlainHttpOrAPrivateAddress() {
        val toHttp = FakeHttp(mapOf("https://example.com/" to Triple(302, "http://example.com/", ByteArray(0)),
            "https://example.com/favicon.ico" to Triple(302, "https://192.168.1.1/favicon.ico", ByteArray(0))))
        assertNull(WebsiteIconFetcher(toHttp).fetch("example.com"))
        assertFalse(toHttp.asked.any { it.startsWith("http://") || "192.168" in it })
    }

    @Test
    fun triesTheBaseDomainWhenTheSubdomainHasNoLogo() {
        val http = FakeHttp(mapOf("https://google.com/favicon.ico" to Triple(200, null, png(48, opaque = true))))
        assertNotNull(WebsiteIconFetcher(http).fetch("mail.google.com"))
        assertTrue("https://mail.google.com/" in http.asked)
    }

    @Test
    fun storeCachesLogosAndRemembersFailures() {
        val dir = File(tmp.root, "icons")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val http = FakeHttp(mapOf("https://example.com/favicon.ico" to Triple(200, null, png(64, opaque = true))))
        val store = WebsiteIconStore(scope, dir, WebsiteIconFetcher(http))
        store.request("example.com")
        store.request("nothing.example.org")
        waitFor { store.icons.containsKey("example.com") && File(dir, "failures.properties").isFile }
        assertTrue(File(dir, "example.com.full.png").isFile)

        // A second start reads the cache and doesn't ask again, nor for the site without a logo.
        val offline = FakeHttp(emptyMap())
        val again = WebsiteIconStore(scope, dir, WebsiteIconFetcher(offline))
        again.request("example.com")
        again.request("nothing.example.org")
        assertNotNull(again.icons["example.com"])
        assertTrue(offline.asked.isEmpty())

        again.clearCache()
        assertFalse(dir.exists())
        assertTrue(again.icons.isEmpty())
    }

    private fun waitFor(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < until) { "timed out" }
            Thread.sleep(20)
        }
    }
}
