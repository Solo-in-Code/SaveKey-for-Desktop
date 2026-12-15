// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.Channels
import java.nio.channels.SocketChannel

/**
 * A small X11 client on Java's own Unix sockets (no third-party code) with only what auto-type
 * needs: the keyboard mapping, and the XTEST extension's fake key presses, as xdotool and KeePassXC
 * use. Wire format: https://www.x.org/releases/current/doc/xproto/x11protocol.html
 */
class X11Connection private constructor(private val channel: SocketChannel) : Closeable {
    private val input = Channels.newInputStream(channel)
    private var sequence = 0
    var minKeycode = 8
        private set
    var maxKeycode = 255
        private set
    private var xtest = 0

    private fun write(bytes: ByteArray) {
        val b = ByteBuffer.wrap(bytes)
        while (b.hasRemaining()) channel.write(b)
    }

    private fun readFully(n: Int): ByteArray {
        val bytes = input.readNBytes(n)
        if (bytes.size < n) throw IOException("The X server closed the connection")
        return bytes
    }

    private fun le(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    private fun pad4(n: Int) = (4 - n % 4) % 4

    private fun setup(authName: String, authData: ByteArray) {
        val name = authName.toByteArray(Charsets.US_ASCII)
        val b = le(12 + name.size + pad4(name.size) + authData.size + pad4(authData.size))
        b.put('l'.code.toByte()).put(0).putShort(11).putShort(0).putShort(name.size.toShort()).putShort(authData.size.toShort()).putShort(0)
        b.put(name).position(b.position() + pad4(name.size))
        b.put(authData)
        write(b.array())
        val head = ByteBuffer.wrap(readFully(8)).order(ByteOrder.LITTLE_ENDIAN)
        val status = head.get(0).toInt()
        val extra = readFully((head.getShort(6).toInt() and 0xffff) * 4)
        if (status != 1) throw IOException("The X server refused the connection")
        minKeycode = extra[26].toInt() and 0xff
        maxKeycode = extra[27].toInt() and 0xff
    }

    /** Sends a request and, if [reply], waits for its reply (events and errors for others are skipped). */
    private fun request(bytes: ByteArray, reply: Boolean): ByteBuffer? {
        write(bytes)
        sequence = (sequence + 1) and 0xffff
        if (!reply) return null
        while (true) {
            val packet = ByteBuffer.wrap(readFully(32)).order(ByteOrder.LITTLE_ENDIAN)
            val type = packet.get(0).toInt() and 0x7f
            val seq = packet.getShort(2).toInt() and 0xffff
            when (type) {
                0 -> if (seq == sequence) throw IOException("X error ${packet.get(1)}")
                1 -> {
                    val more = packet.getInt(4)
                    val all = ByteBuffer.allocate(32 + more * 4).order(ByteOrder.LITTLE_ENDIAN)
                    all.put(packet.array()).put(readFully(more * 4))
                    if (seq == sequence) return all
                }
                35 -> readFully(packet.getInt(4) * 4) // a generic event's extra bytes
            }
        }
    }

    /** Whether the X server has the XTEST extension (and remembers its opcode). */
    fun hasXTest(): Boolean {
        val name = "XTEST".toByteArray(Charsets.US_ASCII)
        val b = le(8 + name.size + pad4(name.size))
        b.put(98).put(0).putShort(((8 + name.size + pad4(name.size)) / 4).toShort()).putShort(name.size.toShort()).putShort(0).put(name)
        val r = request(b.array(), reply = true)!!
        if (r.get(8).toInt() == 0) return false
        xtest = r.get(9).toInt() and 0xff
        return true
    }

    /** The keysyms of every keycode: [keysyms per keycode] and the table, from [minKeycode]. */
    fun keyboardMapping(): Pair<Int, IntArray> {
        val count = maxKeycode - minKeycode + 1
        val b = le(8).put(101).put(0).putShort(2).put(minKeycode.toByte()).put(count.toByte()).putShort(0)
        val r = request(b.array(), reply = true)!!
        val perKeycode = r.get(1).toInt() and 0xff
        val total = r.getInt(4)
        return perKeycode to IntArray(total) { r.getInt(32 + it * 4) }
    }

    /** Gives [keycode] these keysyms (ChangeKeyboardMapping), for a character the layout lacks. */
    fun setKeysyms(keycode: Int, perKeycode: Int, keysyms: IntArray) {
        val b = le(8 + perKeycode * 4)
        b.put(100).put(1).putShort((2 + perKeycode).toShort()).put(keycode.toByte()).put(perKeycode.toByte()).putShort(0)
        for (i in 0 until perKeycode) b.putInt(keysyms.getOrElse(i) { 0 })
        request(b.array(), reply = false)
        sync()
    }

    /** A round trip: everything sent before has been handled by the server. */
    fun sync() {
        request(le(4).put(43).put(0).putShort(1).array(), reply = true)
    }

    /** XTEST FakeInput: a key press or release, as if typed. */
    fun fakeKey(keycode: Int, pressed: Boolean) {
        val b = le(36)
        b.put(xtest.toByte()).put(2).putShort(9).put(if (pressed) 2 else 3).put(keycode.toByte())
        request(b.array(), reply = false)
    }

    override fun close() {
        runCatching { channel.close() }
    }

    companion object {
        /** Connects to the local X display in [display] (":0", ":1.0"); null for remote ones or if it can't. */
        fun connect(display: String?, authority: File? = defaultAuthority()): X11Connection? {
            val number = display?.let { Regex("^(?:unix)?:(\\d+)(?:\\.\\d+)?$").find(it)?.groupValues?.get(1) } ?: return null
            val socket = File("/tmp/.X11-unix/X$number")
            if (!socket.exists()) return null
            val channel = try {
                SocketChannel.open(StandardProtocolFamily.UNIX).apply { connect(UnixDomainSocketAddress.of(socket.path)) }
            } catch (_: Exception) {
                return null
            }
            val (name, data) = authority?.let { cookie(it, number) } ?: ("" to ByteArray(0))
            return try {
                X11Connection(channel).apply { setup(name, data) }
            } catch (_: IOException) {
                runCatching { channel.close() }
                null
            }
        }

        private fun defaultAuthority(): File? =
            (System.getenv("XAUTHORITY")?.let(::File) ?: File(System.getProperty("user.home"), ".Xauthority")).takeIf { it.isFile }

        /** The MIT-MAGIC-COOKIE-1 for this computer and display in an Xauthority file. */
        fun cookie(file: File, display: String): Pair<String, ByteArray>? {
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            fun field(): ByteArray? {
                if (b.remaining() < 2) return null
                val n = b.getShort().toInt() and 0xffff
                if (b.remaining() < n) return null
                return ByteArray(n).also { b.get(it) }
            }
            val host = runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
            var fallback: Pair<String, ByteArray>? = null
            while (b.remaining() >= 2) {
                val family = b.getShort().toInt() and 0xffff
                val address = String(field() ?: break)
                val number = String(field() ?: break)
                val name = String(field() ?: break)
                val data = field() ?: break
                if (name != "MIT-MAGIC-COOKIE-1" || (number.isNotEmpty() && number != display)) continue
                // FamilyLocal (256) for this host, or FamilyWild (65535); else the first for this display.
                if (family == 65535 || (family == 256 && address == host)) return name to data
                if (fallback == null) fallback = name to data
            }
            return fallback
        }
    }
}

/**
 * X11: types with the XTEST extension. A character on the keyboard layout is typed with its key
 * (and Shift for the shifted ones); one that isn't (é on a US layout, emoji …) is put on a spare
 * key for a moment, then the key is given back, as xdotool and KeePassXC do. No permission is
 * asked: any program in an X session can do this, which is also why Wayland doesn't allow it.
 */
class X11AutoTyper(
    private val connect: () -> X11Connection? = { X11Connection.connect(System.getenv("DISPLAY")) },
    private val keyDelay: Long = 12,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) : AutoTyper {
    private var x: X11Connection? = null

    override fun isAvailable(): Boolean = connect()?.use { it.hasXTest() } ?: false

    @Synchronized
    override fun prepare(): AutoTyper.Result {
        if (x != null) return AutoTyper.Result.OK
        val c = connect() ?: return AutoTyper.Result.UNAVAILABLE
        return try {
            if (!c.hasXTest()) { c.close(); return AutoTyper.Result.UNAVAILABLE }
            x = c
            AutoTyper.Result.OK
        } catch (_: IOException) {
            c.close()
            AutoTyper.Result.UNAVAILABLE
        }
    }

    override fun type(actions: List<Action>): AutoTyper.Result {
        val c = x ?: return AutoTyper.Result.UNAVAILABLE
        return try {
            val (perKeycode, table) = c.keyboardMapping()
            val keys = Keys(c, perKeycode, table)
            for (action in actions) {
                when (action) {
                    is Action.Text -> action.text.codePoints().forEach { keys.tap(PortalAutoTyper.keysymForChar(it), emptyList()) }
                    is Action.Key -> keys.tap(PortalAutoTyper.keysym(action.key), action.modifiers.map { PortalAutoTyper.modifierKeysym(it) })
                    is Action.Chord -> keys.tap(PortalAutoTyper.keysymForChar(action.char.code), action.modifiers.map { PortalAutoTyper.modifierKeysym(it) })
                    is Action.Delay -> sleep(action.millis)
                }
            }
            keys.restore()
            AutoTyper.Result.OK
        } catch (_: IOException) {
            close()
            AutoTyper.Result.UNAVAILABLE
        }
    }

    /** Finding keys for keysyms, and borrowing a spare key for those the layout lacks. */
    private inner class Keys(val c: X11Connection, val perKeycode: Int, val table: IntArray) {
        private val shiftKeycode = find(0xffe1)?.first
        /** A keycode with no keysyms at all, to borrow; null if the layout uses every key. */
        private val spare: Int? = (c.maxKeycode downTo c.minKeycode).firstOrNull { k ->
            (0 until perKeycode).all { table[(k - c.minKeycode) * perKeycode + it] == 0 }
        }
        private var borrowed = false

        /** The keycode and level (0 plain, 1 with Shift) of [keysym], if the layout has it there. */
        fun find(keysym: Int): Pair<Int, Int>? {
            for (level in 0..1.coerceAtMost(perKeycode - 1)) {
                for (k in c.minKeycode..c.maxKeycode) {
                    if (table[(k - c.minKeycode) * perKeycode + level] == keysym) return k to level
                }
            }
            return null
        }

        fun tap(keysym: Int, modifiers: List<Int>) {
            val held = modifiers.mapNotNull { find(it)?.first }
            var (keycode, level) = find(keysym) ?: (null to 0)
            if (keycode == null) {
                keycode = spare ?: return // nothing to type it with
                // The keysym on both levels, so Shift or Caps Lock can't change it.
                c.setKeysyms(keycode, perKeycode, IntArray(perKeycode) { if (it < 2) keysym else 0 })
                borrowed = true
                sleep(25) // let the app see the new mapping first
                level = 0
            }
            val shift = level == 1 && shiftKeycode != null && shiftKeycode !in held
            for (m in held) c.fakeKey(m, true)
            if (shift) c.fakeKey(shiftKeycode!!, true)
            c.fakeKey(keycode, true)
            c.fakeKey(keycode, false)
            if (shift) c.fakeKey(shiftKeycode!!, false)
            for (m in held.reversed()) c.fakeKey(m, false)
            c.sync()
            sleep(keyDelay)
        }

        /** Gives the borrowed key back its (empty) keysyms. */
        fun restore() {
            if (!borrowed) return
            sleep(25)
            spare?.let { c.setKeysyms(it, perKeycode, IntArray(perKeycode)) }
        }
    }

    @Synchronized
    override fun close() {
        x?.close()
        x = null
    }
}
