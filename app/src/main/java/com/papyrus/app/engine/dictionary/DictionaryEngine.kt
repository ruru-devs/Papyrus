package com.papyrus.app.engine.dictionary

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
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
 * Offline English dictionary backed by a pre-populated indexed WordNet SQLite database
 * (`assets/papyrus_dict.db`, ~77k words / ~85k POS entries). Queries SQLite on demand
 * without loading definitions into heap memory at startup.
 */
object DictionaryEngine {

    private var appContext: Context? = null
    private var dbFile: File? = null
    private val testFallbackMap = mutableMapOf<String, List<DictionaryEntry>>()

    fun init(context: Context) {
        appContext = context.applicationContext
        dbFile = File(context.filesDir, "papyrus_dict.db")
    }

    private fun ensureDbFile(): File? {
        val target = dbFile ?: return null
        if (target.exists() && target.length() > 1024L) return target
        val ctx = appContext ?: return null
        synchronized(this) {
            if (!target.exists() || target.length() <= 1024L) {
                runCatching {
                    ctx.assets.open("papyrus_dict.db").use { inp ->
                        target.outputStream().use { out -> inp.copyTo(out) }
                    }
                }
            }
        }
        return target.takeIf { it.exists() }
    }

    fun loadExternalEntries(tsvContent: String): Int {
        var count = 0
        tsvContent.lineSequence().forEach { line ->
            val parts = line.split('\t')
            if (parts.size >= 3) {
                val word = parts[0].trim().lowercase()
                val pos = parts[1].trim()
                val defs = parts[2].split("||").map { it.trim() }.filter { it.isNotEmpty() }
                if (word.isNotEmpty() && defs.isNotEmpty()) {
                    testFallbackMap[word] = listOf(DictionaryEntry(word, pos, defs))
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

        // Unit-test fallback when no Android Context is attached
        for (c in candidates) {
            testFallbackMap[c]?.let { return it }
        }

        val file = ensureDbFile()
        if (file != null) {
            val found = querySqlite(file, candidates, contextSentence)
            if (found.isNotEmpty()) return found
        }

        return listOf(
            DictionaryEntry(
                word = cleaned,
                partOfSpeech = "offline lookup",
                definitions = listOf("No offline entry found for \"$cleaned\". Tap Google Search below."),
                example = contextSentence.takeIf { it.isNotBlank() }
            )
        )
    }

    private fun querySqlite(
        file: File,
        candidates: List<String>,
        contextSentence: String
    ): List<DictionaryEntry> {
        if (candidates.isEmpty()) return emptyList()
        val placeholders = candidates.joinToString(",") { "?" }
        val results = mutableListOf<DictionaryEntry>()
        runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery(
                    "SELECT word, pos, defs, example FROM entries WHERE word IN ($placeholders)",
                    candidates.toTypedArray()
                ).use { cursor ->
                    val byWord = mutableMapOf<String, MutableList<DictionaryEntry>>()
                    while (cursor.moveToNext()) {
                        val w = cursor.getString(0)
                        val pos = cursor.getString(1)
                        val defs = cursor.getString(2).split('\n').filter { it.isNotBlank() }
                        val ex = cursor.getString(3).takeIf { it.isNotBlank() } ?: contextSentence.takeIf { it.isNotBlank() }
                        byWord.getOrPut(w) { mutableListOf() }
                            .add(DictionaryEntry(w, pos, defs, ex))
                    }
                    // Return the best matching candidate in priority order
                    for (c in candidates) {
                        val list = byWord[c]
                        if (!list.isNullOrEmpty()) {
                            results.addAll(list)
                            break
                        }
                    }
                }
            }
        }
        return results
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
