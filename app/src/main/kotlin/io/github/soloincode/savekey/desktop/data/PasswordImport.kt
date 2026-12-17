// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.CardBrand
import io.github.soloincode.savekey.core.CardExpiry
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.core.UrlMatcher
import java.time.Instant

/**
 * Reads other password managers' export files: Bitwarden (unencrypted JSON, CSV), Apple Passwords
 * and Safari, Chrome, Edge, Brave, Firefox, 1Password, LastPass and Proton Pass (CSV), and any CSV
 * with a password column. The format is recognised from the file itself.
 */
object PasswordImport {
    enum class Source(val displayName: String) {
        BITWARDEN("Bitwarden"),
        APPLE("Apple Passwords"),
        CHROME("Chrome, Edge, Brave"),
        FIREFOX("Firefox"),
        ONE_PASSWORD("1Password"),
        LASTPASS("LastPass"),
        PROTON("Proton Pass"),
        CSV("CSV"),
    }

    enum class Kind { LOGIN, NOTE, CARD, OTHER }

    data class Field(val name: String, val value: String, val hidden: Boolean)

    /** One item of the other manager, as SaveKey will make it an entry. */
    data class Item(
        val title: String,
        val userName: String = "",
        val password: String = "",
        val urls: List<String> = emptyList(),
        val notes: String = "",
        /** An otpauth:// link, a bare secret, or steam://… */
        val otp: String = "",
        /** Folder path, "/" between levels; empty for none. */
        val folder: String = "",
        val tags: List<String> = emptyList(),
        val fields: List<Field> = emptyList(),
        val card: PaymentCard? = null,
        val kind: Kind = Kind.LOGIN,
        val created: Instant? = null,
        val modified: Instant? = null,
    )

    class Result(val source: Source, val items: List<Item>)

    class ImportException(val reason: Reason) : Exception(reason.name)

    enum class Reason { UNKNOWN_FORMAT, ENCRYPTED, EMPTY }

    fun read(text: String): Result {
        val trimmed = text.removePrefix("﻿").trimStart()
        val result = if (trimmed.startsWith("{") || trimmed.startsWith("[")) readJson(trimmed) else readCsv(trimmed)
        if (result.items.isEmpty()) throw ImportException(Reason.EMPTY)
        return result
    }

    // Bitwarden JSON

    private fun readJson(text: String): Result {
        val root = try {
            Json.parse(text)
        } catch (_: Json.JsonException) {
            throw ImportException(Reason.UNKNOWN_FORMAT)
        } as? Map<*, *> ?: throw ImportException(Reason.UNKNOWN_FORMAT)
        if (root["encrypted"] == true || root["passwordProtected"] == true) throw ImportException(Reason.ENCRYPTED)
        val items = root["items"] as? List<*> ?: throw ImportException(Reason.UNKNOWN_FORMAT)
        val folders = (root["folders"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            .associate { it["id"].toString() to (it["name"] as? String).orEmpty() }
        return Result(Source.BITWARDEN, items.mapNotNull { (it as? Map<*, *>)?.let { m -> bitwardenItem(m, folders) } })
    }

    private fun Map<*, *>.str(key: String): String = (this[key] as? String).orEmpty()

    private fun bitwardenItem(m: Map<*, *>, folders: Map<String, String>): Item? {
        val type = (m["type"] as? Number)?.toInt() ?: 1
        val fields = (m["fields"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            .filter { it.str("name").isNotEmpty() || it.str("value").isNotEmpty() }
            .map { Field(it.str("name").ifEmpty { "Field" }, it.str("value"), (it["type"] as? Number)?.toInt() == 1) }
        val base = Item(
            title = m.str("name"),
            notes = m.str("notes"),
            folder = folders[m["folderId"]?.toString()].orEmpty(),
            fields = fields,
            created = instant(m.str("creationDate")),
            modified = instant(m.str("revisionDate")),
        )
        return when (type) {
            1 -> {
                val login = m["login"] as? Map<*, *> ?: emptyMap<String, Any?>()
                base.copy(
                    userName = login.str("username"), password = login.str("password"), otp = login.str("totp"),
                    urls = (login["uris"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.str("uri")?.takeIf(String::isNotBlank) },
                )
            }
            2 -> base.copy(kind = Kind.NOTE)
            3 -> {
                val c = m["card"] as? Map<*, *> ?: emptyMap<String, Any?>()
                val month = c.str("expMonth").toIntOrNull() ?: 0
                val year = c.str("expYear").toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: 0
                base.copy(kind = Kind.CARD, card = PaymentCard(
                    holder = c.str("cardholderName"), number = PaymentCard.digits(c.str("number")),
                    brand = CardBrand.named(c.str("brand"))?.displayName ?: c.str("brand"),
                    expiry = if (month in 1..12 && year > 0) CardExpiry.of(month, year) else null, cvv = c.str("code"),
                ))
            }
            4 -> {
                val id = m["identity"] as? Map<*, *> ?: emptyMap<String, Any?>()
                val idFields = id.entries.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { Field(label(k.toString()), it, k == "ssn" || k == "passportNumber" || k == "licenseNumber") } }
                base.copy(kind = Kind.OTHER, fields = idFields + fields, userName = id.str("username"))
            }
            5 -> {
                val k = m["sshKey"] as? Map<*, *> ?: emptyMap<String, Any?>()
                base.copy(kind = Kind.OTHER, fields = listOfNotNull(
                    k.str("privateKey").takeIf { it.isNotEmpty() }?.let { Field("Private key", it, true) },
                    k.str("publicKey").takeIf { it.isNotEmpty() }?.let { Field("Public key", it, false) },
                    k.str("keyFingerprint").takeIf { it.isNotEmpty() }?.let { Field("Fingerprint", it, false) },
                ) + fields)
            }
            else -> null
        }
    }

    /** "firstName" → "First name". */
    private fun label(key: String) = key.replace(Regex("([a-z])([A-Z0-9])"), "$1 $2").lowercase().replaceFirstChar { it.uppercase() }

    private fun instant(text: String): Instant? = runCatching { Instant.parse(text) }.getOrNull()

    // CSV

    private fun readCsv(text: String): Result {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) throw ImportException(Reason.EMPTY)
        val header = rows.first().map { it.trim().lowercase() }
        val h = header.toSet()
        val source = when {
            "login_uri" in h && "login_password" in h -> Source.BITWARDEN
            "otpauth" in h && "archived" in h -> Source.ONE_PASSWORD
            "otpauth" in h && "title" in h -> Source.APPLE
            "httprealm" in h || "formactionorigin" in h -> Source.FIREFOX
            "grouping" in h && "extra" in h -> Source.LASTPASS
            "vault" in h && ("createtime" in h || "email" in h) -> Source.PROTON
            h.containsAll(listOf("name", "url", "username", "password")) -> Source.CHROME
            h.any { it == "password" || it.endsWith("password") } -> Source.CSV
            else -> throw ImportException(Reason.UNKNOWN_FORMAT)
        }
        fun col(vararg names: String): Int = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1
        val title = col("name", "title")
        val url = col("login_uri", "url", "website", "uri", "web site", "address")
        val user = col("login_username", "username", "user name", "login", "user")
        val email = col("email", "e-mail")
        val password = col("login_password", "password")
        val notes = col("notes", "note", "extra", "comments")
        val otp = col("login_totp", "otpauth", "totp", "otp")
        val folder = col("folder", "grouping", "vault", "group")
        val tags = col("tags")
        val type = col("type")
        val fields = col("fields")
        val created = col("createtime", "timecreated")
        val modified = col("modifytime", "timepasswordchanged")
        val items = rows.drop(1).mapNotNull { row ->
            fun get(i: Int) = if (i in row.indices) row[i] else ""
            val u = get(url).trim()
            var name = get(title).trim()
            var userName = get(user)
            val extraFields = mutableListOf<Field>()
            val mail = get(email)
            if (userName.isEmpty()) userName = mail else if (mail.isNotEmpty() && mail != userName) extraFields += Field("Email", mail, false)
            if (fields >= 0) {
                // Bitwarden CSV: "name: value" on each line.
                get(fields).lines().filter { it.isNotBlank() }.forEach { line ->
                    extraFields += Field(line.substringBefore(":").trim(), line.substringAfter(":", "").trim(), false)
                }
            }
            var kind = Kind.LOGIN
            if (source == Source.BITWARDEN && get(type).equals("note", ignoreCase = true)) kind = Kind.NOTE
            if (source == Source.LASTPASS && u.equals("http://sn", ignoreCase = true)) kind = Kind.NOTE
            if (name.isEmpty()) name = UrlMatcher.host(u) ?: ""
            if (name.isEmpty() && userName.isEmpty() && get(password).isEmpty() && get(notes).isEmpty()) return@mapNotNull null
            Item(
                title = name,
                userName = userName,
                password = get(password),
                urls = if (kind == Kind.NOTE || u.isEmpty()) emptyList() else listOf(u),
                notes = get(notes),
                otp = get(otp).trim(),
                folder = get(folder).replace('\\', '/').trim('/'),
                tags = get(tags).split(',', ';').map { it.trim() }.filter { it.isNotEmpty() },
                fields = extraFields,
                kind = kind,
                created = time(get(created)),
                modified = time(get(modified)),
            )
        }
        return Result(source, items)
    }

    /** Seconds (Proton) or milliseconds (Firefox) since 1970, or an ISO date. */
    private fun time(text: String): Instant? {
        val t = text.trim()
        if (t.isEmpty()) return null
        t.toLongOrNull()?.let { return if (it > 100_000_000_000L) Instant.ofEpochMilli(it) else Instant.ofEpochSecond(it) }
        return instant(t)
    }

    // Into the database

    /**
     * Adds [result]'s items to [db] in a new group [groupName] under the top group, with the other
     * manager's folders as groups inside it. Returns the new group.
     */
    fun addTo(db: Database, result: Result, groupName: String): KPGroup =
        db.createGroup(groupName, db.root).also { addInto(db, result, it) }

    /** Adds [result]'s items to [top], with the other manager's folders as groups inside it. */
    fun addInto(db: Database, result: Result, top: KPGroup) {
        val folders = mutableMapOf("" to top)
        fun folder(path: String): KPGroup = folders.getOrPut(path) {
            val parent = folder(path.substringBeforeLast('/', ""))
            db.createGroup(path.substringAfterLast('/').ifEmpty { path }, parent)
        }
        for (item in result.items) {
            val e = db.createEntry(folder(item.folder.split('/').filter { it.isNotBlank() }.joinToString("/")))
            fill(e, item)
        }
    }

    private fun fill(e: KPEntry, item: Item) {
        e.title = item.title
        e.userName = item.userName
        e.password = item.password
        e.url = item.urls.firstOrNull().orEmpty()
        item.urls.drop(1).forEachIndexed { i, u -> e.setValue(u, if (i == 0) "KP2A_URL" else "KP2A_URL_$i") }
        e.notes = item.notes
        e.tags = item.tags
        for (f in item.fields) {
            var name = f.name
            var n = 2
            while (e.field(name) != null || name in RESERVED) name = "${f.name} (${n++})"
            e.setValue(f.value, name, protected = f.hidden)
        }
        if (item.otp.isNotEmpty()) {
            val config = OTPConfig.fromUri(otpUri(item.otp))
            if (config != null) config.applyTo(e) else e.setValue(item.otp, "TOTP", protected = true)
        }
        when (item.kind) {
            Kind.CARD -> {
                item.card?.apply(e)
                e.iconID = SpecialFolder.BANKING.iconID
                if (e.title.isBlank()) e.title = item.card?.defaultTitle() ?: ""
            }
            Kind.NOTE -> e.iconID = SpecialFolder.NOTES.iconID
            else -> {}
        }
        item.created?.let { e.times.creation = it }
        (item.modified ?: item.created)?.let { e.times.lastModification = it }
    }

    private val RESERVED = setOf("Title", "UserName", "Password", "URL", "Notes")

    /** A bare secret or steam://SECRET as an otpauth link. */
    fun otpUri(text: String): String = when {
        text.startsWith("otpauth://", ignoreCase = true) -> text
        text.startsWith("steam://", ignoreCase = true) ->
            "otpauth://totp/Steam?secret=" + text.substringAfter("://").replace(" ", "") + "&issuer=Steam&encoder=steam"
        else -> "otpauth://totp/?secret=" + text.replace(" ", "").uppercase()
    }
}
