// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.net.URI

/**
 * Decides which website an entry's logo comes from, and finds icon links in a web page, as the
 * iPhone app's WebsiteIcon. Pure logic (no networking), so it can be tested; the app downloads.
 */
object WebsiteIcon {
    /** Popular services recognised by the entry title when the entry has no web address. */
    val knownServices: Map<String, String> = mapOf(
        "netflix" to "netflix.com", "spotify" to "spotify.com", "amazon" to "amazon.com",
        "primevideo" to "primevideo.com", "google" to "google.com", "gmail" to "mail.google.com",
        "youtube" to "youtube.com", "facebook" to "facebook.com", "instagram" to "instagram.com",
        "whatsapp" to "whatsapp.com", "twitter" to "x.com", "x" to "x.com", "linkedin" to "linkedin.com",
        "microsoft" to "microsoft.com", "outlook" to "outlook.com", "hotmail" to "outlook.com",
        "office365" to "office.com", "apple" to "apple.com", "appleid" to "appleid.apple.com",
        "icloud" to "icloud.com", "paypal" to "paypal.com", "dropbox" to "dropbox.com", "github" to "github.com",
        "gitlab" to "gitlab.com", "reddit" to "reddit.com", "steam" to "steampowered.com",
        "disney" to "disneyplus.com", "disneyplus" to "disneyplus.com", "hbomax" to "max.com", "max" to "max.com",
        "uber" to "uber.com", "airbnb" to "airbnb.com", "booking" to "booking.com", "ebay" to "ebay.com",
        "adobe" to "adobe.com", "zoom" to "zoom.us", "slack" to "slack.com", "discord" to "discord.com",
        "twitch" to "twitch.tv", "tiktok" to "tiktok.com", "pinterest" to "pinterest.com", "yahoo" to "yahoo.com",
        "protonmail" to "proton.me", "proton" to "proton.me", "telegram" to "telegram.org", "signal" to "signal.org",
        "aliexpress" to "aliexpress.com", "nintendo" to "nintendo.com", "playstation" to "playstation.com",
        "xbox" to "xbox.com", "epicgames" to "epicgames.com", "revolut" to "revolut.com", "wise" to "wise.com",
        "binance" to "binance.com", "coinbase" to "coinbase.com", "duolingo" to "duolingo.com",
        "canva" to "canva.com", "notion" to "notion.so", "trello" to "trello.com", "atlassian" to "atlassian.com",
        "bitbucket" to "bitbucket.org", "mega" to "mega.nz", "onedrive" to "onedrive.live.com",
        "skype" to "skype.com", "vinted" to "vinted.com", "olx" to "olx.com",
        "mercadolivre" to "mercadolivre.com.br", "mercadolibre" to "mercadolibre.com", "nubank" to "nubank.com.br",
        "ifood" to "ifood.com.br", "glovo" to "glovoapp.com", "boltfood" to "bolt.eu", "bolt" to "bolt.eu",
        "deezer" to "deezer.com", "crunchyroll" to "crunchyroll.com", "hulu" to "hulu.com",
        "paramountplus" to "paramountplus.com", "appletv" to "tv.apple.com", "chatgpt" to "chatgpt.com",
        "openai" to "openai.com", "claude" to "claude.ai", "anthropic" to "anthropic.com",
    )

    private val localSuffixes = listOf(
        ".local", ".lan", ".home", ".internal", ".intranet", ".corp", ".localhost", ".localdomain",
        ".test", ".example", ".invalid", ".home.arpa", ".private",
    )

    /** The website whose logo represents this entry, or null (no web address, or a local or private host). */
    fun host(entry: KPEntry): String? {
        for (url in UrlMatcher.urls(entry)) {
            val trimmed = url.trim()
            if ("://" in trimmed) {
                val scheme = trimmed.substringBefore("://").lowercase()
                if (scheme != "http" && scheme != "https") continue // app links, cmd://, ssh:// …
            }
            val host = UrlMatcher.host(trimmed) ?: continue
            if (isPublicHost(host)) return host
        }
        val key = entry.title.lowercase().filter { it.isLetterOrDigit() }
        return knownServices[key]
    }

    /**
     * True for ordinary internet domains; false for IP addresses, localhost and private network
     * names, which are never contacted.
     */
    fun isPublicHost(host: String): Boolean {
        val h = host.lowercase()
        if ('.' !in h || h.startsWith('.') || h.endsWith('.') || h == "localhost" || ':' in h) return false
        val labels = h.split('.').filter { it.isNotEmpty() }
        if (labels.all { label -> label.all { it.isDigit() } }) return false // IPv4 address
        if (localSuffixes.any { h.endsWith(it) }) return false
        if (!h.all { (it.code < 128 && it.isLetterOrDigit()) || it == '-' || it == '.' }) return false
        val tld = labels.lastOrNull() ?: return false
        return tld.length >= 2 && tld.any { it.isLetter() }
    }

    /**
     * Icon URLs declared in a page's <head>, best first: Apple touch icons and large icons before
     * small favicons. SVG icons are skipped (they can't be shown as bitmaps), and only https is kept.
     */
    fun iconCandidates(html: String, baseUrl: String): List<String> {
        val headEnd = html.indexOf("</head>", ignoreCase = true)
        val head = if (headEnd >= 0) html.substring(0, headEnd) else html
        val base = try {
            URI(baseUrl).let { if (it.rawPath.isNullOrEmpty()) it.resolve("/") else it }
        } catch (_: Exception) {
            return emptyList()
        }
        class Found(val url: String, val score: Int, val declared: Boolean, val order: Int)
        val found = mutableListOf<Found>()
        for ((order, match) in linkTag.findAll(head).withIndex()) {
            val attrs = attributes(match.value)
            val rel = (attrs["rel"] ?: "").lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val isTouch = "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel
            if (!(isTouch || "icon" in rel) || "mask-icon" in rel) continue
            val href = decodeEntities(attrs["href"] ?: continue).takeIf { it.isNotEmpty() } ?: continue
            val type = (attrs["type"] ?: "").lowercase()
            val path = href.lowercase().substringBefore('?')
            if ("svg" in type || path.endsWith(".svg") || href.lowercase().startsWith("data:")) continue
            var url = try {
                base.resolve(href.trim()).toString()
            } catch (_: Exception) {
                continue
            }
            if (url.startsWith("http://", ignoreCase = true)) url = "https://" + url.substring(7)
            if (!url.startsWith("https://", ignoreCase = true)) continue
            var size = if (isTouch) 180 else if (path.endsWith(".ico")) 32 else 48
            var declared = false
            attrs["sizes"]?.lowercase()?.split(Regex("\\s+"))
                ?.mapNotNull { s -> s.substringBefore('x').toIntOrNull() }
                ?.maxOrNull()
                ?.let {
                    size = it
                    declared = true
                }
            // Prefer about 180 px: bigger than 512 is unnecessary, smaller looks blurry.
            val score = if (size <= 512) size else 512 - (size - 512) / 8
            found.add(Found(url, score, declared, order))
        }
        return found
            .sortedWith(compareByDescending<Found> { it.score }.thenByDescending { it.declared }.thenBy { it.order })
            .map { it.url }
            .distinct()
    }

    private val linkTag = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val attribute = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))")

    private fun attributes(tag: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (m in attribute.findAll(tag)) {
            val name = m.groupValues[1].lowercase()
            val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            if (name !in result) result[name] = value
        }
        return result
    }

    private fun decodeEntities(s: String): String =
        s.replace("&amp;", "&").replace("&#38;", "&").replace("&quot;", "\"").replace("&#39;", "'")
}
