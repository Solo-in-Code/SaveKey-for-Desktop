// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.Attachment
import io.github.soloincode.savekey.core.CardBrand
import io.github.soloincode.savekey.core.CardExpiry
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder

/**
 * What the card editor shows, as on iPhone and Android: the card's name, its details, notes and
 * photos of the front and back. [base] is the card as it was read from the entry (an edit writes
 * back to the same fields); [brand] is empty for "Automatic".
 */
data class CardForm(
    val title: String = "",
    val holder: String = "",
    /** The number as typed, grouped for reading ("4111 1111 1111 1111"). */
    val numberText: String = "",
    val brand: String = "",
    /** 0 while not chosen. */
    val month: Int = 0,
    val year: Int = 0,
    val cvv: String = "",
    val pin: String = "",
    val notes: String = "",
    val front: ByteArray? = null,
    val back: ByteArray? = null,
    val base: PaymentCard = PaymentCard(),
) {
    val digits: String get() = PaymentCard.digits(numberText)

    /** The card as it stands in the form. */
    val card: PaymentCard
        get() = base.copy(
            holder = holder.trim(),
            number = digits,
            brand = brand,
            expiry = if (month > 0 && year > 0) CardExpiry.of(month, year) else null,
            cvv = cvv,
            pin = pin,
        ).withFieldsOf(base)

    /** A card needs a number or a name, as on Android. */
    val canSave: Boolean get() = digits.isNotEmpty() || title.isNotBlank()

    /** The number typed: digits only, grouped for the chosen (or detected) brand. */
    fun withNumber(text: String) = copy(numberText = PaymentCard.format(text, CardBrand.named(brand)))

    fun withBrand(name: String) = copy(brand = name, numberText = PaymentCard.format(numberText, CardBrand.named(name)))

    fun sameAs(other: CardForm): Boolean =
        copy(front = null, back = null, base = PaymentCard()) == other.copy(front = null, back = null, base = PaymentCard()) &&
            same(front, other.front) && same(back, other.back)

    private fun same(a: ByteArray?, b: ByteArray?) = a === b || (a != null && b != null && a.contentEquals(b))

    /**
     * Writes the card into [entry], or, with no entry, into a new one in [group] (the Banking
     * folder, made if needed, when [group] is null). The previous version goes into the history.
     */
    fun save(entry: KPEntry?, group: KPGroup?, db: Database, bankingName: String, cardWord: String): KPEntry {
        val target = entry ?: db.createEntry(group ?: SpecialFolder.BANKING.findOrCreate(db, bankingName)).also {
            it.iconID = SpecialFolder.BANKING.iconID
            it.userName = ""
        }
        if (entry != null) entry.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
        val c = card
        c.apply(target)
        target.title = title.trim().ifEmpty { c.defaultTitle(cardWord) }
        target.notes = notes
        val oldFront = target.attachments.firstOrNull { it.name == PaymentCard.FRONT_IMAGE_NAME }?.data
        val oldBack = target.attachments.firstOrNull { it.name == PaymentCard.BACK_IMAGE_NAME }?.data
        if (!same(oldFront, front) || !same(oldBack, back)) {
            target.attachments.removeAll { it.name in PaymentCard.IMAGE_NAMES }
            front?.let { target.attachments.add(Attachment(PaymentCard.FRONT_IMAGE_NAME, it)) }
            back?.let { target.attachments.add(Attachment(PaymentCard.BACK_IMAGE_NAME, it)) }
        }
        target.times.touch(modified = true)
        return target
    }

    companion object {
        /** The form for [entry] (a card), or an empty one for a new card. */
        fun of(entry: KPEntry?): CardForm {
            val base = entry?.let { PaymentCard.from(it) } ?: PaymentCard()
            return CardForm(
                title = entry?.title ?: "",
                holder = base.holder,
                numberText = base.formattedNumber,
                // A stored brand that is just the detected one stays "Automatic".
                brand = if (base.brand.isEmpty() || base.brand == base.detectedBrand?.displayName) "" else base.brand,
                month = base.expiry?.month ?: 0,
                year = base.expiry?.year ?: 0,
                cvv = base.cvv,
                pin = base.pin,
                notes = entry?.notes ?: "",
                front = entry?.attachments?.firstOrNull { it.name == PaymentCard.FRONT_IMAGE_NAME }?.data,
                back = entry?.attachments?.firstOrNull { it.name == PaymentCard.BACK_IMAGE_NAME }?.data,
                base = base,
            )
        }
    }
}
