// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

// A port of the iPhone app's PaymentCard.swift: cards are stored in an entry's fields the way
// KeePassDX's "Debit / Credit Card" template stores them, so they show up in both apps.

// MARK: - Brand

/** Payment card networks, detected from the card number's issuer prefix (IIN). */
enum class CardBrand(val displayName: String) {
    VISA("Visa"),
    MASTERCARD("Mastercard"),
    AMEX("American Express"),
    DISCOVER("Discover"),
    DINERS("Diners Club"),
    JCB("JCB"),
    UNION_PAY("UnionPay"),
    MAESTRO("Maestro"),
    ELO("Elo"),
    HIPERCARD("Hipercard"),
    MIR("Mir"),
    RUPAY("RuPay"),
    ;

    /** Digits in the security code (CVV/CVC, or CID on American Express). */
    val securityCodeLength: Int get() = if (this == AMEX) 4 else 3

    /** Whether a card number of this length is plausible for the brand. */
    fun accepts(length: Int): Boolean = when (this) {
        AMEX -> length == 15
        VISA -> length in listOf(13, 16, 19)
        MASTERCARD, ELO -> length == 16
        DINERS -> length in 14..19
        MAESTRO -> length in 12..19
        HIPERCARD -> length in 13..19
        DISCOVER, JCB, UNION_PAY, MIR, RUPAY -> length in 16..19
    }

    /** Digit groups used when displaying a number of the given length. */
    fun groupSizes(length: Int): List<Int> = when {
        this == AMEX -> listOf(4, 6, 5)
        this == DINERS && length == 14 -> listOf(4, 6, 4)
        else -> defaultGroups(length)
    }

    companion object {
        fun named(name: String): CardBrand? =
            entries.firstOrNull { it.displayName == name } ?: entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) }

        internal fun defaultGroups(length: Int): List<Int> {
            val groups = mutableListOf<Int>()
            var remaining = maxOf(length, 0)
            while (remaining > 0) {
                groups.add(minOf(4, remaining))
                remaining -= 4
            }
            return groups
        }

        private val eloPrefixes = setOf(
            401178, 401179, 431274, 438935, 451416, 457393, 457631, 457632, 504175, 627780, 636297, 636368,
        )
        private val eloRanges = listOf(
            506699..506778, 509000..509999, 650031..650033, 650035..650051, 650405..650439, 650485..650538,
            650541..650598, 650700..650718, 650720..650727, 650901..650978, 651652..651679, 655000..655019,
            655021..655058,
        )
        private val hipercardPrefixes = setOf(606282, 637095, 637568, 637599, 637609, 637612)
        private val rupayRanges = listOf(508500..508999, 606985..607984, 608001..608500, 652150..653149)

        /** Detects the brand from a (possibly partial) card number. Null if unknown. */
        fun detect(number: String): CardBrand? {
            val d = PaymentCard.digits(number)
            if (d.isEmpty()) return null
            fun prefix(n: Int): Int? = if (d.length >= n) d.substring(0, n).toInt() else null

            prefix(6)?.let { p6 ->
                if (p6 in eloPrefixes || eloRanges.any { p6 in it }) return ELO
                if (p6 in hipercardPrefixes) return HIPERCARD
                if (rupayRanges.any { p6 in it }) return RUPAY
            }
            prefix(4)?.let { p4 ->
                if (p4 == 3841) return HIPERCARD
                if (p4 in 2200..2204) return MIR
                if (p4 in 3528..3589) return JCB
                if (p4 == 3095) return DINERS
                if (p4 == 6011) return DISCOVER
                if (p4 in listOf(6304, 6759, 6761, 6762, 6763)) return MAESTRO
                if (p4 in 2221..2720) return MASTERCARD
            }
            prefix(3)?.let { p3 ->
                if (p3 in 300..305) return DINERS
                if (p3 in 644..649) return DISCOVER
            }
            prefix(2)?.let { p2 ->
                if (p2 == 34 || p2 == 37) return AMEX
                if (p2 in listOf(36, 38, 39)) return DINERS
                if (p2 == 65) return DISCOVER
                if (p2 == 62 || p2 == 81) return UNION_PAY
                if (p2 in 51..55) return MASTERCARD
                if (p2 == 50 || p2 in 56..58) return MAESTRO
            }
            if (d.startsWith("4")) return VISA
            return null
        }

        /** Finds a brand name printed on the card (used when the number could not be read). */
        internal fun fromText(text: String): CardBrand? {
            val upper = text.uppercase()
            val words = upper.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.toSet()
            return when {
                "AMERICAN EXPRESS" in upper || "AMEX" in words -> AMEX
                "MASTERCARD" in words || "MASTER CARD" in upper -> MASTERCARD
                "MAESTRO" in words -> MAESTRO
                "VISA" in words -> VISA
                "DISCOVER" in words -> DISCOVER
                "DINERS" in words -> DINERS
                "JCB" in words -> JCB
                "UNIONPAY" in words || "UNION PAY" in upper || "银联" in text -> UNION_PAY
                "HIPERCARD" in words -> HIPERCARD
                "ELO" in words -> ELO
                "MIR" in words || "МИР" in words -> MIR
                "RUPAY" in words -> RUPAY
                else -> null
            }
        }
    }
}

// MARK: - Luhn

object Luhn {
    /** Validates a card number with the Luhn (mod 10) checksum. */
    fun isValid(number: String): Boolean {
        val digits = PaymentCard.digits(number).map { it - '0' }
        if (digits.size < 12) return false
        var sum = 0
        digits.reversed().forEachIndexed { i, value ->
            sum += if (i % 2 == 1) (value * 2).let { if (it > 9) it - 9 else it } else value
        }
        return sum % 10 == 0
    }
}

// MARK: - Expiry

/** A card's "valid thru" month. */
data class CardExpiry(val month: Int, val year: Int) : Comparable<CardExpiry> {
    val shortString: String get() = "%02d/%02d".format(month, year % 100)

    /**
     * Noon on the last day of the month (local time): the entry's expiry date, the same convention
     * KeePassDX uses for card expiry; noon keeps the month stable across time zones.
     */
    fun keepassDate(zone: ZoneId = ZoneId.systemDefault()): Instant {
        val last = LocalDate.of(year, month, 1).plusMonths(1).minusDays(1)
        return ZonedDateTime.of(last, LocalTime.NOON, zone).toInstant()
    }

    /** A card is expired once its month has passed. */
    fun isExpired(at: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Boolean = of(at, zone) > this

    override fun compareTo(other: CardExpiry): Int = compareValuesBy(this, other, { it.year }, { it.month })

    companion object {
        /** A valid expiry, or null; two-digit years are 20xx. */
        fun of(month: Int, year: Int): CardExpiry? {
            val fullYear = if (year < 100) 2000 + year else year
            if (month !in 1..12 || fullYear !in 1990..2199) return null
            return CardExpiry(month, fullYear)
        }

        /** The month containing [instant] (in [zone]). */
        fun of(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): CardExpiry {
            val d = instant.atZone(zone)
            return CardExpiry(d.monthValue, d.year)
        }

        private val slashed = Regex("""^(\d{1,2})\s*[/\-.\s]\s*(\d{4}|\d{2})$""")
        private val compact = Regex("""^(\d{2})(\d{2})$""")
        private val iso = Regex("""^(\d{4})[\-/.](\d{1,2})(?:[\-/.]\d{1,2})?(?:[T ].*)?$""")

        /** Parses "MM/YY", "MM/YYYY", "MM-YY", "MM YY", "MMYY" and ISO "YYYY-MM(-DD)". */
        fun parse(string: String): CardExpiry? {
            val s = string.trim()
            slashed.find(s)?.let { return of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            compact.find(s)?.let { return of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            iso.find(s)?.let { return of(it.groupValues[2].toInt(), it.groupValues[1].toInt()) }
            return null
        }
    }
}

// MARK: - Card stored in an entry

/**
 * A payment card stored in an entry's fields. Field names follow KeePassDX's "Debit / Credit Card"
 * template (Number, Holder, CVV, PIN; expiry = entry expiry date), so cards made here appear
 * correctly in KeePassDX and the iPhone app, and vice versa.
 */
data class PaymentCard(
    var holder: String = "",
    /** Digits only. */
    var number: String = "",
    /** Brand name as stored (usually a [CardBrand] name); empty means "detect automatically". */
    var brand: String = "",
    var expiry: CardExpiry? = null,
    var cvv: String = "",
    var pin: String = "",
) {
    // Field names this card was read from, so edits are written back to the same fields.
    private var numberField = NUMBER_KEY
    private var holderField = HOLDER_KEY
    private var cvvField = CVV_KEY
    private var pinField = PIN_KEY
    private var brandField = BRAND_KEY
    private var expiryTextField: String? = null

    val detectedBrand: CardBrand? get() = CardBrand.detect(number)
    val resolvedBrand: CardBrand? get() = CardBrand.named(brand) ?: detectedBrand
    val brandName: String get() = brand.ifEmpty { detectedBrand?.displayName ?: "" }
    val last4: String get() = number.takeLast(4)
    val maskedNumber: String get() = if (number.isEmpty()) "" else "•••• $last4"
    val formattedNumber: String get() = format(number, resolvedBrand)
    val isNumberValid: Boolean get() = Luhn.isValid(number)

    /** "Visa •••• 1111"; [cardWord] is "Card" in the app's language. */
    fun defaultTitle(cardWord: String = "Card"): String {
        val name = brandName.ifEmpty { cardWord }
        return if (number.isEmpty()) name else "$name •••• $last4"
    }

    /** Field names used by this card (left out of the entry's other fields). */
    val fieldKeys: Set<String>
        get() = setOfNotNull(numberField, holderField, cvvField, pinField, brandField, expiryTextField)

    /** Copies the field names this card was read from (an edited copy writes to the same fields). */
    fun withFieldsOf(other: PaymentCard): PaymentCard = copy().also {
        it.numberField = other.numberField
        it.holderField = other.holderField
        it.cvvField = other.cvvField
        it.pinField = other.pinField
        it.brandField = other.brandField
        it.expiryTextField = other.expiryTextField
    }

    /** Writes the card into the entry's fields and expiry date. */
    fun apply(entry: KPEntry, zone: ZoneId = ZoneId.systemDefault()) {
        entry.setValue(number, numberField, protected = true)
        entry.setValue(holder, holderField)
        entry.setValue(brand.ifEmpty { detectedBrand?.displayName ?: "" }, brandField)
        entry.setValue(cvv, cvvField, protected = true)
        if (pin.isNotEmpty() || entry.field(pinField) != null) entry.setValue(pin, pinField, protected = true)
        val e = expiry
        val textKey = expiryTextField
        if (e != null) {
            entry.times.expires = true
            entry.times.expiry = e.keepassDate(zone)
            if (textKey != null) entry.setValue(e.shortString, textKey)
        } else {
            entry.times.expires = false
            if (textKey != null) entry.removeField(textKey)
        }
    }

    companion object {
        const val NUMBER_KEY = "Number"
        const val HOLDER_KEY = "Holder"
        const val CVV_KEY = "CVV"
        const val PIN_KEY = "PIN"
        const val BRAND_KEY = "Brand"
        const val FRONT_IMAGE_NAME = "Card front.jpg"
        const val BACK_IMAGE_NAME = "Card back.jpg"
        val IMAGE_NAMES = setOf(FRONT_IMAGE_NAME, BACK_IMAGE_NAME)

        private val numberAliases = listOf("Number", "Card Number", "CardNumber", "Card No", "Card #", "PAN")
        private val holderAliases = listOf("Holder", "Card Holder", "Cardholder", "Name on Card", "Name On Card", "Holder Name")
        private val cvvAliases = listOf("CVV", "CVC", "CVV2", "CVC2", "CID", "Security Code", "CSC")
        private val pinAliases = listOf("PIN")
        private val brandAliases = listOf("Brand", "Card Brand", "Card Type")
        private val expiryAliases = listOf("Valid Thru", "Expiry", "Expiry Date", "Expiration", "Expiration Date", "Exp", "Valid Until")

        fun digits(s: String): String = s.filter { it in '0'..'9' }

        /** Groups digits for display, e.g. "4111 1111 1111 1111" or "3782 822463 10005". */
        fun format(input: String, brand: CardBrand? = null): String {
            val d = digits(input).take(19)
            if (d.isEmpty()) return ""
            val sizes = (brand ?: CardBrand.detect(d))?.groupSizes(d.length) ?: CardBrand.defaultGroups(d.length)
            val parts = mutableListOf<String>()
            var i = 0
            for (size in sizes) {
                if (i >= d.length) break
                val end = minOf(i + size, d.length)
                parts.add(d.substring(i, end))
                i = end
            }
            if (i < d.length) parts.add(d.substring(i))
            return parts.joinToString(" ")
        }

        private fun field(entry: KPEntry, keys: List<String>): EntryField? {
            for (key in keys) entry.fields.firstOrNull { it.key.equals(key, ignoreCase = true) }?.let { return it }
            return null
        }

        /** Reads a card from an entry, or null if the entry is not a payment card. */
        fun from(entry: KPEntry, zone: ZoneId = ZoneId.systemDefault()): PaymentCard? {
            val numberField = field(entry, numberAliases) ?: return null
            val number = digits(numberField.value)
            if (number.length !in 12..19) return null
            val holder = field(entry, holderAliases)
            val cvv = field(entry, cvvAliases)
            val pin = field(entry, pinAliases)
            val brand = field(entry, brandAliases)
            // A bare "Number" field is only a card number next to other card fields.
            val explicitCardKey = !numberField.key.equals(NUMBER_KEY, ignoreCase = true)
            val hasCompanions = holder != null || cvv != null || brand != null || (pin != null && Luhn.isValid(number))
            if (!explicitCardKey && !hasCompanions) return null

            val card = PaymentCard(number = number)
            card.numberField = numberField.key
            holder?.let { card.holder = it.value; card.holderField = it.key }
            cvv?.let { card.cvv = it.value; card.cvvField = it.key }
            pin?.let { card.pin = it.value; card.pinField = it.key }
            brand?.let { card.brand = it.value; card.brandField = it.key }
            val text = field(entry, expiryAliases)
            val parsed = text?.let { CardExpiry.parse(it.value) }
            if (text != null && parsed != null) {
                card.expiry = parsed
                card.expiryTextField = text.key
            } else if (entry.times.expires) {
                card.expiry = CardExpiry.of(entry.times.expiry, zone)
            }
            return card
        }
    }
}

// MARK: - Reading a scanned card

/**
 * Finds card details in text recognised on photos of a card (OCR output). Pure logic, as on
 * iPhone, so it can be tested; a text recogniser feeds it lines with their positions.
 */
object CardTextParser {
    /** A recognised line of text with its bounding box, normalised to 0…1, origin top-left. */
    data class Line(val text: String, val x: Double = 0.0, val y: Double = 0.0, val width: Double = 1.0, val height: Double = 0.05) {
        internal val midY: Double get() = y + height / 2
    }

    data class Result(
        val number: String? = null,
        val holder: String? = null,
        val expiry: CardExpiry? = null,
        val cvv: String? = null,
        val brand: CardBrand? = null,
    ) {
        val foundAnything: Boolean get() = number != null || holder != null || expiry != null || cvv != null
    }

    internal data class Row(val text: String, val y: Double, val x: Double)

    private data class NumberHit(val digits: String, val y: Double)

    fun parse(front: List<Line>, back: List<Line> = emptyList()): Result {
        val frontRows = rows(front)
        val backRows = rows(back)
        val frontNumber = findNumber(frontRows)
        val hit = frontNumber ?: findNumber(backRows)
        val brand = hit?.let { CardBrand.detect(it.digits) }
            ?: CardBrand.fromText((frontRows + backRows).joinToString("\n") { it.text })
        // The name often shares a line with the brand logo, so single lines are candidates too.
        var holder = findHolder(frontRows + singleRows(front), frontNumber?.y)
        if (holder == null && back.isNotEmpty()) {
            // Some cards (vertical designs) print the name on the back.
            holder = findHolder(backRows + singleRows(back), if (frontNumber == null) hit?.y else null)
        }
        return Result(
            number = hit?.digits,
            holder = holder,
            expiry = findExpiry(frontRows + backRows),
            cvv = findCvv(frontRows, backRows, hit?.digits, brand),
            brand = brand,
        )
    }

    // MARK: Rows

    internal fun rows(lines: List<Line>): List<Row> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { it.midY }
        val groups = mutableListOf<MutableList<Line>>()
        for (line in sorted) {
            val last = groups.lastOrNull()
            if (last != null) {
                val avgMid = last.sumOf { it.midY } / last.size
                val tolerance = maxOf(last.maxOf { it.height }, line.height) * 0.6
                if (kotlin.math.abs(line.midY - avgMid) <= tolerance) {
                    last.add(line)
                    continue
                }
            }
            groups.add(mutableListOf(line))
        }
        return groups.map { group ->
            val ordered = group.sortedBy { it.x }
            Row(ordered.joinToString(" ") { it.text.trim() }, group.sumOf { it.midY } / group.size, ordered.first().x)
        }
    }

    private fun singleRows(lines: List<Line>) = lines.map { Row(it.text.trim(), it.midY, it.x) }

    // MARK: Number

    private val lookalikes = mapOf(
        'O' to '0', 'o' to '0', 'D' to '0', 'Q' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'i' to '1',
        'S' to '5', 's' to '5', 'B' to '8', 'Z' to '2', 'z' to '2', 'G' to '6',
    )

    private fun Char.isAsciiDigit() = this in '0'..'9'

    /** Fixes common OCR confusions (O→0, I→1, S→5…) inside tokens that already contain digits. */
    internal fun normalizeDigits(text: String): String = text.split(" ").joinToString(" ") { t ->
        if (t.any { it.isAsciiDigit() } && t.all { it.isAsciiDigit() || it in lookalikes || it == '-' }) {
            t.map { lookalikes[it] ?: it }.joinToString("")
        } else {
            t
        }
    }

    /** Runs of digit groups separated by spaces or dashes, e.g. [4111, 1111, 1111, 1111]. */
    internal fun digitRuns(text: String): List<List<String>> {
        val runs = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        for (token in text.split(" ").filter { it.isNotEmpty() }) {
            val parts = token.split("-")
            if (parts.isNotEmpty() && parts.all { p -> p.isNotEmpty() && p.all { it.isAsciiDigit() } }) {
                current.addAll(parts)
            } else {
                if (current.isNotEmpty()) runs.add(current)
                current = mutableListOf()
            }
        }
        if (current.isNotEmpty()) runs.add(current)
        return runs
    }

    internal fun numberCandidates(groups: List<String>): List<String> {
        val result = mutableListOf<String>()
        for (start in groups.indices) {
            var acc = ""
            for (end in start until groups.size) {
                acc += groups[end]
                if (acc.length > 19) break
                if (acc.length >= 12 && Luhn.isValid(acc)) result.add(acc)
            }
        }
        // One long run (OCR merged neighbouring digits): try common lengths from the start.
        for (group in groups.filter { it.length > 12 }) {
            for (length in listOf(16, 15, 19, 18, 17, 14, 13)) {
                if (group.length > length) {
                    val prefix = group.take(length)
                    if (Luhn.isValid(prefix)) result.add(prefix)
                }
            }
        }
        return result
    }

    private fun findNumber(rows: List<Row>): NumberHit? {
        var best: Pair<NumberHit, Int>? = null
        for (row in rows) {
            for (run in digitRuns(normalizeDigits(row.text))) {
                for (candidate in numberCandidates(run)) {
                    var score = 10
                    if (candidate.length == 16) score += 5
                    CardBrand.detect(candidate)?.let { score += if (it.accepts(candidate.length)) 10 else 2 }
                    if (best == null || score > best.second) best = NumberHit(candidate, row.y) to score
                }
            }
        }
        return best?.first
    }

    // MARK: Expiry

    private val expiryPattern = Regex("""(?<!\d)(0[1-9]|1[0-2])\s?[/\-]\s?(\d{4}|\d{2})(?!\d)""")

    private fun findExpiry(rows: List<Row>): CardExpiry? {
        val found = rows.flatMap { row ->
            expiryPattern.findAll(normalizeDigits(row.text)).mapNotNull { CardExpiry.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.toList()
        }
        // With "valid from" and "valid thru" on the card, the later one is the expiry.
        return found.maxOrNull()
    }

    // MARK: Holder

    private val stopWords = setOf(
        "VISA", "MASTERCARD", "MASTER", "CARD", "CARDS", "DEBIT", "CREDIT", "BANK", "VALID", "THRU", "THROUGH",
        "FROM", "MONTH", "YEAR", "EXPIRES", "EXPIRY", "EXP", "GOOD", "MEMBER", "SINCE", "PLATINUM", "GOLD",
        "CLASSIC", "SIGNATURE", "INFINITE", "WORLD", "ELITE", "BUSINESS", "CORPORATE", "ELECTRON", "PREPAID",
        "AMERICAN", "EXPRESS", "DISCOVER", "MAESTRO", "UNIONPAY", "JCB", "DINERS", "CLUB", "INTERNATIONAL",
        "CONTACTLESS", "CUSTOMER", "ATM", "BLACK", "PREMIUM", "STANDARD", "NATIONAL", "AUTHORIZED",
        "ELO", "HIPERCARD", "RUPAY", "MIR", "PAY", "MOBILE", "ONLINE", "VIRTUAL", "EUROPE", "EURO", "USA",
        // Portuguese / Spanish / French / Italian / German / Norwegian
        "BANCO", "CARTAO", "CARTÃO", "DEBITO", "DÉBITO", "CREDITO", "CRÉDITO", "VALIDO", "VÁLIDO", "VALIDA",
        "VÁLIDA", "ATE", "ATÉ", "DESDE", "MES", "MÊS", "ANO", "TITULAR", "CLIENTE", "TARJETA", "HASTA",
        "CARTE", "BANQUE", "CARTA", "KARTE", "GÜLTIG", "BIS", "INTERNACIONAL", "NACIONAL", "MULTIBANCO",
        "KORT", "GYLDIG", "TIL",
    )

    private fun findHolder(rows: List<Row>, numberRowY: Double?): String? {
        var best: Pair<String, Double>? = null
        for (row in rows) {
            val cleaned = row.text.split(" ").filter { it.isNotEmpty() }.joinToString(" ").trim()
            if (cleaned.any { it.isDigit() }) continue
            val words = cleaned.split(" ").filter { it.isNotEmpty() }
            if (words.size !in 1..5) continue
            if (!words.all { w -> w.all { it.isLetter() || it in "'.-" } }) continue
            val letterCount = cleaned.count { it.isLetter() }
            if (letterCount !in 4..32) continue
            if (words.any { it.uppercase().trim('.', '-', '\'') in stopWords }) continue

            var score = 0.0
            score += if (words.size >= 2) 3 else -2
            if (cleaned == cleaned.uppercase()) score += 2
            if (numberRowY != null) score += if (row.y > numberRowY) 3 else -2
            score += row.y
            if (row.x < 0.5) score += 1
            if (best == null || score > best.second) best = cleaned to score
        }
        return best?.takeIf { it.second > 2 }?.first
    }

    // MARK: Security code

    private fun findCvv(front: List<Row>, back: List<Row>, number: String?, brand: CardBrand?): String? {
        val length = brand?.securityCodeLength ?: 3
        val rows = if (brand == CardBrand.AMEX) front else back
        if (rows.isEmpty()) return null
        val last4 = number?.takeLast(4)
        val numberGroups = number?.let { PaymentCard.format(it, brand).split(" ").toSet() } ?: emptySet()
        val keywords = listOf("CVV", "CVC", "CV2", "CID", "CSC", "SECURITY", "CÓDIGO", "CODIGO")
        val candidates = mutableListOf<Pair<String, Int>>()
        for (row in rows) {
            val tokens = normalizeDigits(row.text).split(" ").filter { it.isNotEmpty() }
            val hasKeyword = keywords.any { row.text.uppercase().contains(it) }
            tokens.forEachIndexed { i, token ->
                if (token.length != length || !token.all { it.isAsciiDigit() }) return@forEachIndexed
                if (brand == CardBrand.AMEX && token in numberGroups) return@forEachIndexed
                val prev = tokens.getOrNull(i - 1)
                val next = tokens.getOrNull(i + 1)
                var score = 1
                if (hasKeyword) score += 3
                if (prev != null && prev == last4) {
                    score += 4
                } else if (prev != null && prev.all { it.isAsciiDigit() }) {
                    score -= 3
                }
                if (next != null && next.all { it.isAsciiDigit() }) score -= 3
                candidates.add(token to score)
            }
        }
        val plausible = candidates.filter { it.second > 0 }
        val top = plausible.maxByOrNull { it.second } ?: return null
        // Ambiguous: two different values equally likely.
        if (plausible.any { it.second == top.second && it.first != top.first }) return null
        return top.first
    }
}
