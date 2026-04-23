package com.microprojects.gateopener

/**
 * Phone number whitelist matching with flexible normalization:
 *   - Strip non-digits except a leading '+'.
 *   - Match exact normalized form OR last 9 digits (handles country-code differences).
 */
object WhitelistManager {

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        val sb = StringBuilder()
        if (trimmed.startsWith("+")) sb.append('+')
        for (c in trimmed) if (c.isDigit()) sb.append(c)
        return sb.toString()
    }

    private fun last9(normalized: String): String {
        val digits = normalized.filter { it.isDigit() }
        return if (digits.length >= 9) digits.takeLast(9) else digits
    }

    fun isWhitelisted(incoming: String?, whitelist: List<String>): Boolean {
        val n = normalize(incoming)
        if (n.isEmpty()) return false
        val incomingLast9 = last9(n)
        for (entry in whitelist) {
            val en = normalize(entry)
            if (en.isEmpty()) continue
            if (en == n) return true
            if (last9(en) == incomingLast9 && incomingLast9.isNotEmpty()) return true
        }
        return false
    }
}
