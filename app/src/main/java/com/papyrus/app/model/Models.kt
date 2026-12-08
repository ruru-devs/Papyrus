package com.papyrus.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class DocumentType {
    EPUB, PDF, MD
}

@Serializable
enum class ThemePreset {
    PAPER_WHITE, SEPIA, AMOLED, CUSTOM
}

@Serializable
enum class HighlightColor(val label: String, val argb: Long) {
    AMBER("Amber", 0x66F59E0B),
    SAGE("Sage", 0x6610B981),
    SKY("Sky", 0x663B82F6),
    ROSE("Rose", 0x66F43F5E),
    LAVENDER("Lavender", 0x668B5CF6)
}

@Serializable
enum class ReadingMode {
    SCROLL, PAGINATED
}

@Serializable
enum class PdfFitMode {
    FIT_WIDTH, FIT_PAGE
}

@Serializable
enum class PdfColorFilter {
    NONE, SEPIA, INVERT_AMOLED, LOW_CONTRAST
}

@Serializable
enum class TextAlignment {
    LEFT, JUSTIFY
}

@Serializable
enum class BookshelfStatus {
    UNREAD, CURRENTLY_READING, COMPLETED
}

@Serializable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

@Serializable
data class DocumentAnchor(
    val docType: DocumentType,
    // EPUB
    val epubLocatorJson: String? = null,
    val epubHref: String? = null,
    val epubProgression: Double? = null,
    // PDF
    val pdfPage: Int? = null,
    val pdfRects: List<NormalizedRect> = emptyList(),
    // Markdown
    val mdHeadingPath: String? = null,
    val mdStartOffset: Int? = null,
    val mdEndOffset: Int? = null,
    // Universal quote-context fallback
    val quotedText: String = "",
    val prefixContext: String = "",
    val suffixContext: String = "",
    // Overall normalized progression [0.0..1.0] for spoiler checks
    val progression: Double = 0.0
)

@Serializable
data class DocumentMetadata(
    val id: String,
    val title: String,
    val author: String = "",
    val type: DocumentType,
    val uriOrPath: String,
    val contentHash: String,
    val wordCount: Int = 0,
    val pageCount: Int = 0,
    val coverPath: String? = null,
    val bookshelfStatus: BookshelfStatus = BookshelfStatus.UNREAD,
    val collections: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val addedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = 0L,
    val progress: Double = 0.0,
    val furthestProgress: Double = 0.0
)

@Serializable
data class ReadingPosition(
    val docId: String,
    val epubLocatorJson: String? = null,
    val pdfPage: Int = 0,
    val pdfZoom: Float = 1f,
    val mdScrollOffset: Int = 0,
    val mdCharOffset: Int = 0,
    val progress: Double = 0.0,
    val furthestProgress: Double = 0.0,
    val progressLabel: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class AnnotationItem(
    val id: String,
    val docId: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isShared: Boolean = false,
    val groupId: String? = null,
    val color: HighlightColor = HighlightColor.AMBER,
    val noteText: String = "",
    val anchor: DocumentAnchor,
    val isUnplaced: Boolean = false,
    val voiceNoteFileName: String? = null,
    val voiceDurationMs: Long = 0L,
    val voiceSizeBytes: Long = 0L,
    val voiceDriveFileId: String? = null,
    val deleted: Boolean = false
)

@Serializable
data class QuoteItem(
    val id: String,
    val docId: String,
    val docTitle: String,
    val docAuthor: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isShared: Boolean = false,
    val text: String,
    val commentary: String = "",
    val locationLabel: String = "",
    val tags: List<String> = emptyList(),
    val category: String = "",
    val anchor: DocumentAnchor
)

@Serializable
data class BookmarkItem(
    val id: String,
    val docId: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isShared: Boolean = false,
    val label: String = "",
    val anchor: DocumentAnchor
)

@Serializable
data class BacklinkItem(
    val id: String,
    val sourceItemId: String,
    val sourceDocId: String,
    val targetItemId: String,
    val targetDocId: String,
    val label: String = "",
    val createdAt: Long
)

@Serializable
data class ReaderPreferences(
    val themePreset: ThemePreset = ThemePreset.AMOLED,
    val customBackgroundHex: Long = 0xFF121212,
    val customTextHex: Long = 0xFFE5E7EB,
    val readingMode: ReadingMode = ReadingMode.PAGINATED,
    val fontFamily: String = "serif",
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.45f,
    val paragraphSpacingDp: Float = 12f,
    val marginHorizontalDp: Float = 20f,
    val alignment: TextAlignment = TextAlignment.LEFT,
    val pdfFitMode: PdfFitMode = PdfFitMode.FIT_WIDTH,
    val pdfMarginCrop: Float = 0f,
    val pdfColorFilter: PdfColorFilter = PdfColorFilter.NONE
)

@Serializable
data class SharedComment(
    val id: String,
    val parentItemId: String,
    val author: String,
    val text: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false
)

@Serializable
data class GroupMemberInfo(
    val username: String,
    val joinedAt: Long = 0L,
    val progress: Double = 0.0,
    val furthestPosition: Double = 0.0,
    val progressLabel: String = "",
    val updatedAt: Long = 0L
)

@Serializable
data class GroupInfo(
    val groupId: String,
    val title: String,
    val docHash: String,
    val docType: String,
    val admin: String,
    val joiningMode: String = "admin_invites",
    val joinCode: String = "",
    val revision: Long = 1L,
    val members: List<GroupMemberInfo> = emptyList(),
    val updatedAt: Long = 0L
)

@Serializable
data class SharedGroupItem(
    val id: String,
    val kind: String = "note", // note | comment | quote | voice
    val parentItemId: String? = null,
    val author: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val revision: Long = 0L,
    val deleted: Boolean = false,
    val deletedAt: Long = 0L,
    val text: String = "",
    val color: String = "AMBER",
    val anchor: DocumentAnchor? = null,
    val voiceDriveFileId: String? = null,
    val voiceDurationMs: Long = 0L,
    val voiceSizeBytes: Long = 0L
)

@Serializable
data class FriendInfo(
    val username: String,
    val avatarBase64: String = ""
)

@Serializable
data class ChatMessage(
    val messageId: String,
    val peerUsername: String,
    val fromUsername: String,
    val text: String,
    val quoteJson: String? = null,
    val sentAt: Long,
    val delivered: Boolean = false,
    val failed: Boolean = false,
    val errorText: String? = null
)

@Serializable
data class ReadingSessionRecord(
    val id: String,
    val docId: String,
    val startedAt: Long,
    val endedAt: Long,
    val activeMillis: Long,
    val pagesRead: Int = 0,
    val wordsRead: Int = 0
)
