// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.CardExpiry
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.desktop.data.Csv
import io.github.soloincode.savekey.desktop.data.Json
import io.github.soloincode.savekey.desktop.data.PasswordExport
import io.github.soloincode.savekey.desktop.data.PasswordImport
import io.github.soloincode.savekey.desktop.data.PasswordImport.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Other managers' export files, in their own column layouts, and SaveKey's exports. */
class PasswordImportExportTest {
    private val secret = "JBSWY3DPEHPK3PXP"

    private fun read(text: String) = PasswordImport.read(text.trimIndent())

    @Test
    fun bitwardenJson() {
        val r = read(
            """
            {"encrypted": false,
             "folders": [{"id": "f1", "name": "Work/Mail"}],
             "items": [
              {"id": "1", "folderId": "f1", "type": 1, "name": "Mail", "notes": "n", "favorite": false,
               "fields": [{"name": "PIN", "value": "1234", "type": 1}, {"name": "Room", "value": "B2", "type": 0}],
               "login": {"username": "ada", "password": "pw\"1", "totp": "$secret",
                         "uris": [{"match": null, "uri": "https://mail.example.com"}, {"match": null, "uri": "https://example.com"}]},
               "creationDate": "2024-01-02T03:04:05.000Z", "revisionDate": "2025-06-07T08:09:10.000Z"},
              {"id": "2", "folderId": null, "type": 2, "name": "Wi-Fi", "notes": "Key: 42", "secureNote": {"type": 0}},
              {"id": "3", "folderId": null, "type": 3, "name": "Visa", "card": {"cardholderName": "Ada L", "brand": "Visa",
               "number": "4111 1111 1111 1111", "expMonth": "8", "expYear": "2030", "code": "123"}},
              {"id": "4", "type": 4, "name": "Me", "identity": {"firstName": "Ada", "lastName": "Lovelace", "ssn": "000"}}
             ]}
            """,
        )
        assertEquals(Source.BITWARDEN, r.source)
        assertEquals(4, r.items.size)
        val db = Database.create("Home")
        val group = PasswordImport.addTo(db, r, "Imported from Bitwarden")
        val mail = db.allEntries.single { it.title == "Mail" }
        assertEquals("Mail", mail.parent!!.name)
        assertEquals("Work", mail.parent!!.parent!!.name)
        assertTrue(mail.parent!!.parent!!.parent === group)
        assertEquals("ada", mail.userName)
        assertEquals("pw\"1", mail.password)
        assertEquals(listOf("https://mail.example.com", "https://example.com"), UrlMatcher.urls(mail))
        assertEquals(secret, OTPConfig.from(mail)!!.uri.substringAfter("secret=").substringBefore("&"))
        assertTrue(mail.field("PIN")!!.isProtected)
        assertEquals("B2", mail.field("Room")!!.value)
        assertEquals("2024-01-02T03:04:05Z", mail.times.creation.toString())
        val card = PaymentCard.from(db.allEntries.single { it.title == "Visa" })!!
        assertEquals("4111111111111111", card.number)
        assertEquals(CardExpiry.of(8, 2030), card.expiry)
        assertEquals("Key: 42", db.allEntries.single { it.title == "Wi-Fi" }.notes)
        assertTrue(db.allEntries.single { it.title == "Me" }.field("Ssn")!!.isProtected)
    }

    @Test
    fun encryptedOrUnknownFilesAreRefused() {
        fun reason(text: String) = try { read(text); fail(); null } catch (e: PasswordImport.ImportException) { e.reason }
        assertEquals(PasswordImport.Reason.ENCRYPTED, reason("""{"encrypted": true, "items": []}"""))
        assertEquals(PasswordImport.Reason.ENCRYPTED, reason("""{"passwordProtected": true, "data": "x"}"""))
        assertEquals(PasswordImport.Reason.UNKNOWN_FORMAT, reason("a,b,c\n1,2,3"))
        assertEquals(PasswordImport.Reason.EMPTY, reason("name,url,username,password\n"))
    }

    @Test
    fun csvExportsOfEachManager() {
        val bitwarden = read(
            """
            folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp
            Social,1,login,Twitter,,"handle: @ada",0,https://twitter.com,ada,tw-pass,
            ,,note,My note,"line1
            line2",,0,,,,
            """,
        )
        assertEquals(Source.BITWARDEN, bitwarden.source)
        assertEquals("Social", bitwarden.items[0].folder)
        assertEquals(PasswordImport.Field("handle", "@ada", false), bitwarden.items[0].fields.single())
        assertEquals(PasswordImport.Kind.NOTE, bitwarden.items[1].kind)
        assertEquals("line1\nline2", bitwarden.items[1].notes)

        val apple = read(
            """
            Title,URL,Username,Password,Notes,OTPAuth
            example.com (ada),https://example.com/,ada,apple-pw,,otpauth://totp/Example:ada?secret=$secret&issuer=Example
            """,
        )
        assertEquals(Source.APPLE, apple.source)
        assertTrue(apple.items.single().otp.startsWith("otpauth://"))

        val chrome = read("name,url,username,password,note\nexample.com,https://example.com/,ada,c-pw,hello")
        assertEquals(Source.CHROME, chrome.source)
        assertEquals("hello", chrome.items.single().notes)

        val firefox = read(
            """
            "url","username","password","httpRealm","formActionOrigin","guid","timeCreated","timeLastUsed","timePasswordChanged"
            "https://accounts.example.org","ada","ff-pw",,"https://accounts.example.org","{abc}","1700000000000","1700000000000","1700000000000"
            """,
        )
        assertEquals(Source.FIREFOX, firefox.source)
        assertEquals("accounts.example.org", firefox.items.single().title)
        assertEquals("2023-11-14T22:13:20Z", firefox.items.single().created.toString())

        val onePassword = read(
            """
            "Title","Url","Username","Password","OTPAuth","Favorite","Archived","Tags","Notes"
            "GitHub","https://github.com","ada","gh-pw","","false","false","dev,work","n"
            """,
        )
        assertEquals(Source.ONE_PASSWORD, onePassword.source)
        assertEquals(listOf("dev", "work"), onePassword.items.single().tags)

        val lastPass = read(
            """
            url,username,password,totp,extra,name,grouping,fav
            https://bank.example,ada,lp-pw,,,Bank,Finance\Banks,0
            http://sn,,,,NoteType:Generic,Secret note,,0
            """,
        )
        assertEquals(Source.LASTPASS, lastPass.source)
        assertEquals("Finance/Banks", lastPass.items[0].folder)
        assertEquals(PasswordImport.Kind.NOTE, lastPass.items[1].kind)
        assertTrue(lastPass.items[1].urls.isEmpty())

        val proton = read(
            """
            name,url,email,username,password,note,totp,createTime,modifyTime,vault
            Proton,https://proton.me,ada@proton.me,,pp-pw,,,1700000000,1700000100,Personal
            """,
        )
        assertEquals(Source.PROTON, proton.source)
        assertEquals("ada@proton.me", proton.items.single().userName)
        assertEquals("Personal", proton.items.single().folder)
    }

    @Test
    fun semicolonsAndQuotes() {
        assertEquals(listOf(listOf("a;b", "c\"d"), listOf("1", "")), Csv.parse("\"a;b\",\"c\"\"d\"\n1,\n"))
        assertEquals(listOf(listOf("name", "password"), listOf("x", "y")), Csv.parse("name;password\nx;y"))
        val written = Csv.write(listOf(listOf("a,b", "c\"d", "e\nf")))
        assertEquals(listOf(listOf("a,b", "c\"d", "e\nf")), Csv.parse(written))
    }

    @Test
    fun json() {
        val value = mapOf("a" to listOf(1, true, null, "x\"\n\u0001é"), "b" to emptyMap<String, Any?>())
        val parsed = Json.parse(Json.write(value)) as Map<*, *>
        assertEquals(listOf(1.0, true, null, "x\"\n\u0001é"), parsed["a"])
        assertEquals("\u00e9", Json.parse("\"\\u00e9\""))
    }

    @Test
    fun bitwardenJsonRoundTrip() {
        val db = Database.create("Home")
        val work = db.createGroup("Work", db.root)
        val mail = db.createEntry(work).apply {
            title = "Mail"; userName = "ada"; password = "pw"; url = "https://mail.example.com"; notes = "n"
            setValue("https://example.com", "KP2A_URL")
            setValue("secret answer", "Question", protected = true)
        }
        OTPConfig.fromUri("otpauth://totp/Mail:ada?secret=$secret&issuer=Mail")!!.applyTo(mail)
        val cardEntry = db.createEntry(db.root)
        PaymentCard(holder = "Ada", number = "4111111111111111", expiry = CardExpiry.of(8, 2030), cvv = "123", pin = "9999").apply(cardEntry)
        cardEntry.title = "Visa"
        val bin = db.createEntry(db.root).apply { title = "Old" }
        db.delete(bin) // into the Recycle Bin

        val export = PasswordExport.bitwardenJson(db)
        assertEquals(2, export.count)
        val back = PasswordImport.read(export.text)
        assertEquals(Source.BITWARDEN, back.source)
        val m = back.items.single { it.title == "Mail" }
        assertEquals("Work", m.folder)
        assertEquals(listOf("https://mail.example.com", "https://example.com"), m.urls)
        assertTrue(m.otp.startsWith("otpauth://totp/"))
        assertEquals(PasswordImport.Field("Question", "secret answer", true), m.fields.single())
        val c = back.items.single { it.title == "Visa" }
        assertEquals(PasswordImport.Kind.CARD, c.kind)
        assertEquals("123", c.card!!.cvv)
        assertEquals(PasswordImport.Field("PIN", "9999", true), c.fields.single())
        assertNull(back.items.firstOrNull { it.title == "Old" })
    }

    @Test
    fun csvExportIsChromesLayoutWithOneTimeCodes() {
        val db = Database.create("Home")
        val mail = db.createEntry(db.root).apply { title = "Mail, home"; userName = "ada"; password = "p\"w"; url = "https://mail.example.com" }
        OTPConfig.fromUri("otpauth://totp/Mail:ada?secret=$secret&issuer=Mail")!!.applyTo(mail)
        db.createEntry(db.root).apply { title = "Just a note"; notes = "x" }
        val export = PasswordExport.csv(db)
        assertEquals(1, export.count)
        assertEquals(1, export.skipped)
        val rows = Csv.parse(export.text)
        assertEquals(listOf("name", "url", "username", "password", "note", "OTPAuth"), rows[0])
        assertEquals(listOf("Mail, home", "https://mail.example.com", "ada", "p\"w", ""), rows[1].take(5))
        assertTrue(rows[1][5].startsWith("otpauth://totp/") && secret in rows[1][5])
        // And it reads back, the one-time code with it.
        val back = PasswordImport.read(export.text)
        assertEquals(PasswordImport.Source.CHROME, back.source)
        assertEquals(rows[1][5], back.items.single { it.password == "p\"w" }.otp)
    }
}
