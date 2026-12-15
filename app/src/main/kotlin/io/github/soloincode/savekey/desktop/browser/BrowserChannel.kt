// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * How the browser reaches SaveKey. The browser starts SaveKey's relay ([relay], `SaveKey
 * --browser-proxy`) and talks to it in native-messaging frames on its standard input and output;
 * the relay passes the same frames, unchanged, over a Unix socket to the running app ([Server]).
 * Unix sockets also work on Windows 10 and later.
 */
object BrowserChannel {
    /** The name the KeePassXC-Browser extension asks the browser for. */
    const val HOST_NAME = "org.keepassxc.keepassxc_browser"

    /** Messages larger than this are refused (the browser itself sends at most 64 MiB to a host). */
    private const val MAX_FRAME = 64 shl 20

    /** The socket, in a folder only this user can open. (The packaged self-test uses its own.) */
    fun socketPath(): Path {
        System.getenv("SAVEKEY_BROWSER_SOCKET")?.takeIf { it.isNotBlank() }?.let { return Path.of(it) }
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        val dir = when {
            os.startsWith("windows") -> Path.of(System.getenv("LOCALAPPDATA") ?: "$home\\AppData\\Local", "SaveKey")
            os.startsWith("mac") -> Path.of(home, "Library", "Caches", "SaveKey")
            else -> {
                // $XDG_RUNTIME_DIR/app/<app ID> is the folder Flatpak shares between the sandbox and the computer.
                val runtime = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() && Files.isDirectory(Path.of(it)) }
                if (runtime != null) Path.of(runtime, "app", APP_ID)
                else Path.of(System.getProperty("java.io.tmpdir"), "savekey-" + System.getProperty("user.name"))
            }
        }
        return dir.resolve("browser.sock")
    }

    const val APP_ID = "io.github.soloincode.SaveKey"

    /** Reads one frame: a 4-byte little-endian length, then that many bytes. Null at the end of the stream. */
    fun readFrame(input: InputStream): ByteArray? {
        val head = input.readNBytes(4)
        if (head.isEmpty()) return null
        if (head.size < 4) throw EOFException()
        val length = (head[0].toInt() and 0xff) or ((head[1].toInt() and 0xff) shl 8) or
            ((head[2].toInt() and 0xff) shl 16) or ((head[3].toInt() and 0xff) shl 24)
        if (length < 0 || length > MAX_FRAME) throw IOException("Message too large")
        val body = input.readNBytes(length)
        if (body.size < length) throw EOFException()
        return body
    }

    fun writeFrame(out: OutputStream, body: ByteArray) {
        val n = body.size
        out.write(byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte()))
        out.write(body)
        out.flush()
    }

    /** One browser connected through the relay. */
    class Client internal constructor(private val channel: SocketChannel) {
        private val out = Channels.newOutputStream(channel)

        /** This browser's conversation (a BrowserSession), kept by the app. */
        @Volatile var session: Any? = null

        /** What started the relay: the extension's address in Chromium browsers, or its ID in Firefox. */
        @Volatile var origin: String = ""
            internal set

        fun send(body: ByteArray) {
            synchronized(out) {
                try {
                    writeFrame(out, body)
                } catch (_: IOException) {
                    close()
                }
            }
        }

        fun close() {
            try { channel.close() } catch (_: IOException) {}
        }

        internal fun input(): InputStream = Channels.newInputStream(channel)
    }

    /**
     * Listens on [path] while browser integration is on. Each connection gets its own thread;
     * [onMessage] answers a message, or returns null to send nothing. The relay's first frame,
     * `{"action":"savekey-hello"}`, is read here.
     */
    class Server(private val path: Path, private val onMessage: (Client, ByteArray) -> ByteArray?) {
        private var server: ServerSocketChannel? = null
        private val clients = CopyOnWriteArrayList<Client>()

        /** False if another SaveKey already listens here, or the socket can't be made. */
        fun start(): Boolean {
            if (server != null) return true
            try {
                val dir = path.parent
                Files.createDirectories(dir)
                if (dir.fileSystem.supportedFileAttributeViews().contains("posix")) {
                    Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"))
                }
                if (Files.exists(path)) {
                    if (isListening(path)) return false
                    Files.deleteIfExists(path)
                }
                val s = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
                s.bind(UnixDomainSocketAddress.of(path))
                server = s
                thread(name = "SaveKey browser server", isDaemon = true) { accept(s) }
                return true
            } catch (_: IOException) {
                return false
            } catch (_: UnsupportedOperationException) {
                return false
            }
        }

        private fun accept(s: ServerSocketChannel) {
            while (s.isOpen) {
                val channel = try { s.accept() } catch (_: IOException) { return }
                val client = Client(channel)
                clients.add(client)
                thread(name = "SaveKey browser client", isDaemon = true) {
                    try {
                        val input = client.input()
                        while (true) {
                            val frame = readFrame(input) ?: break
                            val hello = BrowserJson.objectOrNull(frame)
                            if (hello?.get("action") == "savekey-hello") {
                                client.origin = hello["origin"] as? String ?: ""
                                continue
                            }
                            onMessage(client, frame)?.let(client::send)
                        }
                    } catch (_: IOException) {
                    } finally {
                        clients.remove(client)
                        client.close()
                    }
                }
            }
        }

        /** A message for every connected browser (the database was locked or unlocked). */
        fun broadcast(body: ByteArray) = clients.forEach { it.send(body) }

        fun stop() {
            val s = server ?: return
            server = null
            try { s.close() } catch (_: IOException) {}
            clients.forEach(Client::close)
            clients.clear()
            try { Files.deleteIfExists(path) } catch (_: IOException) {}
        }

        val isRunning: Boolean get() = server != null
    }

    private fun isListening(path: Path): Boolean = try {
        SocketChannel.open(UnixDomainSocketAddress.of(path)).close()
        true
    } catch (_: IOException) {
        false
    }

    /**
     * The relay, started by the browser: passes frames between [input]/[output] (the browser) and
     * SaveKey's socket until either side closes. Returns 1 if SaveKey isn't running with browser
     * integration on; the extension then shows that it can't connect. [onAppClosed] runs when
     * SaveKey ends the connection, while the browser's side may still be waiting to be read.
     */
    fun relay(
        args: List<String>,
        input: InputStream,
        output: OutputStream,
        path: Path = socketPath(),
        onAppClosed: () -> Unit = {},
    ): Int {
        val channel = try {
            SocketChannel.open(UnixDomainSocketAddress.of(path))
        } catch (_: IOException) {
            return 1
        }
        val toApp = Channels.newOutputStream(channel)
        val fromApp = Channels.newInputStream(channel)
        // Chromium browsers pass the extension's address; Firefox passes the manifest's path and the extension's ID.
        val origin = args.firstOrNull { it.startsWith("chrome-extension://") } ?: args.lastOrNull { !it.startsWith("-") } ?: ""
        writeFrame(toApp, BrowserJson.write(mapOf("action" to "savekey-hello", "origin" to origin)))
        val back = thread(name = "SaveKey relay", isDaemon = true) {
            try {
                while (true) {
                    val frame = readFrame(fromApp) ?: break
                    writeFrame(output, frame)
                }
            } catch (_: IOException) {
            } finally {
                // SaveKey closed: end, so the extension sees the connection go.
                try { channel.close() } catch (_: IOException) {}
                onAppClosed()
            }
        }
        try {
            while (true) {
                val frame = readFrame(input) ?: break
                writeFrame(toApp, frame)
            }
        } catch (_: IOException) {
        } finally {
            try { channel.close() } catch (_: IOException) {}
        }
        back.join(1000)
        return 0
    }
}
