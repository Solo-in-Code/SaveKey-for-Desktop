// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/** The key derivation functions a database can use. */
enum class KdfChoice(val displayName: String) {
    ARGON2ID("Argon2id"),
    ARGON2D("Argon2d"),
    AES("AES-KDF"),
}

/**
 * Encryption settings being edited, shared by "New database" and "Database settings" (a port of
 * the iPhone app's SecurityDraft). The defaults are the iPhone's: AES-256 with Argon2id, 64 MiB,
 * 4 iterations, 2 lanes.
 */
data class SecurityDraft(
    val cipher: Cipher = Cipher.AES256,
    val kdf: KdfChoice = KdfChoice.ARGON2ID,
    val iterations: Int = 4,
    val memoryMiB: Int = 64,
    val parallelism: Int = 2,
    val aesRounds: Long = 2_000_000,
    val compression: Boolean = true,
) {
    /** Settings to save, keeping the existing salt when the key derivation did not change. */
    fun makeSettings(base: DatabaseSettings?): DatabaseSettings {
        val s = base?.copy() ?: DatabaseSettings()
        s.cipher = cipher
        s.compression = compression
        s.kdf = if (base != null && from(base).sameKdf(this)) base.kdf else newKdf()
        return s
    }

    fun sameKdf(other: SecurityDraft): Boolean = kdf == other.kdf && when (kdf) {
        KdfChoice.AES -> aesRounds == other.aesRounds
        else -> iterations == other.iterations && memoryMiB == other.memoryMiB && parallelism == other.parallelism
    }

    private fun newKdf(): KdfParameters = when (kdf) {
        KdfChoice.AES -> KdfParameters.Aes(aesRounds.coerceAtLeast(1), SecureRandom.bytes(32))
        else -> KdfParameters.Argon2(
            if (kdf == KdfChoice.ARGON2D) Argon2Variant.D else Argon2Variant.ID,
            SecureRandom.bytes(32),
            iterations = iterations.coerceAtLeast(1).toLong(),
            memoryBytes = memoryMiB.coerceAtLeast(1).toLong() * 1024 * 1024,
            parallelism = parallelism.coerceAtLeast(1),
        )
    }

    /**
     * Measures this phone and returns the draft with the cost set so that unlocking takes about one
     * second: AES-KDF rounds, or Argon2 iterations at the chosen memory and parallelism. Slow: run it
     * in the background.
     */
    fun calibrated(): SecurityDraft {
        val key = SecureRandom.bytes(32)
        return when (kdf) {
            KdfChoice.AES -> {
                val rounds = 200_000L
                val start = System.nanoTime()
                KdfParameters.Aes(rounds, SecureRandom.bytes(32)).transform(key)
                val seconds = ((System.nanoTime() - start) / 1e9).coerceAtLeast(0.001)
                copy(aesRounds = ((rounds / seconds).toLong() / 1_000 * 1_000).coerceAtLeast(1_000))
            }
            else -> {
                val one = copy(iterations = 1).newKdf()
                val start = System.nanoTime()
                one.transform(key)
                val seconds = ((System.nanoTime() - start) / 1e9).coerceAtLeast(0.001)
                copy(iterations = (1.0 / seconds).toInt().coerceIn(1, 100))
            }
        }
    }

    companion object {
        fun from(settings: DatabaseSettings): SecurityDraft = when (val k = settings.kdf) {
            is KdfParameters.Aes -> SecurityDraft(
                cipher = settings.cipher, kdf = KdfChoice.AES, aesRounds = k.rounds, compression = settings.compression,
            )
            is KdfParameters.Argon2 -> SecurityDraft(
                cipher = settings.cipher,
                kdf = if (k.variant == Argon2Variant.D) KdfChoice.ARGON2D else KdfChoice.ARGON2ID,
                iterations = k.iterations.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                memoryMiB = (k.memoryBytes / (1024 * 1024)).coerceIn(1, Int.MAX_VALUE.toLong()).toInt(),
                parallelism = k.parallelism,
                compression = settings.compression,
            )
        }
    }
}

// MARK: - Changes to the database as a whole

/** The master key was changed: a new salt, so the key derived for the old one is never reused. */
fun Database.noteMasterKeyChanged() {
    meta.masterKeyChanged = keepassNow()
    settings.kdf = settings.kdf.withNewSalt()
}

/** New encryption settings; the next save derives the key again. */
fun Database.applySettings(newSettings: DatabaseSettings) {
    settings = newSettings
    meta.settingsChanged = keepassNow()
}

/** The general part of Database settings. Returns true if anything changed. */
fun Database.updateGeneral(
    name: String,
    description: String,
    defaultUserName: String,
    recycleBinEnabled: Boolean,
    historyMaxItems: Int,
    historyMaxSize: Int,
): Boolean {
    val now = keepassNow()
    var changed = false
    if (meta.databaseName != name) {
        meta.databaseName = name
        meta.databaseNameChanged = now
        changed = true
    }
    if (meta.databaseDescription != description) {
        meta.databaseDescription = description
        meta.databaseDescriptionChanged = now
        changed = true
    }
    if (meta.defaultUserName != defaultUserName) {
        meta.defaultUserName = defaultUserName
        meta.defaultUserNameChanged = now
        changed = true
    }
    if (meta.recycleBinEnabled != recycleBinEnabled) {
        meta.recycleBinEnabled = recycleBinEnabled
        meta.recycleBinChanged = now
        changed = true
    }
    if (meta.historyMaxItems != historyMaxItems || meta.historyMaxSize != historyMaxSize) {
        meta.historyMaxItems = historyMaxItems
        meta.historyMaxSize = historyMaxSize
        meta.settingsChanged = now
        changed = true
    }
    return changed
}
