// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.bouncycastle.crypto.engines.ChaCha7539Engine
import org.bouncycastle.crypto.engines.Salsa20Engine
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher as JCipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object Hash {
    fun sha256(vararg parts: ByteArray): ByteArray = digest("SHA-256", parts)
    fun sha512(vararg parts: ByteArray): ByteArray = digest("SHA-512", parts)

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    private fun digest(algorithm: String, parts: Array<out ByteArray>): ByteArray {
        val md = MessageDigest.getInstance(algorithm)
        parts.forEach { md.update(it) }
        return md.digest()
    }
}

internal object Aes {
    fun cbcEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray =
        cbc(JCipher.ENCRYPT_MODE, key, iv, plaintext)

    fun cbcDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray =
        cbc(JCipher.DECRYPT_MODE, key, iv, ciphertext)

    private fun cbc(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        if (key.size != 32 || iv.size != 16) throw KdbxException.InvalidKeyOrIv
        return try {
            JCipher.getInstance("AES/CBC/PKCS5Padding").run {
                init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                doFinal(data)
            }
        } catch (e: GeneralSecurityException) {
            throw KdbxException.CryptoFailure(e.javaClass.simpleName)
        }
    }

    /** AES-KDF: encrypts [data] with [key] in ECB mode, [rounds] times. */
    fun ecbEncryptRounds(key: ByteArray, data: ByteArray, rounds: Long): ByteArray {
        if (key.size != 32 || data.size % 16 != 0) throw KdbxException.InvalidKeyOrIv
        val cipher = JCipher.getInstance("AES/ECB/NoPadding")
        cipher.init(JCipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        var buffer = data.copyOf()
        var out = ByteArray(buffer.size)
        var r = 0L
        // rounds is unsigned in the file; a negative value means "more than Long.MAX_VALUE".
        while (java.lang.Long.compareUnsigned(r, rounds) < 0) {
            cipher.update(buffer, 0, buffer.size, out, 0)
            val t = buffer; buffer = out; out = t
            r++
        }
        return buffer
    }
}

/** A stream cipher used to XOR data in place, keeping its position between calls. */
interface KeystreamCipher {
    fun xor(data: ByteArray)
}

/** ChaCha20 as in RFC 7539 (96-bit nonce, counter from 0). */
class ChaCha20(key: ByteArray, nonce: ByteArray) : KeystreamCipher {
    private val engine = ChaCha7539Engine()

    init {
        if (key.size != 32 || nonce.size != 12) throw KdbxException.InvalidKeyOrIv
        engine.init(true, ParametersWithIV(KeyParameter(key), nonce))
    }

    override fun xor(data: ByteArray) {
        engine.processBytes(data, 0, data.size, data, 0)
    }
}

/** Salsa20/20 with a 64-bit nonce (KDBX 3.1 protected values). */
class Salsa20(key: ByteArray, nonce: ByteArray) : KeystreamCipher {
    private val engine = Salsa20Engine()

    init {
        if (key.size != 32 || nonce.size != 8) throw KdbxException.InvalidKeyOrIv
        engine.init(true, ParametersWithIV(KeyParameter(key), nonce))
    }

    override fun xor(data: ByteArray) {
        engine.processBytes(data, 0, data.size, data, 0)
    }
}

enum class Argon2Variant { D, I, ID }

/**
 * Argon2 key derivation. The default runs Bouncy Castle's pure-Java code, which works everywhere
 * (unit tests on a computer included). The app can swap in faster native code with [implementation].
 */
object Argon2 {
    fun interface Implementation {
        fun hash(
            password: ByteArray, salt: ByteArray, secret: ByteArray, associatedData: ByteArray,
            iterations: Int, memoryKiB: Int, parallelism: Int, outputLength: Int,
            variant: Argon2Variant, version: Int,
        ): ByteArray
    }

    @Volatile
    var implementation: Implementation = Implementation(::bouncyCastle)

    fun hash(
        password: ByteArray, salt: ByteArray, secret: ByteArray = ByteArray(0),
        associatedData: ByteArray = ByteArray(0), iterations: Int, memoryKiB: Int, parallelism: Int,
        outputLength: Int = 32, variant: Argon2Variant, version: Int = 0x13,
    ): ByteArray {
        if (parallelism < 1 || parallelism > 0xFFFFFF || iterations < 1 || salt.size < 8 ||
            memoryKiB < 8 * parallelism || outputLength < 4 || (version != 0x10 && version != 0x13)
        ) throw KdbxException.InvalidKdfParameters
        return implementation.hash(
            password, salt, secret, associatedData, iterations, memoryKiB, parallelism, outputLength,
            variant, version,
        )
    }

    private fun bouncyCastle(
        password: ByteArray, salt: ByteArray, secret: ByteArray, associatedData: ByteArray,
        iterations: Int, memoryKiB: Int, parallelism: Int, outputLength: Int,
        variant: Argon2Variant, version: Int,
    ): ByteArray {
        val type = when (variant) {
            Argon2Variant.D -> Argon2Parameters.ARGON2_d
            Argon2Variant.I -> Argon2Parameters.ARGON2_i
            Argon2Variant.ID -> Argon2Parameters.ARGON2_id
        }
        val params = Argon2Parameters.Builder(type)
            .withVersion(if (version == 0x10) Argon2Parameters.ARGON2_VERSION_10 else Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(iterations)
            .withMemoryAsKB(memoryKiB)
            .withParallelism(parallelism)
            .withSalt(salt)
            .withSecret(secret)
            .withAdditional(associatedData)
            .build()
        val out = ByteArray(outputLength)
        Argon2BytesGenerator().apply { init(params) }.generateBytes(password, out)
        return out
    }
}

internal object Gzip {
    fun decompress(data: ByteArray): ByteArray {
        if (data.isEmpty()) return ByteArray(0)
        return try {
            GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
        } catch (_: java.io.IOException) {
            throw KdbxException.CompressionFailure
        }
    }

    fun compress(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }
}
