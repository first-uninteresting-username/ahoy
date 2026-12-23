package io.github.first_uninteresting_username.ahoy.logic

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Base64

data class VValue(val value: String, val types: Set<String>)

class VContact {
    var family = ""
    var given = ""
    var middle = ""
    var prefix = ""
    var suffix = ""
    var formatted = ""
    var organization = ""
    var title = ""
    var birthday = ""
    var note = ""
    var photo: ByteArray? = null
    val phones = mutableListOf<VValue>()
    val emails = mutableListOf<VValue>()
    val addresses = mutableListOf<VValue>()
    val websites = mutableListOf<String>()

    val hasName get() = listOf(family, given, middle, formatted).any { it.isNotBlank() }
    val isEmpty get() = !hasName && organization.isBlank() && phones.isEmpty() && emails.isEmpty()
}

/** Reads vCard 2.1, 3.0 and 4.0. Properties the app doesn't store are skipped. */
object VCard {
    private class Property(val name: String, val params: Map<String, List<String>>, val value: String) {
        fun param(key: String) = params[key].orEmpty()
        val quotedPrintable get() = param("ENCODING").any { it.equals("QUOTED-PRINTABLE", true) }
        val base64 get() = param("ENCODING").any { it.equals("B", true) || it.equals("BASE64", true) }
    }

    fun parse(text: String): List<VContact> {
        val contacts = mutableListOf<VContact>()
        var current: VContact? = null
        for (line in unfold(text)) {
            val property = parseLine(line) ?: continue
            when {
                property.name == "BEGIN" && property.value.equals("VCARD", true) -> current = VContact()
                property.name == "END" && property.value.equals("VCARD", true) -> {
                    current?.takeUnless { it.isEmpty }?.let { contacts += it }
                    current = null
                }
                else -> current?.let { read(it, property) }
            }
        }
        return contacts
    }

    /** Joins folded lines, quoted-printable soft breaks, and 2.1 base64 blocks. */
    private fun unfold(text: String): List<String> {
        val out = mutableListOf<StringBuilder>()
        var softBreak = false
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trimEnd('\r')
            when {
                softBreak -> out.last().append(line.trimStart(' ', '\t'))
                line.startsWith(' ') || line.startsWith('\t') -> out.lastOrNull()?.append(line, 1, line.length)
                line.isBlank() -> continue
                else -> out += StringBuilder(line)
            }
            val last = out.lastOrNull() ?: continue
            softBreak = last.endsWith('=') && last.toString().substringBefore(':').contains("QUOTED-PRINTABLE", true)
            if (softBreak) last.setLength(last.length - 1)
        }
        return out.map { it.toString() }
    }

    private fun parseLine(line: String): Property? {
        var quoted = false
        val colon = line.indices.firstOrNull { i ->
            if (line[i] == '"') quoted = !quoted
            line[i] == ':' && !quoted
        } ?: return null
        val head = splitOutsideQuotes(line.substring(0, colon), ';')
        val params = mutableMapOf<String, MutableList<String>>()
        for (part in head.drop(1)) {
            val key = part.substringBefore('=', "").uppercase()
            val values = splitOutsideQuotes(part.substringAfter('='), ',').map { it.trim('"') }
            // vCard 2.1 writes bare types and encodings: TEL;CELL or PHOTO;BASE64.
            val name = key.ifEmpty {
                if (values.first().uppercase() in setOf("QUOTED-PRINTABLE", "BASE64")) "ENCODING" else "TYPE"
            }
            params.getOrPut(name) { mutableListOf() } += values.flatMap { it.split(',') }
        }
        // "item1.TEL" is a grouped property; the group carries nothing we keep.
        return Property(head[0].substringAfterLast('.').trim().uppercase(), params, line.substring(colon + 1))
    }

    private fun splitOutsideQuotes(text: String, separator: Char): List<String> {
        val parts = mutableListOf(StringBuilder())
        var quoted = false
        for (c in text) {
            if (c == '"') quoted = !quoted
            if (c == separator && !quoted) parts += StringBuilder() else parts.last().append(c)
        }
        return parts.map { it.toString() }
    }

    private fun read(contact: VContact, p: Property) {
        val types = p.param("TYPE").map { it.uppercase() }.toSet()
        when (p.name) {
            "FN" -> contact.formatted = text(p)
            "N" -> components(p).let {
                contact.family = it.getOrElse(0) { "" }
                contact.given = it.getOrElse(1) { "" }
                contact.middle = it.getOrElse(2) { "" }
                contact.prefix = it.getOrElse(3) { "" }
                contact.suffix = it.getOrElse(4) { "" }
            }
            "TEL" -> text(p).removePrefix("tel:").takeIf { it.isNotBlank() }
                ?.let { contact.phones += VValue(it, types) }
            "EMAIL" -> text(p).removePrefix("mailto:").takeIf { it.isNotBlank() }
                ?.let { contact.emails += VValue(it, types) }
            "ADR" -> components(p).filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotEmpty() }
                ?.let { contact.addresses += VValue(it, types) }
            "ORG" -> contact.organization = components(p).filter { it.isNotBlank() }.joinToString(", ")
            "TITLE" -> contact.title = text(p)
            "URL" -> text(p).takeIf { it.isNotBlank() }?.let { contact.websites += it }
            "NOTE" -> contact.note = text(p)
            "BDAY" -> contact.birthday = birthday(text(p))
            "PHOTO" -> contact.photo = photo(p)
        }
    }

    private fun decode(p: Property): String {
        if (!p.quotedPrintable) return p.value
        val charset = p.param("CHARSET").firstOrNull()
            ?.let { name -> runCatching { Charset.forName(name) }.getOrNull() } ?: Charsets.UTF_8
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < p.value.length) {
            val c = p.value[i]
            val byte = if (c == '=' && i + 2 < p.value.length) p.value.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (byte != null) {
                bytes.write(byte)
                i += 3
            } else {
                bytes.write(c.toString().toByteArray(charset))
                i++
            }
        }
        return bytes.toString(charset.name())
    }

    private fun text(p: Property): String = unescape(decode(p)).trim()

    /** Splits a structured value on unescaped semicolons. */
    private fun components(p: Property): List<String> {
        val value = decode(p)
        val parts = mutableListOf(StringBuilder())
        var i = 0
        while (i < value.length) {
            when {
                value[i] == '\\' && i + 1 < value.length -> parts.last().append(value, i, i + 2).also { i++ }
                value[i] == ';' -> parts += StringBuilder()
                else -> parts.last().append(value[i])
            }
            i++
        }
        return parts.map { unescape(it.toString()).trim() }
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val next = value.getOrNull(i + 1)
            if (value[i] == '\\' && next != null && next in "\\;,:nN") {
                append(if (next == 'n' || next == 'N') '\n' else next)
                i += 2
            } else {
                append(value[i++])
            }
        }
    }

    /** Normalizes 19900102, 1990-01-02T… and --0102 to the yyyy-MM-dd or --MM-dd Android stores. */
    private fun birthday(value: String): String {
        val date = value.substringBefore('T')
        Regex("(\\d{4})-?(\\d{2})-?(\\d{2})").matchEntire(date)?.destructured
            ?.let { (y, m, d) -> return "$y-$m-$d" }
        Regex("--(\\d{2})-?(\\d{2})").matchEntire(date)?.destructured?.let { (m, d) -> return "--$m-$d" }
        return ""
    }

    private fun photo(p: Property): ByteArray? {
        val inline = p.value.startsWith("data:", true) && p.value.contains(";base64,", true)
        if (!p.base64 && !inline) return null
        val data = if (inline) p.value.substringAfter(',') else p.value
        return runCatching { Base64.getMimeDecoder().decode(data) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }
}
