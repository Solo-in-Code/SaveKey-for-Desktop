// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

/**
 * A small JSON reader and writer (RFC 8259) for import and export, without third-party code.
 * Objects become Map<String, Any?> (in order), arrays List<Any?>, numbers Double, plus String,
 * Boolean and null.
 */
object Json {
    class JsonException(message: String) : Exception(message)

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.space()
        val value = p.value(0)
        p.space()
        if (p.i != text.length) throw JsonException("Unexpected text at ${p.i}")
        return value
    }

    private class Parser(val s: String) {
        var i = 0

        fun space() {
            while (i < s.length && s[i] in " \t\r\n﻿") i++
        }

        fun value(depth: Int): Any? {
            if (depth > 200) throw JsonException("Too deeply nested")
            if (i >= s.length) throw JsonException("Unexpected end")
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> num()
            }
        }

        private fun word(w: String, v: Any?): Any? {
            if (!s.startsWith(w, i)) throw JsonException("Unexpected text at $i")
            i += w.length
            return v
        }

        private fun obj(depth: Int): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            i++
            space()
            if (i < s.length && s[i] == '}') { i++; return map }
            while (true) {
                space()
                if (i >= s.length || s[i] != '"') throw JsonException("Expected a name at $i")
                val key = str()
                space()
                if (i >= s.length || s[i] != ':') throw JsonException("Expected : at $i")
                i++
                space()
                map[key] = value(depth + 1)
                space()
                if (i >= s.length) throw JsonException("Unexpected end")
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return map
                    else -> throw JsonException("Expected , or } at ${i - 1}")
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            val list = mutableListOf<Any?>()
            i++
            space()
            if (i < s.length && s[i] == ']') { i++; return list }
            while (true) {
                space()
                list += value(depth + 1)
                space()
                if (i >= s.length) throw JsonException("Unexpected end")
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return list
                    else -> throw JsonException("Expected , or ] at ${i - 1}")
                }
            }
        }

        private fun str(): String {
            val out = StringBuilder()
            i++
            while (true) {
                if (i >= s.length) throw JsonException("Unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= s.length) throw JsonException("Unterminated string")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw JsonException("Bad \\u escape")
                                out.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: throw JsonException("Bad \\u escape"))
                                i += 4
                            }
                            else -> throw JsonException("Bad escape \\$e")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun num(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i).toDoubleOrNull() ?: throw JsonException("Unexpected text at $start")
        }
    }

    /** JSON text for [value], indented by two spaces (as Bitwarden writes it). */
    fun write(value: Any?): String = StringBuilder().also { write(it, value, 0) }.toString()

    private fun write(out: StringBuilder, v: Any?, indent: Int) {
        when (v) {
            null -> out.append("null")
            is Boolean -> out.append(v)
            is Int, is Long -> out.append(v)
            is Number -> out.append(v.toDouble().let { if (it % 1.0 == 0.0 && kotlin.math.abs(it) < 1e15) it.toLong().toString() else it.toString() })
            is String -> quote(out, v)
            is Map<*, *> -> {
                if (v.isEmpty()) { out.append("{}"); return }
                out.append("{\n")
                v.entries.forEachIndexed { n, (k, item) ->
                    out.append("  ".repeat(indent + 1))
                    quote(out, k.toString())
                    out.append(": ")
                    write(out, item, indent + 1)
                    out.append(if (n < v.size - 1) ",\n" else "\n")
                }
                out.append("  ".repeat(indent)).append('}')
            }
            is List<*> -> {
                if (v.isEmpty()) { out.append("[]"); return }
                out.append("[\n")
                v.forEachIndexed { n, item ->
                    out.append("  ".repeat(indent + 1))
                    write(out, item, indent + 1)
                    out.append(if (n < v.size - 1) ",\n" else "\n")
                }
                out.append("  ".repeat(indent)).append(']')
            }
            else -> quote(out, v.toString())
        }
    }

    private fun quote(out: StringBuilder, s: String) {
        out.append('"')
        for (c in s) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        out.append('"')
    }
}

/** CSV as spreadsheets and password managers write it (RFC 4180): quotes, doubled quotes, line breaks in quotes. */
object Csv {
    /** The rows of [text]; the separator is a comma, or a semicolon when the first line has no comma. */
    fun parse(text: String): List<List<String>> {
        val s = text.removePrefix("﻿")
        val firstLine = s.substringBefore('\n')
        val sep = if (',' !in firstLine && ';' in firstLine) ';' else ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var started = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else {
                    field.append(c)
                }
            } else {
                when {
                    // Only at the start of a value: a quote inside an unquoted password is just a character.
                    c == '"' && !started -> { quoted = true; started = true }
                    c == sep -> { row += field.toString(); field.clear(); started = false }
                    c == '\r' -> {}
                    c == '\n' -> {
                        row += field.toString(); field.clear(); started = false
                        if (row.any { it.isNotEmpty() }) rows += row
                        row = mutableListOf()
                    }
                    else -> { field.append(c); started = true }
                }
            }
            i++
        }
        row += field.toString()
        if (row.any { it.isNotEmpty() }) rows += row
        return rows
    }

    fun write(rows: List<List<String>>): String = rows.joinToString("\r\n", postfix = "\r\n") { row ->
        row.joinToString(",") { v ->
            val quote = v.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || v.startsWith(" ") || v.endsWith(" ")
            if (quote) "\"" + v.replace("\"", "\"\"") + "\"" else v
        }
    }
}
