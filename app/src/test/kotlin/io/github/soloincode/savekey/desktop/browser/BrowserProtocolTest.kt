// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import io.github.soloincode.savekey.core.CustomDataItem
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.EntryField
import io.github.soloincode.savekey.core.OTPConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** The KeePassXC-Browser protocol, with a pretend extension that does what keepassxc-browser does. */
class BrowserProtocolTest {
    private class FakeVault(var db: Database?) : BrowserVault {
        var answer: String? = "Firefox"
        var asked = mutableListOf<String>()
        var commits = 0
        var unlockRequests = 0
        var locked = false
        override var isWritable = true
        override val database: Database? get() = db.takeIf { !locked }
        override fun commit() { commits++ }
        override fun lock() { locked = true }
        override fun requestUnlock() { unlockRequests++ }
        override suspend fun confirmConnection(suggestedName: String): String? { asked += suggestedName; return answer }
        override fun generatePassword() = "Generated-1234"
    }

    /** What keepassxc-browser's client.js does: a key pair per session, a nonce per message. */
    private class Extension(val session: BrowserSession) {
        val keys = NaclBox.keyPair()
        val idKeys = NaclBox.keyPair()
        lateinit var hostKey: ByteArray
        private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
        private fun unb64(s: String) = Base64.getDecoder().decode(s)

        fun exchange() {
            val nonce = NaclBox.nonce()
            val r = run(mapOf("action" to "change-public-keys", "publicKey" to b64(keys.publicKey), "nonce" to b64(nonce), "clientID" to "c"))!!
            assertEquals("true", r["success"])
            assertEquals(b64(NaclBox.increment(nonce)), r["nonce"])
            hostKey = unb64(r["publicKey"] as String)
        }

        fun run(request: Map<String, Any?>) = runBlocking { session.handle(request) }

        /** Sends an encrypted message; returns the decrypted reply, or the error reply. */
        fun send(action: String, message: Map<String, Any?>, triggerUnlock: Boolean = false): Map<String, Any?> {
            val nonce = NaclBox.nonce()
            val box = NaclBox.box(BrowserJson.write(message + ("action" to action)), nonce, hostKey, keys.secretKey)
            val request = mutableMapOf<String, Any?>("action" to action, "message" to b64(box), "nonce" to b64(nonce), "clientID" to "c")
            if (triggerUnlock) request["triggerUnlock"] = "true"
            val r = run(request)!!
            if (r["errorCode"] != null) return r
            assertEquals(action, r["action"])
            val reply = NaclBox.increment(nonce)
            assertEquals(b64(reply), r["nonce"])
            val plain = NaclBox.open(unb64(r["message"] as String), reply, hostKey, keys.secretKey)!!
            val inner = BrowserJson.objectOrNull(plain)!!
            assertEquals("true", inner["success"])
            assertEquals(b64(reply), inner["nonce"])
            assertEquals(BrowserSession.VERSION, inner["version"])
            return inner
        }

        fun associate(): String {
            val r = send("associate", mapOf("key" to b64(keys.publicKey), "idKey" to b64(idKeys.publicKey)))
            return r["id"] as String
        }

        fun keysFor(id: String) = listOf(mapOf("id" to id, "key" to b64(idKeys.publicKey)))
    }

    private fun database(): Database {
        val db = Database.create("Home")
        // A new database has KeePass's usual groups, "Internet" among them.
        val internet = db.root.groups.single { it.name == "Internet" }
        db.createEntry(internet).apply {
            title = "Example"; userName = "ada"; password = "pw1"; url = "https://example.com/login"
            OTPConfig.fromUri("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP")!!.applyTo(this)
            fields.add(EntryField("KPH: pin", "1234"))
            customData = listOf(CustomDataItem("BrowserSkipAutoSubmit", "true"))
        }
        db.createEntry(db.root).apply { title = "Sub"; userName = "bob"; password = "pw2"; url = "https://mail.example.com" }
        db.createEntry(db.root).apply { title = "Other"; userName = "eve"; password = "pw3"; url = "https://other.org" }
        db.createEntry(db.root).apply { title = "Old"; userName = "old"; password = "pw4"; url = "https://example.com" }.also(db::delete)
        return db
    }

    private fun error(r: Map<String, Any?>) = (r["errorCode"] as? String)?.toInt()

    @Test
    fun connectsFillsAndSavesLikeKeePassXc() {
        val db = database()
        val vault = FakeVault(db)
        val ext = Extension(BrowserSession(vault) { "keepassxc-browser@keepassxc.org" })
        ext.exchange()

        // Before connecting: the database's hash only.
        assertEquals(BrowserSession.databaseHash(db), ext.send("get-databasehash", emptyMap())["hash"])
        assertEquals(BrowserSession.ASSOCIATION_FAILED, error(ext.send("get-logins", mapOf("url" to "https://example.com"))))

        // Connecting asks the user, and keeps the key where KeePassXC keeps it.
        val id = ext.associate()
        assertEquals("Firefox", id)
        assertEquals(listOf("Firefox"), vault.asked)
        assertEquals(Base64.getEncoder().encodeToString(ext.idKeys.publicKey), BrowserSession.connectionKey(db, "Firefox"))
        assertTrue(db.meta.customData.any { it.key == "_CREATED_Firefox" })
        assertEquals(1, vault.commits)

        // A new session (browser restarted) proves it with test-associate.
        val again = Extension(BrowserSession(vault))
        val idKeys = ext.idKeys
        again.exchange()
        val proof = again.send("test-associate", mapOf("id" to id, "key" to Base64.getEncoder().encodeToString(idKeys.publicKey)))
        assertEquals(id, proof["id"])
        assertEquals(BrowserSession.ASSOCIATION_FAILED, error(again.send("test-associate", mapOf("id" to id, "key" to "AAAA"))))

        // Logins: the site and its subdomains, best first; never the recycle bin or other sites.
        val logins = ext.send("get-logins", mapOf("url" to "https://www.example.com/login", "submitUrl" to "https://other.org", "keys" to ext.keysFor(id)))
        @Suppress("UNCHECKED_CAST") val entries = logins["entries"] as List<Map<String, Any?>>
        assertEquals(listOf("ada", "bob"), entries.map { it["login"] })
        val first = entries[0]
        assertEquals("pw1", first["password"])
        assertEquals("Example", first["name"])
        assertEquals("Internet", first["group"])
        assertEquals(6, (first["totp"] as String).length)
        assertEquals("true", first["skipAutoSubmit"])
        assertEquals(listOf(mapOf("KPH: pin" to "1234")), first["stringFields"])
        assertEquals(BrowserSession.NO_LOGINS_FOUND, error(ext.send("get-logins", mapOf("url" to "https://nowhere.net"))))
        assertEquals(BrowserSession.NO_URL_PROVIDED, error(ext.send("get-logins", mapOf("url" to ""))))

        // One-time code by UUID.
        assertEquals(6, (ext.send("get-totp", mapOf("uuid" to first["uuid"]))["totp"] as String).length)

        // A new login goes to "Internet", named after the site.
        assertEquals("success", ext.send("set-login", mapOf("url" to "https://www.shop.net/account", "login" to "zoe", "password" to "new"))["error"])
        val saved = db.allEntries.single { it.userName == "zoe" }
        assertEquals("shop.net", saved.title)
        assertEquals("https://shop.net", saved.url)
        assertEquals("Internet", saved.parent!!.name)

        // Updating keeps the old password in the history.
        val example = db.allEntries.single { it.title == "Example" }
        ext.send("set-login", mapOf("url" to "https://example.com", "login" to "ada", "password" to "changed", "uuid" to first["uuid"]))
        assertEquals("changed", example.password)
        assertEquals("pw1", example.history.last().password)
        assertEquals(BrowserSession.CANNOT_USE_REFERENCES,
            error(ext.send("set-login", mapOf("url" to "https://x.org", "login" to "{REF:U@I:1}", "password" to "p"))))

        // Groups, without the recycle bin; new groups by path.
        @Suppress("UNCHECKED_CAST")
        val tree = ((ext.send("get-database-groups", emptyMap())["groups"] as Map<String, Any?>)["groups"] as List<Map<String, Any?>>).single()
        @Suppress("UNCHECKED_CAST")
        val names = (tree["children"] as List<Map<String, Any?>>).map { it["name"] }
        assertEquals(db.root.groups.filter { it !== db.recycleBin }.map { it.name }, names)
        assertTrue(db.recycleBin != null && db.recycleBin!!.name !in names)
        val made = ext.send("create-new-group", mapOf("groupName" to "Shops/Online"))
        assertEquals("Online", made["name"])
        assertEquals(made["uuid"], ext.send("create-new-group", mapOf("groupName" to "Shops/Online"))["uuid"])
        assertEquals(1, db.root.groups.count { it.name == "Shops" })

        assertEquals("Generated-1234", ext.send("generate-password", emptyMap())["password"])
        ext.send("lock-database", emptyMap())
        assertTrue(vault.locked)
    }

    @Test
    fun aLockedDatabaseAsksToUnlockOnlyWhenTheExtensionSaysSo() {
        val vault = FakeVault(null)
        val ext = Extension(BrowserSession(vault))
        assertEquals(BrowserSession.CLIENT_PUBLIC_KEY_NOT_RECEIVED, error(ext.run(mapOf("action" to "get-databasehash"))!!))
        ext.exchange()
        assertEquals(BrowserSession.DATABASE_NOT_OPENED, error(ext.send("get-databasehash", emptyMap())))
        assertEquals(0, vault.unlockRequests)
        assertEquals(BrowserSession.DATABASE_NOT_OPENED, error(ext.send("get-databasehash", emptyMap(), triggerUnlock = true)))
        assertEquals(1, vault.unlockRequests)
    }

    @Test
    fun refusedChangedOrForeignMessagesGetNothing() {
        val db = database()
        val vault = FakeVault(db).apply { answer = null }
        val ext = Extension(BrowserSession(vault))
        ext.exchange()
        assertEquals(BrowserSession.ACTION_CANCELLED_OR_DENIED, error(ext.send("associate", mapOf("key" to Base64.getEncoder().encodeToString(ext.keys.publicKey)))))
        assertTrue(BrowserSession.connections(db).isEmpty())
        // A key other than this session's can't connect.
        vault.answer = "Chrome"
        assertEquals(BrowserSession.ASSOCIATION_FAILED, error(ext.send("associate", mapOf("key" to Base64.getEncoder().encodeToString(NaclBox.keyPair().publicKey)))))
        // A changed box isn't read.
        val nonce = NaclBox.nonce()
        val box = NaclBox.box("{}".toByteArray(), nonce, ext.hostKey, ext.keys.secretKey).also { it[10] = (it[10].toInt() xor 1).toByte() }
        val r = ext.run(mapOf("action" to "get-databasehash", "message" to Base64.getEncoder().encodeToString(box), "nonce" to Base64.getEncoder().encodeToString(nonce)))!!
        assertEquals(BrowserSession.CANNOT_DECRYPT_MESSAGE, error(r))
        assertEquals(BrowserSession.INCORRECT_ACTION, error(ext.send("passkeys-get", emptyMap())))
    }

    @Test
    fun aConnectionIsForOneDatabaseOnly() {
        val first = database()
        val vault = FakeVault(first)
        val ext = Extension(BrowserSession(vault))
        ext.exchange()
        ext.associate()
        assertNotNull(ext.send("get-logins", mapOf("url" to "https://example.com"))["entries"])
        // Another database unlocked in SaveKey: this browser isn't connected to it.
        vault.db = database()
        assertEquals(BrowserSession.ASSOCIATION_FAILED, error(ext.send("get-logins", mapOf("url" to "https://example.com"))))
    }

    @Test
    fun keysKeePassXcStoredWorkAndReadOnlyDatabasesSaveNothing() {
        val db = database()
        val idKey = NaclBox.keyPair().publicKey
        db.meta.customData = listOf(CustomDataItem("KPXC_BROWSER_laptop", Base64.getEncoder().encodeToString(idKey)))
        val vault = FakeVault(db).apply { isWritable = false }
        val ext = Extension(BrowserSession(vault))
        ext.exchange()
        assertEquals("laptop", ext.send("test-associate", mapOf("id" to "laptop", "key" to Base64.getEncoder().encodeToString(idKey)))["id"])
        assertEquals("error", ext.send("set-login", mapOf("url" to "https://new.org", "login" to "a", "password" to "b"))["error"])
        assertFalse(db.allEntries.any { it.url.contains("new.org") })
        assertEquals(0, vault.commits)
        assertEquals(listOf("laptop"), BrowserSession.connections(db))
        BrowserSession.removeConnection(db, "laptop")
        assertTrue(BrowserSession.connections(db).isEmpty())
        assertNull(BrowserSession.connectionKey(db, "laptop"))
    }

    @Test
    fun suggestsTheBrowsersName() {
        val db = database()
        db.meta.customData = listOf(CustomDataItem("KPXC_BROWSER_Chrome", "x"))
        val vault = FakeVault(db)
        for ((origin, expected) in listOf(
            "keepassxc-browser@keepassxc.org" to "Firefox",
            "chrome-extension://oboonakemofpalcgghocfoadofidjkkk/" to "Chrome 2",
            "chrome-extension://pdffhmdngciaglkoonimfcmckehcpafo/" to "Microsoft Edge",
        )) {
            vault.asked.clear()
            val ext = Extension(BrowserSession(vault) { origin })
            ext.exchange()
            ext.associate()
            assertEquals(expected, vault.asked.single())
        }
    }
}
