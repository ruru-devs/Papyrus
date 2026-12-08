package com.papyrus.app.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val type: String,
    val uriOrPath: String,
    val contentHash: String,
    val wordCount: Int,
    val pageCount: Int,
    val coverPath: String?,
    val bookshelfStatus: String,
    val collectionsJson: String,
    val tagsJson: String,
    val addedAt: Long,
    val lastOpenedAt: Long,
    val progress: Double,
    val furthestProgress: Double
)

@Entity(tableName = "annotations")
data class AnnotationEntity(
    @PrimaryKey val id: String,
    val docId: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isShared: Boolean,
    val groupId: String?,
    val color: String,
    val noteText: String,
    val quotedText: String,
    val anchorJson: String,
    val isUnplaced: Boolean,
    val voiceNoteFileName: String?,
    val voiceDurationMs: Long,
    val voiceSizeBytes: Long,
    val voiceDriveFileId: String?,
    val deleted: Boolean
)

@Fts4(contentEntity = AnnotationEntity::class)
@Entity(tableName = "annotations_fts")
data class AnnotationFtsEntity(
    @ColumnInfo(name = "noteText") val noteText: String,
    @ColumnInfo(name = "quotedText") val quotedText: String
)

@Entity(tableName = "quotes")
data class QuoteEntity(
    @PrimaryKey val id: String,
    val docId: String,
    val docTitle: String,
    val docAuthor: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isShared: Boolean,
    val text: String,
    val commentary: String,
    val locationLabel: String,
    val tagsJson: String,
    val category: String,
    val anchorJson: String
)

@Fts4(contentEntity = QuoteEntity::class)
@Entity(tableName = "quotes_fts")
data class QuoteFtsEntity(
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "commentary") val commentary: String,
    @ColumnInfo(name = "category") val category: String
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val docId: String,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isShared: Boolean,
    val label: String,
    val anchorJson: String
)

@Entity(tableName = "backlinks")
data class BacklinkEntity(
    @PrimaryKey val id: String,
    val sourceItemId: String,
    val sourceDocId: String,
    val targetItemId: String,
    val targetDocId: String,
    val label: String,
    val createdAt: Long
)

@Entity(tableName = "reading_sessions")
data class ReadingSessionEntity(
    @PrimaryKey val id: String,
    val docId: String,
    val startedAt: Long,
    val endedAt: Long,
    val activeMillis: Long,
    val pagesRead: Int,
    val wordsRead: Int
)

@Entity(tableName = "document_text_chunks")
data class DocumentTextChunkEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val docId: String,
    val chunkIndex: Int,
    val sectionTitle: String,
    val progression: Double,
    val text: String
)

@Fts4(contentEntity = DocumentTextChunkEntity::class)
@Entity(tableName = "document_text_fts")
data class DocumentTextFtsEntity(
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "sectionTitle") val sectionTitle: String
)

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey val groupId: String,
    val docId: String?,
    val title: String,
    val docHash: String,
    val docType: String,
    val admin: String,
    val joiningMode: String,
    val joinCode: String,
    val revision: Long,
    val lastSyncedRevision: Long = 0L,
    val membersJson: String,
    val updatedAt: Long
)

@Entity(tableName = "shared_items")
data class SharedItemEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val kind: String,
    val parentItemId: String?,
    val author: String,
    val createdAt: Long,
    val updatedAt: Long,
    val revision: Long,
    val deleted: Boolean,
    val text: String,
    val color: String,
    val anchorJson: String?,
    val voiceDriveFileId: String?,
    val voiceDurationMs: Long,
    val voiceSizeBytes: Long,
    val localVoicePath: String?
)

@Entity(tableName = "pending_sync_mutations")
data class PendingSyncMutationEntity(
    @PrimaryKey val mutationId: String,
    val groupId: String,
    val itemId: String,
    val op: String,
    val payloadJson: String,
    val voiceLocalPath: String?,
    val createdAt: Long,
    val retryCount: Int = 0, // Number of failed sync/upload attempts
    val lastError: String? = null, // Last server or network failure reason
    val previousItemJson: String? = null // Snapshot for rollback if server rejects mutation
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val messageId: String,
    val peerUsername: String,
    val fromUsername: String,
    val text: String,
    val quoteJson: String?,
    val sentAt: Long,
    val delivered: Boolean,
    val failed: Boolean,
    val errorText: String?
)

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY lastOpenedAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY lastOpenedAt DESC, addedAt DESC")
    suspend fun getAll(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getById(id: String): DocumentEntity?

    @Query("SELECT * FROM documents WHERE contentHash = :hash LIMIT 1")
    suspend fun getByHash(hash: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(doc: DocumentEntity)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE documents SET progress = :progress, furthestProgress = MAX(furthestProgress, :progress), lastOpenedAt = :now, bookshelfStatus = :status WHERE id = :id")
    suspend fun updateProgress(id: String, progress: Double, now: Long, status: String)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE docId = :docId AND deleted = 0 ORDER BY createdAt ASC")
    fun observeForDoc(docId: String): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE docId = :docId ORDER BY createdAt ASC")
    suspend fun getAllForDoc(docId: String): List<AnnotationEntity>

    @Query("SELECT * FROM annotations WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<AnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: AnnotationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AnnotationEntity>)

    @Query("SELECT a.* FROM annotations a JOIN annotations_fts fts ON a.rowid = fts.rowid WHERE annotations_fts MATCH :query AND a.deleted = 0")
    suspend fun searchFts(query: String): List<AnnotationEntity>

    @Query("DELETE FROM annotations WHERE docId = :docId")
    suspend fun deleteForDoc(docId: String)
}

@Dao
interface QuoteDao {
    @Query("SELECT * FROM quotes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE docId = :docId ORDER BY createdAt DESC")
    fun observeForDoc(docId: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE docId = :docId")
    suspend fun getForDoc(docId: String): List<QuoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: QuoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<QuoteEntity>)

    @Query("DELETE FROM quotes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT q.* FROM quotes q JOIN quotes_fts fts ON q.rowid = fts.rowid WHERE quotes_fts MATCH :query")
    suspend fun searchFts(query: String): List<QuoteEntity>
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE docId = :docId ORDER BY createdAt DESC")
    fun observeForDoc(docId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE docId = :docId")
    suspend fun getForDoc(docId: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BacklinkDao {
    @Query("SELECT * FROM backlinks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BacklinkEntity>>

    @Query("SELECT * FROM backlinks WHERE sourceItemId = :itemId OR targetItemId = :itemId")
    suspend fun getForItem(itemId: String): List<BacklinkEntity>

    @Query("SELECT * FROM backlinks WHERE sourceDocId = :docId")
    suspend fun getForSourceDoc(docId: String): List<BacklinkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BacklinkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<BacklinkEntity>)

    @Query("DELETE FROM backlinks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM reading_sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ReadingSessionEntity)
}

@Dao
interface DocumentSearchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<DocumentTextChunkEntity>)

    @Query("DELETE FROM document_text_chunks WHERE docId = :docId")
    suspend fun deleteForDoc(docId: String)

    @Query("SELECT c.* FROM document_text_chunks c JOIN document_text_fts fts ON c.rowId = fts.rowid WHERE document_text_fts MATCH :query LIMIT 60")
    suspend fun searchLibrary(query: String): List<DocumentTextChunkEntity>

    @Query("SELECT c.* FROM document_text_chunks c JOIN document_text_fts fts ON c.rowId = fts.rowid WHERE c.docId = :docId AND document_text_fts MATCH :query LIMIT 40")
    suspend fun searchDoc(docId: String, query: String): List<DocumentTextChunkEntity>
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups WHERE groupId = :groupId")
    suspend fun getById(groupId: String): GroupEntity?

    @Query("SELECT * FROM groups WHERE docId = :docId OR docHash = :docHash")
    fun observeForDoc(docId: String, docHash: String): Flow<List<GroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: GroupEntity)

    @Query("DELETE FROM groups WHERE groupId = :groupId")
    suspend fun deleteById(groupId: String)
}

@Dao
interface SharedItemDao {
    @Query("SELECT * FROM shared_items WHERE groupId = :groupId AND deleted = 0 ORDER BY createdAt ASC")
    fun observeForGroup(groupId: String): Flow<List<SharedItemEntity>>

    @Query("SELECT * FROM shared_items WHERE groupId = :groupId AND deleted = 0")
    suspend fun getActiveForGroup(groupId: String): List<SharedItemEntity>

    @Query("SELECT * FROM shared_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SharedItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<SharedItemEntity>)

    @Query("DELETE FROM shared_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE shared_items SET localVoicePath = :localPath WHERE id = :itemId")
    suspend fun setLocalVoicePath(itemId: String, localPath: String?)

    @Query("DELETE FROM shared_items WHERE groupId = :groupId")
    suspend fun deleteForGroup(groupId: String)
}

@Dao
interface PendingSyncDao {
    @Query("SELECT * FROM pending_sync_mutations ORDER BY createdAt ASC")
    suspend fun getAll(): List<PendingSyncMutationEntity>

    @Query("SELECT * FROM pending_sync_mutations WHERE lastError IS NOT NULL ORDER BY createdAt DESC")
    fun observeFailed(): Flow<List<PendingSyncMutationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: PendingSyncMutationEntity)

    @Query("DELETE FROM pending_sync_mutations WHERE mutationId = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE peerUsername = :peer ORDER BY sentAt ASC")
    fun observeConversation(peer: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE failed = 1 OR delivered = 0")
    suspend fun getUnsent(): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(msg: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(msgs: List<ChatMessageEntity>)

    @Query("UPDATE chat_messages SET delivered = 1, failed = 0, errorText = NULL WHERE messageId = :id")
    suspend fun markDelivered(id: String)

    @Query("UPDATE chat_messages SET failed = 1, errorText = :error WHERE messageId = :id")
    suspend fun markFailed(id: String, error: String)
}

@Database(
    entities = [
        DocumentEntity::class,
        AnnotationEntity::class,
        AnnotationFtsEntity::class,
        QuoteEntity::class,
        QuoteFtsEntity::class,
        BookmarkEntity::class,
        BacklinkEntity::class,
        ReadingSessionEntity::class,
        DocumentTextChunkEntity::class,
        DocumentTextFtsEntity::class,
        GroupEntity::class,
        SharedItemEntity::class,
        PendingSyncMutationEntity::class,
        ChatMessageEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class PapyrusDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun quoteDao(): QuoteDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun backlinkDao(): BacklinkDao
    abstract fun sessionDao(): SessionDao
    abstract fun documentSearchDao(): DocumentSearchDao
    abstract fun groupDao(): GroupDao
    abstract fun sharedItemDao(): SharedItemDao
    abstract fun pendingSyncDao(): PendingSyncDao
    abstract fun chatDao(): ChatDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE groups ADD COLUMN lastSyncedRevision INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pending_sync_mutations ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pending_sync_mutations ADD COLUMN lastError TEXT")
                db.execSQL("ALTER TABLE pending_sync_mutations ADD COLUMN previousItemJson TEXT")
            }
        }

        fun build(context: Context): PapyrusDatabase =
            Room.databaseBuilder(context, PapyrusDatabase::class.java, "papyrus.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
