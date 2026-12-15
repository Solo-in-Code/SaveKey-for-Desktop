// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

/** Checked against TweetNaCl 1.0.3, the library the KeePassXC-Browser extension uses. */
class NaclBoxTest {
    private fun seq(n: Int, f: (Int) -> Int) = ByteArray(n) { f(it).toByte() }
    private fun b64(s: String): ByteArray = Base64.getDecoder().decode(s)

    private val aliceSecret = seq(32) { it * 7 + 1 }
    private val bobSecret = seq(32) { 200 - it * 3 }
    private val nonce = seq(24) { it * 11 + 5 }
    private fun message(n: Int) = seq(n) { it * 13 + n }

    // node: nacl.box(message(n), nonce, bob.publicKey, aliceSecret), base64.
    private val expected = mapOf(
        0 to "2FI3HrD3Q+TnV6NuOTE5uw==",
        1 to "wFTEvLmcy+3muZOQJWp+dFc=",
        15 to "6UtE2M8qshw2Acpt15Y6h1nigG86ivoRoSK88xOclg==",
        16 to "rrcVBAyZIgae1dHWDr2Wj0bjg249i/kQriO/8hSdlYY=",
        17 to "HKjR1zJI2lqLPchFuwwfNUfggmE8iPgXryC+zRWelIEP",
        64 to "8LmbvJ8sidnvWeBHrBE90Baz8z4NWyngfhPvomTNpVb+NjZE2CDwzk15nKU334Rb17SWsyTcfNIWieK88Os2BiM5/VSomlJY0y8l+t4o+QQ=",
        131 to "S/66qK5xWuHuBRPSI+Orf9VuNPPOHnalPV4of6cIahO9S3EJG+UPC44029h0mkueFGlR/meZI5fVRCVhM655Q2CEOplrX+0dkGJiRx3tNsEeKLWM" +
            "Y2SFCfChO8QgyKWKSy5JSsCR6ERTRFjsKNj9TnHFlV27b+/eK6S6iFepPEa5oqKEZnUVCJUhOH6coEWIsI1V",
    )

    @Test
    fun publicKeysAndSharedKeyMatchTweetNacl() {
        assertArrayEquals(b64("yP7Kgb4ZbN8sreq/E8SQPXYy3OSVWqaLbl2a3vVOJhY="), NaclBox.publicKey(aliceSecret))
        assertArrayEquals(b64("Nta0VnMz0kiGDTqjbkvRoMw9WrVww3jFgTOoXEO9nRQ="), NaclBox.publicKey(bobSecret))
        assertArrayEquals(b64("WA0v2e8UFnYbIN4rNkliBFB9p0YY/AhApRJbtLxdcAY="), NaclBox.beforeNm(NaclBox.publicKey(bobSecret), aliceSecret))
    }

    @Test
    fun boxesMatchTweetNaclAndOpen() {
        val bob = NaclBox.publicKey(bobSecret)
        val alice = NaclBox.publicKey(aliceSecret)
        for ((n, box) in expected) {
            assertArrayEquals("length $n", b64(box), NaclBox.box(message(n), nonce, bob, aliceSecret))
            assertArrayEquals("length $n", message(n), NaclBox.open(b64(box), nonce, alice, bobSecret))
        }
        // A thousand bytes: sixteen key-stream blocks.
        val long = NaclBox.box(message(1000), nonce, bob, aliceSecret)
        assertEquals("1a2ad12cfd6584dc5c28ae7bd4f07d95837ea990e49a4a147beb402662699c07",
            MessageDigest.getInstance("SHA-256").digest(long).joinToString("") { "%02x".format(it) })
        assertArrayEquals(message(1000), NaclBox.open(long, nonce, alice, bobSecret))
    }

    @Test
    fun changedOrMisaddressedBoxesDontOpen() {
        val bob = NaclBox.publicKey(bobSecret)
        val alice = NaclBox.publicKey(aliceSecret)
        val box = NaclBox.box(message(40), nonce, bob, aliceSecret)
        for (i in box.indices) {
            val changed = box.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertNull(NaclBox.open(changed, nonce, alice, bobSecret))
        }
        assertNull(NaclBox.open(box, NaclBox.increment(nonce), alice, bobSecret))
        assertNull(NaclBox.open(box, nonce, NaclBox.keyPair().publicKey, bobSecret))
        assertNull(NaclBox.open(ByteArray(15), nonce, alice, bobSecret))
    }

    @Test
    fun nonceIncrementsLittleEndianWithCarry() {
        assertArrayEquals(seq(24) { if (it == 0) 1 else 0 }, NaclBox.increment(ByteArray(24)))
        assertArrayEquals(seq(24) { if (it == 2) 1 else 0 }, NaclBox.increment(seq(24) { if (it < 2) 0xff else 0 }))
        assertArrayEquals(ByteArray(24), NaclBox.increment(ByteArray(24) { -1 }))
    }

    @Test
    fun newKeyPairsWork() {
        val a = NaclBox.keyPair()
        val b = NaclBox.keyPair()
        val n = NaclBox.nonce()
        assertArrayEquals("hello".toByteArray(), NaclBox.open(NaclBox.box("hello".toByteArray(), n, b.publicKey, a.secretKey), n, a.publicKey, b.secretKey))
    }
}
