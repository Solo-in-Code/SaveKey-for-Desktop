// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import io.github.soloincode.savekey.core.CardTextParser.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** A port of the iPhone app's PaymentCardTests, plus the special folders. */
class PaymentCardTest {
    @Test
    fun brandDetection() {
        val cases = listOf(
            "4111 1111 1111 1111" to CardBrand.VISA,
            "5555555555554444" to CardBrand.MASTERCARD,
            "2223003122003222" to CardBrand.MASTERCARD,
            "378282246310005" to CardBrand.AMEX,
            "6011111111111117" to CardBrand.DISCOVER,
            "30569309025904" to CardBrand.DINERS,
            "3530111333300000" to CardBrand.JCB,
            "6200000000000005" to CardBrand.UNION_PAY,
            "6759649826438453" to CardBrand.MAESTRO,
            "6362970000457013" to CardBrand.ELO,
            "5067 0000 0000 0000" to CardBrand.ELO,
            "6062828888666688" to CardBrand.HIPERCARD,
            "2200123412341234" to CardBrand.MIR,
            "4" to CardBrand.VISA,
            "37" to CardBrand.AMEX,
        )
        for ((number, brand) in cases) assertEquals(number, brand, CardBrand.detect(number))
        assertNull(CardBrand.detect("9999 9999"))
        assertNull(CardBrand.detect(""))
    }

    @Test
    fun luhnAndFormatting() {
        assertTrue(Luhn.isValid("4111 1111 1111 1111"))
        assertTrue(Luhn.isValid("378282246310005"))
        assertFalse(Luhn.isValid("4111 1111 1111 1112"))
        assertFalse(Luhn.isValid("1234"))
        assertEquals("4111 1111 1111 1111", PaymentCard.format("4111111111111111"))
        assertEquals("3782 822463 10005", PaymentCard.format("378282246310005"))
        assertEquals("3056 930902 5904", PaymentCard.format("30569309025904"))
        assertEquals("4111 11", PaymentCard.format("411111"))
        assertEquals("4111 1111", PaymentCard.format("4111-1111 abc"))
        assertEquals("4000 0000 0000 0000 006", PaymentCard.format("4000000000000000006"))
    }

    @Test
    fun expiry() {
        assertEquals(CardExpiry.of(12, 2027), CardExpiry.parse("12/27"))
        assertEquals(CardExpiry.of(3, 2029), CardExpiry.parse("3/2029"))
        assertEquals(CardExpiry.of(7, 2026), CardExpiry.parse("07-26"))
        assertEquals(CardExpiry.of(8, 2028), CardExpiry.parse("0828"))
        assertEquals(CardExpiry.of(5, 2030), CardExpiry.parse("2030-05-31"))
        assertNull(CardExpiry.parse("13/27"))
        assertNull(CardExpiry.parse("hello"))
        val e = CardExpiry.of(2, 2028)!!
        assertEquals("02/28", e.shortString)
        for (zone in listOf("UTC", "Pacific/Kiritimati", "Pacific/Pago_Pago", "Europe/Lisbon")) {
            val z = ZoneId.of(zone)
            assertEquals("the stored date maps back to the same month in $zone", e, CardExpiry.of(e.keepassDate(z), z))
        }
        assertFalse(e.isExpired(e.keepassDate()))
        assertTrue(CardExpiry.of(1, 2020)!!.isExpired())
        assertTrue(CardExpiry.of(1, 2028)!! > CardExpiry.of(12, 2027)!!)
    }

    @Test
    fun entryRoundTripUsesKeePassDXFields() {
        val entry = KPEntry()
        val card = PaymentCard(holder = "JOÃO S GOMES", number = "4111111111111111", expiry = CardExpiry.of(12, 2027), cvv = "123")
        card.apply(entry)

        assertEquals("4111111111111111", entry.field("Number")?.value)
        assertEquals(true, entry.field("Number")?.isProtected)
        assertEquals(true, entry.field("CVV")?.isProtected)
        assertEquals("JOÃO S GOMES", entry.field("Holder")?.value)
        assertEquals("Visa", entry.field("Brand")?.value)
        assertNull("PIN is only written when set", entry.field("PIN"))
        assertTrue(entry.times.expires)

        val read = PaymentCard.from(entry)!!
        assertEquals(card.number, read.number)
        assertEquals(card.holder, read.holder)
        assertEquals(card.expiry, read.expiry)
        assertEquals("123", read.cvv)
        assertEquals(CardBrand.VISA, read.resolvedBrand)
        assertEquals("•••• 1111", read.maskedNumber)
        assertEquals("Visa •••• 1111", read.defaultTitle())
    }

    @Test
    fun readsKeePassDXAndOtherCardEntries() {
        // KeePassDX "Debit / Credit Card" template: Number, Holder, CVV, PIN + entry expiry date.
        val dx = KPEntry()
        dx.setValue("5555 5555 5555 4444", "Number")
        dx.setValue("MARIA SILVA", "Holder")
        dx.setValue("321", "CVV", protected = true)
        dx.setValue("4321", "PIN", protected = true)
        dx.times.expires = true
        dx.times.expiry = CardExpiry.of(3, 2028)!!.keepassDate()
        val card = PaymentCard.from(dx)!!
        assertEquals("5555555555554444", card.number)
        assertEquals(CardBrand.MASTERCARD, card.resolvedBrand)
        assertEquals("4321", card.pin)
        assertEquals(CardExpiry.of(3, 2028), card.expiry)

        // Other naming styles are read and written back to the same field names.
        val other = KPEntry()
        other.setValue("378282246310005", "Card Number")
        other.setValue("11/26", "Expiry")
        val amex = PaymentCard.from(other)!!
        assertEquals(CardExpiry.of(11, 2026), amex.expiry)
        amex.cvv = "1234"
        amex.expiry = CardExpiry.of(1, 2030)
        amex.apply(other)
        assertEquals("378282246310005", other.field("Card Number")?.value)
        assertNull(other.field("Number"))
        assertEquals("01/30", other.field("Expiry")?.value)
        assertEquals("1234", other.field("CVV")?.value)
        assertEquals(setOf("Card Number", "Holder", "CVV", "PIN", "Brand", "Expiry"), amex.fieldKeys)

        // An edited copy keeps writing to the same fields.
        val edited = PaymentCard(number = amex.number, holder = "NEW NAME").withFieldsOf(amex)
        edited.apply(other)
        assertEquals("NEW NAME", other.field("Holder")?.value)
        assertNull(other.field("Number"))

        // Not cards.
        val plain = KPEntry()
        plain.setValue("123456789012", "Number")
        assertNull("a bare Number field is not a card", PaymentCard.from(plain))
        val login = KPEntry()
        login.title = "Email"
        login.password = "4111111111111111"
        assertNull(PaymentCard.from(login))
    }

    @Test
    fun cardSurvivesSaveAndReopen() {
        val db = Database.create("Cards", SecurityDraft(kdf = KdfChoice.AES, aesRounds = 10).makeSettings(null))
        val banking = SpecialFolder.BANKING.findOrCreate(db, "Banking")
        val entry = db.createEntry(banking)
        entry.title = "My Visa"
        PaymentCard(number = "4111111111111111", holder = "ANA LIMA", expiry = CardExpiry.of(9, 2029), cvv = "987", pin = "1357").apply(entry)
        entry.attachments.add(Attachment(PaymentCard.FRONT_IMAGE_NAME, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        val key = CompositeKey.of("pw", null)
        val reopened = Kdbx.open(Kdbx.save(db, key), key)
        val back = PaymentCard.from(reopened.entry(entry.uuid)!!)!!
        assertEquals("4111111111111111", back.number)
        assertEquals("ANA LIMA", back.holder)
        assertEquals(CardExpiry.of(9, 2029), back.expiry)
        assertEquals("987", back.cvv)
        assertEquals("1357", back.pin)
        assertEquals("Card front.jpg", reopened.entry(entry.uuid)?.attachments?.first()?.name)
    }

    @Test
    fun specialFolders() {
        val db = Database.create("Folders", SecurityDraft(kdf = KdfChoice.AES, aesRounds = 10).makeSettings(null), groups = emptyList())
        assertNull(SpecialFolder.NOTES.find(db, "Notater"))
        val notes = db.createGroup("Secure Notes", db.root)
        assertSame(notes, SpecialFolder.NOTES.find(db, "Notater"))
        val sub = db.createGroup("Travel", notes)
        val note = db.createEntry(sub)
        assertTrue(SpecialFolder.NOTES.contains(note, db, "Notater"))
        assertFalse(note.hasCredentials)
        note.userName = "me"
        assertTrue(note.hasCredentials)
        // The app's own name counts too; a new folder gets the icon.
        val bank = SpecialFolder.BANKING.findOrCreate(db, "Mine kort i banken")
        assertEquals(37, bank.iconID)
        assertSame(bank, SpecialFolder.BANKING.find(db, "Mine kort i banken"))
        assertFalse(SpecialFolder.BANKING.contains(note, db, "Mine kort i banken"))
    }

    // MARK: OCR parsing

    @Test
    fun parsesVisaFrontAndBack() {
        val front = listOf(
            Line("BANCO EXEMPLO", 0.06, 0.08, 0.4, 0.06),
            Line("4111 1111", 0.08, 0.52, 0.35, 0.08),
            Line("1111 1111", 0.45, 0.525, 0.35, 0.08),
            Line("VALID", 0.40, 0.66, 0.08, 0.03),
            Line("THRU", 0.40, 0.69, 0.08, 0.03),
            Line("12/27", 0.50, 0.665, 0.12, 0.05),
            Line("JOAO S GOMES", 0.08, 0.80, 0.4, 0.05),
            Line("VISA", 0.78, 0.82, 0.15, 0.07),
        )
        val back = listOf(
            Line("AUTHORIZED SIGNATURE", 0.05, 0.30, 0.4, 0.03),
            Line("1111 123", 0.55, 0.40, 0.25, 0.05),
            Line("Customer service 0800 123 4567", 0.05, 0.85, 0.7, 0.04),
        )
        val r = CardTextParser.parse(front, back)
        assertEquals("4111111111111111", r.number)
        assertEquals(CardBrand.VISA, r.brand)
        assertEquals(CardExpiry.of(12, 2027), r.expiry)
        assertEquals("JOAO S GOMES", r.holder)
        assertEquals("123", r.cvv)
    }

    @Test
    fun parsesNoisyOcr() {
        val front = listOf(
            Line("MILLENNIUM", 0.05, 0.05, 0.3, 0.06),
            Line("Debit", 0.7, 0.05, 0.2, 0.06),
            Line("4III 1111 1111 11I1", 0.08, 0.50, 0.8, 0.08),
            Line("VALID FROM 01/22 VALID THRU 12/27", 0.2, 0.64, 0.7, 0.04),
            Line("Maria J Santos", 0.08, 0.80, 0.4, 0.05),
        )
        val r = CardTextParser.parse(front)
        assertEquals("4111111111111111", r.number)
        assertEquals("the later date is the expiry", CardExpiry.of(12, 2027), r.expiry)
        assertEquals("Maria J Santos", r.holder)
        assertNull("no back side scanned", r.cvv)
    }

    @Test
    fun parsesAmexWithFrontSecurityCode() {
        val front = listOf(
            Line("AMERICAN EXPRESS", 0.05, 0.06, 0.5, 0.06),
            Line("1234", 0.78, 0.38, 0.12, 0.04),
            Line("3782 822463 10005", 0.08, 0.50, 0.8, 0.08),
            Line("MEMBER SINCE 15", 0.08, 0.64, 0.3, 0.03),
            Line("VALID THRU 01/29", 0.5, 0.64, 0.3, 0.03),
            Line("JANE DOE", 0.08, 0.78, 0.3, 0.05),
        )
        val r = CardTextParser.parse(front)
        assertEquals("378282246310005", r.number)
        assertEquals(CardBrand.AMEX, r.brand)
        assertEquals("1234", r.cvv)
        assertEquals("JANE DOE", r.holder)
        assertEquals(CardExpiry.of(1, 2029), r.expiry)
    }

    @Test
    fun nothingFoundOnUnrelatedText() {
        val r = CardTextParser.parse(listOf(Line("Hello world 2024"), Line("Call 0800 123 456")))
        assertNull(r.number)
        assertNull(r.expiry)
        assertNotNull(r)
    }
}
