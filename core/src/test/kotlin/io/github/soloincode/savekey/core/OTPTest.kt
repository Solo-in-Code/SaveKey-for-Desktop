// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class OTPTest {
    /** The iPhone app's testTOTPVectors. */
    @Test
    fun likeIphone() {
        // RFC 6238 appendix B
        val t = Instant.ofEpochSecond(59)
        assertEquals("94287082", OTPConfig("12345678901234567890".toByteArray(), digits = 8).code(t))
        assertEquals("46119246", OTPConfig("12345678901234567890123456789012".toByteArray(), digits = 8, algorithm = OTPConfig.Algorithm.SHA256).code(t))
        assertEquals("90693936", OTPConfig("1234567890".repeat(7).take(64).toByteArray(), digits = 8, algorithm = OTPConfig.Algorithm.SHA512).code(t))
        // RFC 4226 HOTP
        assertEquals("287082", OTPConfig("12345678901234567890".toByteArray(), kind = OTPConfig.Kind.Hotp(1)).code())

        val c = OTPConfig.fromUri("otpauth://totp/ACME%20Co:john@example.com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ&issuer=ACME%20Co&algorithm=SHA1&digits=6&period=30")
        assertNotNull(c)
        assertEquals("ACME Co", c!!.issuer)
        assertEquals("john@example.com", c.account)
        assertEquals(c, OTPConfig.fromUri(c.uri))
        assertEquals("HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ", Base32.encode(Base32.decode("HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ")!!))

        val db = Database.create("OTP", DatabaseSettings())
        val e = db.createEntry(db.root)
        e.setValue("JBSWY3DPEHPK3PXP", "TimeOtp-Secret-Base32")
        e.setValue("8", "TimeOtp-Length")
        assertEquals(8, OTPConfig.from(e)?.digits)
        val steam = db.createEntry(db.root)
        steam.setValue("JBSWY3DPEHPK3PXP", "TOTP Seed")
        steam.setValue("30;S", "TOTP Settings")
        assertEquals(5, OTPConfig.from(steam)?.code()?.length)
    }

    @Test
    fun moreFormats() {
        // RFC 4226 HOTP vectors 0…9.
        val expected = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        var h = OTPConfig("12345678901234567890".toByteArray(), kind = OTPConfig.Kind.Hotp(0))
        for (code in expected) {
            assertEquals(code, h.code())
            h = h.advanced()
        }
        val hotp = OTPConfig.fromUri("otpauth://hotp/Bank:me?secret=JBSWY3DPEHPK3PXP&counter=7&digits=8&algorithm=SHA256")!!
        assertEquals(OTPConfig.Kind.Hotp(7), hotp.kind)
        assertEquals(hotp, OTPConfig.fromUri(hotp.uri))
        assertEquals(OTPConfig.Kind.Steam, OTPConfig.fromUri("steam://JBSWY3DPEHPK3PXP")?.kind)
        assertEquals(OTPConfig.Kind.Steam, OTPConfig.fromUri("otpauth://totp/Steam:me?secret=JBSWY3DPEHPK3PXP&encoder=steam")?.kind)
        // Unencoded spaces and '+' in the label (some sites make QR codes like this).
        val loose = OTPConfig.fromUri("otpauth://totp/My Site:a+b@example.com?secret=jbsw y3dp ehpk 3pxp")!!
        assertEquals("My Site", loose.issuer)
        assertEquals("a+b@example.com", loose.account)
        assertEquals(loose, OTPConfig.fromUri(loose.uri))
        assertNull(OTPConfig.fromUri("https://example.com"))
        assertNull(OTPConfig.fromUri("otpauth://totp/x?secret=!!!"))
        // KeeOtp.
        val db = Database.create("OTP", DatabaseSettings())
        val e = db.createEntry(db.root)
        e.setValue("key=JBSWY3DPEHPK3PXP&step=60&size=8&otpHashMode=Sha512", "otp")
        val kee = OTPConfig.from(e)!!
        assertEquals(60, kee.period)
        assertEquals(OTPConfig.Algorithm.SHA512, kee.algorithm)
        // remaining() counts down within the period.
        assertEquals(30, OTPConfig(ByteArray(10)).remaining(Instant.ofEpochSecond(60)))
        assertEquals(1, OTPConfig(ByteArray(10)).remaining(Instant.ofEpochSecond(89)))
    }

    @Test
    fun applyReplacesOtherFormsAndSurvivesSave() {
        val db = Database.create("OTP", DatabaseSettings(kdf = KdfParameters.Aes(1000, SecureRandom.bytes(32))))
        val e = db.createEntry(db.root)
        e.setValue("JBSWY3DPEHPK3PXP", "TOTP Seed")
        e.setValue("30;6", "TOTP Settings")
        e.setValue("keep me", "Other")
        OTPConfig("12345678901234567890".toByteArray(), issuer = "Example", account = "alice").applyTo(e)
        assertEquals(listOf("Other", "otp"), e.customFields.map { it.key })
        assertTrue(e.field("otp")!!.isProtected)
        val key = CompositeKey.of("pw", null)
        val again = Kdbx.open(Kdbx.save(db, key), key).entry(e.uuid)!!
        assertEquals("Example", OTPConfig.from(again)?.issuer)
        OTPConfig.remove(again)
        assertNull(OTPConfig.from(again))
    }
}
