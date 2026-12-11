// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/**
 * The master key of a database: SHA-256 over the hashes of its parts (password and/or key file).
 * Only the 32-byte result is kept.
 */
class CompositeKey private constructor(val rawKey: ByteArray) {
    override fun equals(other: Any?) = other is CompositeKey && other.rawKey.contentEquals(rawKey)
    override fun hashCode() = rawKey.contentHashCode()

    companion object {
        /**
         * @param password `null` means "no password"; an empty string is a valid (empty) password.
         * @param keyFileData contents of a key file, if any.
         */
        fun of(password: String?, keyFileData: ByteArray?): CompositeKey {
            val parts = mutableListOf<ByteArray>()
            if (password != null) parts.add(Hash.sha256(password.toByteArray(Charsets.UTF_8)))
            if (keyFileData != null) parts.add(KeyFile.key(keyFileData))
            if (parts.isEmpty()) throw KdbxException.InvalidCredentials
            return CompositeKey(Hash.sha256(*parts.toTypedArray()))
        }

        /** Restores a key saved earlier from [rawKey] (for example by biometric unlock). */
        fun fromRawKey(rawKey: ByteArray) = CompositeKey(rawKey.copyOf())
    }
}

object KeyFile {
    /** Derives the 32-byte key from key file contents, in every format KeePass understands. */
    fun key(data: ByteArray): ByteArray {
        if (data.isEmpty()) throw KdbxException.InvalidKeyFile
        parseXml(data)?.let { return it }
        if (data.size == 32) return data.copyOf()
        if (data.size == 64 && data.all { it in 0..127 }) {
            hexToBytes(String(data, Charsets.US_ASCII))?.takeIf { it.size == 32 }?.let { return it }
        }
        return Hash.sha256(data)
    }

    /** Creates a new random key file in the KeePass 2.x XML format (version 2.0). */
    fun generate(): ByteArray {
        val key = SecureRandom.bytes(32)
        val hash = Hash.sha256(key).copyOf(4).toHex().uppercase()
        val groups = key.toHex().uppercase().chunked(8)
        val lines = groups.chunked(4).map { it.joinToString(" ") }
        val xml = buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            append("<KeyFile>\n")
            append("\t<Meta>\n")
            append("\t\t<Version>2.0</Version>\n")
            append("\t</Meta>\n")
            append("\t<Key>\n")
            append("\t\t<Data Hash=\"").append(hash).append("\">\n")
            append("\t\t\t").append(lines.joinToString("\n\t\t\t")).append('\n')
            append("\t\t</Data>\n")
            append("\t</Key>\n")
            append("</KeyFile>\n")
        }
        return xml.toByteArray(Charsets.UTF_8)
    }

    private fun parseXml(data: ByteArray): ByteArray? {
        if (data.size >= 64 * 1024) return null
        val head = String(data, 0, minOf(256, data.size), Charsets.UTF_8)
        if (!head.contains("<KeyFile") && !head.contains("<?xml")) return null
        val root = try {
            XmlTree.parse(data, null)
        } catch (_: KdbxException) {
            return null
        }
        if (root.name != "KeyFile") return null
        val version = root.child("Meta")?.child("Version")?.text?.trim() ?: ""
        val dataNode = root.child("Key")?.child("Data") ?: return null
        val text = dataNode.text.trim()
        return if (version.startsWith("2")) {
            val key = hexToBytes(text)?.takeIf { it.size == 32 } ?: throw KdbxException.InvalidKeyFile
            dataNode.attribute("Hash")?.let { hashAttr ->
                val expected = hexToBytes(hashAttr)
                if (expected == null || !Hash.sha256(key).copyOf(4).contentEquals(expected)) {
                    throw KdbxException.InvalidKeyFile
                }
            }
            key
        } else {
            base64Decode(text)?.takeIf { it.size == 32 } ?: throw KdbxException.InvalidKeyFile
        }
    }
}
