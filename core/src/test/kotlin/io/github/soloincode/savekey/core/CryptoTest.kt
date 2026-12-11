// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same vectors as the iOS `CryptoTests`, so both engines are checked against the same answers. */
class CryptoTest {
    private fun hex(s: String) = hexToBytes(s)!!

    @Test
    fun hashes() {
        val abc = "abc".toByteArray()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Hash.sha256(abc).toHex())
        assertEquals(
            "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
            Hash.sha512(abc).toHex(),
        )
        assertEquals(
            "41edece42d63e8d9bf515a9ba6932e1c20cbc9f5a5d134645adb5db1b9737ea3",
            Hash.sha256(ByteArray(1000) { 0x61 }).toHex(),
        )
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            Hash.hmacSha256("Jefe".toByteArray(), "what do ya want for nothing?".toByteArray()).toHex(),
        )
    }

    @Test
    fun aes() {
        val key = hex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f")
        val ecb = Aes.ecbEncryptRounds(key, hex("00112233445566778899aabbccddeeff"), 1)
        assertEquals("8ea2b7ca516745bfeafc49904b496089", ecb.toHex())
        val iv = hex("000102030405060708090a0b0c0d0e0f")
        val msg = "The quick brown fox jumps over the lazy dog, again and again!".toByteArray()
        val ct = Aes.cbcEncrypt(key, iv, msg)
        assertEquals(0, ct.size % 16)
        assertArrayEquals(msg, Aes.cbcDecrypt(key, iv, ct))
    }

    @Test
    fun chaCha20() {
        // RFC 7539 section 2.4.2 starts at block counter 1, so skip the 64 bytes of block 0.
        val key = hex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f")
        val c = ChaCha20(key, hex("000000000000004a00000000"))
        c.xor(ByteArray(64))
        val pt = ("Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, " +
            "sunscreen would be it.").toByteArray()
        c.xor(pt)
        assertEquals("6e2e359a2568f98041ba0728dd0d6981", pt.copyOf(16).toHex())
        assertEquals("874d", pt.copyOfRange(pt.size - 2, pt.size).toHex())
    }

    @Test
    fun salsa20() {
        val key = ByteArray(32).also { it[0] = 0x80.toByte() }
        val ks = ByteArray(64)
        Salsa20(key, ByteArray(8)).xor(ks)
        assertEquals(
            "E3BE8FDD8BECA2E3EA8EF9475B29A6E7003951E1097A5C38D23B7A5FAD9F6844B22C97559E2723C7CBBD3FE4FC8D9A0744652A83E72A9C461876AF4D7EF1A117",
            ks.toHex().uppercase(),
        )
    }

    @Test
    fun argon2Rfc9106() {
        val expected = listOf(
            Argon2Variant.D to "512b391b6f1162975371d30919734294f868e3be3984f3c1a13a4db9fabe4acb",
            Argon2Variant.I to "c814d9d1dc7f37aa13f0d77f2494bda1c8de6b016dd388d29952a4c4672b6ce8",
            Argon2Variant.ID to "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659",
        )
        for ((variant, tag) in expected) {
            val out = Argon2.hash(
                password = ByteArray(32) { 1 }, salt = ByteArray(16) { 2 }, secret = ByteArray(8) { 3 },
                associatedData = ByteArray(12) { 4 }, iterations = 3, memoryKiB = 32, parallelism = 4,
                variant = variant,
            )
            assertEquals("Argon2$variant", tag, out.toHex())
        }
    }

    @Test
    fun gzipRoundTrip() {
        val text = "KeePass gzip round trip. ".repeat(5000).toByteArray()
        val z = Gzip.compress(text)
        assertTrue(z.size < text.size / 10)
        assertEquals(0x1f, z[0].toInt() and 0xFF)
        assertEquals(0x8b, z[1].toInt() and 0xFF)
        assertArrayEquals(text, Gzip.decompress(z))
    }
}
