package com.papyrus.app.data.library

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.papyrus.app.data.companion.CompanionPackageManager
import com.papyrus.app.data.companion.toEntity
import com.papyrus.app.data.companion.toModel
import com.papyrus.app.data.db.DocumentEntity
import com.papyrus.app.data.db.DocumentTextChunkEntity
import com.papyrus.app.data.db.PapyrusDatabase
import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.engine.epub.ReadiumEngine
import com.papyrus.app.engine.markdown.MarkdownEngine
import com.papyrus.app.engine.pdf.PdfEngine
import com.papyrus.app.model.BookshelfStatus
import com.papyrus.app.model.DocumentMetadata
import com.papyrus.app.model.DocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

sealed interface ImportOutcome {
    data class Imported(val document: DocumentMetadata) : ImportOutcome
    data class DuplicateDetected(val existing: DocumentMetadata) : ImportOutcome
    data class MovedPathUpdated(val document: DocumentMetadata) : ImportOutcome
    data class ChangedFileNeedsConfirmation(
        val candidateExisting: DocumentMetadata,
        val newUri: String,
        val newHash: String,
        val displayName: String
    ) : ImportOutcome
    data class Unsupported(val reason: String) : ImportOutcome
}

class LibraryImporter(
    private val context: Context,
    private val db: PapyrusDatabase,
    private val companionManager: CompanionPackageManager,
    private val readiumEngine: ReadiumEngine
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val localDocsDir: File
        get() = File(context.filesDir, "papyrus_source_cache").apply { mkdirs() }

    private val coversDir: File
        get() = File(context.filesDir, "papyrus_covers").apply { mkdirs() }

    fun localCachedFileFor(docId: String, type: DocumentType): File =
        File(localDocsDir, "$docId.${type.name.lowercase()}")

    suspend fun ensureCachedFile(doc: DocumentMetadata): File = withContext(Dispatchers.IO) {
        val cached = localCachedFileFor(doc.id, doc.type)
        if (!cached.exists() && doc.uriOrPath.isNotBlank()) {
            runCatching {
                val uri = Uri.parse(doc.uriOrPath)
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    cached.writeBytes(inp.readBytes())
                }
            }
        }
        cached
    }

    suspend fun removeDocument(docId: String) = withContext(Dispatchers.IO) {
        val existing = db.documentDao().getById(docId)
        db.documentDao().deleteById(docId)
        db.documentSearchDao().deleteForDoc(docId)
        db.annotationDao().deleteForDoc(docId)
        if (existing != null) {
            runCatching { localCachedFileFor(docId, DocumentType.valueOf(existing.type)).delete() }
            existing.coverPath?.let { runCatching { File(it).delete() } }
        }
        companionManager.deleteDocumentArtifacts(docId)
    }

    suspend fun importUri(uri: Uri): ImportOutcome = withContext(Dispatchers.IO) {
        val name = resolveDisplayName(uri) ?: uri.lastPathSegment ?: "document"
        val ext = name.substringAfterLast('.', "").lowercase()
        val type = when (ext) {
            "epub" -> DocumentType.EPUB
            "pdf" -> DocumentType.PDF
            "md", "markdown", "txt" -> DocumentType.MD
            else -> return@withContext ImportOutcome.Unsupported("Unsupported file type: .$ext")
        }

        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext ImportOutcome.Unsupported("Unable to read file.")
        val hash = Anchoring.sha256Hex(bytes)

        // Check duplicate or moved document by content hash
        val existingByHash = db.documentDao().getByHash(hash)
        if (existingByHash != null) {
            val cachedFile = localCachedFileFor(existingByHash.id, type)
            if (!cachedFile.exists()) {
                cachedFile.writeBytes(bytes)
            }
            val uriStr = uri.toString()
            if (existingByHash.uriOrPath == uriStr) {
                return@withContext ImportOutcome.DuplicateDetected(existingByHash.toModel(json))
            } else {
                val updated = existingByHash.copy(uriOrPath = uriStr)
                db.documentDao().upsert(updated)
                companionManager.syncDocumentPackage(db, updated.id)
                return@withContext ImportOutcome.MovedPathUpdated(updated.toModel(json))
            }
        }

        // Check if a file with the same filename/title changed content
        val titleGuess = name.substringBeforeLast('.')
        val existingSameName = db.documentDao().getAll().firstOrNull {
            it.type == type.name && (it.title.equals(titleGuess, ignoreCase = true) || it.uriOrPath.endsWith(name))
        }
        if (existingSameName != null) {
            return@withContext ImportOutcome.ChangedFileNeedsConfirmation(
                candidateExisting = existingSameName.toModel(json),
                newUri = uri.toString(),
                newHash = hash,
                displayName = name
            )
        }

        val docId = "doc_" + UUID.randomUUID().toString().replace("-", "").take(16)
        val cachedFile = localCachedFileFor(docId, type)
        cachedFile.writeBytes(bytes)

        val meta = extractAndIndexDocument(
            docId = docId,
            type = type,
            cachedFile = cachedFile,
            originalUri = uri.toString(),
            contentHash = hash,
            fallbackTitle = titleGuess
        )
        ImportOutcome.Imported(meta)
    }

    suspend fun linkChangedDocumentToExisting(
        existingDocId: String,
        newUri: Uri
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val existing = db.documentDao().getById(existingDocId)
            ?: return@withContext importUri(newUri)
        val type = DocumentType.valueOf(existing.type)
        val bytes = context.contentResolver.openInputStream(newUri)?.use { it.readBytes() }
            ?: return@withContext ImportOutcome.Unsupported("Unable to read updated file.")
        val newHash = Anchoring.sha256Hex(bytes)
        val cachedFile = localCachedFileFor(existingDocId, type)
        cachedFile.writeBytes(bytes)

        val updatedMeta = extractAndIndexDocument(
            docId = existingDocId,
            type = type,
            cachedFile = cachedFile,
            originalUri = newUri.toString(),
            contentHash = newHash,
            fallbackTitle = existing.title,
            preserveExisting = existing.toModel(json)
        )
        // Re-verify existing annotations against new text
        recheckAnnotationsAfterUpdate(existingDocId, type, cachedFile)
        ImportOutcome.MovedPathUpdated(updatedMeta)
    }

    suspend fun scanFolderTree(treeUri: Uri): List<ImportOutcome> = withContext(Dispatchers.IO) {
        val outcomes = mutableListOf<ImportOutcome>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<String>()
        queue.add(rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        while (queue.isNotEmpty()) {
            val dirDocId = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        queue.add(childId)
                    } else {
                        val lower = name.lowercase()
                        if (lower.endsWith(".epub") || lower.endsWith(".pdf") || lower.endsWith(".md")) {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            outcomes.add(importUri(fileUri))
                        }
                    }
                }
            }
        }
        outcomes
    }

    private suspend fun extractAndIndexDocument(
        docId: String,
        type: DocumentType,
        cachedFile: File,
        originalUri: String,
        contentHash: String,
        fallbackTitle: String,
        preserveExisting: DocumentMetadata? = null
    ): DocumentMetadata {
        var title = fallbackTitle
        var author = preserveExisting?.author.orEmpty()
        var wordCount = 0
        var pageCount = 0
        var coverPath: String? = preserveExisting?.coverPath
        val chunks = mutableListOf<DocumentTextChunkEntity>()

        when (type) {
            DocumentType.EPUB -> {
                val info = readiumEngine.extractMetadataAndChunks(cachedFile).getOrNull()
                if (info != null) {
                    title = info.title
                    author = info.author
                    wordCount = info.wordCount
                    if (info.coverBitmap != null) {
                        val coverFile = File(coversDir, "$docId.jpg")
                        coverFile.outputStream().use { info.coverBitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                        coverPath = coverFile.absolutePath
                    }
                    info.textChunks.forEachIndexed { idx, c ->
                        if (c.text.isNotBlank()) {
                            chunks.add(
                                DocumentTextChunkEntity(
                                    docId = docId,
                                    chunkIndex = idx,
                                    sectionTitle = c.sectionTitle,
                                    progression = c.progression,
                                    text = c.text
                                )
                            )
                        }
                    }
                }
            }
            DocumentType.PDF -> {
                pageCount = runCatching { PdfEngine.getPageCount(cachedFile) }.getOrDefault(0)
                val (fullText, words) = runCatching { PdfEngine.extractAllText(cachedFile) }.getOrDefault("" to 0)
                wordCount = words
                val pageChunks = fullText.chunked(2400)
                pageChunks.forEachIndexed { idx, txt ->
                    chunks.add(
                        DocumentTextChunkEntity(
                            docId = docId,
                            chunkIndex = idx,
                            sectionTitle = "Section ${idx + 1}",
                            progression = idx.toDouble() / pageChunks.size.coerceAtLeast(1),
                            text = txt
                        )
                    )
                }
            }
            DocumentType.MD -> {
                val raw = cachedFile.readText()
                val parsed = MarkdownEngine.parse(raw)
                val firstH1 = parsed.headings.firstOrNull { it.level == 1 }?.title
                if (!firstH1.isNullOrBlank()) title = firstH1
                wordCount = parsed.wordCount
                val textChunks = parsed.plainText.chunked(2400)
                textChunks.forEachIndexed { idx, txt ->
                    chunks.add(
                        DocumentTextChunkEntity(
                            docId = docId,
                            chunkIndex = idx,
                            sectionTitle = parsed.headings.firstOrNull()?.title ?: title,
                            progression = idx.toDouble() / textChunks.size.coerceAtLeast(1),
                            text = txt
                        )
                    )
                }
            }
        }

        val meta = DocumentMetadata(
            id = docId,
            title = title,
            author = author,
            type = type,
            uriOrPath = originalUri,
            contentHash = contentHash,
            wordCount = wordCount,
            pageCount = pageCount,
            coverPath = coverPath,
            bookshelfStatus = preserveExisting?.bookshelfStatus ?: BookshelfStatus.UNREAD,
            collections = preserveExisting?.collections ?: emptyList(),
            tags = preserveExisting?.tags ?: emptyList(),
            addedAt = preserveExisting?.addedAt ?: System.currentTimeMillis(),
            lastOpenedAt = preserveExisting?.lastOpenedAt ?: 0L,
            progress = preserveExisting?.progress ?: 0.0,
            furthestProgress = preserveExisting?.furthestProgress ?: 0.0
        )

        db.documentDao().upsert(meta.toEntity(json))
        db.documentSearchDao().deleteForDoc(docId)
        if (chunks.isNotEmpty()) db.documentSearchDao().insertChunks(chunks)
        companionManager.syncDocumentPackage(db, docId)
        return meta
    }

    private suspend fun recheckAnnotationsAfterUpdate(docId: String, type: DocumentType, cachedFile: File) {
        val anns = db.annotationDao().getAllForDoc(docId)
        if (anns.isEmpty()) return
        val fullText = when (type) {
            DocumentType.MD -> MarkdownEngine.parse(cachedFile.readText()).plainText
            DocumentType.PDF -> runCatching { PdfEngine.extractAllText(cachedFile).first }.getOrDefault("")
            DocumentType.EPUB -> readiumEngine.extractMetadataAndChunks(cachedFile).getOrNull()
                ?.textChunks?.joinToString(" ") { it.text }.orEmpty()
        }
        val updated = anns.map { entity ->
            val anchor = json.decodeFromString(com.papyrus.app.model.DocumentAnchor.serializer(), entity.anchorJson)
            val resolved = Anchoring.resolveTextRange(fullText, anchor)
            entity.copy(isUnplaced = resolved == null)
        }
        db.annotationDao().upsertAll(updated)
        companionManager.syncDocumentPackage(db, docId)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return null
    }
}
