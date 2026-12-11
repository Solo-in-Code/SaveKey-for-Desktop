// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/** Reads KDBX 3.1 / 4.0 / 4.1 files and writes KDBX 4.x. Port of `KDBX.swift`. */
object Kdbx {
    const val VERSION_31: Long = 0x0003_0001
    const val VERSION_40: Long = 0x0004_0000
    const val VERSION_41: Long = 0x0004_0001

    private const val SIGNATURE_1: Long = 0x9AA2_D903
    private const val SIGNATURE_2: Long = 0xB54B_FB67
    private const val SIGNATURE_2_PRE: Long = 0xB54B_FB66
    private const val SIGNATURE_KDB1: Long = 0xB54B_FB65

    // Outer header fields
    private const val H_END = 0
    private const val H_CIPHER_ID = 2
    private const val H_COMPRESSION_FLAGS = 3
    private const val H_MASTER_SEED = 4
    private const val H_TRANSFORM_SEED = 5
    private const val H_TRANSFORM_ROUNDS = 6
    private const val H_ENCRYPTION_IV = 7
    private const val H_PROTECTED_STREAM_KEY = 8
    private const val H_STREAM_START_BYTES = 9
    private const val H_INNER_RANDOM_STREAM_ID = 10
    private const val H_KDF_PARAMETERS = 11
    private const val H_PUBLIC_CUSTOM_DATA = 12

    // Inner header fields (KDBX 4)
    private const val I_END = 0
    private const val I_STREAM_ID = 1
    private const val I_STREAM_KEY = 2
    private const val I_BINARY = 3

    private val SALSA_NONCE = byteArrayOf(0xE8.toByte(), 0x30, 0x09, 0x4B, 0x97.toByte(), 0x20, 0x5D, 0x2A)

    fun isKeePassFile(data: ByteArray): Boolean {
        if (data.size < 8) return false
        val r = ByteReader(data)
        val s1 = r.u32()
        val s2 = r.u32()
        return s1 == SIGNATURE_1 && (s2 == SIGNATURE_2 || s2 == SIGNATURE_2_PRE || s2 == SIGNATURE_KDB1)
    }

    // MARK: - Reading

    fun open(data: ByteArray, key: CompositeKey): Database {
        val r = ByteReader(data)
        if (data.size < 12 || r.u32() != SIGNATURE_1) throw KdbxException.NotAKeePassFile
        val sig2 = r.u32()
        if (sig2 == SIGNATURE_KDB1) throw KdbxException.Kdb1NotSupported
        if (sig2 != SIGNATURE_2 && sig2 != SIGNATURE_2_PRE) throw KdbxException.NotAKeePassFile
        val version = r.u32()
        val major = version shr 16
        if (major < 2 || major > 4) throw KdbxException.UnsupportedVersion(version)
        val isV4 = major == 4L

        val fields = HashMap<Int, ByteArray>()
        while (true) {
            val id = r.u8()
            val size = if (isV4) r.i32() else r.u16()
            val value = r.bytes(size)
            if (id == H_END) break
            fields[id] = value
        }
        val headerBytes = data.copyOfRange(0, r.offset)

        val cipherBytes = fields[H_CIPHER_ID]
        if (cipherBytes == null || cipherBytes.size != 16) throw KdbxException.InvalidHeader("missing cipher")
        val cipher = Cipher.fromUuid(uuidFromBytes(cipherBytes))
        var compression = false
        fields[H_COMPRESSION_FLAGS]?.let {
            val flag = ByteReader(it).u32()
            if (flag > 1) throw KdbxException.InvalidHeader("unknown compression")
            compression = flag == 1L
        }
        val masterSeed = fields[H_MASTER_SEED]
        if (masterSeed == null || masterSeed.size != 32) throw KdbxException.InvalidHeader("missing master seed")
        val iv = fields[H_ENCRYPTION_IV]
        if (iv == null || iv.size != cipher.ivLength) throw KdbxException.InvalidHeader("invalid encryption IV")

        val kdf: KdfParameters = if (isV4) {
            val kdfData = fields[H_KDF_PARAMETERS] ?: throw KdbxException.InvalidHeader("missing KDF")
            KdfParameters.from(VariantDictionary(kdfData))
        } else {
            val seed = fields[H_TRANSFORM_SEED]
            val roundsData = fields[H_TRANSFORM_ROUNDS]
            if (seed == null || seed.size != 32 || roundsData == null) {
                throw KdbxException.InvalidHeader("missing transform parameters")
            }
            KdfParameters.Aes(ByteReader(roundsData).u64(), seed)
        }

        val transformed = kdf.transform(key.rawKey)
        val masterKey = Hash.sha256(masterSeed, transformed)

        val payload: ByteArray
        val binaries = HashMap<Int, Attachment>()
        val protectedStream: KeystreamCipher?

        if (isV4) {
            val storedHash = r.bytes(32)
            if (!Hash.sha256(headerBytes).contentEquals(storedHash)) throw KdbxException.Corrupted("header checksum mismatch")
            val storedHmac = r.bytes(32)
            val hmacBase = Hash.sha512(masterSeed, transformed, byteArrayOf(1))
            val headerHmac = Hash.hmacSha256(blockHmacKey(-1L, hmacBase), headerBytes)
            if (!headerHmac.constantTimeEquals(storedHmac)) throw KdbxException.InvalidCredentials

            val encrypted = readHmacBlocks(r, hmacBase)
            val decrypted = cipher.decrypt(masterKey, iv, encrypted)
            val plain = if (compression) Gzip.decompress(decrypted) else decrypted

            val ir = ByteReader(plain)
            var streamId = 0L
            var streamKey = ByteArray(0)
            var binaryIndex = 0
            while (true) {
                val id = ir.u8()
                val size = ir.i32()
                if (size < 0) throw KdbxException.Corrupted("inner header")
                val value = ir.bytes(size)
                when (id) {
                    I_END -> {}
                    I_STREAM_ID -> streamId = ByteReader(value).u32()
                    I_STREAM_KEY -> streamKey = value
                    I_BINARY -> {
                        if (value.isEmpty()) throw KdbxException.Corrupted("binary")
                        binaries[binaryIndex] = Attachment("", value.copyOfRange(1, value.size), value[0].toInt() and 1 == 1)
                        binaryIndex++
                    }
                }
                if (id == I_END) break
            }
            protectedStream = makeInnerStream(streamId, streamKey)
            payload = plain.copyOfRange(ir.offset, plain.size)
        } else {
            val startBytes = fields[H_STREAM_START_BYTES] ?: throw KdbxException.InvalidHeader("missing stream start bytes")
            val encrypted = data.copyOfRange(r.offset, data.size)
            // With a wrong key, AES-CBC usually fails on the padding; both mean wrong credentials.
            val decrypted = try {
                cipher.decrypt(masterKey, iv, encrypted)
            } catch (_: KdbxException.CryptoFailure) {
                throw KdbxException.InvalidCredentials
            }
            if (decrypted.size < startBytes.size ||
                !decrypted.copyOf(startBytes.size).constantTimeEquals(startBytes)
            ) throw KdbxException.InvalidCredentials
            val unhashed = readHashedBlocks(ByteReader(decrypted, startBytes.size))
            payload = if (compression) Gzip.decompress(unhashed) else unhashed
            val idData = (fields[H_INNER_RANDOM_STREAM_ID] ?: ByteArray(4)).copyOf(4)
            protectedStream = makeInnerStream(ByteReader(idData).u32(), fields[H_PROTECTED_STREAM_KEY] ?: ByteArray(0))
        }

        val xml = XmlTree.parse(payload, protectedStream)
        val db = Database(Meta(), KPGroup(name = ""), DatabaseSettings(version, cipher, compression, kdf))
        db.publicCustomData = fields[H_PUBLIC_CUSTOM_DATA]
        XmlMapping.read(xml, binaries, db)
        db.transformCache = Database.TransformCache(key.rawKey.copyOf(), kdf, transformed)
        return db
    }

    private fun makeInnerStream(id: Long, key: ByteArray): KeystreamCipher? = when (id) {
        0L -> null
        2L -> Salsa20(Hash.sha256(key), SALSA_NONCE)
        3L -> {
            val h = Hash.sha512(key)
            ChaCha20(h.copyOfRange(0, 32), h.copyOfRange(32, 44))
        }
        else -> throw KdbxException.InvalidHeader("unsupported inner stream $id")
    }

    /** Key for HMAC block [index]; index -1 (all bits set) is the header. */
    private fun blockHmacKey(index: Long, base: ByteArray): ByteArray = Hash.sha512(le64(index), base)

    private fun readHmacBlocks(r: ByteReader, base: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var index = 0L
        while (true) {
            val hmac = r.bytes(32)
            val size = r.i32()
            if (size < 0) throw KdbxException.Corrupted("negative block size")
            val block = r.bytes(size)
            val expected = Hash.hmacSha256(blockHmacKey(index, base), le64(index) + le32(size) + block)
            if (!expected.constantTimeEquals(hmac)) throw KdbxException.Corrupted("block $index failed integrity check")
            if (size == 0) break
            out.write(block)
            index++
        }
        return out.toByteArray()
    }

    private fun readHashedBlocks(r: ByteReader): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var expectedIndex = 0L
        while (true) {
            val index = r.u32()
            if (index != expectedIndex) throw KdbxException.Corrupted("block order")
            val hash = r.bytes(32)
            val size = r.i32()
            if (size < 0) throw KdbxException.Corrupted("negative block size")
            if (size == 0) {
                if (hash.any { it.toInt() != 0 }) throw KdbxException.Corrupted("final block")
                break
            }
            val block = r.bytes(size)
            if (!Hash.sha256(block).contentEquals(hash)) throw KdbxException.Corrupted("block $index failed integrity check")
            out.write(block)
            expectedIndex++
        }
        return out.toByteArray()
    }

    // MARK: - Writing

    /**
     * Writes the database as KDBX 4. Reuses the cached derived key when the master key and
     * KDF settings are unchanged, so saving is fast.
     */
    fun save(db: Database, key: CompositeKey): ByteArray = prepareSave(db, key).bytes()

    /**
     * A save in two steps. [prepareSave] reads the database (quick: it builds the XML); call it where
     * the database is edited, e.g. on the main thread. [PreparedSave.bytes] does the slow part (key
     * derivation if not cached, compression, encryption) and can run on any thread, while the
     * database is edited again.
     */
    class PreparedSave internal constructor(private val work: () -> ByteArray) {
        fun bytes(): ByteArray = work()
    }

    fun prepareSave(db: Database, key: CompositeKey): PreparedSave {
        val settings = db.settings.copy()
        val v41 = XmlMapping.needsVersion41(db) || settings.formatVersion >= VERSION_41
        val version = if (v41) VERSION_41 else VERSION_40
        val rawKey = key.rawKey.copyOf()
        val cache = db.transformCache
        val cached = if (cache != null && cache.rawKey.contentEquals(rawKey) && cache.kdf == settings.kdf) cache.transformed else null
        val publicCustomData = db.publicCustomData?.copyOf()
        val pool = XmlMapping.BinaryPool()
        db.meta.generator = "SaveKey"
        val document = XmlMapping.buildDocument(db, pool, v41)
        db.settings.formatVersion = version
        return PreparedSave { finishSave(db, settings, version, rawKey, cached, publicCustomData, pool, document) }
    }

    private fun finishSave(
        db: Database,
        settings: DatabaseSettings,
        version: Long,
        rawKey: ByteArray,
        cached: ByteArray?,
        publicCustomData: ByteArray?,
        pool: XmlMapping.BinaryPool,
        document: XNode,
    ): ByteArray {
        val transformed = cached ?: settings.kdf.transform(rawKey).also {
            db.transformCache = Database.TransformCache(rawKey.copyOf(), settings.kdf, it)
        }
        val masterSeed = SecureRandom.bytes(32)
        val iv = SecureRandom.bytes(settings.cipher.ivLength)
        val innerKey = SecureRandom.bytes(64)

        // Outer header
        val h = ByteWriter()
        h.u32(SIGNATURE_1); h.u32(SIGNATURE_2); h.u32(version)
        fun field(id: Int, value: ByteArray) {
            h.u8(id); h.i32(value.size); h.append(value)
        }
        field(H_CIPHER_ID, settings.cipher.uuid.toBytes())
        field(H_COMPRESSION_FLAGS, le32(if (settings.compression) 1 else 0))
        field(H_MASTER_SEED, masterSeed)
        field(H_ENCRYPTION_IV, iv)
        field(H_KDF_PARAMETERS, settings.kdf.dictionary.serialized())
        publicCustomData?.let { field(H_PUBLIC_CUSTOM_DATA, it) }
        field(H_END, byteArrayOf(0x0D, 0x0A, 0x0D, 0x0A))
        val headerBytes = h.toByteArray()

        val hmacBase = Hash.sha512(masterSeed, transformed, byteArrayOf(1))
        val masterKey = Hash.sha256(masterSeed, transformed)

        // Inner header + XML
        val inner = ByteWriter()
        fun innerField(id: Int, value: ByteArray) {
            inner.u8(id); inner.i32(value.size); inner.append(value)
        }
        innerField(I_STREAM_ID, le32(3))
        innerField(I_STREAM_KEY, innerKey)
        for (b in pool.items) innerField(I_BINARY, byteArrayOf(if (b.isProtected) 1 else 0) + b.data)
        innerField(I_END, ByteArray(0))
        val stream = makeInnerStream(3, innerKey)
        val plain = inner.toByteArray() + XmlTree.serialize(document, stream)

        val compressed = if (settings.compression) Gzip.compress(plain) else plain
        val encrypted = settings.cipher.encrypt(masterKey, iv, compressed)

        val out = ByteWriter()
        out.append(headerBytes)
        out.append(Hash.sha256(headerBytes))
        out.append(Hash.hmacSha256(blockHmacKey(-1L, hmacBase), headerBytes))

        val blockSize = 1024 * 1024
        var index = 0L
        var offset = 0
        while (true) {
            val end = minOf(offset + blockSize, encrypted.size)
            val block = encrypted.copyOfRange(offset, end)
            out.append(Hash.hmacSha256(blockHmacKey(index, hmacBase), le64(index) + le32(block.size) + block))
            out.i32(block.size)
            out.append(block)
            if (block.isEmpty()) break
            offset = end
            index++
        }

        return out.toByteArray()
    }
}
