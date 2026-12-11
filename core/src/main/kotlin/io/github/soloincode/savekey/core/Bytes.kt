// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom as JSecureRandom
import java.util.Base64
import java.util.UUID

/** Little-endian reader over a byte array, as used by every KDBX structure. */
internal class ByteReader(private val data: ByteArray, start: Int = 0) {
    var offset: Int = start
        private set

    val remaining: Int get() = data.size - offset
    val isAtEnd: Boolean get() = offset >= data.size

    fun bytes(n: Int): ByteArray {
        if (n < 0 || offset + n > data.size) throw KdbxException.Corrupted("unexpected end of data")
        val out = data.copyOfRange(offset, offset + n)
        offset += n
        return out
    }

    fun u8(): Int = bytes(1)[0].toInt() and 0xFF
    fun u16(): Int = uint(2).toInt()
    fun u32(): Long = uint(4)
    fun i32(): Int = uint(4).toInt()

    /** Unsigned 64-bit value; values above Long.MAX_VALUE come back negative (bit pattern kept). */
    fun u64(): Long = uint(8)

    private fun uint(n: Int): Long {
        val b = bytes(n)
        var v = 0L
        for (i in n - 1 downTo 0) v = (v shl 8) or (b[i].toLong() and 0xFF)
        return v
    }
}

/** Little-endian writer. */
internal class ByteWriter {
    private val out = ByteArrayOutputStream()

    fun append(d: ByteArray) = out.write(d)
    fun u8(v: Int) = out.write(v and 0xFF)
    fun u16(v: Int) = uint(v.toLong(), 2)
    fun u32(v: Long) = uint(v, 4)
    fun u64(v: Long) = uint(v, 8)
    fun i32(v: Int) = uint(v.toLong(), 4)

    private fun uint(v: Long, n: Int) {
        for (i in 0 until n) out.write(((v ushr (i * 8)) and 0xFF).toInt())
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

internal fun le64(v: Long): ByteArray = ByteWriter().apply { u64(v) }.toByteArray()
internal fun le32(v: Long): ByteArray = ByteWriter().apply { u32(v) }.toByteArray()
internal fun le32(v: Int): ByteArray = ByteWriter().apply { i32(v) }.toByteArray()

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

/** Parses hex, ignoring whitespace; null when the text is not valid hex. */
fun hexToBytes(hex: String): ByteArray? {
    val chars = hex.filterNot { it.isWhitespace() }
    if (chars.length % 2 != 0) return null
    val out = ByteArray(chars.length / 2)
    for (i in out.indices) {
        val hi = Character.digit(chars[2 * i], 16)
        val lo = Character.digit(chars[2 * i + 1], 16)
        if (hi < 0 || lo < 0) return null
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}

/** Constant-time comparison. */
fun ByteArray.constantTimeEquals(other: ByteArray): Boolean {
    if (size != other.size) return false
    var diff = 0
    for (i in indices) diff = diff or (this[i].toInt() xor other[i].toInt())
    return diff == 0
}

internal fun base64Decode(s: String): ByteArray? =
    try {
        Base64.getDecoder().decode(s.trim())
    } catch (_: IllegalArgumentException) {
        null
    }

internal fun base64Encode(d: ByteArray): String = Base64.getEncoder().encodeToString(d)

object SecureRandom {
    private val rng = JSecureRandom()

    fun bytes(count: Int): ByteArray = ByteArray(count).also { rng.nextBytes(it) }

    fun uniform(upperBound: Int): Int = rng.nextInt(upperBound)
}

// MARK: - UUIDs as KeePass stores them

val ZERO_UUID: UUID = UUID(0L, 0L)

internal fun uuidFromBytes(data: ByteArray): UUID {
    val b = if (data.size >= 16) data else data.copyOf(16)
    val bb = ByteBuffer.wrap(b, 0, 16)
    return UUID(bb.long, bb.long)
}

internal fun UUID.toBytes(): ByteArray =
    ByteBuffer.allocate(16).putLong(mostSignificantBits).putLong(leastSignificantBits).array()

/** KeePass writes UUIDs as base64 of their 16 raw bytes. */
internal val UUID.keepassBase64: String get() = base64Encode(toBytes())

internal fun uuidFromKeePassBase64(s: String): UUID? {
    val d = base64Decode(s) ?: return null
    return if (d.size == 16) uuidFromBytes(d) else null
}

/** Upper-case form with dashes, the same text Swift's `UUID.uuidString` gives. */
val UUID.uuidString: String get() = toString().uppercase()
