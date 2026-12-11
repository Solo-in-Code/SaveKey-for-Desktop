// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The editable copy of an entry, as in the iPhone app's EntryDraft. The edit screen changes the
 * draft; [applyTo] writes it into the entry when the user saves.
 *
 * One-time-password settings are edited as a whole ([otp]); if they don't change, the entry's
 * OTP fields are kept exactly as they were (whatever app wrote them).
 */
data class EntryDraft(
    val title: String = "",
    val userName: String = "",
    val password: String = "",
    val url: String = "",
    val notes: String = "",
    /** As typed: names separated by commas or semicolons. */
    val tags: String = "",
    val fields: List<Field> = emptyList(),
    val iconID: Int = 0,
    val customIconUUID: UUID? = null,
    val expires: Boolean = false,
    /** Used when [expires]; a new expiry starts six months ahead, as on iPhone. */
    val expiry: Instant = defaultExpiry(),
    val otp: OTPConfig? = null,
    val attachments: List<Attachment> = emptyList(),
) {
    /** A custom field; [id] keeps rows apart on screen while names are being typed. */
    data class Field(val id: Long, val key: String, val value: String, val isProtected: Boolean)

    sealed interface Problem {
        data object FieldWithoutName : Problem
        data class ReservedName(val name: String) : Problem
        data class DuplicateName(val name: String) : Problem
        data class DuplicateAttachment(val name: String) : Problem
    }

    val parsedTags: List<String>
        get() = tags.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }

    /** Why the draft can't be saved, or null. */
    fun problem(): Problem? {
        val seen = HashSet<String>()
        for (f in fields) {
            val key = f.key.trim()
            if (key.isEmpty()) return Problem.FieldWithoutName
            if (key in KPEntry.STANDARD_KEYS || isOtpField(key)) return Problem.ReservedName(key)
            if (!seen.add(key)) return Problem.DuplicateName(key)
        }
        val names = HashSet<String>()
        for (a in attachments) if (!names.add(a.name)) return Problem.DuplicateAttachment(a.name)
        return null
    }

    /** Adds a file, renaming it "name 2.ext", "name 3.ext"… if the name is taken (as on iPhone). */
    fun withAttachment(name: String, data: ByteArray): EntryDraft {
        var unique = name
        var n = 2
        while (attachments.any { it.name == unique }) {
            val dot = name.lastIndexOf('.').takeIf { it > 0 }
            unique = if (dot == null) "$name $n" else name.substring(0, dot) + " $n" + name.substring(dot)
            n++
        }
        return copy(attachments = attachments + Attachment(unique, data))
    }

    fun withField(): EntryDraft = copy(fields = fields + Field(nextId(), "", "", false))

    /** Writes the draft into [entry]. History and times are the caller's: see [saveEdit] and [saveNew]. */
    fun applyTo(entry: KPEntry, protection: MemoryProtection) {
        fun set(key: String, value: String) {
            val wasProtected = entry.field(key)?.isProtected
            entry.setValue(value, key, wasProtected ?: protection.shouldProtect(key))
        }
        set(KPEntry.TITLE, title)
        set(KPEntry.USER_NAME, userName)
        set(KPEntry.PASSWORD, password)
        set(KPEntry.URL, url)
        set(KPEntry.NOTES, notes)
        entry.tags = parsedTags
        entry.attachments.clear()
        entry.attachments.addAll(attachments)
        entry.iconID = iconID
        entry.customIconUUID = customIconUUID
        entry.times.expires = expires
        if (expires) entry.times.expiry = expiry.truncatedTo(ChronoUnit.SECONDS)
        // Replace the custom fields; the OTP fields stay as they are unless the OTP settings changed.
        val otpUnchanged = OTPConfig.from(entry) == otp
        val otpFields = entry.fields.filter { isOtpField(it.key) }
        entry.fields.removeAll { it.key !in KPEntry.STANDARD_KEYS }
        entry.fields += fields.map { EntryField(it.key.trim(), it.value, it.isProtected) }
        if (otpUnchanged) entry.fields += otpFields else otp?.applyTo(entry)
    }

    /** Saves an edit: the previous version goes to the entry's history, as in KeePass. */
    fun saveEdit(entry: KPEntry, db: Database) {
        entry.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
        applyTo(entry, db.meta.memoryProtection)
        entry.times.touch(modified = true)
    }

    /** Saves a new entry into [group]. */
    fun saveNew(group: KPGroup, db: Database): KPEntry {
        val entry = db.createEntry(group)
        applyTo(entry, db.meta.memoryProtection)
        entry.times.touch(modified = true)
        return entry
    }

    companion object {
        private var counter = 0L
        private fun nextId() = ++counter

        /** One-time-password fields of KeePassXC ("otp") and KeePass 2.5x (TimeOtp-…, HmacOtp-…, TOTP …). */
        fun isOtpField(key: String): Boolean = OTPConfig.isOtpField(key)

        fun of(entry: KPEntry) = EntryDraft(
            title = entry.title,
            userName = entry.userName,
            password = entry.password,
            url = entry.url,
            notes = entry.notes,
            tags = entry.tags.joinToString(", "),
            fields = entry.customFields.filter { !isOtpField(it.key) }.map { Field(nextId(), it.key, it.value, it.isProtected) },
            iconID = entry.iconID,
            customIconUUID = entry.customIconUUID,
            expires = entry.times.expires,
            expiry = if (entry.times.expires) entry.times.expiry else defaultExpiry(),
            otp = OTPConfig.from(entry),
            attachments = entry.attachments.toList(),
        )

        fun defaultExpiry(): Instant = ZonedDateTime.now().plusMonths(6).toInstant().truncatedTo(ChronoUnit.SECONDS)

        /** A new entry starts with the database's default username, as in KeePass. */
        fun new(db: Database) = EntryDraft(userName = db.meta.defaultUserName)
    }

    /** Same content (field ids don't count, nor the expiry date while it doesn't expire). */
    fun sameAs(other: EntryDraft): Boolean {
        fun plain(d: EntryDraft) = d.copy(fields = emptyList(), attachments = emptyList(), expiry = if (d.expires) d.expiry else Instant.EPOCH)
        return plain(this) == plain(other) &&
            fields.map { Triple(it.key, it.value, it.isProtected) } == other.fields.map { Triple(it.key, it.value, it.isProtected) } &&
            attachments.size == other.attachments.size &&
            attachments.zip(other.attachments).all { (a, b) -> a === b || (a.name == b.name && a.data.contentEquals(b.data)) }
    }
}
