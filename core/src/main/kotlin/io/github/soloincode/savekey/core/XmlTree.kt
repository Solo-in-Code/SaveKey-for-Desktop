// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.ext.DefaultHandler2
import java.io.ByteArrayInputStream
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory

/**
 * Minimal XML element tree, used to read and write the KDBX XML payload while keeping
 * elements this app does not understand (same design as the iOS engine).
 */
class XNode(
    var name: String,
    var text: String = "",
    attributes: List<Pair<String, String>> = emptyList(),
    children: List<XNode> = emptyList(),
) {
    val attributes: MutableList<Pair<String, String>> = attributes.toMutableList()
    val children: MutableList<XNode> = children.toMutableList()

    fun child(name: String): XNode? = children.firstOrNull { it.name == name }
    fun children(name: String): List<XNode> = children.filter { it.name == name }
    fun attribute(name: String): String? = attributes.firstOrNull { it.first == name }?.second

    fun setAttribute(name: String, value: String?) {
        attributes.removeAll { it.first == name }
        if (value != null) attributes.add(name to value)
    }

    internal fun add(name: String, text: String): XNode = XNode(name, text).also { children.add(it) }
    internal fun add(node: XNode) { children.add(node) }

    fun deepCopy(): XNode = XNode(name, text, attributes.toList(), children.map { it.deepCopy() })
}

internal object XmlTree {
    /**
     * Parses XML. Values marked `Protected="True"` are decrypted with [protectedStream]
     * in document order, which is how KeePass encrypts them.
     */
    fun parse(data: ByteArray, protectedStream: KeystreamCipher?): XNode {
        val handler = Handler(protectedStream)
        try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            factory.isValidating = false
            // A KeePass file never has a DTD; refusing one blocks entity tricks. Not every parser
            // knows every feature, so each is optional.
            setFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature(factory, "http://xml.org/sax/features/external-general-entities", false)
            setFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false)
            val reader = factory.newSAXParser().xmlReader
            reader.contentHandler = handler
            reader.errorHandler = handler
            reader.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            reader.parse(InputSource(ByteArrayInputStream(data)))
        } catch (e: KdbxException) {
            throw e
        } catch (e: SAXException) {
            (e.exception as? KdbxException)?.let { throw it }
            throw KdbxException.XmlParseFailure(e.message ?: "invalid XML")
        } catch (e: java.io.IOException) {
            throw KdbxException.XmlParseFailure(e.message ?: "invalid XML")
        }
        handler.error?.let { throw it }
        return handler.root ?: throw KdbxException.XmlParseFailure("invalid XML")
    }

    private fun setFeature(factory: SAXParserFactory, name: String, value: Boolean) {
        try {
            factory.setFeature(name, value)
        } catch (_: Exception) {
        }
    }

    private class Handler(private val stream: KeystreamCipher?) : DefaultHandler2() {
        private val stack = ArrayList<XNode>()
        private val textStack = ArrayList<StringBuilder>()
        var root: XNode? = null
        var error: KdbxException? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
            // Keep a stable attribute order for round-tripping (sorted, like iOS).
            val list = (0 until attrs.length).map { attrs.getQName(it) to attrs.getValue(it) }.sortedBy { it.first }
            val node = XNode(qName, attributes = list)
            stack.lastOrNull()?.children?.add(node)
            stack.add(node)
            textStack.add(StringBuilder())
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            textStack.lastOrNull()?.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val node = stack.removeLastOrNull() ?: return
            val text = textStack.removeLastOrNull()?.toString() ?: ""
            if (node.children.isEmpty()) {
                node.text = text
                if (node.attribute("Protected")?.equals("true", ignoreCase = true) == true) decryptProtected(node)
            }
            if (stack.isEmpty()) root = node
        }

        private fun decryptProtected(node: XNode) {
            val stream = stream ?: return
            val trimmed = node.text.trim()
            val cipherText = base64Decode(trimmed)
            if (cipherText == null) {
                if (trimmed.isNotEmpty() && error == null) error = KdbxException.Corrupted("invalid protected value")
                return
            }
            stream.xor(cipherText)
            node.text = String(cipherText, Charsets.UTF_8)
        }

        override fun fatalError(e: SAXParseException) {
            throw e
        }
    }

    // MARK: - Serialisation

    fun serialize(root: XNode, protectedStream: KeystreamCipher?): ByteArray {
        val out = StringBuilder(64 * 1024)
        out.append("<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\"?>\n")
        write(root, 0, out, protectedStream)
        return out.toString().toByteArray(Charsets.UTF_8)
    }

    private fun write(node: XNode, depth: Int, out: StringBuilder, stream: KeystreamCipher?) {
        val indent = "\t".repeat(depth)
        out.append(indent).append('<').append(node.name)
        for ((k, v) in node.attributes) out.append(' ').append(k).append("=\"").append(escape(v, true)).append('"')
        if (node.children.isNotEmpty()) {
            out.append(">\n")
            node.children.forEach { write(it, depth + 1, out, stream) }
            out.append(indent).append("</").append(node.name).append(">\n")
            return
        }
        var text = node.text
        if (node.attribute("Protected") == "True" && stream != null) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            stream.xor(bytes)
            text = base64Encode(bytes)
        }
        if (text.isEmpty()) {
            out.append(" />\n")
        } else {
            out.append('>').append(escape(text, false)).append("</").append(node.name).append(">\n")
        }
    }

    fun escape(s: String, attribute: Boolean): String {
        val r = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == '&'.code -> r.append("&amp;")
                cp == '<'.code -> r.append("&lt;")
                cp == '>'.code -> r.append("&gt;")
                cp == '"'.code && attribute -> r.append("&quot;")
                cp == '\r'.code -> r.append("&#xD;")
                cp == '\n'.code && attribute -> r.append("&#xA;")
                cp == '\t'.code && attribute -> r.append("&#x9;")
                else -> {
                    // Drop characters that are not allowed in XML 1.0.
                    val valid = cp == 0x9 || cp == 0xA || cp in 0x20..0xD7FF ||
                        cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF
                    if (valid) r.appendCodePoint(cp)
                }
            }
        }
        return r.toString()
    }
}
