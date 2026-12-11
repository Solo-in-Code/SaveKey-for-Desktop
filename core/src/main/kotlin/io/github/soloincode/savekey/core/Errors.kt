// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/**
 * Errors raised while reading or writing a database. Mirrors `KDBXError` in the iOS engine,
 * so both apps report the same problems. [message] is the English text; the app translates it.
 */
sealed class KdbxException(message: String) : Exception(message) {
    object NotAKeePassFile : KdbxException("This file is not a KeePass database.") {
        private fun readResolve(): Any = NotAKeePassFile
    }

    data class UnsupportedVersion(val version: Long) :
        KdbxException("Unsupported KeePass database version (0x${version.toString(16)}).")

    object Kdb1NotSupported : KdbxException(
        "Legacy KeePass 1.x (.kdb) databases are not supported. Convert it to .kdbx with KeePass 2 first."
    ) {
        private fun readResolve(): Any = Kdb1NotSupported
    }

    data class UnsupportedCipher(val cipher: String) : KdbxException(
        "Unsupported encryption algorithm ($cipher). Twofish databases can be converted to AES or ChaCha20 in KeePass/KeePassXC."
    )

    data class UnsupportedKdf(val kdf: String) : KdbxException("Unsupported key derivation function ($kdf).")

    object InvalidKdfParameters : KdbxException("The key derivation parameters are invalid.") {
        private fun readResolve(): Any = InvalidKdfParameters
    }

    data class InvalidHeader(val detail: String) : KdbxException("The database header is invalid: $detail.")

    object InvalidCredentials : KdbxException("Wrong password or key file.") {
        private fun readResolve(): Any = InvalidCredentials
    }

    data class Corrupted(val detail: String) : KdbxException("The database is corrupted: $detail.")

    object InvalidKeyOrIv : KdbxException("Internal error: invalid key or IV length.") {
        private fun readResolve(): Any = InvalidKeyOrIv
    }

    data class CryptoFailure(val detail: String) : KdbxException("Encryption error: $detail.")

    object CompressionFailure : KdbxException("Could not decompress the database.") {
        private fun readResolve(): Any = CompressionFailure
    }

    data class XmlParseFailure(val detail: String) : KdbxException("Could not read the database contents: $detail.")

    object InvalidKeyFile : KdbxException("The key file could not be read.") {
        private fun readResolve(): Any = InvalidKeyFile
    }
}
