package com.papyrus.app.engine.epub

import android.content.Context
import android.graphics.Bitmap
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.ReadingMode
import com.papyrus.app.model.TextAlignment
import com.papyrus.app.model.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color as ReadiumColor
import org.readium.r2.navigator.preferences.FontFamily as ReadiumFontFamily
import org.readium.r2.navigator.preferences.TextAlign as ReadiumTextAlign
import org.readium.r2.navigator.preferences.Theme as ReadiumTheme
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.content
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.publication.services.search.search
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

data class EpubExtractedInfo(
    val title: String,
    val author: String,
    val wordCount: Int,
    val coverBitmap: Bitmap?,
    val textChunks: List<EpubTextChunk>
)

data class EpubTextChunk(
    val sectionTitle: String,
    val progression: Double,
    val text: String
)

data class EpubTocEntry(
    val title: String,
    val link: org.readium.r2.shared.publication.Link,
    val level: Int
)

@OptIn(ExperimentalReadiumApi::class)
class ReadiumEngine(private val context: Context) {

    private val httpClient = DefaultHttpClient()
    private val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
    private val publicationOpener = PublicationOpener(
        publicationParser = DefaultPublicationParser(
            context = context,
            httpClient = httpClient,
            assetRetriever = assetRetriever,
            pdfFactory = null
        )
    )

    suspend fun openPublication(file: File): Result<Publication> = withContext(Dispatchers.IO) {
        val asset = when (val r = assetRetriever.retrieve(file)) {
            is Try.Success -> r.value
            is Try.Failure -> return@withContext Result.failure(IllegalStateException("Cannot retrieve EPUB asset: ${r.value}"))
        }
        val pub = when (val r = publicationOpener.open(asset, allowUserInteraction = false)) {
            is Try.Success -> r.value
            is Try.Failure -> {
                asset.close()
                return@withContext Result.failure(IllegalStateException("Cannot open EPUB: ${r.value}"))
            }
        }
        Result.success(pub)
    }

    suspend fun extractMetadataAndChunks(file: File): Result<EpubExtractedInfo> = withContext(Dispatchers.IO) {
        val pub = openPublication(file).getOrElse { return@withContext Result.failure(it) }
        try {
            val title = pub.metadata.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            val author = pub.metadata.authors.joinToString(", ") { it.name }.trim()
            val cover = runCatching { pub.cover() }.getOrNull()

            val chunks = mutableListOf<EpubTextChunk>()
            val totalLinks = pub.readingOrder.size.coerceAtLeast(1)
            var totalWords = 0

            val contentObj = runCatching { pub.content() }.getOrNull()
            if (contentObj != null) {
                val iter = contentObj.iterator()
                val buf = StringBuilder()
                var currentHref = ""
                var currentProg = 0.0
                while (runCatching { iter.hasNext() }.getOrDefault(false)) {
                    val el = iter.next()
                    val text = (el as? org.readium.r2.shared.publication.services.content.Content.TextElement)?.text
                        ?: el.locator.text.highlight
                        ?: ""
                    if (text.isNotBlank()) {
                        if (buf.length > 2500) {
                            val chunkStr = buf.toString().trim()
                            totalWords += chunkStr.split(Regex("\\s+")).size
                            chunks.add(EpubTextChunk(currentHref, currentProg, chunkStr))
                            buf.clear()
                        }
                        if (buf.isEmpty()) {
                            currentHref = el.locator.title ?: el.locator.href.toString()
                            currentProg = el.locator.locations.totalProgression ?: 0.0
                        }
                        buf.append(text).append(' ')
                    }
                }
                if (buf.isNotEmpty()) {
                    val chunkStr = buf.toString().trim()
                    totalWords += chunkStr.split(Regex("\\s+")).size
                    chunks.add(EpubTextChunk(currentHref, currentProg, chunkStr))
                }
            } else {
                pub.readingOrder.forEachIndexed { idx, link ->
                    chunks.add(EpubTextChunk(link.title ?: "Section ${idx + 1}", idx.toDouble() / totalLinks, ""))
                }
            }

            Result.success(
                EpubExtractedInfo(
                    title = title,
                    author = author,
                    wordCount = totalWords,
                    coverBitmap = cover,
                    textChunks = chunks
                )
            )
        } finally {
            pub.close()
        }
    }

    suspend fun searchQuoteLocator(pub: Publication, quote: String): Locator? = withContext(Dispatchers.IO) {
        if (quote.isBlank()) return@withContext null
        val iterator = runCatching { pub.search(quote.take(120)) }.getOrNull() ?: return@withContext null
        val page = runCatching { iterator.next().getOrNull() }.getOrNull()
        page?.locators?.firstOrNull()
    }

    fun parseLocator(jsonStr: String?): Locator? {
        if (jsonStr.isNullOrBlank()) return null
        return runCatching { Locator.fromJSON(JSONObject(jsonStr)) }.getOrNull()
    }

    suspend fun locateProgression(pub: Publication, progression: Double): Locator? = withContext(Dispatchers.IO) {
        val list = runCatching { pub.positions() }.getOrNull().orEmpty()
        if (list.isEmpty()) return@withContext null
        val clamped = progression.coerceIn(0.0, 1.0)
        val idx = (clamped * (list.size - 1)).toInt().coerceIn(0, list.lastIndex)
        list[idx]
    }

    fun extractToc(pub: Publication): List<EpubTocEntry> {
        val out = mutableListOf<EpubTocEntry>()
        fun walk(links: List<org.readium.r2.shared.publication.Link>, level: Int) {
            links.forEach { link ->
                val title = link.title?.trim().orEmpty().ifBlank { link.href.toString() }
                out.add(EpubTocEntry(title = title, link = link, level = level))
                if (link.children.isNotEmpty()) walk(link.children, level + 1)
            }
        }
        val toc = pub.tableOfContents
        if (toc.isNotEmpty()) {
            walk(toc, 0)
        } else {
            walk(pub.readingOrder, 0)
        }
        return out
    }

    fun toReadiumPreferences(prefs: ReaderPreferences): EpubPreferences {
        val theme = when (prefs.themePreset) {
            ThemePreset.PAPER_WHITE -> ReadiumTheme.LIGHT
            ThemePreset.SEPIA -> ReadiumTheme.SEPIA
            ThemePreset.AMOLED -> ReadiumTheme.DARK
            ThemePreset.CUSTOM -> ReadiumTheme.LIGHT
        }
        val bg = when (prefs.themePreset) {
            ThemePreset.AMOLED -> ReadiumColor(0xFF000000.toInt())
            ThemePreset.CUSTOM -> ReadiumColor((prefs.customBackgroundHex or 0xFF000000).toInt())
            else -> null
        }
        val fg = when (prefs.themePreset) {
            ThemePreset.AMOLED -> ReadiumColor(0xFFE5E7EB.toInt())
            ThemePreset.CUSTOM -> ReadiumColor((prefs.customTextHex or 0xFF000000).toInt())
            else -> null
        }
        val align = when (prefs.alignment) {
            TextAlignment.JUSTIFY -> ReadiumTextAlign.JUSTIFY
            TextAlignment.LEFT -> ReadiumTextAlign.LEFT
        }
        val font = when (prefs.fontFamily) {
            "times" -> ReadiumFontFamily("Times New Roman")
            "garamond" -> ReadiumFontFamily("Garamond")
            "sans" -> ReadiumFontFamily.SANS_SERIF
            "arial" -> ReadiumFontFamily("Arial")
            "mono" -> ReadiumFontFamily.MONOSPACE
            else -> ReadiumFontFamily.SERIF
        }
        return EpubPreferences(
            backgroundColor = bg,
            textColor = fg,
            theme = theme,
            fontFamily = font,
            scroll = prefs.readingMode == ReadingMode.SCROLL,
            fontSize = (prefs.fontSizeSp / 16.0).coerceIn(0.6, 2.6),
            lineHeight = prefs.lineHeightMultiplier.toDouble().coerceIn(1.0, 2.4),
            paragraphSpacing = (prefs.paragraphSpacingDp / 16.0).coerceIn(0.0, 2.5),
            pageMargins = (prefs.marginHorizontalDp / 16.0).coerceIn(0.5, 3.0),
            textAlign = align,
            publisherStyles = false
        )
    }
}
