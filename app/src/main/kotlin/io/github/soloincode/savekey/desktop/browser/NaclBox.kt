// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.NamedParameterSpec
import java.security.spec.XECPrivateKeySpec
import java.security.spec.XECPublicKeySpec
import javax.crypto.KeyAgreement

/**
 * NaCl's crypto_box (X25519, XSalsa20 and Poly1305), as the KeePassXC-Browser extension uses it
 * through TweetNaCl. X25519 is Java's; XSalsa20 and Poly1305 are written here from their
 * specifications, as Java has neither. Boxes are the MAC followed by the ciphertext.
 */
object NaclBox {
    const val KEY_BYTES = 32
    const val NONCE_BYTES = 24
    const val MAC_BYTES = 16

    class KeyPair(val publicKey: ByteArray, val secretKey: ByteArray)

    private val random = SecureRandom()

    fun keyPair(): KeyPair {
        val secret = ByteArray(KEY_BYTES).also(random::nextBytes)
        return KeyPair(publicKey(secret), secret)
    }

    /** The public key of [secretKey]: its product with the base point, 9. */
    fun publicKey(secretKey: ByteArray): ByteArray = x25519(secretKey, ByteArray(KEY_BYTES).also { it[0] = 9 })

    fun nonce(): ByteArray = ByteArray(NONCE_BYTES).also(random::nextBytes)

    /** Encrypts [message] for [theirPublic] from [mySecret]. */
    fun box(message: ByteArray, nonce: ByteArray, theirPublic: ByteArray, mySecret: ByteArray): ByteArray =
        secretBox(message, nonce, beforeNm(theirPublic, mySecret))

    /** Decrypts a box from [theirPublic] to [mySecret], or null if it was changed or isn't for us. */
    fun open(box: ByteArray, nonce: ByteArray, theirPublic: ByteArray, mySecret: ByteArray): ByteArray? =
        secretOpen(box, nonce, beforeNm(theirPublic, mySecret))

    /** The shared key of a box: HSalsa20 of the X25519 secret. */
    fun beforeNm(theirPublic: ByteArray, mySecret: ByteArray): ByteArray =
        hsalsa20(x25519(mySecret, theirPublic), ByteArray(16))

    fun secretBox(message: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        require(nonce.size == NONCE_BYTES && key.size == KEY_BYTES)
        val stream = xsalsa20(key, nonce, 32 + message.size)
        val out = ByteArray(MAC_BYTES + message.size)
        for (i in message.indices) out[MAC_BYTES + i] = (message[i].toInt() xor stream[32 + i].toInt()).toByte()
        poly1305(out.copyOfRange(MAC_BYTES, out.size), stream.copyOfRange(0, 32)).copyInto(out)
        stream.fill(0)
        return out
    }

    fun secretOpen(box: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray? {
        if (box.size < MAC_BYTES || nonce.size != NONCE_BYTES || key.size != KEY_BYTES) return null
        val cipher = box.copyOfRange(MAC_BYTES, box.size)
        val stream = xsalsa20(key, nonce, 32 + cipher.size)
        val expected = poly1305(cipher, stream.copyOfRange(0, 32))
        if (!MessageDigest.isEqual(expected, box.copyOfRange(0, MAC_BYTES))) return null
        val out = ByteArray(cipher.size) { (cipher[it].toInt() xor stream[32 + it].toInt()).toByte() }
        stream.fill(0)
        return out
    }

    /** Adds one to a nonce read as a little-endian number, as the extension expects in replies. */
    fun increment(nonce: ByteArray): ByteArray {
        val n = nonce.copyOf()
        var carry = 1
        for (i in n.indices) {
            val v = (n[i].toInt() and 0xff) + carry
            n[i] = v.toByte()
            carry = v shr 8
        }
        return n
    }

    // X25519 (RFC 7748), by Java.

    private val x25519Params = NamedParameterSpec.X25519

    private fun x25519(secret: ByteArray, public: ByteArray): ByteArray {
        require(secret.size == KEY_BYTES && public.size == KEY_BYTES)
        val factory = KeyFactory.getInstance("X25519")
        val u = public.reversedArray().also { it[0] = (it[0].toInt() and 0x7f).toByte() }
        val pub = factory.generatePublic(XECPublicKeySpec(x25519Params, BigInteger(1, u)))
        val priv = factory.generatePrivate(XECPrivateKeySpec(x25519Params, secret.copyOf()))
        return KeyAgreement.getInstance("X25519").run {
            init(priv)
            doPhase(pub, true)
            generateSecret()
        }
    }

    // Salsa20, HSalsa20 and XSalsa20 (Bernstein, "The Salsa20 family of stream ciphers", "Extending the Salsa20 nonce").

    private const val C0 = 0x61707865
    private const val C1 = 0x3320646e
    private const val C2 = 0x79622d32
    private const val C3 = 0x6b206574

    private fun word(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8) or
            ((b[at + 2].toInt() and 0xff) shl 16) or ((b[at + 3].toInt() and 0xff) shl 24)

    private fun put(out: ByteArray, at: Int, w: Int) {
        out[at] = w.toByte(); out[at + 1] = (w ushr 8).toByte(); out[at + 2] = (w ushr 16).toByte(); out[at + 3] = (w ushr 24).toByte()
    }

    private fun input(key: ByteArray, n0: Int, n1: Int, n2: Int, n3: Int) = intArrayOf(
        C0, word(key, 0), word(key, 4), word(key, 8), word(key, 12), C1, n0, n1, n2, n3,
        C2, word(key, 16), word(key, 20), word(key, 24), word(key, 28), C3,
    )

    /** Twenty rounds of the Salsa20 core on [x], in place. */
    private fun rounds(x: IntArray) {
        fun q(a: Int, b: Int, c: Int, d: Int) {
            x[b] = x[b] xor Integer.rotateLeft(x[a] + x[d], 7)
            x[c] = x[c] xor Integer.rotateLeft(x[b] + x[a], 9)
            x[d] = x[d] xor Integer.rotateLeft(x[c] + x[b], 13)
            x[a] = x[a] xor Integer.rotateLeft(x[d] + x[c], 18)
        }
        repeat(10) {
            q(0, 4, 8, 12); q(5, 9, 13, 1); q(10, 14, 2, 6); q(15, 3, 7, 11)
            q(0, 1, 2, 3); q(5, 6, 7, 4); q(10, 11, 8, 9); q(15, 12, 13, 14)
        }
    }

    private fun hsalsa20(key: ByteArray, n: ByteArray): ByteArray {
        val x = input(key, word(n, 0), word(n, 4), word(n, 8), word(n, 12))
        rounds(x)
        val out = ByteArray(32)
        intArrayOf(0, 5, 10, 15, 6, 7, 8, 9).forEachIndexed { i, w -> put(out, i * 4, x[w]) }
        x.fill(0)
        return out
    }

    /** [length] bytes of the XSalsa20 key stream for [key] and the 24-byte [nonce]. */
    private fun xsalsa20(key: ByteArray, nonce: ByteArray, length: Int): ByteArray {
        val sub = hsalsa20(key, nonce.copyOfRange(0, 16))
        val out = ByteArray(length)
        val n0 = word(nonce, 16)
        val n1 = word(nonce, 20)
        var block = 0L
        var at = 0
        val x = IntArray(16)
        while (at < length) {
            val j = input(sub, n0, n1, block.toInt(), (block ushr 32).toInt())
            j.copyInto(x)
            rounds(x)
            val bytes = ByteArray(64)
            for (i in 0 until 16) put(bytes, i * 4, x[i] + j[i])
            bytes.copyInto(out, at, 0, minOf(64, length - at))
            at += 64
            block++
        }
        sub.fill(0)
        x.fill(0)
        return out
    }

    // Poly1305 (RFC 8439, section 2.5).

    private val p1305 = BigInteger.ONE.shiftLeft(130) - BigInteger.valueOf(5)
    private val rClamp = BigInteger("0ffffffc0ffffffc0ffffffc0fffffff", 16)
    private val two128 = BigInteger.ONE.shiftLeft(128)

    private fun le(b: ByteArray) = BigInteger(1, b.reversedArray())

    private fun poly1305(message: ByteArray, key: ByteArray): ByteArray {
        val r = le(key.copyOfRange(0, 16)).and(rClamp)
        val s = le(key.copyOfRange(16, 32))
        var acc = BigInteger.ZERO
        var at = 0
        while (at < message.size) {
            val end = minOf(at + 16, message.size)
            val n = le(message.copyOfRange(at, end)).setBit(8 * (end - at))
            acc = (acc + n).multiply(r).mod(p1305)
            at = end
        }
        val tag = (acc + s).mod(two128).toByteArray().reversedArray()
        return ByteArray(16).also { tag.copyInto(it, 0, 0, minOf(16, tag.size)) }
    }
}
