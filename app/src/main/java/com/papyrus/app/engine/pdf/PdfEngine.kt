package com.papyrus.app.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.NormalizedRect
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

data class PdfWordBox(
    val text: String,
    val pageIndex: Int,
    val rect: NormalizedRect,
    val wordIndex: Int
)

data class PdfPageText(
    val pageIndex: Int,
    val words: List<PdfWordBox>,
    val fullText: String
)

data class PdfOutlineEntry(
    val title: String,
    val pageIndex: Int,
    val level: Int
)

object PdfEngine {

    /**
     * Checks whether the device supports Jetpack androidx.pdf platform extensions (Android 12+ / R-ext >= 13).
     * Papyrus uses its own PdfRenderer + PdfBox text-box overlay for universal API 28+ highlight drawing.
     */
    fun isAndroidXPdfNativeSupported(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13
        } else {
            false
        }
    }

    suspend fun getPageCount(file: File): Int = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.pageCount
            }
        }
    }

    suspend fun extractOutline(file: File): List<PdfOutlineEntry> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(file).use { doc ->
                val result = mutableListOf<PdfOutlineEntry>()
                fun walk(item: PDOutlineItem?, level: Int) {
                    var curr = item
                    while (curr != null) {
                        val page = runCatching { curr.findDestinationPage(doc) }.getOrNull()
                        val idx = if (page != null) doc.pages.indexOf(page).coerceAtLeast(0) else 0
                        val title = curr.title?.trim().orEmpty()
                        if (title.isNotEmpty()) {
                            result.add(PdfOutlineEntry(title = title, pageIndex = idx, level = level))
                        }
                        walk(curr.firstChild, level + 1)
                        curr = curr.nextSibling
                    }
                }
                walk(doc.documentCatalog?.documentOutline?.firstChild, 0)
                if (result.isEmpty() && doc.numberOfPages > 0) {
                    val step = if (doc.numberOfPages > 30) 10 else 1
                    var p = 0
                    while (p < doc.numberOfPages) {
                        result.add(PdfOutlineEntry("Page ${p + 1}", p, 0))
                        p += step
                    }
                }
                result
            }
        }.getOrDefault(emptyList())
    }

    suspend fun renderPageBitmap(
        file: File,
        pageIndex: Int,
        targetWidthPx: Int = 1440
    ): Bitmap = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val safeIndex = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                renderer.openPage(safeIndex).use { page ->
                    val scale = targetWidthPx.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }

    suspend fun extractPageWords(file: File, pageIndex: Int): PdfPageText = withContext(Dispatchers.IO) {
        PDDocument.load(file).use { doc ->
            val safePage = (pageIndex + 1).coerceIn(1, doc.numberOfPages.coerceAtLeast(1))
            val pdPage = doc.getPage(safePage - 1)
            val pageBox = pdPage.cropBox ?: pdPage.mediaBox
            val pageW = pageBox.width.coerceAtLeast(1f)
            val pageH = pageBox.height.coerceAtLeast(1f)

            val words = mutableListOf<PdfWordBox>()
            val stripper = object : PDFTextStripper() {
                init {
                    startPage = safePage
                    endPage = safePage
                    sortByPosition = true
                }

                override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                    if (textPositions.isEmpty()) return
                    // Split into word tokens while keeping bounding boxes
                    var tokenStart = -1
                    for (i in 0..textPositions.size) {
                        val isSpace = i == textPositions.size || textPositions[i].unicode.isBlank()
                        if (!isSpace && tokenStart < 0) {
                            tokenStart = i
                        } else if (isSpace && tokenStart >= 0) {
                            val slice = textPositions.subList(tokenStart, i)
                            val wordStr = slice.joinToString("") { it.unicode }.trim()
                            if (wordStr.isNotEmpty()) {
                                val minX = slice.minOf { it.xDirAdj }
                                val maxX = slice.maxOf { it.xDirAdj + it.widthDirAdj }
                                val minY = slice.minOf { it.yDirAdj - it.heightDir }
                                val maxY = slice.maxOf { it.yDirAdj + 2f }
                                words.add(
                                    PdfWordBox(
                                        text = wordStr,
                                        pageIndex = pageIndex,
                                        rect = NormalizedRect(
                                            left = (minX / pageW).coerceIn(0f, 1f),
                                            top = (minY / pageH).coerceIn(0f, 1f),
                                            right = (maxX / pageW).coerceIn(0f, 1f),
                                            bottom = (maxY / pageH).coerceIn(0f, 1f)
                                        ),
                                        wordIndex = words.size
                                    )
                                )
                            }
                            tokenStart = -1
                        }
                    }
                    super.writeString(text, textPositions)
                }
            }
            val fullText = stripper.getText(doc).trim()
            PdfPageText(pageIndex = pageIndex, words = words, fullText = fullText)
        }
    }

    suspend fun extractAllText(file: File): Pair<String, Int> = withContext(Dispatchers.IO) {
        PDDocument.load(file).use { doc ->
            val stripper = PDFTextStripper()
            val text = stripper.getText(doc)
            val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
            text to words
        }
    }

    /**
     * Merges selected [PdfWordBox] rectangles on the same line into clean highlight strips.
     */
    fun mergeLineRects(selectedWords: List<PdfWordBox>): List<NormalizedRect> {
        if (selectedWords.isEmpty()) return emptyList()
        val sorted = selectedWords.sortedWith(compareBy<PdfWordBox> { it.rect.top }.thenBy { it.rect.left })
        val merged = mutableListOf<NormalizedRect>()
        var current = sorted.first().rect
        for (i in 1 until sorted.size) {
            val next = sorted[i].rect
            val sameLine = kotlin.math.abs(next.top - current.top) < 0.025f
            if (sameLine) {
                current = NormalizedRect(
                    left = min(current.left, next.left),
                    top = min(current.top, next.top),
                    right = max(current.right, next.right),
                    bottom = max(current.bottom, next.bottom)
                )
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }

    fun findWordAt(words: List<PdfWordBox>, normX: Float, normY: Float): PdfWordBox? {
        return words.firstOrNull { w ->
            normX >= (w.rect.left - 0.015f) &&
                normX <= (w.rect.right + 0.015f) &&
                normY >= (w.rect.top - 0.015f) &&
                normY <= (w.rect.bottom + 0.015f)
        } ?: words.minByOrNull { w ->
            val cx = (w.rect.left + w.rect.right) / 2f
            val cy = (w.rect.top + w.rect.bottom) / 2f
            val dx = cx - normX
            val dy = cy - normY
            dx * dx + dy * dy
        }?.takeIf { w ->
            val cx = (w.rect.left + w.rect.right) / 2f
            val cy = (w.rect.top + w.rect.bottom) / 2f
            kotlin.math.abs(cx - normX) < 0.08f && kotlin.math.abs(cy - normY) < 0.05f
        }
    }

    fun buildSelectionAnchor(
        pageText: PdfPageText,
        startWordIdx: Int,
        endWordIdx: Int,
        totalPages: Int
    ): DocumentAnchor? {
        if (pageText.words.isEmpty()) return null
        val s = min(startWordIdx, endWordIdx).coerceIn(0, pageText.words.lastIndex)
        val e = max(startWordIdx, endWordIdx).coerceIn(s, pageText.words.lastIndex)
        val slice = pageText.words.subList(s, e + 1)
        val rects = mergeLineRects(slice)
        val quote = slice.joinToString(" ") { it.text }
        val prefix = pageText.words.subList((s - 6).coerceAtLeast(0), s).joinToString(" ") { it.text }
        val suffix = pageText.words.subList((e + 1).coerceAtMost(pageText.words.size), (e + 7).coerceAtMost(pageText.words.size)).joinToString(" ") { it.text }
        val prog = if (totalPages <= 1) 0.0 else pageText.pageIndex.toDouble() / (totalPages - 1).toDouble()
        return DocumentAnchor(
            docType = DocumentType.PDF,
            pdfPage = pageText.pageIndex,
            pdfRects = rects,
            quotedText = quote,
            prefixContext = prefix,
            suffixContext = suffix,
            progression = prog.coerceIn(0.0, 1.0)
        )
    }
}
