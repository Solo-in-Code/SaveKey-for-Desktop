// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.util.UUID

// MARK: - VariantDictionary (KDBX 4 typed key/value map)

class VariantDictionary() {
    sealed class Value {
        data class UInt32(val value: Long) : Value()
        data class UInt64(val value: Long) : Value()
        data class Bool(val value: Boolean) : Value()
        data class Int32(val value: Int) : Value()
        data class Int64(val value: Long) : Value()
        data class Str(val value: String) : Value()
        class Bytes(val value: ByteArray) : Value() {
            override fun equals(other: Any?) = other is Bytes && other.value.contentEquals(value)
            override fun hashCode() = value.contentHashCode()
        }
    }

    private val items = mutableListOf<Pair<String, Value>>()

    val entries: List<Pair<String, Value>> get() = items

    operator fun get(key: String): Value? = items.firstOrNull { it.first == key }?.second

    operator fun set(key: String, value: Value?) {
        val idx = items.indexOfFirst { it.first == key }
        when {
            idx >= 0 && value != null -> items[idx] = key to value
            idx >= 0 -> items.removeAt(idx)
            value != null -> items.add(key to value)
        }
    }

    internal fun uint64(key: String): Long? = when (val v = this[key]) {
        is Value.UInt64 -> v.value
        is Value.UInt32 -> v.value
        is Value.Int64 -> maxOf(v.value, 0L)
        is Value.Int32 -> maxOf(v.value.toLong(), 0L)
        else -> null
    }

    internal fun bytes(key: String): ByteArray? = (this[key] as? Value.Bytes)?.value

    override fun equals(other: Any?) = other is VariantDictionary && other.items == items
    override fun hashCode() = items.hashCode()

    internal constructor(data: ByteArray) : this() {
        val r = ByteReader(data)
        val version = r.u16()
        if (version and 0xFF00 != 0x0100) throw KdbxException.InvalidHeader("variant dictionary version")
        while (true) {
            val type = r.u8()
            if (type == 0) break
            val key = String(r.bytes(r.i32()), Charsets.UTF_8)
            val raw = r.bytes(r.i32())
            val v = ByteReader(raw)
            val value = when (type) {
                0x04 -> Value.UInt32(v.u32())
                0x05 -> Value.UInt64(v.u64())
                0x08 -> Value.Bool(v.u8() != 0)
                0x0C -> Value.Int32(v.i32())
                0x0D -> Value.Int64(v.u64())
                0x18 -> Value.Str(String(raw, Charsets.UTF_8))
                0x42 -> Value.Bytes(raw)
                else -> continue // unknown types are skipped
            }
            items.add(key to value)
        }
    }

    internal fun serialized(): ByteArray {
        val w = ByteWriter()
        w.u16(0x0100)
        for ((key, value) in items) {
            val keyData = key.toByteArray(Charsets.UTF_8)
            val vw = ByteWriter()
            val type = when (value) {
                is Value.UInt32 -> { vw.u32(value.value); 0x04 }
                is Value.UInt64 -> { vw.u64(value.value); 0x05 }
                is Value.Bool -> { vw.u8(if (value.value) 1 else 0); 0x08 }
                is Value.Int32 -> { vw.i32(value.value); 0x0C }
                is Value.Int64 -> { vw.u64(value.value); 0x0D }
                is Value.Str -> { vw.append(value.value.toByteArray(Charsets.UTF_8)); 0x18 }
                is Value.Bytes -> { vw.append(value.value); 0x42 }
            }
            val valueData = vw.toByteArray()
            w.u8(type)
            w.i32(keyData.size); w.append(keyData)
            w.i32(valueData.size); w.append(valueData)
        }
        w.u8(0)
        return w.toByteArray()
    }
}

// MARK: - Ciphers

enum class Cipher(val displayName: String) {
    AES256("AES-256"),
    CHACHA20("ChaCha20");

    internal val uuid: UUID get() = if (this == AES256) AES_UUID else CHACHA_UUID
    internal val ivLength: Int get() = if (this == AES256) 16 else 12

    internal fun encrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = when (this) {
        AES256 -> Aes.cbcEncrypt(key, iv, data)
        CHACHA20 -> data.copyOf().also { ChaCha20(key, iv).xor(it) }
    }

    internal fun decrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = when (this) {
        AES256 -> Aes.cbcDecrypt(key, iv, data)
        CHACHA20 -> data.copyOf().also { ChaCha20(key, iv).xor(it) }
    }

    companion object {
        internal val AES_UUID: UUID = UUID.fromString("31C1F2E6-BF71-4350-BE58-05216AFC5AFF")
        internal val CHACHA_UUID: UUID = UUID.fromString("D6038A2B-8B6F-4CB5-A524-339A31DBB59A")
        internal val TWOFISH_UUID: UUID = UUID.fromString("AD68F29F-576F-4BB9-A36A-D47AF965346C")

        internal fun fromUuid(uuid: UUID): Cipher = when (uuid) {
            AES_UUID -> AES256
            CHACHA_UUID -> CHACHA20
            TWOFISH_UUID -> throw KdbxException.UnsupportedCipher("Twofish")
            else -> throw KdbxException.UnsupportedCipher(uuid.uuidString)
        }
    }
}

// MARK: - Key derivation

sealed class KdfParameters {
    /** AES-KDF. [rounds] is unsigned in the file. */
    class Aes(val rounds: Long, val seed: ByteArray) : KdfParameters() {
        override fun equals(other: Any?) = other is Aes && other.rounds == rounds && other.seed.contentEquals(seed)
        override fun hashCode() = 31 * rounds.hashCode() + seed.contentHashCode()
    }

    class Argon2(
        val variant: Argon2Variant, // D or ID
        val salt: ByteArray,
        val iterations: Long,
        val memoryBytes: Long,
        val parallelism: Int,
        val version: Int = 0x13,
        val secret: ByteArray? = null,
        val associatedData: ByteArray? = null,
    ) : KdfParameters() {
        fun copy(salt: ByteArray = this.salt) =
            Argon2(variant, salt, iterations, memoryBytes, parallelism, version, secret, associatedData)

        override fun equals(other: Any?) = other is Argon2 && other.variant == variant &&
            other.salt.contentEquals(salt) && other.iterations == iterations &&
            other.memoryBytes == memoryBytes && other.parallelism == parallelism && other.version == version &&
            other.secret.contentEquals(secret) && other.associatedData.contentEquals(associatedData)

        override fun hashCode() = salt.contentHashCode()
    }

    val displayName: String
        get() = when (this) {
            is Aes -> "AES-KDF"
            is Argon2 -> if (variant == Argon2Variant.ID) "Argon2id" else "Argon2d"
        }

    /** Same algorithm and cost, new random salt or seed. */
    fun withNewSalt(): KdfParameters = when (this) {
        is Aes -> Aes(rounds, SecureRandom.bytes(32))
        is Argon2 -> copy(salt = SecureRandom.bytes(32))
    }

    internal val dictionary: VariantDictionary
        get() = VariantDictionary().also { d ->
            when (this) {
                is Aes -> {
                    d["\$UUID"] = VariantDictionary.Value.Bytes(AES_KDF_UUID.toBytes())
                    d["R"] = VariantDictionary.Value.UInt64(rounds)
                    d["S"] = VariantDictionary.Value.Bytes(seed)
                }
                is Argon2 -> {
                    val uuid = if (variant == Argon2Variant.D) ARGON2D_UUID else ARGON2ID_UUID
                    d["\$UUID"] = VariantDictionary.Value.Bytes(uuid.toBytes())
                    d["S"] = VariantDictionary.Value.Bytes(salt)
                    d["P"] = VariantDictionary.Value.UInt32(parallelism.toLong())
                    d["M"] = VariantDictionary.Value.UInt64(memoryBytes)
                    d["I"] = VariantDictionary.Value.UInt64(iterations)
                    d["V"] = VariantDictionary.Value.UInt32(version.toLong())
                    secret?.let { d["K"] = VariantDictionary.Value.Bytes(it) }
                    associatedData?.let { d["A"] = VariantDictionary.Value.Bytes(it) }
                }
            }
        }

    /** Derives the 32-byte transformed key from the composite key. */
    fun transform(compositeKey: ByteArray): ByteArray = when (this) {
        is Aes -> Hash.sha256(io.github.soloincode.savekey.core.Aes.ecbEncryptRounds(seed, compositeKey, rounds))
        is Argon2 -> {
            if (iterations !in 1..0xFFFF_FFFFL || memoryBytes / 1024 !in 1..Int.MAX_VALUE.toLong()) {
                throw KdbxException.InvalidKdfParameters
            }
            io.github.soloincode.savekey.core.Argon2.hash(
                password = compositeKey, salt = salt, secret = secret ?: ByteArray(0),
                associatedData = associatedData ?: ByteArray(0),
                iterations = iterations.toInt(), memoryKiB = (memoryBytes / 1024).toInt(),
                parallelism = parallelism, outputLength = 32, variant = variant, version = version,
            )
        }
    }

    companion object {
        internal val AES_KDF_UUID: UUID = UUID.fromString("C9D9F39A-628A-4460-BF74-0D08C18A4FEA")
        internal val ARGON2D_UUID: UUID = UUID.fromString("EF636DDF-8C29-444B-91F7-A9A403E30A0C")
        internal val ARGON2ID_UUID: UUID = UUID.fromString("9E298B19-56DB-4773-B23D-FC3EC6F0A1E6")

        /** Defaults for new databases on a phone (same as iOS). */
        fun defaultArgon2id(): KdfParameters =
            Argon2(Argon2Variant.ID, SecureRandom.bytes(32), iterations = 4, memoryBytes = 64L * 1024 * 1024, parallelism = 2)

        fun defaultAes(): KdfParameters = Aes(2_000_000, SecureRandom.bytes(32))

        internal fun from(d: VariantDictionary): KdfParameters {
            val uuidBytes = d.bytes("\$UUID")
            if (uuidBytes == null || uuidBytes.size != 16) throw KdbxException.InvalidKdfParameters
            return when (val uuid = uuidFromBytes(uuidBytes)) {
                AES_KDF_UUID -> {
                    val rounds = d.uint64("R")
                    val seed = d.bytes("S")
                    if (rounds == null || seed == null || seed.size != 32) throw KdbxException.InvalidKdfParameters
                    Aes(rounds, seed)
                }
                ARGON2D_UUID, ARGON2ID_UUID -> {
                    val salt = d.bytes("S")
                    val iterations = d.uint64("I")
                    val memory = d.uint64("M")
                    val parallelism = d.uint64("P")
                    if (salt == null || iterations == null || memory == null || parallelism == null) {
                        throw KdbxException.InvalidKdfParameters
                    }
                    Argon2(
                        variant = if (uuid == ARGON2D_UUID) Argon2Variant.D else Argon2Variant.ID,
                        salt = salt, iterations = iterations, memoryBytes = memory,
                        parallelism = parallelism.coerceIn(0L, 0xFFFF_FFFFL).toInt(),
                        version = (d.uint64("V") ?: 0x13L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                        secret = d.bytes("K"), associatedData = d.bytes("A"),
                    )
                }
                else -> throw KdbxException.UnsupportedKdf(uuid.uuidString)
            }
        }
    }
}
