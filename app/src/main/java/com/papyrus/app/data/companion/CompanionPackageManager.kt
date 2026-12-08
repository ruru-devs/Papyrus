package com.papyrus.app.data.companion

import android.content.Context
import com.papyrus.app.data.db.AnnotationEntity
import com.papyrus.app.data.db.BacklinkEntity
import com.papyrus.app.data.db.BookmarkEntity
import com.papyrus.app.data.db.DocumentEntity
import com.papyrus.app.data.db.PapyrusDatabase
import com.papyrus.app.data.db.QuoteEntity
import com.papyrus.app.model.AnnotationItem
import com.papyrus.app.model.BacklinkItem
import com.papyrus.app.model.BookmarkItem
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentMetadata
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.HighlightColor
import com.papyrus.app.model.QuoteItem
import com.papyrus.app.model.ReadingPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class PapyrusPackageManifest(
    val schemaVersion: Int = 1,
    val document: DocumentMetadata,
    val updatedAt: Long = System.currentTimeMillis()
)

data class LoadedPapyrusPackage(
    val manifest: PapyrusPackageManifest,
    val annotations: List<AnnotationItem>,
    val quotes: List<QuoteItem>,
    val bookmarks: List<BookmarkItem>,
    val backlinks: List<BacklinkItem>
)

/**
 * Manages `.papyrus` companion ZIP packages in app-private storage (`filesDir/papyrus_data/`)
 * and lightweight reading positions in `filesDir/papyrus_positions/` so page turns don't rewrite zips.
 */
class CompanionPackageManager(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    val packagesDir: File
        get() = File(context.filesDir, "papyrus_data").apply { mkdirs() }

    val positionsDir: File
        get() = File(context.filesDir, "papyrus_positions").apply { mkdirs() }

    val voiceCacheDir: File
        get() = File(context.filesDir, "papyrus_voice_cache").apply { mkdirs() }

    private fun requireSafeToken(raw: String): String {
        val cleaned = raw.trim()
        require(cleaned.isNotEmpty() && !cleaned.contains("..") && !cleaned.contains('/') && !cleaned.contains('\\')) {
            "Invalid path token: $raw"
        }
        return cleaned
    }

    private fun safeChildFile(parent: File, childName: String): File {
        val safe = requireSafeToken(childName)
        val out = File(parent, safe)
        val parentCanonical = parent.canonicalPath + File.separator
        require(out.canonicalPath.startsWith(parentCanonical)) {
            "Path traversal rejected: $childName"
        }
        return out
    }

    fun packageFileFor(docId: String): File = safeChildFile(packagesDir, "${requireSafeToken(docId)}.papyrus")

    fun positionFileFor(docId: String): File = safeChildFile(positionsDir, "${requireSafeToken(docId)}.json")

    fun localVoiceFileFor(docId: String, fileName: String): File {
        val dir = safeChildFile(voiceCacheDir, requireSafeToken(docId)).apply { mkdirs() }
        return safeChildFile(dir, fileName)
    }

    fun deleteDocumentArtifacts(docId: String) {
        runCatching { packageFileFor(docId).delete() }
        runCatching { positionFileFor(docId).delete() }
        runCatching { safeChildFile(voiceCacheDir, requireSafeToken(docId)).deleteRecursively() }
    }

    suspend fun savePosition(position: ReadingPosition) = withContext(Dispatchers.IO) {
        val file = positionFileFor(position.docId)
        file.writeText(json.encodeToString(position))
    }

    suspend fun loadPosition(docId: String): ReadingPosition? = withContext(Dispatchers.IO) {
        val file = positionFileFor(docId)
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<ReadingPosition>(file.readText()) }.getOrNull()
    }

    suspend fun writePackage(
        metadata: DocumentMetadata,
        annotations: List<AnnotationItem>,
        quotes: List<QuoteItem>,
        bookmarks: List<BookmarkItem>,
        backlinks: List<BacklinkItem>
    ) = withContext(Dispatchers.IO) {
        val target = packageFileFor(metadata.id)
        val temp = File(packagesDir, "${metadata.id}.papyrus.tmp")
        val manifest = PapyrusPackageManifest(document = metadata)

        ZipOutputStream(temp.outputStream().buffered()).use { zos ->
            writeJsonEntry(zos, "manifest.json", json.encodeToString(manifest))
            writeJsonEntry(zos, "annotations.json", json.encodeToString(annotations))
            writeJsonEntry(zos, "quotes.json", json.encodeToString(quotes))
            writeJsonEntry(zos, "bookmarks.json", json.encodeToString(bookmarks))
            writeJsonEntry(zos, "backlinks.json", json.encodeToString(backlinks))

            // Embed private voice recordings stored locally for this document
            annotations.mapNotNull { it.voiceNoteFileName }.distinct().forEach { name ->
                val audioFile = localVoiceFileFor(metadata.id, name)
                if (audioFile.exists()) {
                    zos.putNextEntry(ZipEntry("voice/$name"))
                    audioFile.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
        if (target.exists()) target.delete()
        temp.renameTo(target)
    }

    suspend fun readPackage(docId: String): LoadedPapyrusPackage? = withContext(Dispatchers.IO) {
        val file = packageFileFor(docId)
        if (!file.exists()) return@withContext null
        readPackageFromStream(file.inputStream().buffered(), extractVoiceToDocId = docId)
    }

    private fun readPackageFromStream(
        input: InputStream,
        extractVoiceToDocId: String?
    ): LoadedPapyrusPackage? {
        var manifest: PapyrusPackageManifest? = null
        var annotations: List<AnnotationItem> = emptyList()
        var quotes: List<QuoteItem> = emptyList()
        var bookmarks: List<BookmarkItem> = emptyList()
        var backlinks: List<BacklinkItem> = emptyList()
        val voiceEntries = mutableListOf<Pair<String, ByteArray>>()

        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val bytes = readEntryBytes(zis)
                    when {
                        entry.name == "manifest.json" -> {
                            manifest = json.decodeFromString<PapyrusPackageManifest>(bytes.decodeToString())
                        }
                        entry.name == "annotations.json" -> {
                            annotations = json.decodeFromString<List<AnnotationItem>>(bytes.decodeToString())
                        }
                        entry.name == "quotes.json" -> {
                            quotes = json.decodeFromString<List<QuoteItem>>(bytes.decodeToString())
                        }
                        entry.name == "bookmarks.json" -> {
                            bookmarks = json.decodeFromString<List<BookmarkItem>>(bytes.decodeToString())
                        }
                        entry.name == "backlinks.json" -> {
                            backlinks = json.decodeFromString<List<BacklinkItem>>(bytes.decodeToString())
                        }
                        entry.name.startsWith("voice/") -> {
                            val fileName = entry.name.removePrefix("voice/")
                            requireSafeToken(fileName)
                            voiceEntries.add(fileName to bytes)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val resolvedManifest = manifest ?: return null
        val targetDocId = extractVoiceToDocId ?: resolvedManifest.document.id
        voiceEntries.forEach { (fileName, bytes) ->
            localVoiceFileFor(targetDocId, fileName).writeBytes(bytes)
        }

        return LoadedPapyrusPackage(
            manifest = resolvedManifest,
            annotations = annotations,
            quotes = quotes,
            bookmarks = bookmarks,
            backlinks = backlinks
        )
    }

    /**
     * Syncs a single document's Room rows into its `.papyrus` package.
     */
    suspend fun syncDocumentPackage(db: PapyrusDatabase, docId: String) {
        val doc = db.documentDao().getById(docId) ?: return
        val meta = doc.toModel(json)
        val anns = db.annotationDao().getAllForDoc(docId).map { it.toModel(json) }
        val quotes = db.quoteDao().getForDoc(docId).map { it.toModel(json) }
        val bookmarks = db.bookmarkDao().getForDoc(docId).map { it.toModel(json) }
        val backlinks = db.backlinkDao().getForSourceDoc(docId).map { it.toModel() }
        writePackage(meta, anns, quotes, bookmarks, backlinks)
    }

    /**
     * Rebuilds Room index from all `.papyrus` files and position JSONs on disk.
     */
    suspend fun rebuildDatabaseFromDisk(db: PapyrusDatabase): Int = withContext(Dispatchers.IO) {
        val files = packagesDir.listFiles { f -> f.isFile && f.extension == "papyrus" }.orEmpty()
        var restored = 0
        files.forEach { file ->
            val docId = file.nameWithoutExtension
            val pkg = readPackage(docId) ?: return@forEach
            val pos = loadPosition(docId)
            val docMeta = pkg.manifest.document.let { m ->
                if (pos != null) m.copy(progress = pos.progress, furthestProgress = pos.furthestProgress) else m
            }
            db.documentDao().upsert(docMeta.toEntity(json))
            db.annotationDao().upsertAll(pkg.annotations.map { it.toEntity(json) })
            db.quoteDao().upsertAll(pkg.quotes.map { it.toEntity(json) })
            db.bookmarkDao().upsertAll(pkg.bookmarks.map { it.toEntity(json) })
            db.backlinkDao().upsertAll(pkg.backlinks.map { it.toEntity() })
            restored += 1
        }
        restored
    }

    /**
     * Exports all `.papyrus` packages and position JSON files into one backup archive.
     */
    suspend fun exportBackupArchive(output: OutputStream): Int = withContext(Dispatchers.IO) {
        var count = 0
        ZipOutputStream(output.buffered()).use { zos ->
            packagesDir.listFiles()?.filter { it.extension == "papyrus" }?.forEach { file ->
                zos.putNextEntry(ZipEntry("packages/${file.name}"))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
                count += 1
            }
            positionsDir.listFiles()?.filter { it.extension == "json" }?.forEach { file ->
                zos.putNextEntry(ZipEntry("positions/${file.name}"))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        count
    }

    /**
     * Imports a full backup archive (or a single `.papyrus` package) and rebuilds Room.
     */
    suspend fun importBackupArchive(input: InputStream, db: PapyrusDatabase): Int = withContext(Dispatchers.IO) {
        val bytes = input.readBytes()
        var isArchive = false
        ZipInputStream(bytes.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.startsWith("packages/") && entry.name.endsWith(".papyrus")) {
                    isArchive = true
                    val rel = entry.name.removePrefix("packages/")
                    val outFile = safeChildFile(packagesDir, rel)
                    outFile.writeBytes(readEntryBytes(zis))
                } else if (entry.name.startsWith("positions/") && entry.name.endsWith(".json")) {
                    isArchive = true
                    val rel = entry.name.removePrefix("positions/")
                    val outFile = safeChildFile(positionsDir, rel)
                    outFile.writeBytes(readEntryBytes(zis))
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (!isArchive) {
            // Try as a single .papyrus package
            val pkg = readPackageFromStream(bytes.inputStream(), extractVoiceToDocId = null)
            if (pkg != null) {
                packageFileFor(pkg.manifest.document.id).writeBytes(bytes)
            }
        }
        rebuildDatabaseFromDisk(db)
    }

    private fun writeJsonEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun readEntryBytes(zis: ZipInputStream): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = zis.read(buf)
            if (n <= 0) break
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }
}

// Mapping helpers between Room entities and domain models
fun DocumentMetadata.toEntity(json: Json): DocumentEntity = DocumentEntity(
    id = id,
    title = title,
    author = author,
    type = type.name,
    uriOrPath = uriOrPath,
    contentHash = contentHash,
    wordCount = wordCount,
    pageCount = pageCount,
    coverPath = coverPath,
    bookshelfStatus = bookshelfStatus.name,
    collectionsJson = json.encodeToString(collections),
    tagsJson = json.encodeToString(tags),
    addedAt = addedAt,
    lastOpenedAt = lastOpenedAt,
    progress = progress,
    furthestProgress = furthestProgress
)

fun DocumentEntity.toModel(json: Json): DocumentMetadata = DocumentMetadata(
    id = id,
    title = title,
    author = author,
    type = runCatching { DocumentType.valueOf(type) }.getOrDefault(DocumentType.MD),
    uriOrPath = uriOrPath,
    contentHash = contentHash,
    wordCount = wordCount,
    pageCount = pageCount,
    coverPath = coverPath,
    bookshelfStatus = runCatching { com.papyrus.app.model.BookshelfStatus.valueOf(bookshelfStatus) }.getOrDefault(com.papyrus.app.model.BookshelfStatus.UNREAD),
    collections = runCatching { json.decodeFromString<List<String>>(collectionsJson) }.getOrDefault(emptyList()),
    tags = runCatching { json.decodeFromString<List<String>>(tagsJson) }.getOrDefault(emptyList()),
    addedAt = addedAt,
    lastOpenedAt = lastOpenedAt,
    progress = progress,
    furthestProgress = furthestProgress
)

fun AnnotationItem.toEntity(json: Json): AnnotationEntity = AnnotationEntity(
    id = id,
    docId = docId,
    author = author,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isShared = isShared,
    groupId = groupId,
    color = color.name,
    noteText = noteText,
    quotedText = anchor.quotedText,
    anchorJson = json.encodeToString(anchor),
    isUnplaced = isUnplaced,
    voiceNoteFileName = voiceNoteFileName,
    voiceDurationMs = voiceDurationMs,
    voiceSizeBytes = voiceSizeBytes,
    voiceDriveFileId = voiceDriveFileId,
    deleted = deleted
)

fun AnnotationEntity.toModel(json: Json): AnnotationItem = AnnotationItem(
    id = id,
    docId = docId,
    author = author,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isShared = isShared,
    groupId = groupId,
    color = runCatching { HighlightColor.valueOf(color) }.getOrDefault(HighlightColor.AMBER),
    noteText = noteText,
    anchor = json.decodeFromString(DocumentAnchor.serializer(), anchorJson),
    isUnplaced = isUnplaced,
    voiceNoteFileName = voiceNoteFileName,
    voiceDurationMs = voiceDurationMs,
    voiceSizeBytes = voiceSizeBytes,
    voiceDriveFileId = voiceDriveFileId,
    deleted = deleted
)

fun QuoteItem.toEntity(json: Json): QuoteEntity = QuoteEntity(
    id = id,
    docId = docId,
    docTitle = docTitle,
    docAuthor = docAuthor,
    author = author,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isShared = isShared,
    text = text,
    commentary = commentary,
    locationLabel = locationLabel,
    tagsJson = json.encodeToString(tags),
    category = category,
    anchorJson = json.encodeToString(anchor)
)

fun QuoteEntity.toModel(json: Json): QuoteItem = QuoteItem(
    id = id,
    docId = docId,
    docTitle = docTitle,
    docAuthor = docAuthor,
    author = author,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isShared = isShared,
    text = text,
    commentary = commentary,
    locationLabel = locationLabel,
    tags = runCatching { json.decodeFromString<List<String>>(tagsJson) }.getOrDefault(emptyList()),
    category = category,
    anchor = json.decodeFromString(DocumentAnchor.serializer(), anchorJson)
)

fun BookmarkItem.toEntity(json: Json): BookmarkEntity = BookmarkEntity(
    id = id,
    docId = docId,
    author = author,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isShared = isShared,
    label = label,
    anchorJson = json.encodeToString(anchor)
)

fun BookmarkEntity.toModel(json: Json): BookmarkItem = BookmarkItem(
    id = id,
    docId = docId,
    author = author,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isShared = isShared,
    label = label,
    anchor = json.decodeFromString(DocumentAnchor.serializer(), anchorJson)
)

fun BacklinkItem.toEntity(): BacklinkEntity = BacklinkEntity(
    id = id,
    sourceItemId = sourceItemId,
    sourceDocId = sourceDocId,
    targetItemId = targetItemId,
    targetDocId = targetDocId,
    label = label,
    createdAt = createdAt
)

fun BacklinkEntity.toModel(): BacklinkItem = BacklinkItem(
    id = id,
    sourceItemId = sourceItemId,
    sourceDocId = sourceDocId,
    targetItemId = targetItemId,
    targetDocId = targetDocId,
    label = label,
    createdAt = createdAt
)
