package com.papyrus.app

import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.engine.markdown.MarkdownEngine
import com.papyrus.app.engine.pdf.PdfEngine
import com.papyrus.app.engine.pdf.PdfPageText
import com.papyrus.app.engine.pdf.PdfWordBox
import com.papyrus.app.model.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase0PrototypeTest {

    @Test
    fun markdownAnchoring_survivesMinorDocumentEditViaContextFallback() {
        val original = """
            # Chapter One
            The quiet scholar read by lamplight until dawn broke over the valley.
            
            ## Notes
            Another paragraph about manuscripts and marginalia.
        """.trimIndent()
        val parsed = MarkdownEngine.parse(original)
        val phrase = "read by lamplight until dawn"
        val start = parsed.plainText.indexOf(phrase)
        assertTrue(start >= 0)
        val anchor = MarkdownEngine.createAnchor(parsed, start, start + phrase.length)
        assertEquals("Chapter One", anchor.mdHeadingPath)

        // Simulate adding a preface paragraph above Chapter One (shifts offsets)
        val edited = """
            # Preface
            A brand new introductory note added before the first chapter.
            
        """.trimIndent() + original
        val reparsed = MarkdownEngine.parse(edited)
        val resolved = MarkdownEngine.resolveAnchor(reparsed, anchor)
        assertNotNull(resolved)
        assertEquals(phrase, reparsed.plainText.substring(resolved!!.first, resolved.last + 1))
    }

    @Test
    fun markdownAnchoring_returnsNullInsteadOfDeletingWhenMissing() {
        val parsed = MarkdownEngine.parse("# Title\nSome completely different text.")
        val originalParsed = MarkdownEngine.parse("# Title\nUnique disappeared quote.")
        val start = originalParsed.plainText.indexOf("Unique disappeared quote")
        val anchor = MarkdownEngine.createAnchor(originalParsed, start, start + "Unique disappeared quote".length)
        assertNull(MarkdownEngine.resolveAnchor(parsed, anchor))
    }

    @Test
    fun pdfSelection_mergesLineRectsAndBuildsAnchor() {
        val words = listOf(
            PdfWordBox("Hello", 2, NormalizedRect(0.10f, 0.20f, 0.20f, 0.23f), 0),
            PdfWordBox("world", 2, NormalizedRect(0.22f, 0.20f, 0.34f, 0.23f), 1),
            PdfWordBox("below", 2, NormalizedRect(0.10f, 0.28f, 0.24f, 0.31f), 2)
        )
        val pageText = PdfPageText(pageIndex = 2, words = words, fullText = "Hello world below")
        val anchor = PdfEngine.buildSelectionAnchor(pageText, 0, 2, totalPages = 10)
        assertNotNull(anchor)
        assertEquals(2, anchor!!.pdfPage)
        assertEquals(2, anchor.pdfRects.size) // line 1 merged + line 2
        assertEquals("Hello world below", anchor.quotedText)
        assertEquals(0.10f, anchor.pdfRects[0].left, 0.001f)
        assertEquals(0.34f, anchor.pdfRects[0].right, 0.001f)
    }

    @Test
    fun spoilerCheck_detectsAheadItems() {
        assertTrue(Anchoring.isAheadOfReader(0.55, 0.40))
        assertTrue(!Anchoring.isAheadOfReader(0.39, 0.40))
    }
}
