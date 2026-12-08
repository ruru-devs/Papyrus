package com.papyrus.app.engine.dictionary

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

data class DictionaryEntry(
    val word: String,
    val partOfSpeech: String,
    val definitions: List<String>,
    val example: String? = null
)

/**
 * Offline concise English lexicon + morphological stemmer for instant offline definitions,
 * plus context sentence capture and Google search fallback.
 */
object DictionaryEngine {

    private val builtInLexicon: Map<String, List<DictionaryEntry>> = mapOf(
        "papyrus" to listOf(
            DictionaryEntry("papyrus", "noun", listOf(
                "A material prepared in ancient Egypt from the pithy stem of a water plant, used in sheets for writing or painting.",
                "A manuscript written on papyrus."
            ))
        ),
        "marginalia" to listOf(
            DictionaryEntry("marginalia", "noun (plural)", listOf(
                "Notes, comments, or doodles written in the margins of a book or manuscript."
            ))
        ),
        "palimpsest" to listOf(
            DictionaryEntry("palimpsest", "noun", listOf(
                "A manuscript or piece of writing material on which later writing has been superimposed over effaced earlier writing.",
                "Something reused or altered while still bearing visible traces of its earlier form."
            ))
        ),
        "ephemeral" to listOf(
            DictionaryEntry("ephemeral", "adjective", listOf(
                "Lasting for a very short time.",
                "Short-lived or transitory."
            ))
        ),
        "solitude" to listOf(
            DictionaryEntry("solitude", "noun", listOf(
                "The state or situation of being alone, often peacefully or by choice."
            ))
        ),
        "serendipity" to listOf(
            DictionaryEntry("serendipity", "noun", listOf(
                "The occurrence and development of events by chance in a happy or beneficial way."
            ))
        ),
        "luminous" to listOf(
            DictionaryEntry("luminous", "adjective", listOf(
                "Full of or shedding light; bright or shining, especially in the dark.",
                "Enlightening, lucid, or deeply clear."
            ))
        ),
        "reverie" to listOf(
            DictionaryEntry("reverie", "noun", listOf(
                "A state of being pleasantly lost in one's thoughts; a daydream."
            ))
        ),
        "ubiquitous" to listOf(
            DictionaryEntry("ubiquitous", "adjective", listOf(
                "Present, appearing, or found everywhere."
            ))
        ),
        "eloquent" to listOf(
            DictionaryEntry("eloquent", "adjective", listOf(
                "Fluent or persuasive in speaking or writing.",
                "Clearly expressing or indicating something."
            ))
        ),
        "ineffable" to listOf(
            DictionaryEntry("ineffable", "adjective", listOf(
                "Too great or extreme to be expressed or described in words."
            ))
        ),
        "melancholy" to listOf(
            DictionaryEntry("melancholy", "noun / adjective", listOf(
                "A feeling of pensive sadness, typically with no obvious cause.",
                "Having a feeling of melancholy; sad and thoughtful."
            ))
        ),
        "nostalgia" to listOf(
            DictionaryEntry("nostalgia", "noun", listOf(
                "A sentimental longing or wistful affection for a period in the past."
            ))
        ),
        "esoteric" to listOf(
            DictionaryEntry("esoteric", "adjective", listOf(
                "Intended for or likely to be understood by only a small number of people with specialized knowledge."
            ))
        ),
        "lexicon" to listOf(
            DictionaryEntry("lexicon", "noun", listOf(
                "The vocabulary of a person, language, or branch of knowledge.",
                "A dictionary, especially of Greek, Hebrew, Syriac, or Arabic."
            ))
        ),
        "quiet" to listOf(
            DictionaryEntry("quiet", "adjective / noun", listOf(
                "Making little or no noise.",
                "Free from disturbance, bustle, or distraction; calm.",
                "Absence of noise or bustle; peace."
            ))
        ),
        "annotation" to listOf(
            DictionaryEntry("annotation", "noun", listOf(
                "A note by way of explanation or comment added to a text or diagram."
            ))
        ),
        "exegesis" to listOf(
            DictionaryEntry("exegesis", "noun", listOf(
                "Critical explanation or interpretation of a text, especially of scripture or literature."
            ))
        ),
        "lacuna" to listOf(
            DictionaryEntry("lacuna", "noun", listOf(
                "An unfilled space or gap; a missing portion in a book or manuscript."
            ))
        ),
        "verisimilitude" to listOf(
            DictionaryEntry("verisimilitude", "noun", listOf(
                "The appearance of being true or real."
            ))
        ),
        "anachronism" to listOf(
            DictionaryEntry("anachronism", "noun", listOf(
                "A thing belonging or appropriate to a period other than that in which it exists."
            ))
        ),
        "catharsis" to listOf(
            DictionaryEntry("catharsis", "noun", listOf(
                "The process of releasing, and thereby providing relief from, strong or repressed emotions."
            ))
        )
    )

    private val customLexicon = mutableMapOf<String, List<DictionaryEntry>>()

    fun loadExternalEntries(tsvOrJsonLines: String) {
        tsvOrJsonLines.lineSequence().forEach { line ->
            val parts = line.split('\t')
            if (parts.size >= 3) {
                val word = parts[0].trim().lowercase()
                val pos = parts[1].trim()
                val defs = parts[2].split("||").map { it.trim() }.filter { it.isNotEmpty() }
                if (word.isNotEmpty() && defs.isNotEmpty()) {
                    customLexicon[word] = listOf(DictionaryEntry(word, pos, defs))
                }
            }
        }
    }

    fun lookup(rawSelection: String, contextSentence: String = ""): List<DictionaryEntry> {
        val cleaned = rawSelection.trim().lowercase().trim { !it.isLetterOrDigit() }
        if (cleaned.isEmpty()) return emptyList()

        val candidates = listOf(
            cleaned,
            cleaned.removeSuffix("s"),
            cleaned.removeSuffix("es"),
            cleaned.removeSuffix("ed"),
            cleaned.removeSuffix("ing"),
            cleaned.removeSuffix("ly")
        ).distinct()

        for (c in candidates) {
            customLexicon[c]?.let { return it }
            builtInLexicon[c]?.let { return it }
        }

        // Offline morphological fallback when an offline wordlist doesn't contain the word
        return listOf(
            DictionaryEntry(
                word = cleaned,
                partOfSpeech = "offline lookup",
                definitions = listOf(
                    "No built-in entry for \"$cleaned\". Import a TSV wordlist in Settings or use Google Search below."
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
