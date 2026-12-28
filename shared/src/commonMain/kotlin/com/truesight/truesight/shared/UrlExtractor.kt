package com.truesight.truesight.shared

object UrlExtractor {
    private val urlPattern = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val trailingNoise = setOf('.', ',', ';', ':', '!')
    private val closingPairs = mapOf(')' to '(', ']' to '[', '}' to '{')

    fun extractFirstUrl(text: String): String? {
        val match = urlPattern.find(text) ?: return null
        val raw = match.value
        return if (UrlGuard.preserve(raw)) raw else sanitize(raw)
    }

    private fun sanitize(raw: String): String {
        var end = raw.length
        val extra = mutableMapOf<Char, Int>()
        while (end > 0) {
            val last = raw[end - 1]
            if (last !in trailingNoise) {
                val opening = closingPairs[last] ?: break
                val count = extra.getOrPut(last) { raw.count { it == last } - raw.count { it == opening } }
                if (count <= 0) break
                extra[last] = count - 1
            }
            end--
        }
        return raw.substring(0, end)
    }
}
