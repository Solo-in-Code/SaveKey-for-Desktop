// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryDraftTest {
    private fun db() = Database.create("Draft", DatabaseSettings(kdf = KdfParameters.Aes(1000, SecureRandom.bytes(32))))

    @Test
    fun editKeepsHistoryOtpAndProtection() {
        val db = db()
        val e = db.createEntry(db.root)
        e.title = "Bank"
        e.password = "old"
        e.setValue("1234", "PIN", protected = true)
        e.setValue("otpauth://totp/x?secret=ABC", "otp", protected = true)
        e.setValue("legacy", "TimeOtp-Secret-Base32")
        e.attachments.add(Attachment("a.txt", "x".toByteArray()))

        val draft = EntryDraft.of(e)
        assertEquals(listOf("PIN"), draft.fields.map { it.key })
        val edited = draft.copy(
            password = "new",
            tags = "work; money,  ,bank",
            fields = draft.fields + EntryDraft.Field(99, " Account ", "42", false),
        )
        assertNull(edited.problem())
        edited.saveEdit(e, db)

        assertEquals("new", e.password)
        assertTrue(e.field(KPEntry.PASSWORD)!!.isProtected)
        assertEquals(listOf("work", "money", "bank"), e.tags)
        assertEquals(listOf("PIN", "Account", "otp", "TimeOtp-Secret-Base32"), e.customFields.map { it.key })
        assertTrue(e.field("PIN")!!.isProtected)
        assertEquals(1, e.history.size)
        assertEquals("old", e.history[0].password)
        assertEquals(1, e.attachments.size)
        // Survives a save.
        val key = CompositeKey.of("pw", null)
        val again = Kdbx.open(Kdbx.save(db, key), key).entry(e.uuid)!!
        assertEquals("new", again.password)
        assertEquals("42", again.field("Account")!!.value)
    }

    @Test
    fun iconAndExpiry() {
        val db = db()
        val e = db.createEntry(db.root)
        val draft = EntryDraft.of(e)
        assertFalse(draft.expires)
        val icon = CustomIcon(data = byteArrayOf(1, 2, 3))
        db.meta.customIcons.add(icon)
        val until = java.time.Instant.parse("2030-01-02T03:04:05.678Z")
        // Changing the expiry date of an entry that doesn't expire is no change.
        assertTrue(draft.sameAs(draft.copy(expiry = until)))
        val edited = draft.copy(iconID = 12, customIconUUID = icon.uuid, expires = true, expiry = until)
        assertFalse(draft.sameAs(edited))
        edited.saveEdit(e, db)
        assertEquals(12, e.iconID)
        assertEquals(icon.uuid, e.customIconUUID)
        assertTrue(e.times.expires)
        assertEquals(java.time.Instant.parse("2030-01-02T03:04:05Z"), e.times.expiry)
        val key = CompositeKey.of("pw", null)
        val again = Kdbx.open(Kdbx.save(db, key), key).entry(e.uuid)!!
        assertEquals(icon.uuid, again.customIconUUID)
        assertTrue(again.times.expires)
        // Turning expiry off keeps the date but not the flag.
        EntryDraft.of(again).copy(expires = false).applyTo(again, db.meta.memoryProtection)
        assertFalse(again.times.expires)
    }

    @Test
    fun otp() {
        val db = db()
        val e = db.createEntry(db.root)
        // Written by KeePass 2.47+: kept as is while the OTP isn't changed.
        e.setValue("JBSWY3DPEHPK3PXP", "TimeOtp-Secret-Base32")
        val draft = EntryDraft.of(e)
        assertEquals(OTPConfig.from(e), draft.otp)
        draft.copy(title = "Changed").saveEdit(e, db)
        assertEquals(listOf("TimeOtp-Secret-Base32"), e.customFields.map { it.key })
        // A new OTP replaces the old form with an otp field.
        val code = OTPConfig("12345678901234567890".toByteArray(), issuer = "X")
        EntryDraft.of(e).copy(otp = code).saveEdit(e, db)
        assertEquals(listOf("otp"), e.customFields.map { it.key })
        assertEquals(code, OTPConfig.from(e))
        // Removing it.
        EntryDraft.of(e).copy(otp = null).saveEdit(e, db)
        assertTrue(e.customFields.isEmpty())
        assertFalse(EntryDraft.of(e).sameAs(EntryDraft.of(e).copy(otp = code)))
    }

    @Test
    fun attachments() {
        val db = db()
        val e = db.createEntry(db.root)
        e.attachments.add(Attachment("a.txt", "one".toByteArray()))
        val draft = EntryDraft.of(e)
        val added = draft.withAttachment("a.txt", "two".toByteArray()).withAttachment("a.txt", "three".toByteArray()).withAttachment("notes", "x".toByteArray())
        assertEquals(listOf("a.txt", "a 2.txt", "a 3.txt", "notes"), added.attachments.map { it.name })
        assertFalse(draft.sameAs(added))
        val removed = added.copy(attachments = added.attachments.drop(1))
        removed.saveEdit(e, db)
        assertEquals(listOf("a 2.txt", "a 3.txt", "notes"), e.attachments.map { it.name })
        assertEquals("a.txt", e.history.last().attachments.single().name)
        assertEquals(
            EntryDraft.Problem.DuplicateAttachment("x"),
            draft.copy(attachments = listOf(Attachment("x", ByteArray(0)), Attachment("x", ByteArray(1)))).problem(),
        )
        val key = CompositeKey.of("pw", null)
        val again = Kdbx.open(Kdbx.save(db, key), key).entry(e.uuid)!!
        assertEquals("three", String(again.attachments.first { it.name == "a 3.txt" }.data))
    }

    @Test
    fun problems() {
        val base = EntryDraft()
        assertEquals(EntryDraft.Problem.FieldWithoutName, base.withField().problem())
        assertEquals(EntryDraft.Problem.ReservedName("Password"), base.copy(fields = listOf(EntryDraft.Field(1, "Password", "", false))).problem())
        assertEquals(EntryDraft.Problem.ReservedName("otp"), base.copy(fields = listOf(EntryDraft.Field(1, "otp", "", false))).problem())
        assertEquals(
            EntryDraft.Problem.DuplicateName("A"),
            base.copy(fields = listOf(EntryDraft.Field(1, "A", "", false), EntryDraft.Field(2, " A", "", false))).problem(),
        )
    }

    @Test
    fun newEntryAndSameAs() {
        val db = db()
        db.meta.defaultUserName = "me@example.com"
        val draft = EntryDraft.new(db)
        assertEquals("me@example.com", draft.userName)
        val e = draft.copy(title = "New").saveNew(db.root, db)
        assertEquals("New", e.title)
        assertEquals(0, e.history.size)
        val a = EntryDraft.of(e)
        val b = EntryDraft.of(e)
        assertTrue(a.sameAs(b))
        assertFalse(a.sameAs(a.copy(notes = "x")))
    }
}
