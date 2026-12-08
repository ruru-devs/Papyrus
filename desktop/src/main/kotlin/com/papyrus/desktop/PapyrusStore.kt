package com.papyrus.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apache.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.sql.DriverManager
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class PapyrusStore {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    val baseDir: File = File(
        System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
            ?: (System.getProperty("user.home") + "/.local/share"),
        "papyrus"
    ).apply { mkdirs() }

    private val dataDir = File(baseDir, "papyrus_data").apply { mkdirs() }
    private val cacheDir = File(baseDir, "papyrus_source_cache").apply { mkdirs() }
    private val libraryFile = File(baseDir, "library.json")
    private val settingsFile = File(baseDir, "settings.json")
    private val dictDbFile = File(baseDir, "papyrus_dict.db")

    init {
        ensureDictionaryExtracted()
    }

    private fun ensureDictionaryExtracted() {
        if (dictDbFile.exists() && dictDbFile.length() > 100_000L) return
        val stream = PapyrusStore::class.java.getResourceAsStream("/papyrus_dict.db") ?: return
        stream.use { inp ->
            dictDbFile.outputStream().use { out -> inp.copyTo(out) }
        }
    }

    fun loadLibrary(): List<DocumentMetadata> {
        if (!libraryFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<DocumentMetadata>>(libraryFile.readText())
        }.getOrDefault(emptyList())
    }

    fun saveLibrary(docs: List<DocumentMetadata>) {
        libraryFile.writeText(json.encodeToString(docs))
    }

    fun loadSettings(): DesktopSettings {
        if (!settingsFile.exists()) return DesktopSettings()
        return runCatching {
            json.decodeFromString(DesktopSettings.serializer(), settingsFile.readText())
        }.getOrDefault(DesktopSettings())
    }

    fun saveSettings(settings: DesktopSettings) {
        settingsFile.writeText(json.encodeToString(settings))
    }

    fun loadCompanion(docId: String): CompanionBundle {
        val zipFile = File(dataDir, "$docId.papyrus")
        if (!zipFile.exists()) return CompanionBundle(docId)
        return runCatching {
            ZipFile(zipFile).use { zip ->
                val entry = zip.getEntry("bundle.json") ?: return@use CompanionBundle(docId)
                val txt = zip.getInputStream(entry).bufferedReader().readText()
                json.decodeFromString(CompanionBundle.serializer(), txt)
            }
        }.getOrDefault(CompanionBundle(docId))
    }

    fun saveCompanion(bundle: CompanionBundle) {
        val zipFile = File(dataDir, "${bundle.docId}.papyrus")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("bundle.json"))
            zos.write(json.encodeToString(bundle).toByteArray())
            zos.closeEntry()
        }
    }

    suspend fun importFile(sourceFile: File): Result<DocumentMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.isFile) { "File not found: ${sourceFile.absolutePath}" }
            val ext = sourceFile.extension.lowercase()
            val type = when (ext) {
                "epub" -> DocumentType.EPUB
                "pdf" -> DocumentType.PDF
                "md", "markdown" -> DocumentType.MD
                else -> error("Unsupported format: .$ext (supported: .epub, .pdf, .md)")
            }
            val hash = sha256(sourceFile)
            val existing = loadLibrary()
            existing.firstOrNull { it.contentHash == hash }?.let { return@runCatching it }

            val docId = UUID.randomUUID().toString()
            val cached = File(cacheDir, "$docId.$ext")
            sourceFile.copyTo(cached, overwrite = true)

            var pageCount = 0
            var wordCount = 0
            when (type) {
                DocumentType.PDF -> {
                    PDDocument.load(cached).use { pdf -> pageCount = pdf.numberOfPages }
                }
                DocumentType.MD -> {
                    val txt = cached.readText()
                    wordCount = txt.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                }
                DocumentType.EPUB -> {
                    wordCount = 0
                }
            }

            val meta = DocumentMetadata(
                id = docId,
                title = sourceFile.nameWithoutExtension,
                type = type,
                sourcePath = cached.absolutePath,
                contentHash = hash,
                wordCount = wordCount,
                pageCount = pageCount,
                addedAt = System.currentTimeMillis()
            )
            saveLibrary(listOf(meta) + existing)
            saveCompanion(CompanionBundle(docId))
            meta
        }
    }

    fun removeDocument(docId: String) {
        val remaining = loadLibrary().filterNot { it.id == docId }
        saveLibrary(remaining)
        File(dataDir, "$docId.papyrus").delete()
        cacheDir.listFiles()?.filter { it.name.startsWith("$docId.") }?.forEach { it.delete() }
    }

    fun lookupWord(query: String): List<DictionaryEntry> {
        if (!dictDbFile.exists()) return emptyList()
        val clean = query.trim().lowercase().trim { !it.isLetterOrDigit() && it != '-' }
        if (clean.isEmpty()) return emptyList()
        return runCatching {
            DriverManager.getConnection("jdbc:sqlite:${dictDbFile.absolutePath}").use { conn ->
                conn.prepareStatement("SELECT word, pos, def FROM entries WHERE word = ? LIMIT 8").use { stmt ->
                    stmt.setString(1, clean)
                    val rs = stmt.executeQuery()
                    val out = mutableListOf<DictionaryEntry>()
                    while (rs.next()) {
                        out.add(
                            DictionaryEntry(
                                word = rs.getString(1) ?: clean,
                                partOfSpeech = rs.getString(2) ?: "",
                                definition = rs.getString(3) ?: ""
                            )
                        )
                    }
                    out
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(8192)
            while (true) {
                val read = fis.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
