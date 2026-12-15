// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.core.UrlMatcher
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Writes the database for other password managers. Both formats are unencrypted: the screen warns
 * before. Entries in the Recycle Bin are left out; so are attachments and history, which these
 * formats can't hold.
 */
object PasswordExport {
    class Export(val text: String, val count: Int, val skipped: Int)

    private fun entries(db: Database): List<KPEntry> = db.allEntries.filter { !db.isInRecycleBin(it) }

    /** The groups above [e], without the top group: "Work/Mail". */
    private fun path(e: KPEntry, db: Database): String {
        val names = mutableListOf<String>()
        var g: KPGroup? = e.parent
        while (g != null && g !== db.root) {
            names += g.name
            g = g.parent
        }
        return names.reversed().joinToString("/")
    }

    private fun iso(i: Instant) = i.truncatedTo(ChronoUnit.MILLIS).toString()

    private fun isNote(e: KPEntry, db: Database) =
        e.userName.isEmpty() && e.password.isEmpty() && e.url.isEmpty() && SpecialFolder.NOTES.contains(e, db, "Notes")

    /** Fields that aren't shown elsewhere in the export: no one-time password, card or extra-URL fields. */
    private fun customFields(e: KPEntry, card: PaymentCard?): List<Map<String, Any?>> {
        val cardKeys = card?.fieldKeys.orEmpty()
        return e.customFields
            .filter { !OTPConfig.isOtpField(it.key) && it.key !in cardKeys && !it.key.startsWith("KP2A_URL") }
            .map { mapOf("name" to it.key, "value" to it.value, "type" to if (it.isProtected) 1 else 0, "linkedId" to null) }
    }

    /**
     * Bitwarden's unencrypted JSON: groups as folders, logins (with all web addresses and the
     * one-time password), secure notes, cards, custom fields.
     */
    fun bitwardenJson(db: Database): Export {
        val all = entries(db)
        val folderIds = LinkedHashMap<String, String>()
        all.map { path(it, db) }.filter { it.isNotEmpty() }.distinct().sorted().forEach { folderIds[it] = UUID.randomUUID().toString() }
        val items = all.map { e ->
            val card = PaymentCard.from(e)
            val common = linkedMapOf<String, Any?>(
                "id" to e.uuid.toString(),
                "organizationId" to null,
                "folderId" to folderIds[path(e, db)],
                "type" to 1,
                "reprompt" to 0,
                "name" to e.title,
                "notes" to e.notes.ifEmpty { null },
                "favorite" to false,
                "fields" to customFields(e, card),
                "collectionIds" to null,
                "creationDate" to iso(e.times.creation),
                "revisionDate" to iso(e.times.lastModification),
            )
            when {
                card != null -> common.apply {
                    put("type", 3)
                    put("card", linkedMapOf(
                        "cardholderName" to card.holder.ifEmpty { null },
                        "brand" to card.brandName.ifEmpty { null },
                        "number" to card.number.ifEmpty { null },
                        "expMonth" to card.expiry?.month?.toString(),
                        "expYear" to card.expiry?.year?.toString(),
                        "code" to card.cvv.ifEmpty { null },
                    ))
                    // The PIN has no place on a Bitwarden card: kept as a hidden field.
                    if (card.pin.isNotEmpty()) put("fields", customFields(e, card) + mapOf("name" to "PIN", "value" to card.pin, "type" to 1, "linkedId" to null))
                }
                isNote(e, db) -> common.apply {
                    put("type", 2)
                    put("secureNote", mapOf("type" to 0))
                }
                else -> common.apply {
                    put("login", linkedMapOf(
                        "uris" to UrlMatcher.urls(e).map { mapOf("match" to null, "uri" to it) },
                        "username" to e.userName.ifEmpty { null },
                        "password" to e.password.ifEmpty { null },
                        "totp" to OTPConfig.from(e)?.uri,
                    ))
                }
            }
        }
        val json = linkedMapOf(
            "encrypted" to false,
            "folders" to folderIds.map { (name, id) -> mapOf("id" to id, "name" to name) },
            "items" to items,
        )
        return Export(Json.write(json) + "\n", items.size, 0)
    }

    /**
     * CSV in the layout Chrome exports (name, url, username, password, note), which Chrome, Edge,
     * Brave, Firefox, Apple Passwords, Bitwarden and most others import, plus Apple's OTPAuth column
     * (the one-time code as an otpauth:// link), which Apple Passwords and Bitwarden read and the
     * others skip. Logins only: notes without a password or address, and cards, are left out.
     */
    fun csv(db: Database): Export {
        val logins = entries(db).filter { PaymentCard.from(it) == null && (it.password.isNotEmpty() || it.url.isNotEmpty()) }
        val rows = listOf(listOf("name", "url", "username", "password", "note", "OTPAuth")) +
            logins.map { listOf(it.title, it.url, it.userName, it.password, it.notes, OTPConfig.from(it)?.uri.orEmpty()) }
        return Export(Csv.write(rows), logins.size, entries(db).size - logins.size)
    }
}
