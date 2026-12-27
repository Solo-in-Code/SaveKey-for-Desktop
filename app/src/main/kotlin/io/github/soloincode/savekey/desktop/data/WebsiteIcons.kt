// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.core.WebsiteIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Properties

/**
 * Downloads a website's logo, as the iPhone app does: only the site's address is used (never the
 * rest of the entry's URL), always over HTTPS (TLS 1.3 offers the post-quantum X25519MLKEM768 key
 * exchange with the bundled Java 27), without cookies, with time and size limits. Redirects are
 * followed only to other public HTTPS sites.
 */
class WebsiteIconFetcher(private val http: Http = Http.Default()) {
    /** One HTTP GET, without following redirects; tests answer it without a network. */
    fun interface Http {
        /** The status, the Location header and the body; null if the site can't be reached. */
        fun get(url: URI): Response?

        class Response(val status: Int, val location: String?, val body: InputStream)

        class Default(private val client: HttpClient = defaultClient()) : Http {
            override fun get(url: URI): Response? {
                val request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(8))
                    .header("User-Agent", USER_AGENT).header("Accept-Language", "en").GET().build()
                val response = try {
                    client.send(request, HttpResponse.BodyHandlers.ofInputStream())
                } catch (_: IOException) {
                    return null
                } catch (_: IllegalArgumentException) {
                    return null
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
                return Response(response.statusCode(), response.headers().firstValue("Location").orElse(null), response.body())
            }
        }
    }

    /** A 128×128 PNG; [fullBleed] when the logo fills its square (an Apple touch icon), shown edge to edge. */
    class Icon(val png: ByteArray, val fullBleed: Boolean)

    fun fetch(host: String): Icon? {
        fetchIcon(host)?.let { return it }
        val base = UrlMatcher.baseDomain(host)
        return if (base != host) fetchIcon(base) else null
    }

    private fun fetchIcon(host: String): Icon? {
        val root = runCatching { URI("https://$host/") }.getOrNull() ?: return null
        val candidates = mutableListOf<URI>()
        fetchPage(root)?.let { (html, url) -> candidates += WebsiteIcon.iconCandidates(html, url.toString()).mapNotNull { runCatching { URI(it) }.getOrNull() } }
        for (path in listOf("/apple-touch-icon.png", "/favicon.ico")) {
            val url = URI("https://$host$path")
            if (url !in candidates) candidates += url
        }
        var best: Image? = null
        for (url in candidates.take(6)) {
            val image = fetchImage(url) ?: continue
            if (image.width > (best?.width ?: 0)) best = image
            if (image.width >= 120) break
        }
        return best?.takeIf { it.width >= 16 }?.let(::normalize)
    }

    /** Reads the page only up to the end of its <head> (where icons are declared), at most 300 KB. */
    private fun fetchPage(url: URI): Pair<String, URI>? {
        val (stream, finalUrl) = open(url) ?: return null
        return stream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (out.size() < MAX_PAGE) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.toString(Charsets.UTF_8).let { it.takeLast(12_000) }.contains("</head>", ignoreCase = true)) break
            }
            out.toByteArray().toString(Charsets.UTF_8) to finalUrl
        }
    }

    private fun fetchImage(url: URI): Image? {
        val (stream, _) = open(url) ?: return null
        val bytes = stream.use { it.readNBytes(MAX_IMAGE + 1) }
        if (bytes.size > MAX_IMAGE || bytes.isEmpty()) return null
        // Skia decodes PNG, JPEG, GIF, WebP, BMP and ICO (the largest picture in an .ico).
        return runCatching { Image.makeFromEncoded(bytes) }.getOrNull()
    }

    /** GETs [url], following up to five redirects to public HTTPS sites; the body and the final address, or null. */
    private fun open(url: URI): Pair<InputStream, URI>? {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!current.scheme.equals("https", ignoreCase = true) || !WebsiteIcon.isPublicHost(current.host ?: return null)) return null
            val response = http.get(current) ?: return null
            when (response.status) {
                in 200..299 -> return response.body to current
                301, 302, 303, 307, 308 -> {
                    response.body.close()
                    val location = response.location ?: return null
                    current = runCatching { current.resolve(location.trim()) }.getOrNull() ?: return null
                }
                else -> {
                    response.body.close()
                    return null
                }
            }
        }
        return null
    }

    companion object {
        private const val MAX_PAGE = 300_000
        private const val MAX_IMAGE = 3_000_000
        private const val MAX_REDIRECTS = 5
        private const val SIDE = 128
        internal const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0"

        fun defaultClient(): HttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            // Redirects are checked one by one (public HTTPS sites only).
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()

        /** Scales the logo into a 128×128 PNG and checks whether it fills the square. */
        fun normalize(image: Image): Icon? {
            val surface = Surface.makeRasterN32Premul(SIDE, SIDE)
            val scale = minOf(SIDE.toFloat() / image.width, SIDE.toFloat() / image.height)
            val w = image.width * scale
            val h = image.height * scale
            surface.canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                Rect.makeXYWH((SIDE - w) / 2, (SIDE - h) / 2, w, h), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
            val output = surface.makeImageSnapshot()
            var fullBleed = false
            if (image.width >= 57) {
                val bitmap = org.jetbrains.skia.Bitmap().apply { allocN32Pixels(SIDE, SIDE) }
                if (output.readPixels(bitmap)) {
                    val near = 4
                    val far = SIDE - 5
                    fullBleed = listOf(near to near, far to near, near to far, far to far).all { (x, y) ->
                        (bitmap.getColor(x, y) ushr 24) > 200
                    }
                }
            }
            val png = output.encodeToData(EncodedImageFormat.PNG)?.bytes ?: return null
            return Icon(png, fullBleed)
        }
    }
}

/**
 * Website logos kept on this computer, in the cache folder: "host.png", or "host.full.png" for
 * one shown edge to edge. A site without a logo is tried again after three days, as on iPhone.
 */
class WebsiteIconStore(
    private val scope: CoroutineScope,
    private val directory: File = File(AppDirs.cache, "website-icons"),
    private val fetcher: WebsiteIconFetcher = WebsiteIconFetcher(),
) {
    class CachedIcon(val image: ImageBitmap, val fullBleed: Boolean)

    /** The logos shown so far, by host (Compose state: an icon appears when it arrives). */
    val icons = mutableStateMapOf<String, CachedIcon>()
    private val pending = mutableSetOf<String>()
    private val failures = Properties()
    private val downloads = Semaphore(4)

    init {
        runCatching { File(directory, "failures.properties").reader().use { failures.load(it) } }
    }

    private fun file(host: String, fullBleed: Boolean) = File(directory, if (fullBleed) "$host.full.png" else "$host.png")

    /** Shows the cached logo for [host], or downloads it in the background. Safe to call repeatedly. */
    fun request(host: String) {
        if (icons.containsKey(host) || host in pending || !WebsiteIcon.isPublicHost(host)) return
        for (fullBleed in listOf(true, false)) {
            val cached = file(host, fullBleed)
            if (cached.isFile) {
                decode(cached.readBytes())?.let {
                    icons[host] = CachedIcon(it, fullBleed)
                    return
                }
            }
        }
        val failed = failures.getProperty(host)?.toLongOrNull()
        if (failed != null && System.currentTimeMillis() - failed < RETRY_AFTER_MS) return
        pending += host
        scope.launch {
            val icon = withContext(Dispatchers.IO) { downloads.withPermit { runCatching { fetcher.fetch(host) }.getOrNull() } }
            pending -= host
            val image = icon?.let { decode(it.png) }
            if (icon != null && image != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        directory.mkdirs()
                        file(host, icon.fullBleed).writeBytes(icon.png)
                    }
                }
                icons[host] = CachedIcon(image, icon.fullBleed)
            } else {
                failures.setProperty(host, System.currentTimeMillis().toString())
                saveFailures()
            }
        }
    }

    /** Deletes every downloaded logo. */
    fun clearCache() {
        icons.clear()
        failures.clear()
        pending.clear()
        directory.deleteRecursively()
    }

    private fun saveFailures() {
        runCatching {
            directory.mkdirs()
            File(directory, "failures.properties").writer().use { failures.store(it, null) }
        }
    }

    private fun decode(png: ByteArray): ImageBitmap? = runCatching { Image.makeFromEncoded(png).toComposeImageBitmap() }.getOrNull()

    private companion object {
        const val RETRY_AFTER_MS = 3L * 24 * 3600 * 1000
    }
}
