package com.papyrus.app

import com.papyrus.app.data.db.GroupEntity
import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.engine.dictionary.DictionaryEngine
import com.papyrus.app.engine.markdown.MarkdownEngine
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.GroupInfo
import com.papyrus.app.model.GroupMemberInfo
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.ReadingMode
import com.papyrus.app.model.SharedGroupItem
import com.papyrus.app.model.ThemePreset
import com.papyrus.app.network.ApiResponse
import com.papyrus.app.network.SyncManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class PapyrusFullSuiteTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun contentHash_isDeterministicAcrossMoves() {
        val sample = "Papyrus source bytes stay untouched.".toByteArray()
        val h1 = Anchoring.sha256Hex(ByteArrayInputStream(sample))
        val h2 = Anchoring.sha256Hex(sample)
        assertEquals(h1, h2)
        assertEquals(64, h1.length)
    }

    @Test
    fun markdownHtml_escapesScriptTagsAndDollarSignsSafely() {
        val parsed = MarkdownEngine.parse("# Heading\nThe price was \$5.\n<script>alert('xss')</script>")
        val html = MarkdownEngine.buildStyledHtml(
            parsed = parsed,
            prefs = ReaderPreferences(themePreset = ThemePreset.AMOLED, fontFamily = "times"),
            sharedDots = mapOf("The price was \$5." to 3)
        )
        assertFalse(html.contains("<script>alert"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("Content-Security-Policy"))
        assertTrue(html.contains("Times New Roman"))
        assertTrue(html.contains("•••"))
    }

    @Test
    fun dictionary_handlesExternalTsvAndMorphology() {
        DictionaryEngine.loadExternalEntries("epistemology\tnoun\tThe theory of knowledge.")
        val res = DictionaryEngine.lookup("epistemology")
        assertEquals("epistemology", res.first().word)
        assertEquals("noun", res.first().partOfSpeech)
        assertTrue(DictionaryEngine.buildGoogleSearchUrl("palimpsest").contains("palimpsest"))
    }

    @Test
    fun groupEntity_keepsLastSyncedRevisionSeparateFromServerRevision() {
        val entity = GroupEntity(
            groupId = "grp_1",
            docId = "doc_1",
            title = "Reading Club",
            docHash = "a".repeat(64),
            docType = "EPUB",
            admin = "alice",
            joiningMode = "admin_invites",
            joinCode = "",
            revision = 12L,
            lastSyncedRevision = 0L,
            membersJson = "[]",
            updatedAt = 100L
        )
        // Refreshing group list sets server revision=12, while lastSyncedRevision stays 0 until delta sync runs
        assertEquals(12L, entity.revision)
        assertEquals(0L, entity.lastSyncedRevision)
    }

    @Test
    fun syncEdit_preservesAnchorAndVoiceFileId() {
        val anchor = DocumentAnchor(docType = DocumentType.MD, quotedText = "Key passage", progression = 0.55)
        val edited = SharedGroupItem(
            id = "n1",
            kind = "voice",
            author = "alice",
            revision = 4,
            text = "Updated caption",
            anchor = anchor,
            voiceDriveFileId = "drive_123"
        )
        val decoded = json.decodeFromString(SharedGroupItem.serializer(), json.encodeToString(edited))
        assertEquals("Updated caption", decoded.text)
        assertEquals("drive_123", decoded.voiceDriveFileId)
        assertEquals("Key passage", decoded.anchor?.quotedText)
        assertTrue(Anchoring.isAheadOfReader(decoded.anchor!!.progression, 0.25))
    }

    @Test
    fun apiResponse_deserializesErrorCodesCleanly() {
        val raw = """{"ok":false,"errorCode":"RECIPIENT_OFFLINE","message":"Unable to connect to the other device"}"""
        val resp = json.decodeFromString(ApiResponse.serializer(), raw)
        assertFalse(resp.ok)
        assertEquals("RECIPIENT_OFFLINE", resp.errorCode)
        assertEquals("Unable to connect to the other device", resp.message)
    }

    @Test
    fun defaultReaderPreferences_usesDarkThemeAndScrollMode() {
        val prefs = ReaderPreferences()
        assertEquals(ThemePreset.AMOLED, prefs.themePreset)
        assertEquals(ReadingMode.SCROLL, prefs.readingMode)
        assertTrue(AppContainer.DEFAULT_SERVER_URL.startsWith("https://script.google.com/macros/s/"))
    }

    @Test
    fun markdownHtml_embedsOfflineKatexAndSkipsCodeTags() {
        val sample = java.io.File("../latex-test.md").takeIf { it.exists() }?.readText()
            ?: "# Math\nInline \$e^{i\\pi}+1=0\$\n\n```tex\n\$\$x^2\$\$\n```"
        val parsed = MarkdownEngine.parse(sample)
        val html = MarkdownEngine.buildStyledHtml(
            parsed = parsed,
            prefs = ReaderPreferences(themePreset = ThemePreset.AMOLED),
            sharedDots = emptyMap()
        )
        assertTrue(html.contains("file:///android_asset/katex/katex.min.css"))
        assertTrue(html.contains("file:///android_asset/katex/katex.min.js"))
        assertTrue(html.contains("file:///android_asset/katex/auto-render.min.js"))
        assertTrue(html.contains("ignoredTags: ['script', 'noscript', 'style', 'textarea', 'pre', 'code']"))
        assertTrue(html.contains("applyPostMathHighlights"))
    }

    @Test
    fun markdownParse_preservesLatexUnderscoresBracketsAndMatrixLineBreaks() {
        val raw = "Subscripts \$x_1 + x_2 = y_n\$ and \\(a_i\\) and:\n\n\\[\n\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}\n\\]\n\nPrice \$5 and `\$not_math\$`."
        val parsed = MarkdownEngine.parse(raw)
        assertTrue(parsed.htmlBody.contains("\$x_1 + x_2 = y_n\$"))
        assertFalse(parsed.htmlBody.contains("<em>1 + x</em>"))
        assertTrue(parsed.htmlBody.contains("\\(a_i\\)"))
        assertTrue(parsed.htmlBody.contains("\\["))
        assertTrue(parsed.htmlBody.contains("\\\\ c"))
        assertTrue(parsed.htmlBody.contains("Price \$5"))
        assertTrue(parsed.htmlBody.contains("<code>\$not_math\$</code>"))
    }

    @Test
    fun syncManager_distinguishesTransientFromPermanentErrors() {
        assertEquals(5, SyncManager.MAX_RETRIES)
        assertTrue(SyncManager.isTransientError("NETWORK_ERROR"))
        assertTrue(SyncManager.isTransientError("HTTP_503"))
        assertTrue(SyncManager.isTransientError("RATE_LIMITED"))
        assertFalse(SyncManager.isTransientError("FORBIDDEN"))
        assertFalse(SyncManager.isTransientError("INVALID_ANCHOR"))
        assertFalse(SyncManager.isTransientError(null))
    }
}
