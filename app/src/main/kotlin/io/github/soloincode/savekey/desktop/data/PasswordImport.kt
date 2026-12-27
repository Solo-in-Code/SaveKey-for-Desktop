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
import java.util.zip.ZipInputStream

/**
 * Reads other password managers' export files: Bitwarden (unencrypted JSON, CSV), Apple Passwords
 * and Safari (CSV, and Safari's export ZIP with its cards), Chrome, Edge, Brave, Firefox, 1Password,
 * LastPass and Proton Pass (CSV), and any CSV with a password column. The format is recognised from
 * the file itself. As the iPhone app's PasswordImport.swift.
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

    data class Field(val name: String, val value: String, val hidden: Boolean = false)

    /** One item of the other manager, as SaveKey will make it an entry. */
    data class Item(
        val title: String = "",
        val userName: String = "",
        val password: String = "",
        val urls: List<String> = emptyList(),
        val notes: String = "",
        /** An otpauth:// link, a bare secret, or steam://… */
        val otp: String = "",
        /** Folder path, outermost first; empty for none. */
        val folder: List<String> = emptyList(),
        val tags: List<String> = emptyList(),
        val fields: List<Field> = emptyList(),
        val card: PaymentCard? = null,
        val kind: Kind = Kind.LOGIN,
        val created: Instant? = null,
        val modified: Instant? = null,
    )

    /** [passkeyCount]: passkeys in the file. SaveKey can't use them, so they aren't imported: the screen says so. */
    class Result(val source: Source, val items: List<Item>, val passkeyCount: Int = 0)

    class ImportException(val reason: Reason) : Exception(reason.name)

    enum class Reason { UNKNOWN_FORMAT, ENCRYPTED, EMPTY }

    /** Larger files are not password exports. */
    const val MAXIMUM_SIZE = 100 * 1024 * 1024

    /** A file as it is: a ZIP (Safari's export), UTF-8, or UTF-16 with a byte order mark. */
    fun read(data: ByteArray): Result {
        if (data.size > MAXIMUM_SIZE) throw ImportException(Reason.UNKNOWN_FORMAT)
        val result = if (isZip(data)) readZip(data) else readText(decode(data) ?: throw ImportException(Reason.UNKNOWN_FORMAT))
        if (result.items.isEmpty()) throw ImportException(Reason.EMPTY)
        return result
    }

    fun read(text: String): Result {
        val result = readText(text)
        if (result.items.isEmpty()) throw ImportException(Reason.EMPTY)
        return result
    }

    private fun readText(text: String): Result {
        val trimmed = text.removePrefix("\uFEFF").trimStart()
        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) readJson(trimmed) else readCsv(trimmed)
    }

    /** UTF-8, or UTF-16 with a byte order mark (a CSV saved again by a spreadsheet). */
    private fun decode(data: ByteArray): String? {
        fun starts(vararg b: Int) = data.size >= b.size && b.indices.all { data[it] == b[it].toByte() }
        if (starts(0xFF, 0xFE) || starts(0xFE, 0xFF)) return String(data, Charsets.UTF_16)
        val bytes = if (starts(0xEF, 0xBB, 0xBF)) data.copyOfRange(3, data.size) else data
        val decoder = Charsets.UTF_8.newDecoder()
        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            null
        }
    }

    private fun isZip(data: ByteArray) = data.size >= 4 && data[0] == 0x50.toByte() && data[1] == 0x4B.toByte() &&
        data[2] == 0x03.toByte() && data[3] == 0x04.toByte()

    /**
     * Safari's export (Settings › Apps › Safari › Export on iPhone; File › Export on a Mac):
     * Passwords.csv and PaymentCards.json next to bookmarks and history, which are left alone.
     */
    private fun readZip(data: ByteArray): Result {
        var source: Source? = null
        val items = mutableListOf<Item>()
        var passkeys = 0
        try {
            ZipInputStream(data.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    val type = name.substringAfterLast('.', "").lowercase()
                    if (entry.isDirectory || name.startsWith(".") || entry.name.startsWith("__MACOSX") || (type != "csv" && type != "json")) continue
                    val bytes = zip.readNBytes(MAXIMUM_SIZE + 1)
                    if (bytes.size > MAXIMUM_SIZE) continue
                    val part = try {
                        readText(decode(bytes) ?: continue)
                    } catch (e: ImportException) {
                        if (e.reason == Reason.ENCRYPTED) throw e
                        continue // History.json and the like.
                    }
                    // Cards have no source of their own: the passwords' source names the result.
                    if (source == null || type == "csv") source = part.source
                    items += part.items
                    passkeys += part.passkeyCount
                }
            }
        } catch (e: ImportException) {
            throw e
        } catch (_: Exception) {
            throw ImportException(Reason.UNKNOWN_FORMAT)
        }
        return Result(source ?: throw ImportException(Reason.UNKNOWN_FORMAT), items, passkeys)
    }

    // JSON: Bitwarden, and Safari's PaymentCards.json

    private fun readJson(text: String): Result {
        val root = try {
            Json.parse(text)
        } catch (_: Json.JsonException) {
            throw ImportException(Reason.UNKNOWN_FORMAT)
        } as? Map<*, *> ?: throw ImportException(Reason.UNKNOWN_FORMAT)
        (root["payment_cards"] as? List<*>)?.let { cards ->
            return Result(Source.APPLE, cards.mapNotNull { (it as? Map<*, *>)?.let(::safariCard) })
        }
        if (root["encrypted"] == true || root["passwordProtected"] == true) throw ImportException(Reason.ENCRYPTED)
        val items = root["items"] as? List<*> ?: throw ImportException(Reason.UNKNOWN_FORMAT)
        // Organisation exports have collections instead of folders.
        val folders = mutableMapOf<String, String>()
        for (key in listOf("folders", "collections")) {
            for (f in (root[key] as? List<*>).orEmpty()) {
                val m = f as? Map<*, *> ?: continue
                (m["id"] as? String)?.let { folders[it] = m.str("name") }
            }
        }
        var passkeys = 0
        val result = items.mapNotNull { it as? Map<*, *> }.map { m ->
            passkeys += ((m["login"] as? Map<*, *>)?.get("fido2Credentials") as? List<*>)?.size ?: 0
            bitwardenItem(m, folders)
        }
        return Result(Source.BITWARDEN, result, passkeys)
    }

    /** A text, or a number written as JSON has it ("8", not "8.0"). */
    private fun Map<*, *>.str(key: String): String = when (val v = this[key]) {
        is String -> v
        is Double -> if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        is Number -> v.toString()
        else -> ""
    }

    private fun Map<*, *>.int(key: String): Int? = (this[key] as? Number)?.toInt()

    private fun safariCard(m: Map<*, *>): Item = card(
        Item(kind = Kind.CARD, title = m.str("card_name")),
        holder = m.str("cardholder_name"), number = m.str("card_number"),
        month = m.str("card_expiration_month"), year = m.str("card_expiration_year"),
    )

    private fun bitwardenItem(m: Map<*, *>, folders: Map<String, String>): Item {
        val folderId = m["folderId"] as? String ?: (m["collectionIds"] as? List<*>)?.firstOrNull() as? String
        var item = Item(
            title = m.str("name"),
            notes = m.str("notes"),
            folder = path(folderId?.let { folders[it] }.orEmpty()),
            created = instant(m.str("creationDate")),
            modified = instant(m.str("revisionDate")),
        )
        val custom = (m["fields"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { f ->
            val name = f.str("name")
            val value = f.str("value")
            // Type 3 is a link to the item's own username or password, without a value.
            if ((name.isEmpty() && value.isEmpty()) || (f.int("type") == 3 && value.isEmpty())) null
            else Field(name.ifEmpty { "Field" }, value, f.int("type") == 1)
        }
        when (m.int("type") ?: 1) {
            1 -> {
                val login = m["login"] as? Map<*, *> ?: emptyMap<String, Any?>()
                item = item.copy(
                    userName = login.str("username"), password = login.str("password"), otp = login.str("totp"),
                    urls = (login["uris"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.str("uri")?.takeIf(String::isNotBlank) },
                )
            }
            2 -> item = item.copy(kind = Kind.NOTE)
            3 -> {
                val c = m["card"] as? Map<*, *> ?: emptyMap<String, Any?>()
                item = card(item.copy(kind = Kind.CARD), holder = c.str("cardholderName"), number = c.str("number"),
                    brand = c.str("brand"), month = c.str("expMonth"), year = c.str("expYear"), cvv = c.str("code"))
            }
            else -> {
                // Identity, SSH key, bank account, driver's licence, passport, and whatever comes next:
                // the details object is the one that isn't part of every item.
                item = item.copy(kind = Kind.OTHER)
                for (key in m.keys.map { it.toString() }.sorted()) {
                    if (key in setOf("login", "secureNote", "card")) continue
                    val details = m[key] as? Map<*, *> ?: continue
                    item = item.copy(fields = item.fields + detailFields(details, if (key == "identity") setOf("username") else emptySet()))
                    if (key == "identity") item = item.copy(userName = details.str("username"))
                }
            }
        }
        return item.copy(fields = item.fields + custom)
    }

    /** Order of the known details (as on iPhone). */
    private val DETAIL_ORDER = listOf(
        "title", "firstName", "middleName", "lastName", "givenName", "surname", "fullName", "company", "email", "phone",
        "address1", "address2", "address3", "city", "state", "postalCode", "country", "ssn",
        "bankName", "nameOnAccount", "accountType", "accountNumber", "routingNumber", "branchNumber", "pin",
        "swiftCode", "iban", "bankContactPhone",
        "passportNumber", "passportType", "nationalIdentificationNumber", "licenseNumber", "licenseClass",
        "dateOfBirth", "birthPlace", "sex", "nationality", "issuingCountry", "issuingState", "issuingAuthority",
        "issueDate", "expirationDate", "privateKey", "publicKey", "keyFingerprint",
    )
    private val HIDDEN_DETAILS = setOf(
        "ssn", "socialSecurityNumber", "passportNumber", "licenseNumber", "nationalIdentificationNumber",
        "accountNumber", "pin", "privateKey",
    )

    private fun detailFields(details: Map<*, *>, except: Set<String> = emptySet()): List<Field> {
        val keys = details.keys.map { it.toString() }
        val ordered = DETAIL_ORDER.filter { it in keys } + keys.filter { it !in DETAIL_ORDER }.sorted()
        return ordered.filter { it !in except }.flatMap { key ->
            val value = details.str(key)
            if (value.isNotEmpty()) return@flatMap listOf(Field(label(key), value, key in HIDDEN_DETAILS))
            // Proton Pass's own custom fields: {"fieldName", "type", "data": {"content"}}.
            (details[key] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { extra ->
                val content = (extra["data"] as? Map<*, *>)?.str("content").orEmpty()
                if (content.isEmpty()) null else Field(extra.str("fieldName"), content, extra.str("type") == "hidden")
            }
        }
    }

    /** "firstName" → "First name". */
    private fun label(key: String): String = when (key) {
        "ssn" -> "SSN"
        "iban" -> "IBAN"
        "pin" -> "PIN"
        "swiftCode" -> "SWIFT code"
        "keyFingerprint" -> "Fingerprint"
        else -> buildString {
            key.forEachIndexed { i, c ->
                if (i > 0 && (c.isUpperCase() || c.isDigit())) append(' ')
                append(if (i == 0) c.uppercaseChar() else c.lowercaseChar())
            }
        }
    }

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
            h.any { it.endsWith("password") } -> Source.CSV
            else -> throw ImportException(Reason.UNKNOWN_FORMAT)
        }
        fun col(vararg names: String): Int = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1
        val title = col("name", "title")
        val url = col("login_uri", "url", "website", "uri", "web site", "address")
        val user = col("login_username", "username", "user name", "login", "user")
        val email = col("email", "e-mail")
        val password = col("login_password", "password").takeIf { it >= 0 } ?: header.indexOfFirst { it.endsWith("password") }
        val notes = col("notes", "note", "extra", "comments")
        val otp = col("login_totp", "otpauth", "totp", "otp")
        val folder = col("folder", "collections", "grouping", "vault", "group")
        val tags = col("tags")
        val type = col("type")
        val fields = col("fields")
        val structuredUrls = col("autofillurls")
        val created = col("createtime", "timecreated")
        val modified = col("modifytime", "timepasswordchanged")
        val items = rows.drop(1).mapNotNull { row ->
            fun get(i: Int) = if (i in row.indices) row[i] else ""
            val address = get(url).trim()
            var item = Item(
                title = get(title).trim(),
                userName = get(user),
                password = get(password),
                notes = get(notes).replace("\r\n", "\n"),
                otp = get(otp).trim(),
                tags = get(tags).split(',', ';').map { it.trim() }.filter { it.isNotEmpty() },
                created = time(get(created)),
                modified = time(get(modified)),
                // LastPass separates levels with "\"; a Proton Pass vault or a 1Password folder has none.
                folder = when (source) {
                    Source.PROTON -> listOf(get(folder)).filter { it.isNotEmpty() }
                    Source.LASTPASS -> path(get(folder).replace('\\', '/'))
                    else -> path(get(folder))
                },
                // Proton Pass and Bitwarden put several addresses in one cell.
                urls = when (source) {
                    Source.PROTON -> addressesInJson(get(structuredUrls)).ifEmpty { address.split(", ") }
                    Source.BITWARDEN -> severalAddresses(address)
                    else -> listOf(address)
                }.map { it.trim() }.filter { it.isNotEmpty() },
            )
            val extra = mutableListOf<Field>()
            val mail = get(email)
            if (item.userName.isEmpty()) item = item.copy(userName = mail)
            else if (mail.isNotEmpty() && mail != item.userName) extra += Field("Email", mail)
            // Bitwarden CSV: "name: value" on each line.
            get(fields).lines().filter { it.isNotBlank() }.forEach { line ->
                extra += Field(line.substringBefore(":").trim().ifEmpty { "Field" }, line.substringAfter(":", "").trim())
            }
            item = item.copy(fields = extra)
            val itemType = get(type)
            item = when {
                (source == Source.BITWARDEN || source == Source.PROTON) && itemType == "note" -> item.copy(kind = Kind.NOTE)
                source == Source.PROTON && itemType == "creditCard" -> protonCard(item)
                source == Source.PROTON && itemType == "identity" -> protonIdentity(item)
                source == Source.LASTPASS && address.equals("http://sn", ignoreCase = true) -> lastPassNote(item)
                else -> item
            }
            if (item.title.isEmpty() && item.kind == Kind.LOGIN) item = item.copy(title = item.urls.firstOrNull()?.let(UrlMatcher::host).orEmpty())
            val empty = item.title.isEmpty() && item.userName.isEmpty() && item.password.isEmpty() && item.notes.isEmpty() &&
                item.otp.isEmpty() && item.urls.isEmpty() && item.fields.isEmpty() && item.card == null
            item.takeUnless { empty }
        }
        return Result(source, items)
    }

    /** Bitwarden joins addresses with a comma, which an address can contain too: only split where every part is an address. */
    private fun severalAddresses(text: String): List<String> {
        val parts = text.split(",")
        return if (parts.size > 1 && parts.all { "://" in it }) parts else listOf(text)
    }

    private fun addressesInJson(text: String): List<String> {
        val list = runCatching { Json.parse(text) }.getOrNull() as? List<*> ?: return emptyList()
        return list.mapNotNull { (it as? Map<*, *>)?.str("url") ?: it as? String }
    }

    private fun jsonObject(text: String): Map<*, *>? = runCatching { Json.parse(text) }.getOrNull() as? Map<*, *>

    /** Proton Pass writes a card or an identity as JSON in the note column. */
    private fun protonCard(item: Item): Item {
        val d = jsonObject(item.notes) ?: return item
        // "2027-01"; older exports have "012027".
        val expiry = d.str("expirationDate")
        val digits = PaymentCard.digits(expiry)
        val yearFirst = '-' in expiry && expiry.take(4).all { it.isDigit() }
        return card(
            item.copy(kind = Kind.CARD, notes = d.str("note")),
            holder = d.str("cardholderName"), number = d.str("number"),
            month = if (yearFirst) digits.drop(4).take(2) else digits.take(2),
            year = if (yearFirst) digits.take(4) else digits.drop(2),
            expiryText = expiry, cvv = d.str("verificationNumber"), pin = d.str("pin"),
        )
    }

    private fun protonIdentity(item: Item): Item {
        val d = jsonObject(item.notes) ?: return item
        return item.copy(kind = Kind.OTHER, notes = d.str("note"), fields = item.fields + detailFields(d, setOf("note")))
    }

    /** A LastPass secure note. Its typed notes are "Name:Value" lines; a card becomes a card, the others stay readable as they are. */
    private fun lastPassNote(item: Item): Item {
        val note = item.copy(kind = Kind.NOTE, urls = emptyList())
        if (!item.notes.startsWith("NoteType:Credit Card")) return note
        val values = mutableMapOf<String, String>()
        val notes = mutableListOf<String>()
        for (line in item.notes.split("\n")) {
            if (notes.isNotEmpty()) {
                notes += line
                continue
            }
            if (':' !in line) continue
            val name = line.substringBefore(':')
            val value = line.substringAfter(':')
            if (name == "Notes") notes += value else values[name] = value
        }
        // "January,2027"
        val expiry = values["Expiration Date"].orEmpty().split(",")
        val months = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
        val month = months.indexOf(expiry[0].lowercase()).takeIf { it >= 0 }?.let { (it + 1).toString() }.orEmpty()
        var card = card(
            note.copy(kind = Kind.CARD, notes = notes.joinToString("\n")),
            holder = values["Name on Card"].orEmpty(), number = values["Number"].orEmpty(), brand = values["Type"].orEmpty(),
            month = month, year = expiry.getOrElse(1) { "" },
            expiryText = if (expiry.any { it.isNotEmpty() }) expiry.joinToString(" ") else "", cvv = values["Security Code"].orEmpty(),
        )
        values["Start Date"]?.takeIf { s -> s.any { it != ',' } }?.let {
            card = card.copy(fields = card.fields + Field("Start date", it.replace(",", " ")))
        }
        return card
    }

    // Values

    private fun card(
        item: Item, holder: String, number: String, brand: String = "", month: String, year: String,
        expiryText: String? = null, cvv: String = "", pin: String = "",
    ): Item {
        val digits = PaymentCard.digits(number)
        val c = PaymentCard(
            holder = holder,
            // Anything that isn't a card number is kept as it was written.
            number = if (digits.length in 12..19) digits else number,
            brand = when (brand.lowercase()) {
                "other" -> "" // Recognised from the number.
                "amex" -> CardBrand.AMEX.displayName
                else -> CardBrand.named(brand)?.displayName ?: brand
            },
            cvv = cvv,
            pin = pin,
        )
        val m = month.trim().toIntOrNull()
        val y = year.trim().toIntOrNull()
        if (m != null && y != null && y > 0) c.expiry = CardExpiry.of(m, if (y < 100) 2000 + y else y)
        var fields = item.fields
        if (c.expiry == null) {
            val written = expiryText ?: listOf(month, year).filter { it.isNotEmpty() }.joinToString("/")
            if (written.isNotEmpty()) fields = fields + Field("Expiry date", written)
        }
        return item.copy(card = c, fields = fields)
    }

    private fun path(text: String): List<String> = text.split('/').map { it.trim() }.filter { it.isNotEmpty() }

    private fun instant(text: String): Instant? = runCatching { Instant.parse(text.trim()) }.getOrNull()

    /** Seconds (Proton) or milliseconds (Firefox) since 1970, or an ISO date. */
    private fun time(text: String): Instant? {
        val t = text.trim()
        if (t.isEmpty()) return null
        t.toLongOrNull()?.let { n ->
            if (n <= 0) return null
            return if (n > 100_000_000_000L) Instant.ofEpochMilli(n) else Instant.ofEpochSecond(n)
        }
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
        val groups = mutableMapOf<List<String>, KPGroup>(emptyList<String>() to top)
        fun group(path: List<String>): KPGroup = groups[path] ?: db.createGroup(path.last(), group(path.dropLast(1))).also { groups[path] = it }
        for (item in result.items) fill(db.createEntry(group(item.folder)), item)
    }

    private fun fill(e: KPEntry, item: Item) {
        e.title = item.title
        e.userName = item.userName
        e.password = item.password
        e.url = item.urls.firstOrNull().orEmpty()
        item.urls.drop(1).forEachIndexed { i, u -> e.setValue(u, if (i == 0) "KP2A_URL" else "KP2A_URL_$i") }
        e.notes = item.notes
        e.tags = item.tags
        // The card and the one-time password first: a custom field of the same name gets another
        // name, so nothing is overwritten.
        when (item.kind) {
            Kind.CARD -> {
                item.card?.apply(e)
                e.iconID = SpecialFolder.BANKING.iconID
                if (e.title.isBlank()) e.title = item.card?.defaultTitle() ?: ""
            }
            Kind.NOTE -> e.iconID = SpecialFolder.NOTES.iconID
            else -> {}
        }
        if (item.otp.isNotEmpty()) {
            val config = OTPConfig.fromUri(otpUri(item.otp))
            if (config != null) config.applyTo(e) else addField(e, Field("TOTP", item.otp, true))
        }
        for (f in item.fields) addField(e, f)
        item.created?.let { e.times.creation = it }
        (item.modified ?: item.created)?.let { e.times.lastModification = it }
    }

    private fun addField(e: KPEntry, f: Field) {
        var name = f.name
        var n = 2
        while (e.field(name) != null || name in KPEntry.STANDARD_KEYS || OTPConfig.isOtpField(name)) {
            name = "${f.name} (${n++})"
            if (OTPConfig.isOtpField(name)) name = "_$name" // "TimeOtp-…" stays one whatever follows it.
        }
        e.setValue(f.value, name, protected = f.hidden)
    }

    /** A bare secret or steam://SECRET as an otpauth link. */
    fun otpUri(text: String): String = when {
        text.startsWith("otpauth://", ignoreCase = true) -> text
        text.startsWith("steam://", ignoreCase = true) ->
            "otpauth://totp/Steam?secret=" + text.substringAfter("://").replace(" ", "") + "&issuer=Steam&encoder=steam"
        else -> "otpauth://totp/?secret=" + text.replace(" ", "").uppercase()
    }
}
