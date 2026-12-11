// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/**
 * The normalised dump of a database, the same as the iOS `KDBXTests.dump` and tools/kpdump.py
 * (pykeepass). Two engines that give the same dump for a file read it the same way.
 */
object Dump {
    fun groupPath(g: KPGroup?): String {
        if (g == null || g.parent == null) return ""
        val parent = groupPath(g.parent)
        return if (parent.isEmpty()) g.name else parent + "/" + g.name
    }

    fun dump(db: Database, includeVersion: Boolean = true): Map<String, Any?> {
        val entries = db.allEntries.map { e ->
            mapOf(
                "uuid" to e.uuid.uuidString,
                "title" to e.title,
                "username" to e.userName,
                "password" to e.password,
                "url" to e.url,
                "notes" to e.notes.replace("\r\n", "\n"),
                "tags" to e.tags.sorted(),
                // pykeepass hides "otp"
                "custom" to e.customFields.filter { it.key != "otp" }.associate { it.key to it.value },
                "attachments" to e.attachments.map { listOf(it.name, Hash.sha256(it.data).toHex()) }
                    .sortedWith(compareBy({ it[0] }, { it[1] })),
                "history" to e.history.size.toLong(),
                "group" to groupPath(e.parent),
            )
        }.sortedBy { it["uuid"] as String }
        val d = linkedMapOf<String, Any?>(
            "name" to db.meta.databaseName,
            "entries" to entries,
            "groups" to db.allGroups.map(::groupPath).sorted(),
            "cipher" to if (db.settings.cipher == Cipher.AES256) "aes256" else "chacha20",
            "kdf" to when (val k = db.settings.kdf) {
                is KdfParameters.Aes -> "aeskdf"
                is KdfParameters.Argon2 -> if (k.variant == Argon2Variant.ID) "argon2id" else "argon2"
            },
        )
        if (includeVersion) {
            d["version"] = listOf(db.settings.formatVersion shr 16, db.settings.formatVersion and 0xFFFF)
        }
        return d
    }

    /** Sorted-key text form, so a mismatch shows as a readable diff. */
    fun canonical(v: Any?, indent: String = ""): String = when (v) {
        null -> "null"
        is String -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
        is Map<*, *> -> if (v.isEmpty()) "{}" else v.entries.sortedBy { it.key as String }.joinToString(
            ",\n", "{\n", "\n$indent}",
        ) { "$indent  \"${it.key}\": ${canonical(it.value, "$indent  ")}" }
        is List<*> -> if (v.isEmpty()) "[]" else v.joinToString(",\n", "[\n", "\n$indent]") {
            "$indent  " + canonical(it, "$indent  ")
        }
        else -> v.toString()
    }
}
