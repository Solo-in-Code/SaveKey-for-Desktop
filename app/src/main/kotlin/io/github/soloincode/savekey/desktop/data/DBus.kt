// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * A small D-Bus client on Java's own Unix sockets (no third-party code), with only what SaveKey
 * needs to talk to the desktop's portals, the keyring and polkit: method calls and their replies, signals, and (for tests)
 * answering calls. The D-Bus wire format: https://dbus.freedesktop.org/doc/dbus-specification.html
 */
class DBusConnection private constructor(private val channel: SocketChannel) : Closeable {
    /** D-Bus types that look like strings. */
    data class ObjectPath(val path: String)
    data class Signature(val signature: String)

    /** A value with its own type (D-Bus "v"). */
    data class Variant(val signature: String, val value: Any?)

    class Message(
        val type: Int,
        val flags: Int,
        val serial: Long,
        val path: String? = null,
        val iface: String? = null,
        val member: String? = null,
        val errorName: String? = null,
        val replySerial: Long? = null,
        val destination: String? = null,
        val sender: String? = null,
        val signature: String = "",
        val body: List<Any?> = emptyList(),
    )

    class DBusException(val name: String, message: String?) : IOException("$name: ${message ?: ""}")

    private val input = Channels.newInputStream(channel)
    private val serials = AtomicInteger(0)
    private val replies = LinkedBlockingQueue<Message>()
    private val signals = LinkedBlockingQueue<Message>()
    private val calls = LinkedBlockingQueue<Message>()
    private val pendingSignals = mutableListOf<Message>()

    @Volatile
    private var closed = false

    /** This connection's name on the bus (":1.42"). */
    lateinit var uniqueName: String
        private set

    private val reader = Thread({ readLoop() }, "D-Bus reader").apply { isDaemon = true }

    private fun authenticate() {
        val uid = Files.getAttribute(Path.of("/proc/self"), "unix:uid") as Int
        val hex = uid.toString().toByteArray().joinToString("") { "%02x".format(it) }
        write(byteArrayOf(0) + "AUTH EXTERNAL $hex\r\n".toByteArray())
        val answer = readLine()
        if (!answer.startsWith("OK")) throw IOException("D-Bus refused the connection: $answer")
        write("BEGIN\r\n".toByteArray())
        reader.start()
        uniqueName = call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "Hello").body.first() as String
    }

    private fun readLine(): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) throw IOException("D-Bus closed the connection")
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString(Charsets.US_ASCII)
    }

    @Synchronized
    private fun write(bytes: ByteArray) {
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
    }

    private fun readLoop() {
        try {
            while (!closed) {
                val m = readMessage()
                when (m.type) {
                    METHOD_RETURN, ERROR -> replies.put(m)
                    SIGNAL -> signals.put(m)
                    METHOD_CALL -> calls.put(m)
                }
            }
        } catch (_: IOException) {
            closed = true
        }
    }

    private fun readFully(n: Int): ByteArray {
        val bytes = input.readNBytes(n)
        if (bytes.size < n) throw IOException("D-Bus closed the connection")
        return bytes
    }

    private fun readMessage(): Message {
        val fixed = readFully(16)
        val order = if (fixed[0] == 'B'.code.toByte()) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        val head = ByteBuffer.wrap(fixed).order(order)
        val bodyLength = head.getInt(4)
        val fieldsLength = head.getInt(12)
        val headerEnd = 16 + fieldsLength
        val padded = (headerEnd + 7) / 8 * 8
        if (bodyLength < 0 || fieldsLength < 0 || padded + bodyLength.toLong() > MAX_MESSAGE) throw IOException("D-Bus message too large")
        val rest = readFully(padded - 16 + bodyLength)
        val all = ByteBuffer.wrap(fixed + rest).order(order)
        val reader = Reader(all)
        reader.position = 12
        @Suppress("UNCHECKED_CAST")
        val fields = reader.read("a(yv)") as List<List<Any?>>
        val f = fields.associate { (it[0] as Byte).toInt() to (it[1] as Variant).value }
        val signature = (f[8] as? Signature)?.signature ?: ""
        reader.position = padded
        val body = reader.readAll(signature)
        return Message(
            type = fixed[1].toInt(), flags = fixed[2].toInt(), serial = head.getInt(8).toLong() and 0xffffffffL,
            path = (f[1] as? ObjectPath)?.path, iface = f[2] as? String, member = f[3] as? String, errorName = f[4] as? String,
            replySerial = f[5] as? Long, destination = f[6] as? String, sender = f[7] as? String, signature = signature, body = body,
        )
    }

    private fun send(
        type: Int,
        path: String? = null,
        iface: String? = null,
        member: String? = null,
        destination: String? = null,
        signature: String = "",
        args: List<Any?> = emptyList(),
        replySerial: Long? = null,
        errorName: String? = null,
        flags: Int = 0,
    ): Long {
        val serial = serials.incrementAndGet().toLong()
        val body = Writer().apply { writeAll(signature, args) }.bytes()
        val fields = mutableListOf<List<Any?>>()
        path?.let { fields += listOf(1.toByte(), Variant("o", ObjectPath(it))) }
        iface?.let { fields += listOf(2.toByte(), Variant("s", it)) }
        member?.let { fields += listOf(3.toByte(), Variant("s", it)) }
        errorName?.let { fields += listOf(4.toByte(), Variant("s", it)) }
        replySerial?.let { fields += listOf(5.toByte(), Variant("u", it)) }
        destination?.let { fields += listOf(6.toByte(), Variant("s", it)) }
        if (signature.isNotEmpty()) fields += listOf(8.toByte(), Variant("g", Signature(signature)))
        val header = Writer()
        header.byte('l'.code); header.byte(type); header.byte(flags); header.byte(1)
        header.uint(body.size.toLong()); header.uint(serial)
        header.write("a(yv)", fields)
        header.align(8)
        write(header.bytes() + body)
        return serial
    }

    /** Calls a method and waits for its reply; a D-Bus error becomes a [DBusException]. */
    fun call(
        destination: String,
        path: String,
        iface: String,
        member: String,
        signature: String = "",
        args: List<Any?> = emptyList(),
        timeoutMillis: Long = 25_000,
    ): Message {
        val serial = send(METHOD_CALL, path, iface, member, destination, signature, args)
        val until = System.currentTimeMillis() + timeoutMillis
        val others = mutableListOf<Message>()
        try {
            while (true) {
                val left = until - System.currentTimeMillis()
                if (left <= 0 || closed) throw IOException("No answer from $destination.$member")
                val m = replies.poll(left, TimeUnit.MILLISECONDS) ?: continue
                if (m.replySerial != serial) { others += m; continue }
                if (m.type == ERROR) throw DBusException(m.errorName ?: "Error", m.body.firstOrNull() as? String)
                return m
            }
        } finally {
            replies.addAll(others)
        }
    }

    /** Sends a call without waiting for a reply. */
    fun callNoReply(destination: String, path: String, iface: String, member: String, signature: String = "", args: List<Any?> = emptyList()) {
        send(METHOD_CALL, path, iface, member, destination, signature, args, flags = NO_REPLY_EXPECTED)
    }

    /** Asks the bus to pass on signals that match [rule]. */
    fun addMatch(rule: String) {
        call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "AddMatch", "s", listOf(rule))
    }

    /** The next signal that matches [test], or null after [timeoutMillis]; other signals wait for later. */
    fun awaitSignal(timeoutMillis: Long, test: (Message) -> Boolean): Message? {
        synchronized(pendingSignals) {
            pendingSignals.firstOrNull(test)?.let { pendingSignals.remove(it); return it }
        }
        val until = System.currentTimeMillis() + timeoutMillis
        while (true) {
            val left = until - System.currentTimeMillis()
            if (left <= 0 || closed) return null
            val m = signals.poll(left, TimeUnit.MILLISECONDS) ?: continue
            if (test(m)) return m
            synchronized(pendingSignals) { pendingSignals += m }
        }
    }

    // For a service (tests play the portal with these).

    fun requestName(name: String) {
        call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "RequestName", "su", listOf(name, 4L))
    }

    fun nextCall(timeoutMillis: Long): Message? = calls.poll(timeoutMillis, TimeUnit.MILLISECONDS)

    fun reply(to: Message, signature: String = "", args: List<Any?> = emptyList()) {
        if (to.flags and NO_REPLY_EXPECTED != 0) return
        send(METHOD_RETURN, destination = to.sender, signature = signature, args = args, replySerial = to.serial)
    }

    fun replyError(to: Message, name: String, text: String) {
        send(ERROR, destination = to.sender, signature = "s", args = listOf(text), replySerial = to.serial, errorName = name)
    }

    fun emitSignal(path: String, iface: String, member: String, signature: String, args: List<Any?>, destination: String? = null) {
        send(SIGNAL, path, iface, member, destination, signature, args)
    }

    override fun close() {
        closed = true
        runCatching { channel.close() }
    }

    /** D-Bus marshalling (writing), little-endian, aligned as the specification says. */
    class Writer {
        private val out = ByteArrayOutputStream()
        val size get() = out.size()

        fun bytes(): ByteArray = out.toByteArray()

        fun align(n: Int) { while (out.size() % n != 0) out.write(0) }

        fun byte(v: Int) { out.write(v) }

        private fun int32(v: Int) {
            align(4)
            out.write(v); out.write(v ushr 8); out.write(v ushr 16); out.write(v ushr 24)
        }

        fun uint(v: Long) = int32(v.toInt())

        private fun int64(v: Long) {
            align(8)
            for (i in 0 until 8) out.write((v ushr (8 * i)).toInt())
        }

        private fun string(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            int32(b.size); out.write(b); out.write(0)
        }

        private fun sig(s: String) {
            val b = s.toByteArray(Charsets.US_ASCII)
            byte(b.size); out.write(b); out.write(0)
        }

        fun writeAll(signature: String, values: List<Any?>) {
            val types = splitTypes(signature)
            require(types.size == values.size) { "D-Bus: $signature needs ${types.size} values, got ${values.size}" }
            types.zip(values).forEach { (t, v) -> write(t, v) }
        }

        fun write(type: String, v: Any?) {
            when (type[0]) {
                'y' -> byte((v as Number).toInt())
                'b' -> int32(if (v as Boolean) 1 else 0)
                'n', 'q' -> { align(2); val i = (v as Number).toInt(); out.write(i); out.write(i ushr 8) }
                'i', 'h' -> int32((v as Number).toInt())
                'u' -> int32((v as Number).toLong().toInt())
                'x', 't' -> int64((v as Number).toLong())
                'd' -> int64(java.lang.Double.doubleToRawLongBits((v as Number).toDouble()))
                's' -> string(v as String)
                'o' -> string((v as? ObjectPath)?.path ?: v as String)
                'g' -> sig((v as? Signature)?.signature ?: v as String)
                'v' -> {
                    val variant = v as Variant
                    sig(variant.signature)
                    write(variant.signature, variant.value)
                }
                'a' -> {
                    val element = type.substring(1)
                    align(4)
                    val lengthAt = out.size()
                    int32(0)
                    align(alignment(element[0]))
                    val start = out.size()
                    if (element[0] == '{') {
                        val (k, value) = splitTypes(element.substring(1, element.length - 1))
                        for ((key, item) in v as Map<*, *>) {
                            align(8); write(k, key); write(value, item)
                        }
                    } else {
                        for (item in v as List<*>) write(element, item)
                    }
                    val length = out.size() - start
                    val bytes = out.toByteArray()
                    bytes[lengthAt] = length.toByte(); bytes[lengthAt + 1] = (length ushr 8).toByte()
                    bytes[lengthAt + 2] = (length ushr 16).toByte(); bytes[lengthAt + 3] = (length ushr 24).toByte()
                    out.reset(); out.write(bytes)
                }
                '(' -> {
                    align(8)
                    val inner = splitTypes(type.substring(1, type.length - 1))
                    (v as List<*>).forEachIndexed { i, item -> write(inner[i], item) }
                }
                else -> throw IllegalArgumentException("D-Bus type $type")
            }
        }
    }

    /** D-Bus unmarshalling (reading). */
    class Reader(private val buffer: ByteBuffer) {
        var position = 0

        private fun align(n: Int) { position = (position + n - 1) / n * n }

        private fun int32(): Int { align(4); return buffer.getInt(position).also { position += 4 } }

        private fun string(): String {
            val n = int32()
            val s = String(ByteArray(n) { buffer.get(position + it) }, Charsets.UTF_8)
            position += n + 1
            return s
        }

        private fun sig(): String {
            val n = buffer.get(position).toInt() and 0xff
            val s = String(ByteArray(n) { buffer.get(position + 1 + it) }, Charsets.US_ASCII)
            position += n + 2
            return s
        }

        fun readAll(signature: String): List<Any?> = splitTypes(signature).map { read(it) }

        fun read(type: String): Any? = when (type[0]) {
            'y' -> buffer.get(position).also { position += 1 }
            'b' -> int32() != 0
            'n' -> { align(2); buffer.getShort(position).also { position += 2 } }
            'q' -> { align(2); (buffer.getShort(position).toInt() and 0xffff).also { position += 2 } }
            'i', 'h' -> int32()
            'u' -> int32().toLong() and 0xffffffffL
            'x', 't' -> { align(8); buffer.getLong(position).also { position += 8 } }
            'd' -> { align(8); buffer.getDouble(position).also { position += 8 } }
            's' -> string()
            'o' -> ObjectPath(string())
            'g' -> Signature(sig())
            'v' -> { val s = sig(); Variant(s, read(s)) }
            'a' -> {
                val length = int32()
                val element = type.substring(1)
                align(alignment(element[0]))
                val end = position + length
                if (element[0] == '{') {
                    val (k, v) = splitTypes(element.substring(1, element.length - 1))
                    val map = LinkedHashMap<Any?, Any?>()
                    while (position < end) { align(8); val key = read(k); map[key] = read(v) }
                    map
                } else {
                    val list = mutableListOf<Any?>()
                    while (position < end) list += read(element)
                    list
                }
            }
            '(' -> { align(8); splitTypes(type.substring(1, type.length - 1)).map { read(it) } }
            else -> throw IOException("D-Bus type $type")
        }
    }

    companion object {
        const val METHOD_CALL = 1
        const val METHOD_RETURN = 2
        const val ERROR = 3
        const val SIGNAL = 4
        const val NO_REPLY_EXPECTED = 1
        private const val MAX_MESSAGE = 16L * 1024 * 1024

        /** Connects to the bus at [address] ("unix:path=/run/user/1000/bus"). Null if there is none to reach. */
        fun connect(address: String?): DBusConnection? {
            val path = address?.split(';')?.firstNotNullOfOrNull { part ->
                if (!part.startsWith("unix:")) null
                else part.removePrefix("unix:").split(',').firstOrNull { it.startsWith("path=") }?.removePrefix("path=")
            } ?: return null
            val channel = try {
                SocketChannel.open(StandardProtocolFamily.UNIX).apply { connect(UnixDomainSocketAddress.of(unescape(path))) }
            } catch (_: Exception) {
                return null
            }
            return try {
                DBusConnection(channel).apply { authenticate() }
            } catch (_: IOException) {
                runCatching { channel.close() }
                null
            }
        }

        /** The session bus of the person's desktop. */
        fun session(): DBusConnection? = connect(System.getenv("DBUS_SESSION_BUS_ADDRESS"))

        /** The system bus (polkit). */
        fun system(): DBusConnection? =
            connect(System.getenv("DBUS_SYSTEM_BUS_ADDRESS")?.takeIf { it.isNotBlank() } ?: "unix:path=/var/run/dbus/system_bus_socket")

        private fun unescape(s: String) = Regex("%([0-9a-fA-F]{2})").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }

        fun alignment(c: Char) = when (c) {
            'y', 'g', 'v' -> 1
            'n', 'q' -> 2
            'x', 't', 'd', '(', '{' -> 8
            else -> 4
        }

        /** "sa{sv}(ii)" → ["s", "a{sv}", "(ii)"]. */
        fun splitTypes(signature: String): List<String> {
            val out = mutableListOf<String>()
            var i = 0
            while (i < signature.length) {
                val end = typeEnd(signature, i)
                out += signature.substring(i, end)
                i = end
            }
            return out
        }

        private fun typeEnd(s: String, start: Int): Int = when (s[start]) {
            'a' -> typeEnd(s, start + 1)
            '(', '{' -> {
                var depth = 0
                var i = start
                while (true) {
                    when (s[i]) { '(', '{' -> depth++; ')', '}' -> depth-- }
                    i++
                    if (depth == 0) break
                }
                i
            }
            else -> start + 1
        }
    }
}
