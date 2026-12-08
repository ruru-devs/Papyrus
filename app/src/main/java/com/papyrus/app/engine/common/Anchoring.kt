package com.papyrus.app.engine.common

import com.papyrus.app.model.DocumentAnchor
import java.io.InputStream
import java.security.MessageDigest

object Anchoring {

    fun sha256Hex(stream: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(8192)
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /**
     * Resolves an anchor inside [fullText]. Tries primary offset first, then surrounding
     * context + quotedText, then exact quotedText, then whitespace-collapsed match.
     * Returns null when no match is found so the caller can list it as unplaced.
     */
    fun resolveTextRange(fullText: String, anchor: DocumentAnchor): IntRange? {
        val quote = anchor.quotedText
        if (quote.isEmpty()) return null

        // 1. Try primary Markdown/text offsets if within bounds and matching
        val start = anchor.mdStartOffset
        val end = anchor.mdEndOffset
        if (start != null && end != null && start >= 0 && end <= fullText.length && start < end) {
            if (fullText.substring(start, end) == quote) {
                return start until end
            }
        }

        // 2. Context-assisted match (prefix + quote + suffix)
        val combined = buildString {
            if (anchor.prefixContext.isNotEmpty()) append(anchor.prefixContext)
            append(quote)
            if (anchor.suffixContext.isNotEmpty()) append(anchor.suffixContext)
        }
        if (combined.length > quote.length) {
            val ctxIdx = fullText.indexOf(combined)
            if (ctxIdx >= 0) {
                val qStart = ctxIdx + anchor.prefixContext.length
                return qStart until (qStart + quote.length)
            }
        }

        // 3. Direct quotedText search (pick closest to expected progression if multiple)
        val occurrences = mutableListOf<Int>()
        var searchFrom = 0
        while (true) {
            val idx = fullText.indexOf(quote, searchFrom)
            if (idx < 0) break
            occurrences.add(idx)
            searchFrom = idx + 1
        }
        if (occurrences.isNotEmpty()) {
            val targetIdx = (anchor.progression * fullText.length).toInt()
            val best = occurrences.minByOrNull { kotlin.math.abs(it - targetIdx) } ?: occurrences.first()
            return best until (best + quote.length)
        }

        // 4. Whitespace-collapsed search fallback
        val collapsedQuote = collapseWhitespace(quote)
        if (collapsedQuote.isNotEmpty()) {
            val (collapsedText, indexMap) = collapseWithMapping(fullText)
            val idx = collapsedText.indexOf(collapsedQuote, ignoreCase = true)
            if (idx >= 0 && idx + collapsedQuote.length - 1 < indexMap.size) {
                val origStart = indexMap[idx]
                val origEnd = indexMap[idx + collapsedQuote.length - 1] + 1
                return origStart until origEnd
            }
        }

        return null
    }

    fun extractContext(fullText: String, start: Int, end: Int, window: Int = 24): Pair<String, String> {
        val safeStart = start.coerceIn(0, fullText.length)
        val safeEnd = end.coerceIn(safeStart, fullText.length)
        val prefix = fullText.substring((safeStart - window).coerceAtLeast(0), safeStart)
        val suffix = fullText.substring(safeEnd, (safeEnd + window).coerceAtMost(fullText.length))
        return prefix to suffix
    }

    fun isAheadOfReader(itemProgression: Double, furthestReaderProgression: Double): Boolean {
        return itemProgression > furthestReaderProgression + 0.002
    }

    private fun collapseWhitespace(text: String): String =
        text.trim().replace(Regex("\\s+"), " ")

    private fun collapseWithMapping(text: String): Pair<String, List<Int>> {
        val sb = StringBuilder()
        val map = mutableListOf<Int>()
        var inSpace = false
        for (i in text.indices) {
            val ch = text[i]
            if (ch.isWhitespace()) {
                if (sb.isNotEmpty() && !inSpace) {
                    sb.append(' ')
                    map.add(i)
                    inSpace = true
                }
            } else {
                sb.append(ch)
                map.add(i)
                inSpace = false
            }
        }
        return sb.toString() to map
    }
}
