package com.studysnap.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.ColumnInfo
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val code: String,
    val description: String,
    val icon: String,
    val color: Long
)

@Entity(
    tableName = "chapters",
    foreignKeys = [ForeignKey(
        entity = SubjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["subjectId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("subjectId")]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val name: String,
    val number: Int,
    val icon: String,
    val description: String,
    val summary: String,
    val notes: String,
    val summaryViewed: Boolean,
    val quizCompleted: Boolean,
    val lastStudiedAt: Long,
    @ColumnInfo(defaultValue = "''") val noteTitle: String = "",
    @ColumnInfo(defaultValue = "0") val noteUpdatedAt: Long = 0L
)

@Entity(
    tableName = "note_versions",
    foreignKeys = [ForeignKey(
        entity = ChapterEntity::class,
        parentColumns = ["id"],
        childColumns = ["chapterId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("chapterId"), Index("createdAt")]
)
data class NoteVersionEntity(
    @PrimaryKey val id: String,
    val chapterId: String,
    val title: String,
    val content: String,
    val createdAt: Long,
    val triggerSource: String
)

@Entity(
    tableName = "materials",
    foreignKeys = [ForeignKey(
        entity = ChapterEntity::class,
        parentColumns = ["id"],
        childColumns = ["chapterId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("chapterId")]
)
data class MaterialEntity(
    @PrimaryKey val id: String,
    val chapterId: String,
    val name: String,
    val detail: String,
    val uri: String,
    val mime: String,
    val description: String,
    @ColumnInfo(defaultValue = "''") val cloudPath: String = ""
)

@Entity(
    tableName = "quiz_attempts",
    foreignKeys = [ForeignKey(
        entity = ChapterEntity::class,
        parentColumns = ["id"],
        childColumns = ["chapterId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("chapterId")]
)
data class QuizAttemptEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val chapterId: String,
    val score: Int,
    val total: Int,
    val completedAt: Long
)

data class StoredSubject(
    val id: String,
    val name: String,
    val code: String,
    val description: String,
    val icon: String,
    val color: Long
)

data class StoredChapter(
    val id: String,
    val subjectId: String,
    val name: String,
    val number: Int,
    val icon: String,
    val description: String,
    val summary: String,
    val notes: String,
    val summaryViewed: Boolean,
    val quizCompleted: Boolean,
    val lastStudiedAt: Long,
    val noteTitle: String = "",
    val noteUpdatedAt: Long = 0L
)

data class StoredMaterial(
    val id: String,
    val chapterId: String,
    val name: String,
    val detail: String,
    val uri: String,
    val mime: String,
    val description: String,
    val cloudPath: String = ""
)

data class QuizAttempt(
    val id: String,
    val subjectId: String,
    val chapterId: String,
    val score: Int,
    val total: Int,
    val completedAt: Long
)

data class StudySnapshot(
    val subjects: List<StoredSubject>,
    val chapters: List<StoredChapter>,
    val materials: List<StoredMaterial>,
    val quizAttempts: List<QuizAttempt>
)

@Entity(
    tableName = "pdf_highlights",
    indices = [Index("documentId"), Index("pageNumber")]
)
data class PdfHighlightEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val pageNumber: Int,
    val selectedText: String,
    val colorHex: String,
    val rectsJson: String,
    val createdAt: Long
)

@Entity(
    tableName = "pdf_annotations",
    indices = [Index("highlightId"), Index("documentId")]
)
data class PdfAnnotationEntity(
    @PrimaryKey val id: String,
    val highlightId: String,
    val documentId: String,
    val pageNumber: Int,
    val note: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "chat_conversations",
    indices = [Index("userId"), Index("chapterId")]
)
data class ChatConversationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val subjectId: String,
    val chapterId: String,
    val subjectName: String,
    val chapterName: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val mode: String = "tutor"
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [ForeignKey(
        entity = ChatConversationEntity::class,
        parentColumns = ["id"],
        childColumns = ["conversationId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("conversationId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val isUser: Boolean,
    val text: String,
    val citationsJson: String = "[]",
    val isRagAnswer: Boolean = false,
    val createdAt: Long
)

@Dao
interface StudyDao {
    @Query("SELECT * FROM subjects ORDER BY rowid")
    suspend fun subjects(): List<SubjectEntity>

    @Query("SELECT * FROM chapters ORDER BY subjectId, number")
    suspend fun chapters(): List<ChapterEntity>

    @Query("SELECT * FROM materials ORDER BY rowid")
    suspend fun materials(): List<MaterialEntity>

    @Query("SELECT * FROM quiz_attempts ORDER BY completedAt DESC")
    suspend fun quizAttempts(): List<QuizAttemptEntity>

    @Query("SELECT * FROM note_versions WHERE chapterId = :chapterId ORDER BY createdAt DESC")
    suspend fun noteVersions(chapterId: String): List<NoteVersionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNoteVersion(version: NoteVersionEntity)

    @Query("DELETE FROM note_versions WHERE id = :id")
    suspend fun deleteNoteVersion(id: String)

    @Query("DELETE FROM note_versions WHERE chapterId = :chapterId")
    suspend fun clearNoteVersionsForChapter(chapterId: String)

    @Query("SELECT * FROM pdf_highlights WHERE documentId = :documentId ORDER BY pageNumber ASC, createdAt ASC")
    suspend fun pdfHighlights(documentId: String): List<PdfHighlightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPdfHighlight(highlight: PdfHighlightEntity)

    @Query("DELETE FROM pdf_highlights WHERE id = :id")
    suspend fun deletePdfHighlight(id: String)

    @Query("SELECT * FROM pdf_annotations WHERE documentId = :documentId ORDER BY pageNumber ASC, createdAt ASC")
    suspend fun pdfAnnotations(documentId: String): List<PdfAnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPdfAnnotation(annotation: PdfAnnotationEntity)

    @Query("DELETE FROM pdf_annotations WHERE id = :id")
    suspend fun deletePdfAnnotation(id: String)

    @Query("SELECT * FROM chat_conversations WHERE userId = :userId ORDER BY updatedAt DESC")
    suspend fun chatConversations(userId: String): List<ChatConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatConversation(conversation: ChatConversationEntity)

    @Query("UPDATE chat_conversations SET title = :newTitle, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameChatConversation(id: String, newTitle: String, updatedAt: Long)

    @Query("DELETE FROM chat_conversations WHERE id = :id")
    suspend fun deleteChatConversation(id: String)

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    suspend fun chatMessages(conversationId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessages(messages: List<ChatMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubjects(items: List<SubjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(items: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMaterials(items: List<MaterialEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuizAttempts(items: List<QuizAttemptEntity>)

    @Query("DELETE FROM quiz_attempts")
    suspend fun clearQuizAttempts()

    @Query("DELETE FROM materials")
    suspend fun clearMaterials()

    @Query("DELETE FROM chapters")
    suspend fun clearChapters()

    @Query("DELETE FROM subjects")
    suspend fun clearSubjects()

    @Transaction
    suspend fun replace(snapshot: StudySnapshot) {
        clearQuizAttempts()
        clearMaterials()
        clearChapters()
        clearSubjects()
        if (snapshot.subjects.isNotEmpty()) insertSubjects(snapshot.subjects.map {
            SubjectEntity(it.id, it.name, it.code, it.description, it.icon, it.color)
        })
        if (snapshot.chapters.isNotEmpty()) insertChapters(snapshot.chapters.map {
            ChapterEntity(it.id, it.subjectId, it.name, it.number, it.icon, it.description,
                it.summary, it.notes, it.summaryViewed, it.quizCompleted, it.lastStudiedAt,
                it.noteTitle, it.noteUpdatedAt)
        })
        if (snapshot.materials.isNotEmpty()) insertMaterials(snapshot.materials.map {
            MaterialEntity(it.id, it.chapterId, it.name, it.detail, it.uri, it.mime, it.description, it.cloudPath)
        })
        if (snapshot.quizAttempts.isNotEmpty()) insertQuizAttempts(snapshot.quizAttempts.map {
            QuizAttemptEntity(it.id, it.subjectId, it.chapterId, it.score, it.total, it.completedAt)
        })
    }
}

@Database(
    entities = [
        SubjectEntity::class,
        ChapterEntity::class,
        MaterialEntity::class,
        QuizAttemptEntity::class,
        NoteVersionEntity::class,
        PdfHighlightEntity::class,
        PdfAnnotationEntity::class,
        ChatConversationEntity::class,
        ChatMessageEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao

    companion object {
        private val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE materials ADD COLUMN cloudPath TEXT NOT NULL DEFAULT ''")
            }
        }
        private val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chapters ADD COLUMN noteTitle TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE chapters ADD COLUMN noteUpdatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS note_versions (
                        id TEXT PRIMARY KEY NOT NULL,
                        chapterId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        content TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        triggerSource TEXT NOT NULL,
                        FOREIGN KEY(chapterId) REFERENCES chapters(id) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_note_versions_chapterId ON note_versions(chapterId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_note_versions_createdAt ON note_versions(createdAt)")
            }
        }
        private val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS pdf_highlights (
                        id TEXT PRIMARY KEY NOT NULL,
                        documentId TEXT NOT NULL,
                        pageNumber INTEGER NOT NULL,
                        selectedText TEXT NOT NULL,
                        colorHex TEXT NOT NULL,
                        rectsJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pdf_highlights_documentId ON pdf_highlights(documentId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pdf_highlights_pageNumber ON pdf_highlights(pageNumber)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS pdf_annotations (
                        id TEXT PRIMARY KEY NOT NULL,
                        highlightId TEXT NOT NULL,
                        documentId TEXT NOT NULL,
                        pageNumber INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pdf_annotations_highlightId ON pdf_annotations(highlightId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pdf_annotations_documentId ON pdf_annotations(documentId)")
            }
        }
        private val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS chat_conversations (
                        id TEXT PRIMARY KEY NOT NULL,
                        userId TEXT NOT NULL,
                        subjectId TEXT NOT NULL,
                        chapterId TEXT NOT NULL,
                        subjectName TEXT NOT NULL DEFAULT '',
                        chapterName TEXT NOT NULL DEFAULT '',
                        title TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        mode TEXT NOT NULL DEFAULT 'tutor'
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_chat_conversations_userId ON chat_conversations(userId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_chat_conversations_chapterId ON chat_conversations(chapterId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS chat_messages (
                        id TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT NOT NULL,
                        isUser INTEGER NOT NULL,
                        text TEXT NOT NULL,
                        citationsJson TEXT NOT NULL DEFAULT '[]',
                        isRagAnswer INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL,
                        FOREIGN KEY(conversationId) REFERENCES chat_conversations(id) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_conversationId ON chat_messages(conversationId)")
            }
        }
        private val instances = mutableMapOf<String, StudyDatabase>()

        fun get(context: Context, suffix: String = ""): StudyDatabase = synchronized(this) {
            instances.getOrPut(suffix) {
                Room.databaseBuilder(context.applicationContext, StudyDatabase::class.java,
                    "studysnap$suffix.db").addMigrations(migration1To2, migration2To3, migration3To4, migration4To5).build()
            }
        }
    }
}

class StudyRepository(context: Context, suffix: String = "") {
    private val db = StudyDatabase.get(context, suffix)
    private val dao = db.studyDao()

    /** Account deletion: nothing may carry over to the next account on this phone. */
    suspend fun clearAll() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }

    suspend fun load(): StudySnapshot = StudySnapshot(
        subjects = dao.subjects().map { StoredSubject(it.id, it.name, it.code, it.description, it.icon, it.color) },
        chapters = dao.chapters().map { StoredChapter(it.id, it.subjectId, it.name, it.number, it.icon,
            it.description, it.summary, it.notes, it.summaryViewed, it.quizCompleted, it.lastStudiedAt,
            it.noteTitle, it.noteUpdatedAt) },
        materials = dao.materials().map { StoredMaterial(it.id, it.chapterId, it.name, it.detail, it.uri, it.mime, it.description, it.cloudPath) },
        quizAttempts = dao.quizAttempts().map { QuizAttempt(it.id, it.subjectId, it.chapterId, it.score, it.total, it.completedAt) }
    )

    suspend fun replace(snapshot: StudySnapshot) = dao.replace(snapshot)

    suspend fun noteVersions(chapterId: String): List<NoteVersionEntity> = dao.noteVersions(chapterId)
    suspend fun saveNoteVersion(version: NoteVersionEntity) = dao.insertNoteVersion(version)
    suspend fun deleteNoteVersion(id: String) = dao.deleteNoteVersion(id)

    suspend fun pdfHighlights(documentId: String): List<PdfHighlightEntity> = dao.pdfHighlights(documentId)
    suspend fun savePdfHighlight(highlight: PdfHighlightEntity) = dao.insertPdfHighlight(highlight)
    suspend fun deletePdfHighlight(id: String) = dao.deletePdfHighlight(id)

    suspend fun pdfAnnotations(documentId: String): List<PdfAnnotationEntity> = dao.pdfAnnotations(documentId)
    suspend fun savePdfAnnotation(annotation: PdfAnnotationEntity) = dao.insertPdfAnnotation(annotation)
    suspend fun deletePdfAnnotation(id: String) = dao.deletePdfAnnotation(id)

    suspend fun chatConversations(userId: String): List<ChatConversationEntity> = dao.chatConversations(userId)
    suspend fun saveChatConversation(conv: ChatConversationEntity) = dao.insertChatConversation(conv)
    suspend fun renameChatConversation(id: String, newTitle: String, updatedAt: Long) = dao.renameChatConversation(id, newTitle, updatedAt)
    suspend fun deleteChatConversation(id: String) = dao.deleteChatConversation(id)
    suspend fun chatMessages(conversationId: String): List<ChatMessageEntity> = dao.chatMessages(conversationId)
    suspend fun saveChatMessage(msg: ChatMessageEntity) = dao.insertChatMessage(msg)
    suspend fun saveChatMessages(messages: List<ChatMessageEntity>) = dao.insertChatMessages(messages)
}

