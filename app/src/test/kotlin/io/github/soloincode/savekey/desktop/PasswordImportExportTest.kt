// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.CardExpiry
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.desktop.data.Csv
import io.github.soloincode.savekey.desktop.data.Json
import io.github.soloincode.savekey.desktop.data.PasswordExport
import io.github.soloincode.savekey.desktop.data.PasswordImport
import io.github.soloincode.savekey.desktop.data.PasswordImport.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue(db.allEntries.single { it.title == "Me" }.field("SSN")!!.isProtected)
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
        assertEquals(listOf("Social"), bitwarden.items[0].folder)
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
        assertEquals(listOf("Finance", "Banks"), lastPass.items[0].folder)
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
        assertEquals(listOf("Personal"), proton.items.single().folder)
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
        assertEquals(listOf("Work"), m.folder)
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

    // Issue #56: what was lost, each checked as the iPhone app's ImportExportTests do.

    private fun added(r: PasswordImport.Result): List<KPEntry> {
        val db = Database.create("Home")
        PasswordImport.addTo(db, r, "Imported")
        return db.allEntries
    }

    @Test
    fun bitwardenBankAccountsLicencesAndPassportsAreKept() {
        val r = read(
            """
            {"encrypted": false, "items": [
              {"type": 6, "name": "Bank", "bankAccount": {"bankName": "Ada Bank", "accountNumber": "12345678", "iban": "DE00 1234"}},
              {"type": 7, "name": "Licence", "driversLicense": {"firstName": "Ada", "licenseNumber": "L-1", "licenseClass": "B"}},
              {"type": 8, "name": "Passport", "passport": {"surname": "Lovelace", "passportNumber": "P-1"}},
              {"type": 9, "name": "Future", "somethingNew": {"code": "X"}}
            ]}
            """,
        )
        assertEquals(4, r.items.size)
        val e = added(r).associateBy { it.title }
        assertEquals("Ada Bank", e.getValue("Bank").field("Bank name")!!.value)
        assertTrue(e.getValue("Bank").field("Account number")!!.isProtected)
        assertEquals("DE00 1234", e.getValue("Bank").field("IBAN")!!.value)
        assertTrue(e.getValue("Licence").field("License number")!!.isProtected)
        assertEquals("B", e.getValue("Licence").field("License class")!!.value)
        assertTrue(e.getValue("Passport").field("Passport number")!!.isProtected)
        assertEquals("X", e.getValue("Future").field("Code")!!.value)
    }

    @Test
    fun bitwardenOrganisationExportsAndPasskeys() {
        val r = read(
            """
            {"encrypted": false, "collections": [{"id": "c1", "name": "Team/Shared"}], "items": [
              {"type": 1, "name": "Site", "collectionIds": ["c1"], "login": {"username": "ada", "password": "pw",
               "fido2Credentials": [{"credentialId": "a"}, {"credentialId": "b"}]},
               "fields": [{"name": "", "value": "", "type": 3, "linkedId": 100}, {"name": "Linked", "value": "", "type": 3}]}
            ]}
            """,
        )
        assertEquals(listOf("Team", "Shared"), r.items.single().folder)
        assertEquals(2, r.passkeyCount)
        assertTrue("linked fields without a value are left out", r.items.single().fields.isEmpty())
    }

    @Test
    fun customFieldsDontOverwriteTheCardOrTheCode() {
        val r = read(
            """
            {"encrypted": false, "items": [
              {"type": 3, "name": "Visa", "card": {"number": "4111111111111111", "code": "123"},
               "fields": [{"name": "Number", "value": "not the card's", "type": 0}, {"name": "PIN", "value": "9999", "type": 1}]},
              {"type": 1, "name": "Mail", "login": {"username": "ada", "totp": "$secret"},
               "fields": [{"name": "otp", "value": "kept", "type": 0}]}
            ]}
            """,
        )
        val e = added(r).associateBy { it.title }
        val card = PaymentCard.from(e.getValue("Visa"))!!
        assertEquals("4111111111111111", card.number)
        assertEquals("the PIN Desktop exports as a field is the card's again", "9999", card.pin)
        assertEquals("not the card's", e.getValue("Visa").field("Number (2)")!!.value)
        val mail = e.getValue("Mail")
        assertEquals(secret, OTPConfig.from(mail)!!.uri.substringAfter("secret=").substringBefore("&"))
        assertEquals("kept", mail.customFields.single { it.value == "kept" }.value)
        assertFalse(OTPConfig.isOtpField(mail.customFields.single { it.value == "kept" }.key))
    }

    @Test
    fun protonPassCsvWithTypesCardsIdentitiesAndAddresses() {
        val card = Json.write(mapOf("cardholderName" to "Ada L", "number" to "4111111111111111", "expirationDate" to "2027-01",
            "verificationNumber" to "123", "pin" to "4321", "note" to "card note"))
        val identity = Json.write(mapOf("fullName" to "Ada Lovelace", "email" to "ada@example.com", "note" to "",
            "extraSections" to listOf<Any>(), "customFields" to listOf(mapOf("fieldName" to "Badge", "type" to "hidden", "data" to mapOf("content" to "B-7")))))
        val urls = Json.write(listOf("https://a.example", "https://b.example"))
        val rows = listOf(
            listOf("type", "name", "url", "email", "username", "password", "note", "totp", "createTime", "modifyTime", "vault", "autofillUrls"),
            listOf("login", "Two sites", "https://a.example, https://b.example", "", "ada", "pw", "", "", "1700000000", "1700000100", "Work/Home", ""),
            listOf("login", "Structured", "https://x.example", "", "ada", "pw", "", "", "", "", "Personal", urls),
            listOf("creditCard", "Visa", "", "", "", "", card, "", "", "", "Personal", ""),
            listOf("identity", "Me", "", "", "", "", identity, "", "", "", "Personal", ""),
            listOf("note", "Wi-Fi", "", "", "", "", "Key: 42", "", "", "", "Personal", ""),
        )
        val r = PasswordImport.read(Csv.write(rows))
        assertEquals(Source.PROTON, r.source)
        val i = r.items.associateBy { it.title }
        assertEquals(listOf("https://a.example", "https://b.example"), i.getValue("Two sites").urls)
        assertEquals("a vault is one folder, slash and all", listOf("Work/Home"), i.getValue("Two sites").folder)
        assertEquals(listOf("https://a.example", "https://b.example"), i.getValue("Structured").urls)
        val visa = i.getValue("Visa")
        assertEquals(PasswordImport.Kind.CARD, visa.kind)
        assertEquals(CardExpiry.of(1, 2027), visa.card!!.expiry)
        assertEquals("4321", visa.card!!.pin)
        assertEquals("card note", visa.notes)
        val me = i.getValue("Me")
        assertEquals(PasswordImport.Kind.OTHER, me.kind)
        assertTrue(PasswordImport.Field("Full name", "Ada Lovelace") in me.fields)
        assertTrue(PasswordImport.Field("Badge", "B-7", true) in me.fields)
        assertEquals(PasswordImport.Kind.NOTE, i.getValue("Wi-Fi").kind)
    }

    @Test
    fun lastPassCardNotesBecomeCards() {
        val note = "NoteType:Credit Card\nLanguage:en-US\nName on Card:Ada L\nType:Visa\nNumber:4111111111111111\n" +
            "Security Code:123\nStart Date:,\nExpiration Date:January,2027\nNotes:first line\nsecond line"
        val r = PasswordImport.read(Csv.write(listOf(
            listOf("url", "username", "password", "totp", "extra", "name", "grouping", "fav"),
            listOf("http://sn", "", "", "", note, "My Visa", "Cards", "0"),
        )))
        val item = r.items.single()
        assertEquals(PasswordImport.Kind.CARD, item.kind)
        assertEquals("4111111111111111", item.card!!.number)
        assertEquals("123", item.card!!.cvv)
        assertEquals(CardExpiry.of(1, 2027), item.card!!.expiry)
        assertEquals("first line\nsecond line", item.notes)
        assertTrue("an empty start date is left out", item.fields.isEmpty())
    }

    @Test
    fun aQuoteInsideAnUnquotedValueIsJustACharacter() {
        assertEquals(listOf(listOf("name", "password"), listOf("x", "c\"pw"), listOf("y", "z")), Csv.parse("name,password\nx,c\"pw\ny,z"))
        assertEquals(listOf(listOf(" padded ")), Csv.parse(Csv.write(listOf(listOf(" padded ")))))
    }

    @Test
    fun safarisExportZipWithItsCards() {
        val zip = java.io.ByteArrayOutputStream().also { bytes ->
            java.util.zip.ZipOutputStream(bytes).use { z ->
                fun add(name: String, text: String) { z.putNextEntry(java.util.zip.ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
                add("Safari Export/Bookmarks.html", "<html></html>")
                add("Safari Export/History.json", "{\"history\": []}")
                add("Safari Export/Passwords.csv", "Title,URL,Username,Password,Notes,OTPAuth\nExample,https://example.com/,ada,pw,,\n")
                add("Safari Export/PaymentCards.json", "{\"payment_cards\": [{\"card_name\": \"Visa\", \"cardholder_name\": \"Ada\", " +
                    "\"card_number\": \"4111111111111111\", \"card_expiration_month\": 8, \"card_expiration_year\": 2030}]}")
            }
        }.toByteArray()
        val r = PasswordImport.read(zip)
        assertEquals(Source.APPLE, r.source)
        assertEquals(2, r.items.size)
        val visa = r.items.single { it.kind == PasswordImport.Kind.CARD }
        assertEquals(CardExpiry.of(8, 2030), visa.card!!.expiry)
        // And a CSV a spreadsheet saved again as UTF-16.
        val utf16 = "\uFEFFname,url,username,password\nX,https://x.example,ada,pw\n".toByteArray(Charsets.UTF_16LE)
        assertEquals("pw", PasswordImport.read(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + utf16.drop(2).toByteArray()).items.single().password)
    }

    @Test
    fun exportKeepsCodesAndCardDetails() {
        val db = Database.create("Home")
        val notesGroup = db.createGroup("Notes", db.root)
        val codeOnly = db.createEntry(notesGroup).apply { title = "Code only" }
        OTPConfig.fromUri("otpauth://totp/X:ada?secret=$secret&issuer=X")!!.applyTo(codeOnly)
        db.createEntry(notesGroup).apply { title = "Real note"; notes = "text" }
        val cardEntry = db.createEntry(db.root).apply {
            title = "Visa"; userName = "ada"; password = "bank-pw"; url = "https://bank.example"
        }
        PaymentCard(holder = "Ada", number = "378282246310005", cvv = "1234").apply(cardEntry)
        OTPConfig.fromUri("otpauth://totp/Bank:ada?secret=$secret&issuer=Bank")!!.applyTo(cardEntry)

        val back = PasswordImport.read(PasswordExport.bitwardenJson(db).text).items.associateBy { it.title }
        assertEquals(PasswordImport.Kind.LOGIN, back.getValue("Code only").kind)
        assertTrue(back.getValue("Code only").otp.startsWith("otpauth://"))
        assertEquals(PasswordImport.Kind.NOTE, back.getValue("Real note").kind)
        val visa = back.getValue("Visa")
        assertEquals("American Express", visa.card!!.brand)
        val fields = visa.fields.associate { it.name to it.value }
        assertEquals("ada", fields["Username"])
        assertEquals("bank-pw", fields["Password"])
        assertEquals("https://bank.example", fields["Website"])
        assertTrue(fields.getValue("One-time password").startsWith("otpauth://"))

        val csv = PasswordExport.csv(db)
        assertTrue("an entry with only a one-time password is a login", Csv.parse(csv.text).any { it[0] == "Code only" })
        assertEquals(1, csv.count)
    }
}
