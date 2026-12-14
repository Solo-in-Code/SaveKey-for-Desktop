// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.desktop.data.CardForm
import io.github.soloincode.savekey.desktop.data.CardPhotos
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The card editor's form: what it reads from a card and writes back, as on iPhone and Android. */
class CardFormTest {
    private val photo = byteArrayOf(1, 2, 3)

    @Test
    fun newCardGoesIntoBankingWithKeePassDXFields() {
        val db = Database.create("Home")
        db.deletePermanently(db.root.groups.single { it.name == "Banking" })
        val form = CardForm().withNumber("4111111111111111").copy(holder = " Ada Lovelace ", month = 8, year = 2029, cvv = "123",
            notes = "Daily card", front = photo)
        assertEquals("4111 1111 1111 1111", form.numberText)
        val entry = form.save(null, null, db, "Banking", "Card")

        val banking = SpecialFolder.BANKING.find(db, "Banking")
        assertNotNull(banking)
        assertTrue(entry.parent === banking)
        assertEquals(SpecialFolder.BANKING.iconID, entry.iconID)
        assertEquals("Visa •••• 1111", entry.title)
        assertEquals("", entry.userName)
        assertEquals("4111111111111111", entry.field("Number")!!.value)
        assertTrue(entry.field("Number")!!.isProtected)
        assertEquals("Ada Lovelace", entry.field("Holder")!!.value)
        assertEquals("Visa", entry.field("Brand")!!.value)
        assertEquals("123", entry.field("CVV")!!.value)
        assertNull(entry.field("PIN"))
        assertTrue(entry.times.expires)
        assertEquals("Daily card", entry.notes)
        assertArrayEquals(photo, entry.attachments.single { it.name == PaymentCard.FRONT_IMAGE_NAME }.data)

        // Read back, as the editor does: unchanged, and the brand stays "Automatic".
        val again = CardForm.of(entry)
        assertEquals("", again.brand)
        assertEquals(8, again.month)
        assertEquals(2029, again.year)
        assertTrue(again.sameAs(CardForm.of(entry)))
        assertFalse(again.copy(cvv = "999").sameAs(again))
    }

    @Test
    fun editWritesBackToTheFieldsItWasReadFrom() {
        val db = Database.create("Home")
        val entry = db.createEntry(db.root)
        entry.title = "Old card"
        entry.setValue("5555 5555 5555 4444", "Card Number", protected = true)
        entry.setValue("A. Holder", "Cardholder")
        entry.setValue("12/30", "Expiry")
        val form = CardForm.of(entry)
        assertEquals("5555 5555 5555 4444", form.numberText)
        assertEquals(12, form.month)

        form.copy(holder = "B. Holder", month = 1, year = 2031).save(entry, null, db, "Banking", "Card")
        assertEquals("B. Holder", entry.field("Cardholder")!!.value)
        assertNull(entry.field("Holder"))
        assertEquals("01/31", entry.field("Expiry")!!.value)
        assertEquals("Old card", entry.title)
        assertTrue(entry.parent === db.root)
        assertEquals(1, entry.history.size)
    }

    @Test
    fun removingAPhotoRemovesItsAttachment() {
        val db = Database.create("Home")
        val entry = CardForm().withNumber("4111111111111111").copy(front = photo, back = photo).save(null, null, db, "Banking", "Card")
        assertEquals(2, entry.attachments.size)
        CardForm.of(entry).copy(back = null).save(entry, null, db, "Banking", "Card")
        assertEquals(listOf(PaymentCard.FRONT_IMAGE_NAME), entry.attachments.map { it.name })
    }

    @Test
    fun photosAreMadeSmallerAndUpright() {
        val big = Surface.makeRasterN32Premul(3000, 1500).makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
        val small = Image.makeFromEncoded(CardPhotos.jpeg(big)!!)
        assertEquals(CardPhotos.MAX_SIDE, small.width)
        assertEquals(700, small.height)

        // A 40×20 photo marked "turn 90°" comes out 20×40.
        val rotated = javaClass.getResourceAsStream("/rotated-card.jpg")!!.readBytes()
        val upright = Image.makeFromEncoded(CardPhotos.jpeg(rotated)!!)
        assertEquals(20, upright.width)
        assertEquals(40, upright.height)

        assertNull(CardPhotos.jpeg("not a picture".toByteArray()))
    }
}
