// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * One-time password settings (TOTP, HOTP, Steam), read from and written to entries in the
 * formats of KeePassXC, KeePass 2.47+ and KeePassDX. A port of the iPhone app's OTPConfig.
 */
data class OTPConfig(
    val secret: ByteArray,
    val kind: Kind = Kind.Totp,
    val digits: Int = 6,
    val period: Int = 30,
    val algorithm: Algorithm = Algorithm.SHA1,
    val issuer: String = "",
    val account: String = "",
) {
    enum class Algorithm(val uriName: String, internal val macName: String) {
        SHA1("SHA1", "HmacSHA1"),
        SHA256("SHA256", "HmacSHA256"),
        SHA512("SHA512", "HmacSHA512"),
    }

    sealed interface Kind {
        data object Totp : Kind
        data class Hotp(val counter: Long) : Kind
        data object Steam : Kind
    }

    val isTimeBased: Boolean get() = kind !is Kind.Hotp

    // MARK: Codes

    fun code(at: Instant = Instant.now()): String {
        val counter = when (val k = kind) {
            is Kind.Hotp -> k.counter
            else -> maxOf(0L, at.epochSecond) / maxOf(period, 1)
        }
        val msg = ByteArray(8) { i -> (counter ushr ((7 - i) * 8)).toByte() }
        val macName = algorithm.macName
        val mac = Mac.getInstance(macName).run {
            // An empty HMAC key equals a key of zero bytes; SecretKeySpec refuses an empty one.
            init(SecretKeySpec(if (secret.isEmpty()) ByteArray(1) else secret, macName))
            doFinal(msg)
        }
        val offset = mac.last().toInt() and 0x0f
        var value = ((mac[offset].toLong() and 0x7f) shl 24) or ((mac[offset + 1].toLong() and 0xff) shl 16) or
            ((mac[offset + 2].toLong() and 0xff) shl 8) or (mac[offset + 3].toLong() and 0xff)
        if (kind == Kind.Steam) {
            val sb = StringBuilder()
            repeat(5) {
                sb.append(STEAM_ALPHABET[(value % STEAM_ALPHABET.length).toInt()])
                value /= STEAM_ALPHABET.length
            }
            return sb.toString()
        }
        val d = digits.coerceIn(1, 10)
        var modulus = 1L
        repeat(d) { modulus *= 10 }
        return (value % modulus).toString().padStart(d, '0')
    }

    /** Seconds until the current code changes (time-based codes). */
    fun remaining(at: Instant = Instant.now()): Int {
        val p = maxOf(period, 1)
        return p - (at.epochSecond % p).toInt()
    }

    /** For HOTP: the next counter value. */
    fun advanced(): OTPConfig = (kind as? Kind.Hotp)?.let { copy(kind = Kind.Hotp(it.counter + 1)) } ?: this

    // MARK: otpauth:// URIs

    val uri: String
        get() {
            val host = if (kind is Kind.Hotp) "hotp" else "totp"
            val label = if (issuer.isEmpty()) account else "$issuer:$account"
            val params = mutableListOf("secret" to Base32.encode(secret))
            if (issuer.isNotEmpty()) params.add("issuer" to issuer)
            when (val k = kind) {
                Kind.Totp -> {
                    params.add("period" to period.toString())
                    params.add("digits" to digits.toString())
                    params.add("algorithm" to algorithm.uriName)
                }
                Kind.Steam -> {
                    params.add("period" to period.toString())
                    params.add("digits" to "5")
                    params.add("encoder" to "steam")
                }
                is Kind.Hotp -> {
                    params.add("counter" to k.counter.toString())
                    params.add("digits" to digits.toString())
                    params.add("algorithm" to algorithm.uriName)
                }
            }
            return "otpauth://$host/" + encode(label, path = true) + "?" +
                params.joinToString("&") { (k, v) -> k + "=" + encode(v, path = false) }
        }

    // MARK: Entries

    /** Stores the settings in the entry as an `otp` field (the most widely read format), replacing other forms. */
    fun applyTo(entry: KPEntry) {
        remove(entry)
        entry.setValue(uri, FIELD, protected = true)
    }

    override fun equals(other: Any?): Boolean = other is OTPConfig && secret.contentEquals(other.secret) &&
        kind == other.kind && digits == other.digits && period == other.period && algorithm == other.algorithm &&
        issuer == other.issuer && account == other.account

    override fun hashCode(): Int = secret.contentHashCode() * 31 + kind.hashCode()

    companion object {
        const val FIELD = "otp"
        private const val STEAM_ALPHABET = "23456789BCDFGHJKMNPQRTVWXY"
        private val PREFIXES = listOf("TimeOtp-", "HmacOtp-", "TOTP Seed", "TOTP Settings")

        /** Whether a field belongs to one-time-password settings (not shown as a custom field). */
        fun isOtpField(key: String): Boolean = key == FIELD || PREFIXES.any { key.startsWith(it) }

        fun remove(entry: KPEntry) {
            entry.fields.removeAll { isOtpField(it.key) }
        }

        /** Reads an `otpauth://` or `steam://` URI; null if it isn't one SaveKey understands. */
        fun fromUri(text: String): OTPConfig? {
            val s = text.trim()
            val schemeEnd = s.indexOf("://").takeIf { it > 0 } ?: return null
            val scheme = s.substring(0, schemeEnd).lowercase()
            val rest = s.substring(schemeEnd + 3)
            val queryStart = rest.indexOf('?')
            val beforeQuery = if (queryStart >= 0) rest.substring(0, queryStart) else rest
            val query = if (queryStart >= 0) rest.substring(queryStart + 1) else ""
            val slash = beforeQuery.indexOf('/')
            val host = (if (slash >= 0) beforeQuery.substring(0, slash) else beforeQuery)
            if (scheme == "steam") {
                return Base32.decode(host)?.let { OTPConfig(it, kind = Kind.Steam, digits = 5) }
            }
            if (scheme != "otpauth") return null
            val params = HashMap<String, String>()
            for (pair in query.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq < 0) params[pair.lowercase()] = "" else params[pair.substring(0, eq).lowercase()] = decode(pair.substring(eq + 1))
            }
            val secret = params["secret"]?.let { Base32.decode(it) }?.takeIf { it.isNotEmpty() } ?: return null
            var c = OTPConfig(secret)
            params["digits"]?.toIntOrNull()?.let { c = c.copy(digits = it) }
            params["period"]?.toIntOrNull()?.takeIf { it > 0 }?.let { c = c.copy(period = it) }
            params["algorithm"]?.uppercase()?.replace("-", "")?.let { a ->
                c = c.copy(algorithm = Algorithm.entries.firstOrNull { it.uriName == a } ?: Algorithm.SHA1)
            }
            val label = decode(if (slash >= 0) beforeQuery.substring(slash + 1) else "")
            val colon = label.indexOf(':')
            c = if (colon >= 0) {
                c.copy(issuer = label.substring(0, colon).trim(), account = label.substring(colon + 1).trim())
            } else {
                c.copy(account = label)
            }
            params["issuer"]?.takeIf { it.isNotEmpty() }?.let { c = c.copy(issuer = it) }
            return when (host.lowercase()) {
                "totp" -> if (params["encoder"]?.lowercase() == "steam") c.copy(kind = Kind.Steam, digits = 5) else c
                "hotp" -> c.copy(kind = Kind.Hotp(params["counter"]?.toLongOrNull() ?: 0))
                else -> null
            }
        }

        /** The entry's one-time-password settings, in any of the formats SaveKey reads; null if none. */
        fun from(entry: KPEntry): OTPConfig? {
            entry.field(FIELD)?.value?.takeIf { it.isNotEmpty() }?.let { field ->
                fromUri(field)?.let { return it }
                keeOtp(field)?.let { return it }
            }
            // KeePass 2.47+ native TOTP fields.
            secret(entry, "TimeOtp-Secret")?.let { s ->
                var c = OTPConfig(s)
                entry.value("TimeOtp-Length").toIntOrNull()?.let { c = c.copy(digits = it) }
                entry.value("TimeOtp-Period").toIntOrNull()?.takeIf { it > 0 }?.let { c = c.copy(period = it) }
                c = c.copy(
                    algorithm = when (entry.value("TimeOtp-Algorithm").uppercase()) {
                        "HMAC-SHA-256" -> Algorithm.SHA256
                        "HMAC-SHA-512" -> Algorithm.SHA512
                        else -> Algorithm.SHA1
                    },
                )
                return c
            }
            // KeePass 2.47+ native HOTP fields.
            secret(entry, "HmacOtp-Secret")?.let { s ->
                return OTPConfig(s, kind = Kind.Hotp(entry.value("HmacOtp-Counter").toLongOrNull() ?: 0))
            }
            // Older KeePassXC fields.
            val seed = entry.value("TOTP Seed")
            if (seed.isNotEmpty()) {
                Base32.decode(seed)?.let { s ->
                    var c = OTPConfig(s)
                    val settings = entry.value("TOTP Settings").split(';')
                    settings.getOrNull(0)?.toIntOrNull()?.takeIf { it > 0 }?.let { c = c.copy(period = it) }
                    settings.getOrNull(1)?.let { d ->
                        c = if (d == "S") c.copy(kind = Kind.Steam, digits = 5) else d.toIntOrNull()?.let { c.copy(digits = it) } ?: c
                    }
                    return c
                }
            }
            return null
        }

        /** The KeeOtp plugin's form: `key=BASE32&step=30&size=6&otpHashMode=Sha256`. */
        private fun keeOtp(s: String): OTPConfig? {
            val params = HashMap<String, String>()
            for (pair in s.split('&')) {
                val eq = pair.indexOf('=')
                if (eq > 0) params[pair.substring(0, eq).lowercase()] = decode(pair.substring(eq + 1))
            }
            val secret = params["key"]?.let { Base32.decode(it) } ?: return null
            var c = OTPConfig(secret)
            params["step"]?.toIntOrNull()?.takeIf { it > 0 }?.let { c = c.copy(period = it) }
            params["size"]?.toIntOrNull()?.let { c = c.copy(digits = it) }
            when (params["otphashmode"]?.lowercase()) {
                "sha256" -> c = c.copy(algorithm = Algorithm.SHA256)
                "sha512" -> c = c.copy(algorithm = Algorithm.SHA512)
            }
            if (params["type"]?.lowercase() == "hotp") c = c.copy(kind = Kind.Hotp(params["counter"]?.toLongOrNull() ?: 0))
            return c
        }

        private fun secret(entry: KPEntry, prefix: String): ByteArray? {
            entry.field(prefix)?.value?.takeIf { it.isNotEmpty() }?.let { return it.toByteArray(Charsets.UTF_8) }
            entry.field("$prefix-Hex")?.value?.let { hexToBytes(it) }?.let { return it }
            entry.field("$prefix-Base32")?.value?.let { Base32.decode(it) }?.let { return it }
            entry.field("$prefix-Base64")?.value?.let { runCatching { Base64.getDecoder().decode(it.trim()) }.getOrNull() }?.let { return it }
            return null
        }

        /** Percent-decoding that leaves '+' as it is (as in URL paths and Apple's URLComponents). */
        private fun decode(s: String): String {
            if ('%' !in s) return s
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '%' && i + 2 < s.length) {
                    val b = s.substring(i + 1, i + 3).toIntOrNull(16)
                    if (b != null) {
                        out.write(b)
                        i += 3
                        continue
                    }
                }
                out.write(ch.toString().toByteArray(Charsets.UTF_8))
                i++
            }
            return out.toString(Charsets.UTF_8.name())
        }

        private fun encode(s: String, path: Boolean): String {
            val allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~" + if (path) ":@!$'()*+,;=" else ":@!$'()*,;/?"
            val sb = StringBuilder()
            for (b in s.toByteArray(Charsets.UTF_8)) {
                val c = (b.toInt() and 0xff).toChar()
                if (b >= 0 && c in allowed) sb.append(c) else sb.append("%%%02X".format(b.toInt() and 0xff))
            }
            return sb.toString()
        }
    }
}

/** RFC 4648 Base32, as used by one-time-password secrets. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun decode(s: String): ByteArray? {
        val clean = s.uppercase().filter { !it.isWhitespace() && it != '=' && it != '-' }
        if (clean.isEmpty()) return null
        var buffer = 0L
        var bits = 0
        val out = java.io.ByteArrayOutputStream()
        for (ch in clean) {
            val idx = ALPHABET.indexOf(ch)
            if (idx < 0) return null
            buffer = (buffer shl 5) or idx.toLong()
            bits += 5
            if (bits >= 8) {
                out.write(((buffer shr (bits - 8)) and 0xff).toInt())
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0L
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toLong() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[((buffer shr (bits - 5)) and 31).toInt()])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[((buffer shl (5 - bits)) and 31).toInt()])
        return sb.toString()
    }
}
