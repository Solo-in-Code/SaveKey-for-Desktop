// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.io.File

/**
 * iPhone ↔ Android check, the Android half. Each engine saves the same kinds of databases with
 * their dumps, and the other engine (and KeePassXC) must read them into the same dump.
 * The iPhone half is tools/crosscheck/ios; the workflow is .github/workflows/crosscheck.yml.
 *
 * A folder holds `manifest.json` ({"engine": …, "files": [{"file", "password", "keyFile"}]}),
 * and for each file its `.kdbx` and its `.json` dump.
 */
object CrossCheck {
    class Variant(
        val name: String,
        val cipher: Cipher,
        val kdf: () -> KdfParameters,
        val compression: Boolean,
        val password: String?,
        val withKeyFile: Boolean,
    )

    /** Light Argon2 settings: the check is about the format, not the strength. */
    private fun argon2(variant: Argon2Variant) =
        KdfParameters.Argon2(variant, SecureRandom.bytes(32), 2, 1024L * 1024, 2)

    val variants = listOf(
        Variant("aes_argon2id", Cipher.AES256, { argon2(Argon2Variant.ID) }, true, "correct horse", false),
        Variant("chacha20_argon2d_keyfile", Cipher.CHACHA20, { argon2(Argon2Variant.D) }, true, "correct horse", true),
        Variant("aes_aeskdf_uncompressed", Cipher.AES256, { KdfParameters.Aes(1000, SecureRandom.bytes(32)) }, false, "correct horse", false),
        Variant("chacha20_aeskdf_keyfile_only", Cipher.CHACHA20, { KdfParameters.Aes(1000, SecureRandom.bytes(32)) }, true, null, true),
        Variant("aes_argon2d_empty_password", Cipher.AES256, { argon2(Argon2Variant.D) }, true, "", true),
    )

    /** A database that uses every feature the dump compares, with awkward text everywhere. */
    fun sample(name: String, settings: DatabaseSettings): Database {
        val db = Database.create(name, settings)
        val internet = db.root.groups.first { it.name == "Internet" }

        val e = db.createEntry(internet)
        e.title = "Example <&> \"quoted\" 'single'"
        e.userName = "alice@example.com"
        e.password = "pä\$\$wörd 🔐 <xml>&"
        e.url = "https://example.com/login"
        e.notes = "line one\nline two\ttabbed\n\nÜnïcödé: 東京 – مرحبا – Ελληνικά"
        e.tags = listOf("work", "web", "ünïcode")
        e.setValue("12345", "PIN", protected = true)
        e.setValue("plain value", "Plain")
        e.setValue("", "Empty field")
        e.setValue("otpauth://totp/Example:alice?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=Example", "otp", protected = true)
        e.attachments.add(Attachment("hello.txt", "hello world".toByteArray()))
        e.attachments.add(Attachment("copy of hello.txt", "hello world".toByteArray()))
        e.backupToHistory(db.meta.historyMaxItems)
        e.password = "changed once"
        e.backupToHistory(db.meta.historyMaxItems)
        e.password = "changed twice"

        val app = db.createEntry(internet)
        app.title = "Android app link"
        app.userName = "bob"
        app.password = "app secret"
        app.url = "androidapp://com.example.bank"
        app.setValue("https://bank.example.com", "KP2A_URL_1")
        app.setValue("com.example.bank", "AndroidApp")

        val sub = db.createGroup("Sub group", internet)
        val deeper = db.createGroup("Deeper <&>", sub)
        db.createEntry(deeper).also {
            it.title = "Binary"
            // 64 KiB of fixed pseudo-random bytes: not compressible, crosses block boundaries.
            val bytes = ByteArray(64 * 1024) { i -> ((i * 1103515245 + 12345) ushr 8).toByte() }
            it.attachments.add(Attachment("random.bin", bytes))
            it.attachments.add(Attachment("empty.dat", ByteArray(0)))
        }
        db.createEntry(sub).also {
            it.title = "Long password"
            it.password = (0 until 500).map { i -> "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#\$%^&*()"[i % 72] }.joinToString("")
        }
        db.createEntry(db.root).title = "Only a title"
        db.createEntry(db.root).also {
            it.title = ""
            it.userName = "no title"
        }
        db.createEntry(db.root).also {
            it.title = "To delete"
            db.delete(it)
        }
        return db
    }

    /** Saves every variant into [dir] with its dump and the manifest. */
    fun write(dir: File, engine: String) {
        dir.mkdirs()
        val keyFile = KeyFile.generate()
        File(dir, "keyfile.keyx").writeBytes(keyFile)
        val files = mutableListOf<Map<String, Any?>>()
        for (v in variants) {
            val db = sample("Cross-check ($engine)", DatabaseSettings(cipher = v.cipher, compression = v.compression, kdf = v.kdf()))
            val key = CompositeKey.of(v.password, if (v.withKeyFile) keyFile else null)
            val data = Kdbx.save(db, key)
            File(dir, v.name + ".kdbx").writeBytes(data)
            // The dump of the saved file, as the other engine will see it.
            File(dir, v.name + ".json").writeText(Json.write(Dump.dump(Kdbx.open(data, key))))
            files.add(mapOf("file" to v.name, "password" to v.password, "keyFile" to if (v.withKeyFile) "keyfile.keyx" else null))
        }
        File(dir, "manifest.json").writeText(Json.write(mapOf("engine" to engine, "files" to files)))
    }

    /** Opens every file in [dir]; returns one line per mismatch or failure (empty if all match). */
    fun verify(dir: File): List<String> {
        val manifest = MiniJson.parse(File(dir, "manifest.json").readText()) as Map<*, *>
        val problems = mutableListOf<String>()
        val files = manifest["files"] as List<*>
        if (files.isEmpty()) problems.add("no files in $dir")
        for (item in files) {
            val f = item as Map<*, *>
            val name = f["file"] as String
            try {
                val keyFile = (f["keyFile"] as String?)?.let { File(dir, it).readBytes() }
                val db = Kdbx.open(File(dir, "$name.kdbx").readBytes(), CompositeKey.of(f["password"] as String?, keyFile))
                val mine = Dump.canonical(Dump.dump(db))
                val theirs = Dump.canonical(MiniJson.parse(File(dir, "$name.json").readText()))
                if (mine != theirs) problems.add("$name: read differently\n--- written by ${manifest["engine"]}\n$theirs\n--- read by Android\n$mine")
            } catch (e: Exception) {
                problems.add("$name: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        return problems
    }

    /**
     * Merges the Android and iPhone copies of [MERGE_SAMPLE] both ways and writes the results
     * (dump and content fingerprint) to [out]. The iPhone engine writes the same file from the
     * same inputs; the workflow compares the two.
     */
    fun writeMerges(androidDir: File, iphoneDir: File, out: File) {
        fun open(dir: File) = Kdbx.open(File(dir, "$MERGE_SAMPLE.kdbx").readBytes(), CompositeKey.of(MERGE_PASSWORD, null))
        fun result(local: Database, remote: Database): Map<String, Any?> {
            val summary = local.merge(remote)
            return mapOf(
                "dump" to Dump.dump(local),
                "fingerprint" to local.contentFingerprint().toHex(),
                "summary" to listOf(
                    summary.entriesAdded, summary.entriesUpdated, summary.entriesMoved, summary.entriesDeleted,
                    summary.groupsAdded, summary.groupsUpdated, summary.groupsMoved, summary.groupsDeleted,
                ),
            )
        }
        val results = mapOf(
            "androidMergesIphone" to result(open(androidDir), open(iphoneDir)),
            "iphoneMergesAndroid" to result(open(iphoneDir), open(androidDir)),
            "androidMergesItself" to result(open(androidDir), open(androidDir)),
        )
        out.parentFile?.mkdirs()
        out.writeText(Json.write(results))
    }

    const val MERGE_SAMPLE = "aes_argon2id"
    const val MERGE_PASSWORD = "correct horse"

    /** Standard JSON with every control character escaped (Dump.canonical is for diffs only). */
    object Json {
        fun write(v: Any?): String = when (v) {
            null -> "null"
            is String -> string(v)
            is Boolean, is Number -> v.toString()
            is Map<*, *> -> v.entries.joinToString(",", "{", "}") { string(it.key as String) + ":" + write(it.value) }
            is List<*> -> v.joinToString(",", "[", "]") { write(it) }
            else -> error("not JSON: $v")
        }

        private fun string(s: String): String = buildString {
            append('"')
            for (c in s) {
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c < ' ' -> append("\\u%04x".format(c.code))
                    else -> append(c)
                }
            }
            append('"')
        }
    }
}
