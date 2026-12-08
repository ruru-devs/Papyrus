package com.papyrus.desktop

import kotlinx.serialization.Serializable

@Serializable
enum class DocumentType { EPUB, PDF, MD }

@Serializable
enum class BookshelfStatus { UNREAD, CURRENTLY_READING, COMPLETED }

@Serializable
enum class ThemePreset { PAPER_WHITE, SEPIA, AMOLED, CUSTOM }

@Serializable
enum class HighlightColor(val hex: Long, val label: String) {
    AMBER(0x55F59E0B, "Amber"),
    SAGE(0x5510B981, "Sage"),
    SKY(0x553B82F6, "Sky"),
    ROSE(0x55F43F5E, "Rose"),
    LAVENDER(0x558B5CF6, "Lavender")
}

@Serializable
data class DocumentMetadata(
    val id: String,
    val title: String,
    val author: String = "",
    val type: DocumentType,
    val sourcePath: String,
    val contentHash: String,
    val wordCount: Int = 0,
    val pageCount: Int = 0,
    val progress: Double = 0.0,
    val lastPdfPage: Int = 0,
    val lastScrollOffset: Int = 0,
    val lastChapterIndex: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = 0L,
    val bookshelfStatus: BookshelfStatus = BookshelfStatus.UNREAD,
    val collections: List<String> = emptyList(),
    val tags: List<String> = emptyList()
)

@Serializable
data class AnnotationItem(
    val id: String,
    val docId: String,
    val quotedText: String,
    val note: String = "",
    val color: HighlightColor = HighlightColor.AMBER,
    val pageIndex: Int = 0,
    val chapterIndex: Int = 0,
    val progression: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class QuoteItem(
    val id: String,
    val docId: String,
    val docTitle: String,
    val docAuthor: String = "",
    val text: String,
    val commentary: String = "",
    val locationLabel: String = "",
    val tags: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class BookmarkItem(
    val id: String,
    val docId: String,
    val label: String,
    val pageIndex: Int = 0,
    val chapterIndex: Int = 0,
    val progression: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class ReaderPreferences(
    val themePreset: ThemePreset = ThemePreset.AMOLED,
    val fontFamily: String = "serif",
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.45f,
    val pdfInvertDark: Boolean = true,
    val pdfZoom: Float = 1.0f
)

@Serializable
data class AuthSession(
    val token: String = "",
    val username: String = "",
    val role: String = "user",
    val avatarBase64: String = ""
) {
    val isSignedIn: Boolean get() = token.isNotBlank() && username.isNotBlank()
}

@Serializable
data class DesktopSettings(
    val prefs: ReaderPreferences = ReaderPreferences(),
    val auth: AuthSession = AuthSession(),
    val lastOpenedDocId: String? = null
)

@Serializable
data class CompanionBundle(
    val docId: String,
    val annotations: List<AnnotationItem> = emptyList(),
    val quotes: List<QuoteItem> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList()
)

@Serializable
data class DictionaryEntry(
    val word: String,
    val partOfSpeech: String,
    val definition: String
)

@Serializable
data class ApiResponse(
    val ok: Boolean = false,
    val errorCode: String? = null,
    val message: String? = null,
    val data: kotlinx.serialization.json.JsonObject? = null
)

@Serializable
data class GroupSummary(
    val groupId: String,
    val title: String,
    val docHash: String = "",
    val docType: String = "",
    val admin: String = "",
    val joiningMode: String = "admin_invites",
    val joinCode: String = "",
    val revision: Long = 0L,
    val members: List<String> = emptyList()
)

@Serializable
data class SharedGroupNote(
    val id: String,
    val kind: String = "note",
    val author: String = "",
    val text: String = "",
    val quotedText: String = "",
    val updatedAt: Long = 0L
)
