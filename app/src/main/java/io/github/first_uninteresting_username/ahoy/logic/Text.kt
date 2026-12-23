package io.github.first_uninteresting_username.ahoy.logic

import java.text.Normalizer

/** Lowercase without diacritics, one output char per input char so match indices still line up. */
fun fold(text: String): String = buildString(text.length) {
    for (c in text) {
        val base = when (c) {
            'ł', 'Ł' -> 'l'
            'ø', 'Ø' -> 'o'
            'đ', 'Đ' -> 'd'
            'ß' -> 's'
            else -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
        }
        append(base.lowercaseChar())
    }
}

/** Digits of a phone number, without separators or a leading plus. */
fun digitsOf(number: String): String = number.filter { it in '0'..'9' }

/** Coarse bucket for a number: equal numbers always share it, whatever their country prefix. */
fun numberKey(number: String): String = digitsOf(number).takeLast(7).ifEmpty { number }

object T9 {
    private val keys = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz")

    private fun digit(c: Char): Char? = when (c) {
        in '0'..'9' -> c
        else -> keys.indexOfFirst { c in it }.takeIf { it >= 0 }?.let { '2' + it }
    }

    /**
     * Where [query] (dialpad digits) spells the start of a word in [name]. A match can run on into the
     * following words: "2662" matches the "Ann Ma" of "Ann Mason". Returns null if nothing matches.
     */
    fun match(name: String, query: String): IntRange? {
        if (query.isEmpty() || query.any { it !in '0'..'9' }) return null
        val text = fold(name)
        for (start in text.indices) {
            if (digit(text[start]) == null) continue
            if (start > 0 && text[start - 1].isLetterOrDigit()) continue
            var matched = 0
            var i = start
            while (i < text.length && matched < query.length) {
                val d = digit(text[i])
                if (d != null) {
                    if (d != query[matched]) break
                    matched++
                } else if (text[i].isLetter()) {
                    break
                }
                i++
            }
            if (matched == query.length) return start until i
        }
        return null
    }
}

/** True if every word of [query] starts a word of [name], or the query's digits appear in a number. */
fun matchesSearch(query: String, name: String, numbers: List<String>): Boolean {
    val words = fold(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return false
    val nameWords = fold(name).split(Regex("[^\\p{L}\\p{N}]+"))
    if (words.all { word -> nameWords.any { it.startsWith(word) } }) return true
    if (query.any { it.isLetter() }) return false
    val digits = digitsOf(query)
    return digits.length >= 2 && numbers.any { digits in digitsOf(it) }
}
