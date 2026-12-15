// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.browser

import io.github.soloincode.savekey.core.CustomDataItem
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.EntryDraft
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.desktop.data.Json
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID

/** JSON as the extension sends and expects it. */
object BrowserJson {
    @Suppress("UNCHECKED_CAST")
    fun objectOrNull(bytes: ByteArray): Map<String, Any?>? = try {
        Json.parse(String(bytes, Charsets.UTF_8)) as? Map<String, Any?>
    } catch (_: Exception) {
        null
    }

    fun write(value: Map<String, Any?>): ByteArray = Json.write(value).toByteArray(Charsets.UTF_8)
}

/** What a browser session needs from the app. Called on the window's thread. */
interface BrowserVault {
    /** The open database, or null while locked. */
    val database: Database?

    /** False when the open database is read-only: new and changed logins then aren't saved. */
    val isWritable: Boolean

    /** Saves the database after a change. */
    fun commit()

    fun lock()

    /** The extension asked to unlock: shows SaveKey's unlock screen. */
    fun requestUnlock()

    /**
     * Asks the user whether this browser may use the open database. Returns the connection's name,
     * or null if refused. [suggestedName] is the browser's name.
     */
    suspend fun confirmConnection(suggestedName: String): String?

    /** A new password with the generator's last settings. */
    fun generatePassword(): String
}

/**
 * One browser's conversation with SaveKey, in the KeePassXC-Browser protocol
 * (keepassxc-browser's keepassxc-protocol.md): a key exchange, then messages encrypted with
 * NaCl boxes. A browser is "connected" to a database once the user agreed: its identification key
 * is kept in the database as KeePassXC keeps it (`KPXC_BROWSER_<name>` in the database's custom
 * data), so a database connected in KeePassXC works here too, and the other way round.
 */
class BrowserSession(private val vault: BrowserVault, private val origin: () -> String = { "" }) {
    private var clientKey: ByteArray? = null
    private var host: NaclBox.KeyPair? = null

    /** The database (its hash) this browser proved it was connected to. */
    private var associatedHash: String? = null

    suspend fun handle(request: Map<String, Any?>): Map<String, Any?>? {
        val action = request["action"] as? String
        if (action.isNullOrEmpty()) return error("", INCORRECT_ACTION)
        if (action == "change-public-keys") return changePublicKeys(request)
        val db = vault.database
        if (db == null) {
            if (clientKey == null) return error(action, CLIENT_PUBLIC_KEY_NOT_RECEIVED)
            if (request["triggerUnlock"] == "true") vault.requestUnlock()
            return error(action, DATABASE_NOT_OPENED)
        }
        val nonce = (request["nonce"] as? String)?.let(::decode)?.takeIf { it.size == NaclBox.NONCE_BYTES }
            ?: return error(action, CANNOT_DECRYPT_MESSAGE)
        val message = decrypt(request["message"] as? String, nonce) ?: return error(action, CANNOT_DECRYPT_MESSAGE)
        val reply = NaclBox.increment(nonce)
        val hash = databaseHash(db)
        return when (action) {
            "get-databasehash" -> encrypted(action, reply, mapOf("hash" to hash))
            "associate" -> associate(db, action, message, reply, hash)
            "test-associate" -> testAssociate(db, action, message, reply, hash)
            "get-logins" -> connected(db, action) ?: getLogins(db, action, message, reply, hash)
            "set-login" -> connected(db, action) ?: setLogin(db, action, message, reply, hash)
            "get-database-groups" -> connected(db, action) ?: encrypted(action, reply, mapOf("groups" to groups(db)))
            "create-new-group" -> connected(db, action) ?: createGroup(db, action, message, reply)
            "get-totp" -> connected(db, action) ?: getTotp(db, action, message, reply)
            "generate-password" -> connected(db, action)
                ?: encrypted(action, reply, mapOf("password" to vault.generatePassword()))
            "lock-database" -> {
                vault.lock()
                encrypted(action, reply, emptyMap())
            }
            else -> error(action, INCORRECT_ACTION)
        }
    }

    private fun changePublicKeys(request: Map<String, Any?>): Map<String, Any?> {
        val action = "change-public-keys"
        val key = (request["publicKey"] as? String)?.let(::decode)?.takeIf { it.size == NaclBox.KEY_BYTES }
        val nonce = (request["nonce"] as? String)?.let(::decode)?.takeIf { it.size == NaclBox.NONCE_BYTES }
        if (key == null || nonce == null) return error(action, CLIENT_PUBLIC_KEY_NOT_RECEIVED)
        val pair = NaclBox.keyPair()
        clientKey = key
        host = pair
        associatedHash = null
        return mapOf(
            "action" to action,
            "version" to VERSION,
            "publicKey" to encode(pair.publicKey),
            "nonce" to encode(NaclBox.increment(nonce)),
            "success" to "true",
        )
    }

    private suspend fun associate(db: Database, action: String, message: Map<String, Any?>, reply: ByteArray, hash: String): Map<String, Any?> {
        val key = message["key"] as? String
        if (key.isNullOrEmpty() || clientKey == null || decode(key)?.contentEquals(clientKey) != true) return error(action, ASSOCIATION_FAILED)
        val idKey = (message["idKey"] as? String)?.takeIf { it.isNotEmpty() } ?: key
        val name = vault.confirmConnection(suggestedName(db)) ?: return error(action, ACTION_CANCELLED_OR_DENIED)
        // The database may have been locked while the user was asked.
        val open = vault.database ?: return error(action, DATABASE_NOT_OPENED)
        if (open !== db) return error(action, ACTION_CANCELLED_OR_DENIED)
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        db.meta.customData = db.meta.customData.filter { it.key != KEY_PREFIX + name && it.key != CREATED_PREFIX + name } +
            CustomDataItem(KEY_PREFIX + name, idKey, now) +
            CustomDataItem(CREATED_PREFIX + name, now.toString(), now)
        vault.commit()
        associatedHash = hash
        return encrypted(action, reply, mapOf("hash" to hash, "id" to name))
    }

    private fun testAssociate(db: Database, action: String, message: Map<String, Any?>, reply: ByteArray, hash: String): Map<String, Any?> {
        val id = message["id"] as? String
        val key = message["key"] as? String
        if (id.isNullOrEmpty() || key.isNullOrEmpty()) return error(action, DATABASE_NOT_OPENED)
        if (connectionKey(db, id) != key) return error(action, ASSOCIATION_FAILED)
        associatedHash = hash
        return encrypted(action, reply, mapOf("hash" to hash, "id" to id))
    }

    /** Null if this browser is connected to the open database; otherwise the error to send. */
    private fun connected(db: Database, action: String): Map<String, Any?>? =
        if (associatedHash != null && associatedHash == databaseHash(db)) null else error(action, ASSOCIATION_FAILED)

    private fun getLogins(db: Database, action: String, message: Map<String, Any?>, reply: ByteArray, hash: String): Map<String, Any?> {
        val url = (message["url"] as? String)?.takeIf { it.isNotBlank() } ?: return error(action, NO_URL_PROVIDED)
        // Only the page's own address: a form can send its data anywhere, so its target never adds logins.
        val entries = UrlMatcher.matchingEntries(db, listOf(url)).map(::loginJson)
        if (entries.isEmpty()) return error(action, NO_LOGINS_FOUND)
        return encrypted(action, reply, mapOf("count" to entries.size, "entries" to entries, "hash" to hash, "id" to (message["id"] ?: "")))
    }

    private fun loginJson(e: KPEntry): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>(
            "login" to e.userName,
            "name" to e.title,
            "password" to e.password,
            "uuid" to hex(e.uuid),
            "group" to (e.parent?.name ?: ""),
        )
        OTPConfig.from(e)?.let { out["totp"] = it.code() }
        if (e.times.isExpired) out["expired"] = "true"
        e.customData.firstOrNull { it.key == SKIP_AUTO_SUBMIT }?.let { out["skipAutoSubmit"] = it.value }
        out["stringFields"] = e.customFields.filter { it.key.startsWith("KPH: ") }.map { mapOf(it.key to it.value) }
        return out
    }

    private fun setLogin(db: Database, action: String, message: Map<String, Any?>, reply: ByteArray, hash: String): Map<String, Any?> {
        val url = (message["url"] as? String)?.takeIf { it.isNotBlank() } ?: return error(action, NO_URL_PROVIDED)
        val login = message["login"] as? String ?: ""
        val password = message["password"] as? String ?: ""
        if ("{REF:" in login.uppercase() || "{REF:" in password.uppercase()) return error(action, CANNOT_USE_REFERENCES)
        val uuidText = (message["uuid"] as? String).orEmpty()
        val saved = vault.isWritable
        if (saved) {
            if (uuidText.isEmpty()) {
                val group = (message["groupUuid"] as? String)?.let(::uuid)?.let(db::group)
                    ?.takeIf { !db.isInRecycleBin(it) }
                    ?: db.root.groups.firstOrNull { it.name == "Internet" } ?: db.root
                val host = UrlMatcher.host(url)
                EntryDraft.new(db).copy(
                    title = host ?: url,
                    userName = login,
                    password = password,
                    url = host?.let { "https://$it" } ?: url,
                ).saveNew(group, db)
            } else {
                val entry = uuid(uuidText)?.let(db::entry) ?: return error(action, NO_VALID_UUID_PROVIDED)
                EntryDraft.of(entry).copy(userName = login, password = password).saveEdit(entry, db)
            }
            vault.commit()
        }
        return encrypted(action, reply, mapOf(
            "count" to null,
            "entries" to null,
            "error" to if (saved) "success" else "error",
            "hash" to hash,
        ))
    }

    /** The database's groups as a tree, without the recycle bin. */
    private fun groups(db: Database): Map<String, Any?> {
        fun tree(g: KPGroup, name: String = g.name): Map<String, Any?> = mapOf(
            "name" to name,
            "uuid" to hex(g.uuid),
            "children" to g.groups.filter { it !== db.recycleBin }.map { tree(it) },
        )
        return mapOf("groups" to listOf(tree(db.root, db.meta.databaseName.ifEmpty { db.root.name })))
    }

    private fun createGroup(db: Database, action: String, message: Map<String, Any?>, reply: ByteArray): Map<String, Any?> {
        val path = (message["groupName"] as? String)?.split('/')?.map(String::trim)?.filter(String::isNotEmpty)
        if (path.isNullOrEmpty() || !vault.isWritable) return error(action, CANNOT_CREATE_NEW_GROUP)
        var group = db.root
        var created = false
        for (name in path) {
            group = group.groups.firstOrNull { it.name == name && it !== db.recycleBin } ?: db.createGroup(name, group).also { created = true }
        }
        if (created) vault.commit()
        return encrypted(action, reply, mapOf("name" to group.name, "uuid" to hex(group.uuid)))
    }

    private fun getTotp(db: Database, action: String, message: Map<String, Any?>, reply: ByteArray): Map<String, Any?> {
        val entry = (message["uuid"] as? String)?.let(::uuid)?.let(db::entry) ?: return error(action, NO_VALID_UUID_PROVIDED)
        return encrypted(action, reply, mapOf("totp" to (OTPConfig.from(entry)?.code() ?: "")))
    }

    // Messages.

    private fun decrypt(message: String?, nonce: ByteArray): Map<String, Any?>? {
        val box = message?.let(::decode) ?: return null
        val plain = NaclBox.open(box, nonce, clientKey ?: return null, host?.secretKey ?: return null) ?: return null
        return BrowserJson.objectOrNull(plain)
    }

    private fun encrypted(action: String, nonce: ByteArray, params: Map<String, Any?>): Map<String, Any?> {
        val n = encode(nonce)
        val inner = linkedMapOf<String, Any?>("version" to VERSION, "success" to "true", "nonce" to n)
        inner.putAll(params)
        val box = NaclBox.box(BrowserJson.write(inner), nonce, clientKey!!, host!!.secretKey)
        return mapOf("action" to action, "message" to encode(box), "nonce" to n)
    }

    private fun error(action: String, code: Int): Map<String, Any?> =
        mapOf("action" to action, "errorCode" to code.toString(), "error" to (ERRORS[code] ?: "Unknown error"))

    private fun suggestedName(db: Database): String {
        val o = origin()
        val browser = when {
            "@" in o -> "Firefox"
            o.contains(EDGE_EXTENSION) -> "Microsoft Edge"
            o.startsWith("chrome-extension://") -> "Chrome"
            else -> "Browser"
        }
        var name = browser
        var n = 2
        while (connectionKey(db, name) != null) name = "$browser ${n++}"
        return name
    }

    companion object {
        /**
         * The KeePassXC version SaveKey answers as: what the extension turns its features on by.
         * 2.7.6 has the password generator and one-time codes, and no passkeys, which SaveKey
         * doesn't keep.
         */
        const val VERSION = "2.7.6"

        const val KEY_PREFIX = "KPXC_BROWSER_"
        const val CREATED_PREFIX = "_CREATED_"
        private const val SKIP_AUTO_SUBMIT = "BrowserSkipAutoSubmit"
        private const val EDGE_EXTENSION = "pdffhmdngciaglkoonimfcmckehcpafo"

        const val DATABASE_NOT_OPENED = 1
        const val CLIENT_PUBLIC_KEY_NOT_RECEIVED = 3
        const val CANNOT_DECRYPT_MESSAGE = 4
        const val ACTION_CANCELLED_OR_DENIED = 6
        const val ASSOCIATION_FAILED = 8
        const val INCORRECT_ACTION = 12
        const val NO_URL_PROVIDED = 14
        const val NO_LOGINS_FOUND = 15
        const val CANNOT_CREATE_NEW_GROUP = 17
        const val NO_VALID_UUID_PROVIDED = 18
        const val CANNOT_USE_REFERENCES = 34

        private val ERRORS = mapOf(
            DATABASE_NOT_OPENED to "Database not opened",
            CLIENT_PUBLIC_KEY_NOT_RECEIVED to "Client public key not received",
            CANNOT_DECRYPT_MESSAGE to "Cannot decrypt message",
            ACTION_CANCELLED_OR_DENIED to "Action cancelled or denied",
            ASSOCIATION_FAILED to "KeePassXC association failed, try again",
            INCORRECT_ACTION to "Incorrect action",
            NO_URL_PROVIDED to "No URL provided",
            NO_LOGINS_FOUND to "No logins found",
            CANNOT_CREATE_NEW_GROUP to "Cannot create new group",
            NO_VALID_UUID_PROVIDED to "No valid UUID provided",
            CANNOT_USE_REFERENCES to "Username or password cannot contain references",
        )

        /** The browsers connected to [db], by name: KeePassXC's keys in the database's custom data. */
        fun connections(db: Database): List<String> =
            db.meta.customData.filter { it.key.startsWith(KEY_PREFIX) }.map { it.key.removePrefix(KEY_PREFIX) }.sorted()

        /** Disconnects a browser: it has to be connected again, with the user's agreement. */
        fun removeConnection(db: Database, name: String) {
            db.meta.customData = db.meta.customData.filter { it.key != KEY_PREFIX + name && it.key != CREATED_PREFIX + name }
        }

        fun connectionKey(db: Database, name: String): String? =
            db.meta.customData.firstOrNull { it.key == KEY_PREFIX + name }?.value

        /** As KeePassXC: the SHA-256, in hex, of the root group's UUID in hex. */
        fun databaseHash(db: Database): String =
            MessageDigest.getInstance("SHA-256").digest(hex(db.root.uuid).toByteArray()).joinToString("") { "%02x".format(it) }

        fun hex(u: UUID): String = u.toString().replace("-", "")

        fun uuid(hex: String): UUID? {
            val h = hex.trim()
            if (h.length != 32 || h.any { Character.digit(it, 16) < 0 }) return null
            return UUID.fromString("${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20)}")
        }

        private fun encode(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
        private fun decode(s: String): ByteArray? = try { Base64.getDecoder().decode(s) } catch (_: IllegalArgumentException) { null }
    }
}
