// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/**
 * Matches entries to websites and Android apps, used by AutoFill.
 * Website rules are the same as the iPhone app's URLMatcher.
 */
object UrlMatcher {
    /** Second-level labels that act like top-level domains (e.g. example.co.uk). */
    private val multiPartSuffixes = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "ltd.uk", "plc.uk", "com.au", "net.au", "org.au", "edu.au",
        "gov.au", "co.nz", "org.nz", "co.jp", "ne.jp", "or.jp", "co.kr", "com.br", "com.cn", "com.hk", "com.mx",
        "com.sg", "com.tr", "com.tw", "co.in", "co.za", "com.ar", "co.il", "com.pl", "com.ua", "co.id", "com.my",
    )

    /** Prefix of an Android app link stored in an entry, as KeePass2Android and KeePassDX write them. */
    const val ANDROID_APP_SCHEME = "androidapp://"

    /** A lowercase host from a URL or a bare domain, without "www."; null for Android app links. */
    fun host(from: String): String? {
        var s = from.trim()
        if (s.isEmpty() || s.startsWith(ANDROID_APP_SCHEME, ignoreCase = true)) return null
        val scheme = s.indexOf("://")
        if (scheme >= 0) s = s.substring(scheme + 3)
        // Authority ends at the first path, query or fragment character.
        val end = s.indexOfFirst { it == '/' || it == '?' || it == '#' }
        if (end >= 0) s = s.substring(0, end)
        s = s.substringAfterLast('@')
        s = if (s.startsWith("[")) s.substringBefore(']') + "]" else s.substringBefore(':')
        val host = s.lowercase().trimEnd('.')
        if (host.isEmpty() || host.any { it.isWhitespace() }) return null
        return host.removePrefix("www.")
    }

    /** The registrable domain (eTLD+1), approximated. */
    fun baseDomain(host: String): String {
        val labels = host.split('.')
        if (labels.size <= 2) return host
        if (host.all { it.isDigit() || it == '.' }) return host // IPv4
        val lastTwo = labels.takeLast(2).joinToString(".")
        if (lastTwo in multiPartSuffixes) return labels.takeLast(3).joinToString(".")
        return lastTwo
    }

    /** All URLs of an entry: URL plus KeePassXC / KeePass2Android additional URL fields. */
    fun urls(entry: KPEntry): List<String> {
        val result = mutableListOf(entry.url)
        for (f in entry.fields) {
            if (f.key.startsWith("KP2A_URL") || f.key.uppercase().startsWith("URL_")) result.add(f.value)
        }
        return result.filter { it.isNotEmpty() }
    }

    enum class Quality { NONE, SAME_BASE_DOMAIN, SUBDOMAIN, EXACT_HOST }

    fun matchQuality(entry: KPEntry, serviceHost: String): Quality {
        val target = serviceHost.lowercase().removePrefix("www.")
        var best = Quality.NONE
        for (u in urls(entry)) {
            val h = host(u) ?: continue
            val q = when {
                h == target -> Quality.EXACT_HOST
                target.endsWith(".$h") || h.endsWith(".$target") -> Quality.SUBDOMAIN
                baseDomain(h) == baseDomain(target) -> Quality.SAME_BASE_DOMAIN
                else -> Quality.NONE
            }
            if (q > best) best = q
        }
        return best
    }

    /** Entries that match any of the given URLs or domains, best matches first. */
    fun matchingEntries(db: Database, identifiers: List<String>): List<KPEntry> {
        val hosts = identifiers.mapNotNull(::host)
        if (hosts.isEmpty()) return emptyList()
        return db.searchableEntries
            .mapNotNull { e ->
                val q = hosts.maxOf { matchQuality(e, it) }
                if (q == Quality.NONE) null else e to q
            }
            .sortedWith(compareByDescending<Pair<KPEntry, Quality>> { it.second }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.title })
            .map { it.first }
    }

    /**
     * True if the entry is linked to the Android app: an `androidapp://` URL (KeePass2Android,
     * KeePassDX) or an "AndroidApp" field (KeePassDX), with exactly this package name.
     */
    fun matchesApp(entry: KPEntry, packageName: String): Boolean {
        if (packageName.isEmpty()) return false
        val links = urls(entry).filter { it.startsWith(ANDROID_APP_SCHEME, ignoreCase = true) }
            .map { it.substring(ANDROID_APP_SCHEME.length).trim().trimEnd('/') }
        val fields = entry.fields.filter { it.key.startsWith("AndroidApp", ignoreCase = true) }.map { it.value.trim() }
        return (links + fields).any { it.equals(packageName, ignoreCase = true) }
    }

    /** Entries linked to the Android app, by title. */
    fun matchingEntries(db: Database, packageName: String): List<KPEntry> =
        db.searchableEntries.filter { matchesApp(it, packageName) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
}
