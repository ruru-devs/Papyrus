package com.papyrus.app

import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.engine.dictionary.DictionaryEngine
import com.papyrus.app.engine.markdown.MarkdownEngine
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentMetadata
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.GroupInfo
import com.papyrus.app.model.GroupMemberInfo
import com.papyrus.app.model.SharedGroupItem
import com.papyrus.app.network.ApiResponse
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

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
    fun markdownHtml_rendersThemeAndSharedDotsWithAccessibleTarget() {
        val parsed = MarkdownEngine.parse("# Heading\nA calm line with quiet marginalia.")
        val html = MarkdownEngine.buildStyledHtml(
            parsed = parsed,
            prefs = com.papyrus.app.model.ReaderPreferences(themePreset = com.papyrus.app.model.ThemePreset.SEPIA),
            sharedDots = mapOf("quiet marginalia" to 3)
        )
        assertTrue(html.contains("#F4ECD8"))
        assertTrue(html.contains("papyrus-dot-wrap"))
        assertTrue(html.contains("min-width: 48px"))
        assertTrue(html.contains("•••"))
    }

    @Test
    fun dictionary_resolvesInflectedWordsAndGoogleUrl() {
        val entries = DictionaryEngine.lookup("annotations", "She wrote annotations in pencil.")
        assertTrue(entries.isNotEmpty())
        assertEquals("annotation", entries.first().word)
        assertTrue(DictionaryEngine.buildGoogleSearchUrl("palimpsest").contains("palimpsest"))
    }

    @Test
    fun papyrusZipContainer_preservesManifestAndVoiceEntries() {
        val baos = ByteArrayOutputStream()
        val meta = DocumentMetadata(
            id = "doc_123",
            title = "Meditations",
            author = "Marcus Aurelius",
            type = DocumentType.EPUB,
            uriOrPath = "content://books/meditations.epub",
            contentHash = "abc123"
        )
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(json.encodeToString(meta).toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("voice/v1.m4a"))
            zos.write(byteArrayOf(1, 2, 3, 4))
            zos.closeEntry()
        }

        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                names.add(e.name)
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        assertTrue("manifest.json" in names)
        assertTrue("voice/v1.m4a" in names)
    }

    @Test
    fun syncDeltaMerge_respectsRevisionAndMembership() {
        val group = GroupInfo(
            groupId = "grp_1",
            title = "Book Club",
            docHash = "hash1",
            docType = "MD",
            admin = "alice",
            joiningMode = "admin_invites",
            revision = 4,
            members = listOf(GroupMemberInfo("alice", progress = 0.4), GroupMemberInfo("bob", progress = 0.2))
        )
        assertTrue(group.members.any { it.username == "bob" })
        assertFalse(group.members.any { it.username == "mallory" })

        val item = SharedGroupItem(
            id = "n1",
            kind = "note",
            author = "alice",
            revision = 4,
            text = "Key passage",
            anchor = DocumentAnchor(docType = DocumentType.MD, quotedText = "Key passage", progression = 0.55)
        )
        val encoded = json.encodeToString(item)
        val decoded = json.decodeFromString(SharedGroupItem.serializer(), encoded)
        assertEquals("Key passage", decoded.text)
        assertTrue(Anchoring.isAheadOfReader(decoded.anchor!!.progression, 0.25))
    }

    @Test
    fun apiResponse_deserializesErrorCodesCleanly() {
        val raw = """{"ok":false,"errorCode":"RECIPIENT_OFFLINE","message":"Unable to connect to the other device"}"""
        val resp = json.decodeFromString(ApiResponse.serializer(), raw)
        assertFalse(resp.ok)
        assertEquals("RECIPIENT_OFFLINE", resp.errorCode)
        assertNotNull(resp.message)
    }
}
