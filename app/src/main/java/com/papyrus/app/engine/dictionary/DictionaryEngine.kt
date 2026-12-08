package com.papyrus.app.engine.dictionary

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.net.URLEncoder

data class DictionaryEntry(
    val word: String,
    val partOfSpeech: String,
    val definitions: List<String>,
    val example: String? = null
)

/**
 * Offline English dictionary backed by a bundled asset lexicon (`assets/papyrus_dict.tsv`)
 * plus persisted user-imported TSV wordlists (`filesDir/custom_dict.tsv`), with morphological
 * suffix stripping and Google Search fallback.
 */
object DictionaryEngine {

    private val builtInLexicon = mutableMapOf<String, List<DictionaryEntry>>()
    private val customLexicon = mutableMapOf<String, List<DictionaryEntry>>()
    private var initialized = false
    private var appFilesDir: File? = null

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        appFilesDir = context.filesDir
        runCatching {
            context.assets.open("papyrus_dict.tsv").bufferedReader().use { reader ->
                parseTsvInto(reader.readText(), builtInLexicon)
            }
        }
        val customFile = File(context.filesDir, "custom_dict.tsv")
        if (customFile.exists()) {
            runCatching { parseTsvInto(customFile.readText(), customLexicon) }
        }
    }

    fun loadExternalEntries(tsvContent: String): Int {
        val loaded = parseTsvInto(tsvContent, customLexicon)
        appFilesDir?.let { dir ->
            runCatching { File(dir, "custom_dict.tsv").writeText(tsvContent) }
        }
        return loaded
    }

    fun entryCount(): Int = builtInLexicon.size + customLexicon.size

    private fun parseTsvInto(tsv: String, target: MutableMap<String, List<DictionaryEntry>>): Int {
        var count = 0
        tsv.lineSequence().forEach { line ->
            val parts = line.split('\t')
            if (parts.size >= 3) {
                val word = parts[0].trim().lowercase()
                val pos = parts[1].trim()
                val defs = parts[2].split("||").map { it.trim() }.filter { it.isNotEmpty() }
                if (word.isNotEmpty() && defs.isNotEmpty()) {
                    target[word] = listOf(DictionaryEntry(word, pos, defs))
                    count += 1
                }
            }
        }
        return count
    }

    fun lookup(rawSelection: String, contextSentence: String = ""): List<DictionaryEntry> {
        val cleaned = rawSelection.trim().lowercase().trim { !it.isLetterOrDigit() }
        if (cleaned.isEmpty()) return emptyList()

        val candidates = buildList {
            add(cleaned)
            if (cleaned.endsWith("ies") && cleaned.length > 4) add(cleaned.dropLast(3) + "y")
            if (cleaned.endsWith("ied") && cleaned.length > 4) add(cleaned.dropLast(3) + "y")
            if (cleaned.endsWith("es") && cleaned.length > 3) add(cleaned.dropLast(2))
            if (cleaned.endsWith("s") && cleaned.length > 2) add(cleaned.dropLast(1))
            if (cleaned.endsWith("ed") && cleaned.length > 3) add(cleaned.dropLast(2))
            if (cleaned.endsWith("ed") && cleaned.length > 3) add(cleaned.dropLast(1))
            if (cleaned.endsWith("ing") && cleaned.length > 4) add(cleaned.dropLast(3))
            if (cleaned.endsWith("ing") && cleaned.length > 4) add(cleaned.dropLast(3) + "e")
            if (cleaned.endsWith("ly") && cleaned.length > 3) add(cleaned.dropLast(2))
        }.distinct()

        for (c in candidates) {
            customLexicon[c]?.let { return it }
            builtInLexicon[c]?.let { return it }
        }

        return listOf(
            DictionaryEntry(
                word = cleaned,
                partOfSpeech = "offline lookup",
                definitions = listOf(
                    "No built-in entry for \"$cleaned\" (${entryCount()} words indexed). Tap Google Search below or import a larger TSV wordlist in Settings."
                ),
                example = contextSentence.takeIf { it.isNotBlank() }
            )
        )
    }

    fun buildGoogleSearchUrl(term: String): String {
        val q = URLEncoder.encode("define ${term.trim()}", "UTF-8")
        return "https://www.google.com/search?q=$q"
    }

    fun openGoogleSearch(context: Context, term: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(buildGoogleSearchUrl(term)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
