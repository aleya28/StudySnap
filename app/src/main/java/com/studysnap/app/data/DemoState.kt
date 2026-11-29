package com.studysnap.app.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

val defaultSummary = "This chapter introduces the fundamental concepts, core terminology, and overarching framework required for subsequent analysis. Understanding the baseline definitions is essential before progressing to practical problem solving.\n\nKey methodologies covered include systematic identification of primary variables, comparative evaluation of standard models, and applying step-by-step analytical techniques to practical case studies."
val defaultPoints = listOf(
    "Core principles govern all foundational mechanisms and baseline models.",
    "Ensure proper alignment between introductory variables and system parameters.",
    "Methodological sequence requires step-by-step verification at each phase.",
    "Standard assessment problems frequently transition into systems and exception handling."
)
data class Material(val id: String, val name: String, val detail: String, var uri: String = "", val mime: String = "application/pdf", val description: String = "", val cloudPath: String = "")
class Chapter(val id: String, name: String, val number: Int, icon: String = "bookmark", description: String = "", val initialFiles: Int = 0, initialProgress: Int = 0) {
    var name by mutableStateOf(name)
    var icon by mutableStateOf(icon)
    var description by mutableStateOf(description)
    val materials = mutableStateListOf<Material>()
    var summary by mutableStateOf("")
    var notes by mutableStateOf("")
    var noteTitle by mutableStateOf("")
    var noteUpdatedAt by mutableLongStateOf(0L)
    var hasNotes by mutableStateOf(false)
    var summaryViewed by mutableStateOf(false)
    var quizCompleted by mutableStateOf(false)
    var lastStudiedAt by mutableLongStateOf(0L)
    var progress by mutableIntStateOf(initialProgress)
        private set
    val files get() = materials.size
    val title get() = if(name.isBlank()) "Chapter $number" else "Chapter $number: $name"
    fun refreshProgress() { progress=calculateChapterProgress(materials.size,hasNotes,summaryViewed,quizCompleted) }
}
class Subject(val id: String, name: String, code: String = "", description: String = "", icon: String = "menu_book", color: Long = 0xFF4338CA, initialProgress: Int = 0) {
    var name by mutableStateOf(name)
    var code by mutableStateOf(code)
    var description by mutableStateOf(description)
    var icon by mutableStateOf(icon)
    var color by mutableLongStateOf(color)
    var progress by mutableIntStateOf(initialProgress)
        private set
    val chapters = mutableStateListOf<Chapter>()
    val files get() = chapters.sumOf { it.files }
    fun refreshProgress() { progress=calculateSubjectProgress(chapters.map { it.progress }) }
}
fun calculateChapterProgress(materialCount: Int, hasNotes: Boolean, summaryViewed: Boolean, quizCompleted: Boolean): Int =
    (if(materialCount>0)25 else 0)+(if(hasNotes)25 else 0)+(if(summaryViewed)20 else 0)+(if(quizCompleted)30 else 0)
fun calculateSubjectProgress(chapterProgress: List<Int>): Int =
    if(chapterProgress.isEmpty())0 else chapterProgress.sum()/chapterProgress.size
data class ChatMessage(
    val user: Boolean,
    val text: String,
    val citations: List<CitationDto> = emptyList(),
    val isRagAnswer: Boolean = false
)

data class NoteVersion(
    val id: String,
    val chapterId: String,
    val title: String,
    val content: String,
    val createdAt: Long,
    val triggerSource: String
)

private val CHAT_STOP_WORDS = setOf(
    "the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "her", "was",
    "one", "our", "out", "day", "get", "has", "him", "his", "how", "man", "new", "now",
    "old", "see", "two", "way", "who", "boy", "did", "its", "let", "put", "say", "she",
    "too", "use", "with", "this", "that", "from", "they", "will", "would", "there", "their",
    "what", "about", "which", "when", "make", "like", "time", "just", "know", "take", "into",
    "your", "good", "some", "could", "them", "other", "than", "then", "look", "only", "come",
    "over", "think", "also", "back", "after", "work", "first", "well", "even", "want", "because",
    "these", "give", "most", "have", "been", "tell", "explain", "help",
    "ada", "adalah", "akan", "antara", "apa", "apabila", "atau", "bagi", "bahawa", "banyak",
    "bila", "boleh", "bukan", "dalam", "dan", "dapat", "dari", "daripada", "dengan", "dia",
    "hanya", "ia", "iaitu", "ialah", "ini", "itu", "jika", "juga", "kami", "kamu", "katanya",
    "ke", "kemudian", "kepada", "kerana", "kita", "lagi", "lain", "lalu", "maka", "mana",
    "masih", "mereka", "mula", "nama", "oleh", "pada", "paling", "para", "perlu", "pun",
    "sahaja", "sama", "sampai", "satu", "saya", "sebab", "sebagai", "sebelum", "sebut",
    "secara", "sedang", "sehingga", "sejak", "sekali", "sekarang", "selain", "selalu", "selama",
    "selepas", "semasa", "sementara", "semua", "semula", "serta", "sesiapa", "sesuatu", "setiap",
    "sudah", "supaya", "tadi", "tahu", "tak", "telah", "tentang", "tentu", "terhadap", "tetapi",
    "tidak", "untuk", "walau", "yang", "tolong", "terangkan"
)

// Select a bounded set of prior messages; the full history remains available in Chat History.
internal fun previousChatContext(conversations: List<ChatConversation>, activeId: String?, query: String): String {
    val allQueryTerms = Regex("[\\p{L}\\p{N}]{3,}").findAll(query.lowercase()).map { it.value }.toSet()
    val terms = allQueryTerms.filterNot { it in CHAT_STOP_WORDS }.toSet().ifEmpty { allQueryTerms }
    data class Candidate(val text: String, val relevance: Int, val time: Long, val index: Int)
    val candidates = conversations.flatMap { conversation ->
        val messages = if (conversation.id == activeId) conversation.messages.dropLast(12) else conversation.messages
        val contextPrefix = if (conversation.id != activeId && conversation.context.subjectName.isNotBlank())
            "[${conversation.context.subjectName} - ${conversation.context.chapterName}] " else ""
        messages.mapIndexed { index, message ->
            val value = message.text.take(700)
            val words = Regex("[\\p{L}\\p{N}]{3,}").findAll(value.lowercase()).map { it.value }.toSet()
            Candidate(contextPrefix + (if (message.user) "Student: " else "Assistant: ") + value, terms.count { it in words }, conversation.updatedAt, index)
        }
    }
    return candidates.sortedWith(compareByDescending<Candidate> { it.relevance }.thenByDescending { it.time }.thenByDescending { it.index })
        .take(8).sortedWith(compareBy<Candidate> { it.time }.thenBy { it.index })
        .joinToString("\n\n") { it.text }.take(6000)
}
data class Question(val prompt: String, val answers: List<String>, val correct: Int, val explanation: String)
data class RevisionCard(
    val question: String,
    val answer: String,
    val sourceDocument: String = "",
    val locationLabel: String = ""
)
val quizQuestions = listOf(
    Question("What should you review first when beginning a new topic?", listOf("Advanced exceptions", "Core definitions and principles", "Only the final answer", "Unrelated examples"),1,"Core definitions provide a reliable foundation for later concepts."),
    Question("Which approach supports systematic problem solving?",listOf("Skipping intermediate steps","Guessing from the outcome","Verifying each step in sequence","Memorizing without practice"),2,"A verified sequence makes assumptions and errors easier to identify."),
    Question("Which statement best describes the primary relationship between foundational concepts and recurring application patterns introduced in this chapter?",listOf("Foundational principles remain static while application variables determine practical outcomes.","Systematic analysis requires verifying each core definition before testing multi-step relationships.","Intermediate variables can be evaluated independently of initial framework definitions.","Secondary patterns supersede baseline concepts once practical review exercises begin."),0,"Start with baseline principles, then examine how changing variables affects their application."),
    Question("What is the purpose of comparing a model with a practical example?",listOf("To avoid checking assumptions","To connect theory with application","To replace all definitions","To skip analysis"),1,"Examples help you evaluate how the framework applies in practice."),
    Question("What helps identify an error in a multi-step solution?",listOf("Checking only the last line","Ignoring units and definitions","Reviewing each assumption and step","Starting with an unrelated formula"),2,"Checking assumptions and intermediate results helps locate the source of an error."),
    Question("How should key concepts be organized for revision?",listOf("By relationships and core themes","Without any structure","Only by page colour","By omitting unfamiliar ideas"),0,"Grouping related concepts makes their connections easier to recall."),
    Question("Which habit is most useful before an assessment?",listOf("Avoiding difficult questions","Reading headings only","Skipping feedback","Practicing typical questions and reviewing mistakes"),3,"Practice and feedback reveal concepts that need more attention."),
    Question("What should you do when a result contradicts the model?",listOf("Accept it without checking","Review the assumptions and variables","Discard all previous notes","Ignore the comparison"),1,"Check whether assumptions, inputs, or the model's limits explain the difference."),
    Question("Why are chapter summaries useful?",listOf("They eliminate the need for practice","They introduce unrelated facts","They connect the chapter's key concepts","They replace every source"),2,"A summary provides an overview and helps you find topics for deeper review."),
    Question("What is the best next step after reviewing quiz results?",listOf("Review incorrect answers and try again","Stop reviewing permanently","Memorize answer letters only","Ignore the explanations"),0,"Reviewing mistakes and practicing again supports understanding.")
)
class DemoState(app: Application) : AndroidViewModel(app) {
    private val legacyPrefs = app.getSharedPreferences("studysnap_demo",0)
    val authentication = StudyAuthentication(app,legacyPrefs)
    private val librarySuffix = authentication.librarySuffix()
    private val prefs = if (librarySuffix.isEmpty()) legacyPrefs else app.getSharedPreferences("studysnap_demo$librarySuffix",0)
    private val repository = if(prefs.getBoolean("preview_mode",false)) null else StudyRepository(app,librarySuffix)
    var onSessionChanged: ((com.google.firebase.auth.FirebaseUser?, String?) -> Unit)? = null
    private val databaseMutex = Mutex()
    private val databaseGeneration = AtomicLong(0)
    var cloudRestoreLocked by mutableStateOf(prefs.contains("cloud_restore_journal"))
        private set
    var cloudRestoreError by mutableStateOf(false)
        private set
    private val sessionUid = authentication.restoreSession()?.uid
    private var libraryReady by mutableStateOf(repository == null)
    var cloudSyncInProgress by mutableStateOf(false)
        private set
    val subjects = mutableStateListOf<Subject>()
    val routes = mutableStateListOf("splash")
    val route get() = routes.last()
    var subjectId by mutableStateOf("")
    var chapterId by mutableStateOf("")
    var displayName by mutableStateOf(prefs.getString("name","Student")!!)
    var email by mutableStateOf(prefs.getString("email","")!!)
    var major by mutableStateOf(prefs.getString("profile_major", "Computer Science")!!)
    var university by mutableStateOf(prefs.getString("profile_university", "Universiti Malaya")!!)
    var dailyStudyGoalMinutes by mutableIntStateOf(prefs.getInt("profile_study_goal", 45))

    val apiClient = StudyApiClient(app, prefs)
    var isBackendAvailable by mutableStateOf(false)
    var materialIndexingStatus by mutableStateOf<String?>(null)
    var isIndexingMaterial by mutableStateOf(false)
    var quizSourceType by mutableStateOf("OFFLINE_LOCAL")
    var isGeneratingSummary by mutableStateOf(false)
    var viewingMaterial by mutableStateOf<Material?>(null)
    var pdfHighlights by mutableStateOf<List<PdfHighlightEntity>>(emptyList())
    var pdfAnnotations by mutableStateOf<List<PdfAnnotationEntity>>(emptyList())
    var isExplainingPdf by mutableStateOf(false)


    init {
        viewModelScope.launch {
            checkBackendStatus()
        }
    }

    fun openMaterialViewer(m: Material) {
        val parentChapter = subjects.flatMap { it.chapters }.find { ch -> ch.materials.any { it.id == m.id } }
        if (parentChapter != null) {
            chapterId = parentChapter.id
            val parentSubject = subjects.find { sub -> sub.chapters.any { it.id == parentChapter.id } }
            if (parentSubject != null) {
                subjectId = parentSubject.id
            }
        }
        viewingMaterial = m
        go("pdf_viewer")
    }

    fun checkBackendStatus() {
        viewModelScope.launch {
            val ok = apiClient.checkHealth().getOrDefault(false)
            isBackendAvailable = ok
        }
    }

    fun uploadMaterialDocument(chapterId: String, material: Material, uri: Uri) {
        recordStudyActivity("material")
        isIndexingMaterial = true
        materialIndexingStatus = "Preparing document for study assistant..."
        viewModelScope.launch {
            try {
                // Ensure the document is cached in internal app files for 100% offline persistence
                val localDir = java.io.File(getApplication<Application>().filesDir, "materials").apply { mkdirs() }
                val localFile = java.io.File(localDir, "${material.id}.pdf")
                runCatching {
                    val input = if (uri.scheme == "content") {
                        getApplication<Application>().contentResolver.openInputStream(uri)
                    } else {
                        val f = java.io.File(uri.path ?: uri.toString())
                        if (f.exists()) f.inputStream() else getApplication<Application>().contentResolver.openInputStream(uri)
                    }
                    input?.use { inStream ->
                        localFile.outputStream().use { outStream ->
                            inStream.copyTo(outStream)
                        }
                    }
                    material.uri = localFile.absolutePath
                    persist()
                }

                val uploadUri = if (localFile.exists()) Uri.fromFile(localFile) else uri
                val res = apiClient.uploadMaterial(
                    uri = uploadUri,
                    filename = material.name,
                    mime = material.mime,
                    chapterId = chapterId,
                    materialId = material.id
                )
                if (res.isSuccess) {
                    materialIndexingStatus = "Document ready for study assistant"
                    isBackendAvailable = true
                    refreshSubscription()
                } else {
                    val ex = res.exceptionOrNull()
                    if (ex is QuotaExceededException) {
                        materialIndexingStatus = "Document limit reached"
                        showLimitDialog("Document Uploads", ex.userMessage)
                        refreshSubscription()
                    } else {
                        materialIndexingStatus = "Saved locally"
                    }
                }
            } catch (e: Exception) {
                materialIndexingStatus = "Saved locally"
            } finally {
                isIndexingMaterial = false
                delay(3000)
                materialIndexingStatus = null
            }
        }
    }

    var avatarThemeIndex by mutableIntStateOf(prefs.getInt("profile_avatar_color", 0))
    var avatarPhotoPath by mutableStateOf(prefs.getString("profile_avatar_path", null))
    var pro by mutableStateOf(prefs.getBoolean("pro",false))
    var subscriptionStatus by mutableStateOf<SubscriptionQuotaStatus?>(null)
    var isRefreshingSubscription by mutableStateOf(false)
    val isPro: Boolean get() = subscriptionStatus?.isPro ?: pro

    fun updateSubscriptionStatus(status: SubscriptionQuotaStatus) {
        subscriptionStatus = status
        pro = status.isPro
        prefs.edit().putBoolean("pro", pro).apply()
    }

    fun refreshSubscription(onComplete: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            isRefreshingSubscription = true
            val res = apiClient.getSubscriptionStatus()
            res.onSuccess { status ->
                updateSubscriptionStatus(status)
                onComplete?.invoke(true)
            }.onFailure { err ->
                android.util.Log.w("DemoState", "Failed to refresh subscription: ${err.message}")
                onComplete?.invoke(false)
            }
            isRefreshingSubscription = false
        }
    }

    fun devSetSubscriptionTier(tier: String, secret: String, onComplete: ((Boolean, String?) -> Unit)? = null) {
        viewModelScope.launch {
            val res = apiClient.devSetSubscriptionTier(tier, secret)
            res.onSuccess { status ->
                updateSubscriptionStatus(status)
                message("Plan Updated", "Your account tier has been updated to ${status.tier}.")
                onComplete?.invoke(true, null)
            }.onFailure { err ->
                val errorMsg = if (err.message?.contains("403") == true || err.message?.contains("Forbidden") == true) {
                    "Authorization failed: Invalid admin secret or developer override is disabled on server."
                } else {
                    err.message ?: "Failed to update subscription tier."
                }
                message("Update Failed", errorMsg)
                onComplete?.invoke(false, errorMsg)
            }
        }
    }

    fun showLimitDialog(featureName: String, customMessage: String? = null) {
        val msg = customMessage ?: "You have reached your Free plan limit for $featureName. Upgrade to StudySnap Pro for unlimited access."
        confirm(
            title = "Limit Reached",
            body = msg,
            label = "View Pro Plan"
        ) {
            go("pro")
        }
    }

    var notifications by mutableStateOf(prefs.getBoolean("notifications",true))
    val chatHistory = ChatHistoryJson.decode(prefs.getString("chat_history",null)).let { (items,active) ->
        val validItems = items.filterNot {
            (it.context.subjectId == "s1" || it.context.subjectId == "s2") ||
            (it.context.subjectName == "Subject 1" || it.context.subjectName == "Subject 2")
        }
        val validActive = if (validItems.any { it.id == active }) active else validItems.firstOrNull()?.id
        if (validItems.size != items.size) {
            prefs.edit().putString("chat_history",ChatHistoryJson.encode(validItems,validActive)).apply()
        }
        ChatHistory(validItems,validActive,save={ conversations,id ->
            prefs.edit().putString("chat_history",ChatHistoryJson.encode(conversations,id)).apply()
            syncChatHistoryToRoom(conversations)
        })
    }
    val chats get() = chatHistory.messages
    // One unified assistant: grounded answers, with teaching actions (explain simply, quiz me...) on demand.
    // Ignores any old "tutor" value saved in prefs from the previous two-mode toggle.
    val aiAssistantMode = "ask_ai"

    private fun syncChatHistoryToRoom(conversations: List<ChatConversation>) {
        val repo = repository ?: return
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: sessionUid ?: "local_student"
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                conversations.forEach { c ->
                    repo.saveChatConversation(
                        ChatConversationEntity(
                            id = c.id,
                            userId = uid,
                            subjectId = c.context.subjectId,
                            chapterId = c.context.chapterId,
                            subjectName = c.context.subjectName,
                            chapterName = c.context.chapterName,
                            title = c.title,
                            createdAt = c.createdAt,
                            updatedAt = c.updatedAt,
                            mode = c.mode
                        )
                    )
                    val msgEntities = c.messages.mapIndexed { idx, m ->
                        val citJson = org.json.JSONArray().apply {
                            m.citations.forEach { cit ->
                                put(org.json.JSONObject().apply {
                                    put("filename", cit.filename)
                                    put("pageNumber", cit.pageNumber ?: -1)
                                    put("locationLabel", cit.locationLabel)
                                    put("excerpt", cit.excerpt)
                                    put("similarityScore", cit.similarityScore.toDouble())
                                })
                            }
                        }.toString()
                        ChatMessageEntity(
                            id = "${c.id}_$idx",
                            conversationId = c.id,
                            isUser = m.user,
                            text = m.text,
                            citationsJson = citJson,
                            isRagAnswer = m.isRagAnswer,
                            createdAt = c.createdAt + idx * 1000L
                        )
                    }
                    if (msgEntities.isNotEmpty()) {
                        repo.saveChatMessages(msgEntities)
                    }
                }
            }
        }
    }

    fun renameChat(id: String, newTitle: String): Boolean {
        val ok = chatHistory.rename(id, newTitle)
        if (ok) {
            val repo = repository
            val now = System.currentTimeMillis()
            if (repo != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { repo.renameChatConversation(id, newTitle.trim(), now) }
                }
            }
        }
        return ok
    }

    fun deleteChat(id: String) {
        chatHistory.delete(id)
        val repo = repository
        if (repo != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { repo.deleteChatConversation(id) }
            }
        }
    }

    fun saveExplanationToNotes(explanationText: String, citations: List<CitationDto> = emptyList()): Boolean {
        val ch = chapter ?: run {
            message("Select a Chapter", "Please select a chapter before saving explanations to notes.")
            return false
        }
        val currentNotes = ch.notes.trim()
        val citationLines = if (citations.isNotEmpty()) {
            "\n\n**Sources & References:**\n" + citations.joinToString("\n") { "- ${it.filename} (${it.locationLabel})" }
        } else ""
        val heading = if (currentNotes.isNotBlank()) "\n\n---\n### AI Tutor Explanation\n" else "### AI Tutor Explanation\n"
        val newNotes = if (currentNotes.isBlank()) {
            "### AI Tutor Explanation\n${explanationText.trim()}$citationLines"
        } else {
            "$currentNotes$heading${explanationText.trim()}$citationLines"
        }
        savePersonalNote(ch, newNotes)
        saveNoteSnapshot(ch, "Saved from AI Tutor")
        message("Saved to Notes", "Tutor explanation successfully added to ${ch.title} notes.")
        return true
    }

    fun requestTutorAction(action: String) {
        val prompt = when (action) {
            "explain_simply" -> "Explain this concept in simpler terms with intuitive everyday analogies."
            "explain_detailed" -> "Provide an in-depth, academically detailed explanation of this concept."
            "give_example" -> "Can you provide a concrete, real-world example to illustrate this?"
            "step_by_step" -> "Break this topic down step by step."
            "quiz_me" -> "Quiz me on this topic to test my understanding."
            "dont_understand" -> "I don't understand this. Could you explain it from a different perspective?"
            else -> action
        }
        sendChatMessage(prompt, teachingAction = action)
    }

    var lastChatError by mutableStateOf<String?>(null)
    var lastFailedChatPrompt by mutableStateOf<String?>(null)
    var lastFailedChatAttachment by mutableStateOf<Uri?>(null)
    var lastFailedChatMime by mutableStateOf("")
    var lastFailedChatAttachmentName by mutableStateOf("")

    fun retryLastChat() {
        val prompt = lastFailedChatPrompt ?: return
        val att = lastFailedChatAttachment
        val mime = lastFailedChatMime
        val name = lastFailedChatAttachmentName
        lastChatError = null
        sendChatMessage(prompt, att, mime, name)
    }

    fun dismissChatError() {
        lastChatError = null
    }

    var quizIndex by mutableIntStateOf(0)
    val activeQuizQuestions = mutableStateListOf<Question>().apply { if(prefs.getBoolean("preview_mode",false)) addAll(quizQuestions) }
    private var quizGenerating = false
    var revisionCardsGenerating by mutableStateOf(false)
        private set
    var revisionCardsChapterId by mutableStateOf("")
        private set
    val revisionCards = mutableStateListOf<RevisionCard>()
    private val keyPointsByChapter = mutableStateMapOf<String,List<String>>()
    val answers = mutableStateListOf<Int>().apply { repeat(10) { add(-1) } }
    val flags = mutableStateListOf<Boolean>().apply { repeat(10) { add(false) } }
    val quizAttempts = mutableStateListOf<QuizAttempt>()
    val studyActivityDates = mutableStateListOf<String>()

    fun recordStudyActivityDate(timestamp: Long) {
        if (timestamp <= 0L) return
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val dateStr = sdf.format(Date(timestamp))
        if (!studyActivityDates.contains(dateStr)) {
            studyActivityDates.add(dateStr)
        }
    }

    fun recordStudyActivity(source: String = "study", timestamp: Long = System.currentTimeMillis()) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val dateStr = sdf.format(Date(timestamp))
        if (!studyActivityDates.contains(dateStr)) {
            studyActivityDates.add(dateStr)
        }
        val set = prefs.getStringSet("study_activity_dates_v2", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (set.add(dateStr)) {
            prefs.edit().putStringSet("study_activity_dates_v2", set).apply()
        }
    }

    fun syncStudyActivityDates() {
        val saved = prefs.getStringSet("study_activity_dates_v2", emptySet()).orEmpty()
        saved.forEach { if (!studyActivityDates.contains(it)) studyActivityDates.add(it) }
        quizAttempts.forEach { recordStudyActivityDate(it.completedAt) }
        subjects.flatMap { it.chapters }.forEach { if (it.lastStudiedAt > 0L) recordStudyActivityDate(it.lastStudiedAt) }
    }

    val studyStreakDays: Int get() {
        if (studyActivityDates.isEmpty()) return 0
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val cal = Calendar.getInstance()
        val todayStr = sdf.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterdayStr = sdf.format(cal.time)

        val hasToday = studyActivityDates.contains(todayStr)
        val hasYesterday = studyActivityDates.contains(yesterdayStr)

        if (!hasToday && !hasYesterday) return 0

        var count = 0
        val checkCal = Calendar.getInstance()
        if (!hasToday) {
            checkCal.add(Calendar.DAY_OF_YEAR, -1)
        }
        while (true) {
            val dStr = sdf.format(checkCal.time)
            if (studyActivityDates.contains(dStr)) {
                count++
                checkCal.add(Calendar.DAY_OF_YEAR, -1)
            } else {
                break
            }
        }
        return count
    }

    val weeklyStudyDays: Set<Int> get() {
        if (studyActivityDates.isEmpty()) return emptySet()
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val daysFromMonday = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
        cal.add(Calendar.DAY_OF_YEAR, -daysFromMonday)

        val result = mutableSetOf<Int>()
        for (i in 1..7) {
            val dStr = sdf.format(cal.time)
            if (studyActivityDates.contains(dStr)) {
                result.add(i)
            }
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return result
    }

    val currentDayOfWeek: Int get() {
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        return if (dow == Calendar.SUNDAY) 7 else dow - Calendar.MONDAY + 1
    }

    val averageQuizScore: Int get() {
        if (quizAttempts.isEmpty()) return 0
        val totalPct = quizAttempts.sumOf { (it.score * 100) / it.total.coerceAtLeast(1) }
        return totalPct / quizAttempts.size
    }
    var reviewMode by mutableStateOf(false)
    var noteTab by mutableIntStateOf(0)
    var dialog by mutableStateOf<DemoDialog?>(null)
    var editingSubjectId by mutableStateOf<String?>(null)
    var subjectFormGeneration by mutableIntStateOf(0)
    var editingChapterId by mutableStateOf<String?>(null)
    var chapterFormGeneration by mutableIntStateOf(0)
    var editingMaterialId by mutableStateOf<String?>(null)
    var materialFormGeneration by mutableIntStateOf(0)
    val subject get() = subjects.find { it.id == subjectId } ?: subjects.firstOrNull()
    val chapter get() = subject?.chapters?.find { it.id == chapterId } ?: subject?.chapters?.firstOrNull()
    val contextLabel get() = subject?.let { selected ->
        chapter?.let { "${selected.name} • Chapter ${it.number}" } ?: "${selected.name} • No chapters yet"
    } ?: "No subjects yet"
    val score get() = answers.indices.count { it < activeQuizQuestions.size && answers[it] == activeQuizQuestions[it].correct }
    init {
        load()
        syncStudyActivityDates()
        runCatching {
            val saved=JSONObject(prefs.getString("chapter_key_points","{}") ?: "{}")
            val ids=saved.keys()
            while(ids.hasNext()) { val id=ids.next();val values=saved.optJSONArray(id) ?: continue;keyPointsByChapter[id]=(0 until values.length()).map { values.getString(it) } }
        }
        if(repository==null) restoreChatContext() else viewModelScope.launch {
            val loaded = runCatching {
                val pending = prefs.getString("cloud_restore_journal", null)
                if (pending != null) finishCloudRestore(pending)
                else {
                    val stored = withContext(Dispatchers.IO) { repository.load() }
                    applySnapshot(stored)
                    prefs.edit().putBoolean("room_library_ready", true).apply()
                }
            }
            removeUnusableStudyData()
            restoreChatContext()
            libraryReady = loaded.isSuccess
            if (loaded.isFailure && prefs.contains("cloud_restore_journal")) cloudRestoreError = true
        }
    }
    fun destinationAfterSplash(): String {
        val user=authentication.restoreSession() ?: return "welcome"
        displayName=user.displayName?.takeIf { it.isNotBlank() } ?: displayName
        email=user.email ?: email
        refreshSubscription()
        return "home"
    }
    fun completeAuthentication(user: com.google.firebase.auth.FirebaseUser, name: String? = null) {
        onSessionChanged?.let { it(user, name); return }
        activateSession(user, name)
    }
    fun activateSession(user: com.google.firebase.auth.FirebaseUser, name: String? = null) {
        displayName=name?.takeIf { it.isNotBlank() } ?: user.displayName?.takeIf { it.isNotBlank() } ?: displayName
        email=user.email ?: email
        refreshSubscription()
        root("home")
    }
    fun signOut() {
        subscriptionStatus = null
        pro = false
        prefs.edit().putBoolean("pro", false).apply()
        authentication.signOut()
        onSessionChanged?.let { it(null, null); return }
        root("welcome")
    }
    fun updateAcademicProfile(
        name: String,
        newMajor: String,
        newUniversity: String,
        goalMinutes: Int,
        avatarIdx: Int,
        onComplete: (String?) -> Unit
    ) {
        val trimmedName = name.trim().ifBlank { displayName }
        displayName = trimmedName
        major = newMajor.trim().ifBlank { "General Studies" }
        university = newUniversity.trim().ifBlank { "University Student" }
        dailyStudyGoalMinutes = goalMinutes
        avatarThemeIndex = avatarIdx
        persist()

        if (authentication.configured) {
            authentication.updateDisplayName(displayName) { error ->
                onComplete(error)
            }
        } else {
            onComplete(null)
        }
    }
    fun updateAvatarPhoto(path: String?) {
        avatarPhotoPath = path
        persist()
    }
    fun removeAvatarPhoto() {
        avatarPhotoPath?.let { p ->
            runCatching { java.io.File(p).delete() }
        }
        avatarPhotoPath = null
        persist()
    }
    fun changePassword(oldPass: String, newPass: String, onComplete: (String?) -> Unit) {
        authentication.changePassword(oldPass, newPass, onComplete)
    }
    fun sendPasswordResetEmail(onComplete: (String?) -> Unit) {
        authentication.sendPasswordReset(onComplete)
    }
    fun deleteAccount(password: String, onComplete: (String?) -> Unit) {
        authentication.verifyPassword(password) { error ->
            if (error != null) return@verifyPassword onComplete(error)
            viewModelScope.launch {
                // Server data first, while this account can still sign requests
                val backendOk = apiClient.deleteAccountData().isSuccess
                sessionUid?.let { uid -> runCatching { CloudSyncRepository(uid).delete() } }
                authentication.deleteUser { failure ->
                    if (failure != null) return@deleteUser onComplete(failure)
                    viewModelScope.launch {
                        runCatching { repository?.clearAll() }
                        runCatching { avatarPhotoPath?.let { java.io.File(it).delete() } }
                        subjects.clear(); quizAttempts.clear(); revisionCards.clear()
                        prefs.edit().clear().apply()
                        signOut()
                        onComplete(if (backendOk) null else "Account deleted. Some AI data on the laptop server could not be removed because it was offline.")
                    }
                }
            }
        }
    }
    fun currentChatContext() = ChatContext(subject?.id.orEmpty(),chapter?.id.orEmpty(),subject?.name.orEmpty(),chapter?.title.orEmpty())
    private fun restoreChatContext() {
        val context=chatHistory.conversations.find { it.id == chatHistory.activeId }?.context ?: return
        val savedSubject=subjects.find { it.id == context.subjectId }
        if(savedSubject != null) {
            subjectId=savedSubject.id
            chapterId=savedSubject.chapters.find { it.id == context.chapterId }?.id.orEmpty()
        }
        reconcileSelection()
    }
    fun newChat() {
        // No confirm: the current conversation is kept in History, so nothing is lost
        chatHistory.startNew(); if(route=="chat_history") back()
    }
    fun openChat(id: String) {
        if(chatHistory.open(id)==null) return
        restoreChatContext()
        if(route=="chat_history") back()
        if(route!="assistant") go("assistant")
    }
    fun sendChatMessage(
        text: String,
        attachmentUri: Uri? = null,
        attachmentMime: String = "",
        attachmentName: String = "",
        teachingAction: String? = null
    ): Boolean {
        val selected = chapter
        val context = currentChatContext()
        val visibleText = if (attachmentUri != null) "$text\n\n[Attachment: $attachmentName]" else text
        val id = chatHistory.send(visibleText, context, aiAssistantMode) ?: return false
        recordStudyActivity("assistant")
        val conversation = chatHistory.conversations.find { it.id == id }
        val history = conversation?.messages.orEmpty().takeLast(12).joinToString("\n\n") {
            (if (it.user) "Student: " else "Assistant: ") + it.text.take(4000)
        }
        val previous = previousChatContext(chatHistory.conversations.toList(), id, text)
        val summary = selected?.summary.orEmpty().take(6000)
        val notes = selected?.notes.orEmpty().take(6000)
        val materialsList = selected?.materials.orEmpty()
        val materialsInfo = if (materialsList.isNotEmpty()) {
            materialsList.joinToString("\n") { m ->
                "- ${m.name}${if (m.detail.isNotBlank()) ": ${m.detail}" else if (m.description.isNotBlank()) ": ${m.description}" else ""}"
            }
        } else {
            "(No specific material files attached to this chapter)"
        }
        val studentName = displayName.substringBefore(' ').ifBlank { "Student" }

        val tutorPersona = """You are StudySnap AI, an academic study assistant modeled after Google NotebookLM.
Core Directives:
1. Grounding: Answer strictly and faithfully using the provided chapter summary, personal study notes, uploaded materials, and conversation history below.
2. Clarity: Lead with the direct answer, then explain step by step with a concrete example where it helps. Keep it skimmable with short paragraphs and bullets.
3. Formatting: Write math in plain text (e.g. O(log n), 2i + 1). Never use LaTeX.
4. Tone: Calm and natural, no fluff, no decorative emojis."""

        val prompt = """$tutorPersona

Language Alignment: Respond strictly in the language of the student's message (Bahasa Melayu or English).
- If the student writes in Bahasa Melayu, reply fully in articulate, academic Bahasa Melayu.
- If the student writes in English, reply in polished academic English.
- NEVER output in random or unrelated languages.

Student Name: $studentName
Subject: ${context.subjectName}
Chapter: ${context.chapterName}
Chapter summary:
${summary.ifBlank { "(No chapter summary entered yet)" }}

Personal notes:
${notes.ifBlank { "(No personal notes entered yet)" }}

Chapter Materials:
$materialsInfo

Earlier conversation excerpts:
${previous.ifBlank { "(None)" }}

Conversation History:
$history"""
        viewModelScope.launch {
            lastChatError = null
            try {
                // 1. Local AI (Ollama) via the backend, with document citations
                if (attachmentUri == null) {
                    awaitChapterSync(context.chapterId)
                    val ragRes = withTimeoutOrNull(120_000) {
                        apiClient.streamRag(
                            query = text,
                            chapterId = context.chapterId.ifBlank { "general" },
                            chatHistory = conversation?.messages.orEmpty(),
                            mode = aiAssistantMode,
                            teachingAction = teachingAction,
                            // Show the answer as it is written (tokens arrive on a background thread)
                            onToken = { piece -> viewModelScope.launch(Dispatchers.Main) { chatHistory.appendStreaming(id, piece) } }
                        )
                    }
                    if (ragRes != null) {
                        if (ragRes.isSuccess) {
                            val ragAns = ragRes.getOrNull()
                            if (ragAns != null && ragAns.answer.isNotBlank()) {
                                chatHistory.reply(
                                    id = id,
                                    text = ragAns.answer,
                                    citations = ragAns.citations,
                                    isRagAnswer = true
                                )
                                refreshSubscription()
                                return@launch
                            }
                        } else {
                            val ex = ragRes.exceptionOrNull()
                            if (ex is QuotaExceededException) {
                                chatHistory.reply(
                                    id = id,
                                    text = "Limit Reached: ${ex.userMessage}\n\nUpgrade to StudySnap Pro for unlimited AI Tutor queries.",
                                    citations = emptyList(),
                                    isRagAnswer = false
                                )
                                showLimitDialog("AI Tutor", ex.userMessage)
                                refreshSubscription()
                                return@launch
                            }
                        }
                    }
                } else {
                    // Attached image/PDF/DOCX/TXT: answered by the local AI via the backend
                    val attRes = withTimeoutOrNull(120_000) {
                        apiClient.askAboutAttachment(attachmentUri, attachmentName, attachmentMime, text)
                    }
                    val ans = attRes?.getOrNull()
                    if (!ans.isNullOrBlank()) {
                        chatHistory.reply(id = id, text = ans, citations = emptyList(), isRagAnswer = false)
                        refreshSubscription()
                        return@launch
                    }
                    val ex = attRes?.exceptionOrNull()
                    if (ex is QuotaExceededException) {
                        showLimitDialog("AI Tutor", ex.userMessage)
                        refreshSubscription()
                    }
                }

                // 2. The local AI (via the backend) didn't answer: show the retry message below
                val answer: String? = null

                if (!answer.isNullOrBlank()) {
                    chatHistory.reply(
                        id = id,
                        text = answer,
                        citations = emptyList(),
                        isRagAnswer = false
                    )
                } else {
                    lastChatError = "GENERATION_ERROR"
                    lastFailedChatPrompt = text
                    lastFailedChatAttachment = attachmentUri
                    lastFailedChatMime = attachmentMime
                    lastFailedChatAttachmentName = attachmentName
                    chatHistory.reply(
                        id = id,
                        text = "Couldn't reach StudySnap AI. Make sure the laptop is on and the phone is on the same Wi-Fi (or plugged in by USB), then tap Retry.",
                        citations = emptyList(),
                        isRagAnswer = false
                    )
                }
            } catch (e: TimeoutCancellationException) {
                lastChatError = "GENERATION_ERROR"
                lastFailedChatPrompt = text
                lastFailedChatAttachment = attachmentUri
                lastFailedChatMime = attachmentMime
                lastFailedChatAttachmentName = attachmentName
                chatHistory.reply(
                    id = id,
                    text = "StudySnap AI took too long to answer. Make sure the laptop and Ollama are running, then tap Retry.",
                    citations = emptyList(),
                    isRagAnswer = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val isNetwork = e is java.net.UnknownHostException || e is java.net.SocketException ||
                    e is java.net.SocketTimeoutException || e.message?.contains("network", ignoreCase = true) == true ||
                    e.message?.contains("offline", ignoreCase = true) == true ||
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true ||
                    e.javaClass.name.contains("FirebaseNetwork", ignoreCase = true)
                lastChatError = if (isNetwork) "NETWORK_ERROR" else "GENERATION_ERROR"
                lastFailedChatPrompt = text
                lastFailedChatAttachment = attachmentUri
                lastFailedChatMime = attachmentMime
                lastFailedChatAttachmentName = attachmentName
                chatHistory.reply(
                    id = id,
                    text = if (isNetwork)
                        "Unable to reach the StudySnap AI backend. Check your phone's network connection and tap Retry."
                    else
                        "An error occurred while generating the explanation. Tap Retry to try again.",
                    citations = emptyList(),
                    isRagAnswer = false
                )
            } finally {
                chatHistory.pending.remove(id)
            }
        }
        return true
    }
    fun go(route: String) { if(route != "material") editingMaterialId=null else if(editingMaterialId==null && this.route!=route) materialFormGeneration++; if(this.route != route) routes.add(route) }
    fun back() { if(route == "material") editingMaterialId=null; if(routes.size > 1) routes.removeAt(routes.lastIndex) }
    fun root(route: String) { routes.clear(); routes.add(route) }
    fun tab(route: String) { root(route) }
    private fun reconcileSelection() {
        val currentSubject = subject
        subjectId = currentSubject?.id.orEmpty()
        chapterId = (currentSubject?.chapters?.find { it.id == chapterId }
            ?: currentSubject?.chapters?.firstOrNull())?.id.orEmpty()
    }
    fun openSubject(s: Subject) {
        if (s !in subjects) return
        subjectId=s.id
        reconcileSelection()
        go("subject")
    }
    fun startSubjectCreate() {
        editingSubjectId=null
        subjectFormGeneration++
        go("add_subject")
    }
    /** Gives a new account something to study right away: a subject built from PDFs bundled in the app. */
    fun addSampleSubject() {
        val app = getApplication<Application>()
        val dir = java.io.File(app.filesDir, "materials").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val subject = Subject("sample_$stamp", "Computer Science (Sample)", "CS101", "Sample notes to try StudySnap AI", "school", 0xFF4338CA)
        listOf(
            "CS201_Data_Structures_Trees_and_Graphs.pdf" to "Trees & Graphs",
            "CS401_Neural_Networks_and_Deep_Learning.pdf" to "Neural Networks"
        ).forEachIndexed { i, (file, title) ->
            val c = Chapter("${subject.id}_c${i + 1}", title, i + 1, "bookmark")
            val m = Material("${c.id}_m1", file, "Sample PDF", description = "Sample lecture notes")
            val out = java.io.File(dir, "${m.id}.pdf")
            runCatching { app.assets.open("samples/$file").use { input -> out.outputStream().use { input.copyTo(it) } } }
            m.uri = out.absolutePath
            c.materials.add(m)
            c.refreshProgress()
            subject.chapters.add(c)
        }
        subject.refreshProgress()
        subjects.add(subject)
        persist()
        subject.chapters.forEach { prefetchChapter(it.id) }  // uploads the PDFs so AI is ready
        openSubject(subject)
    }
    fun startSubjectEdit(s: Subject) {
        if (s !in subjects) return
        editingSubjectId=s.id
        subjectFormGeneration++
        go("add_subject")
    }
    fun deleteSubject(s: Subject) {
        s.chapters.flatMap { it.materials }.forEach { deleteMaterial(it) }  // also frees them on the backend
        val chapterIds=s.chapters.map { it.id }.toSet()
        if (!subjects.remove(s)) return
        removeRevisionCards(chapterIds)
        removeKeyPoints(chapterIds)
        quizAttempts.removeAll { it.chapterId in chapterIds }
        if (editingSubjectId == s.id) editingSubjectId=null
        persist()
    }
    fun openChapter(c: Chapter) {
        val owner = subjects.find { c in it.chapters } ?: return
        subjectId=owner.id
        chapterId=c.id
        prefetchChapter(c.id)
        go("chapter")
    }

    /** Let the backend prepare this chapter's quiz now, so tapping Quiz later is instant. */
    private val chapterSyncs = mutableMapOf<String, kotlinx.coroutines.Job>()

    /** Makes sure the backend has this chapter's PDFs (a new account or a fresh server has none), then warms its quiz. */
    fun prefetchChapter(id: String) {
        if (id.isBlank() || chapterSyncs[id]?.isActive == true) return
        chapterSyncs[id] = viewModelScope.launch {
            if (apiClient.prefetch(id).getOrNull() != false) return@launch
            val c = subjects.flatMap { it.chapters }.find { it.id == id } ?: return@launch
            val dir = java.io.File(getApplication<Application>().filesDir, "materials")
            var uploaded = false
            c.materials.forEach { m ->
                val f = java.io.File(dir, "${m.id}.pdf").takeIf { it.exists() } ?: java.io.File(m.uri).takeIf { m.uri.startsWith("/") && it.exists() }
                if (f != null) uploaded = apiClient.uploadMaterial(Uri.fromFile(f), m.name, m.mime, id, m.id).isSuccess || uploaded
            }
            if (uploaded) apiClient.prefetch(id)
        }
    }

    /** Waits for a running upload of this chapter's documents, so AI requests don't race it. */
    private suspend fun awaitChapterSync(id: String) { chapterSyncs[id]?.join() }
    fun hasRealMaterials(c: Chapter): Boolean {
        val validSummary = c.summary.isNotBlank() &&
            !c.summary.contains("No documents uploaded", ignoreCase = true) &&
            !c.summary.contains("Add your chapter summary", ignoreCase = true)
        val validNotes = c.notes.isNotBlank()
        val validKeyPoints = !keyPointsByChapter[c.id].isNullOrEmpty()
        return c.materials.isNotEmpty() || validSummary || validNotes || validKeyPoints
    }
    fun openFlashcards() {
        recordStudyActivity("flashcards")
        if (!ensureChapter()) return
        val c = chapter ?: return
        loadRevisionCards()
        go("flashcards")
        if (revisionCards.isEmpty() && hasRealMaterials(c)) {
            generateRevisionCards()
        }
    }
    fun loadRevisionCards() {
        val id=chapter?.id.orEmpty()
        if(revisionCardsChapterId==id && revisionCards.isNotEmpty()) return
        revisionCardsChapterId=id
        revisionCards.clear()
        if(id.isBlank()) return
        runCatching {
            val cards=JSONObject(prefs.getString("revision_cards","{}") ?: "{}").optJSONArray(id) ?: JSONArray()
            for(i in 0 until cards.length()) {
                val item=cards.getJSONObject(i)
                val question=item.optString("question")
                val answer=item.optString("answer")
                val src=item.optString("sourceDocument", "")
                val loc=item.optString("locationLabel", "")
                if(question.isNotBlank() && answer.isNotBlank()) revisionCards.add(RevisionCard(question,answer,src,loc))
            }
        }
    }
    fun saveRevisionCardsToPrefs(chapterId: String, cards: List<RevisionCard>) {
        runCatching {
            val saved = JSONObject(prefs.getString("revision_cards", "{}") ?: "{}")
            val entries = JSONArray()
            cards.forEach {
                val obj = JSONObject()
                obj.put("question", it.question)
                obj.put("answer", it.answer)
                obj.put("sourceDocument", it.sourceDocument)
                obj.put("locationLabel", it.locationLabel)
                entries.put(obj)
            }
            saved.put(chapterId, entries)
            prefs.edit().putString("revision_cards", saved.toString()).apply()
        }
    }
    private fun removeRevisionCards(chapterIds: Collection<String>) {
        runCatching {
            val saved=JSONObject(prefs.getString("revision_cards","{}") ?: "{}")
            chapterIds.forEach { saved.remove(it) }
            prefs.edit().putString("revision_cards",saved.toString()).apply()
            if(revisionCardsChapterId in chapterIds) { revisionCards.clear();revisionCardsChapterId="" }
        }
    }
    fun deleteRevisionCards() {
        val id=chapter?.id ?: return
        removeRevisionCards(listOf(id))
        revisionCardsChapterId=id
    }
    fun keyPoints(c: Chapter): List<String> = keyPointsByChapter[c.id].orEmpty()
    fun saveKeyPoints(c: Chapter, text: String) {
        if(subjects.none { c in it.chapters }) return
        val points=text.lines().map { it.trim().removePrefix("•").trim() }.filter { it.isNotEmpty() }
        val saved=runCatching { JSONObject(prefs.getString("chapter_key_points","{}") ?: "{}") }.getOrNull()
        if(saved==null) { message("Unable to save key points","Your existing key points could not be read. Please try again.");return }
        if(points.isEmpty()) saved.remove(c.id) else saved.put(c.id,JSONArray(points))
        if(!prefs.edit().putString("chapter_key_points",saved.toString()).commit()) { message("Unable to save key points","Please try again.");return }
        if(points.isEmpty()) keyPointsByChapter.remove(c.id) else keyPointsByChapter[c.id]=points
    }
    private fun removeKeyPoints(ids: Collection<String>) {
        val saved=runCatching { JSONObject(prefs.getString("chapter_key_points","{}") ?: "{}") }.getOrNull() ?: return
        ids.forEach { saved.remove(it);keyPointsByChapter.remove(it) }
        prefs.edit().putString("chapter_key_points",saved.toString()).apply()
    }
    fun generateRevisionCards() {
        if(revisionCardsGenerating || !ensureChapter()) return
        val selected=chapter ?: return
        val chapterId=selected.id
        if (!hasRealMaterials(selected)) {
            message("No Study Materials", "Please upload a study PDF or add notes to this chapter before generating flashcards.")
            return
        }
        revisionCardsGenerating=true
        viewModelScope.launch {
            try {
                // 1. Try real FastAPI RAG flashcard endpoint
                awaitChapterSync(chapterId)
                val backendFc = withTimeoutOrNull(120_000) {
                    apiClient.generateFlashcards(chapterId, 6)
                }
                if (backendFc != null) {
                    if (backendFc.isSuccess) {
                        val fcList = backendFc.getOrNull().orEmpty()
                        if (fcList.isNotEmpty()) {
                            val cards = fcList.map { dto ->
                                RevisionCard(
                                    question = dto.front,
                                    answer = dto.back,
                                    sourceDocument = dto.sourceDocument,
                                    locationLabel = dto.locationLabel
                                )
                            }
                            if (subjects.none { subject -> subject.chapters.any { it.id == chapterId } }) return@launch
                            saveRevisionCardsToPrefs(chapterId, cards)
                            if (chapter?.id == chapterId) {
                                revisionCardsChapterId = chapterId
                                revisionCards.clear()
                                revisionCards.addAll(cards)
                            }
                            refreshSubscription()
                            return@launch
                        }
                    } else {
                        val ex = backendFc.exceptionOrNull()
                        if (ex is QuotaExceededException) {
                            showLimitDialog("AI Flashcards", ex.userMessage)
                            refreshSubscription()
                            return@launch
                        }
                    }
                }

                // 2. The local AI (via the backend) couldn't make cards: say so instead of inventing any
                if (hasRealMaterials(selected)) applyFallbackRevisionCards(selected, chapterId)
                else message("No Study Materials", "This chapter has no study materials or notes to generate flashcards.")
            } catch(e: TimeoutCancellationException) {
                if (hasRealMaterials(selected)) applyFallbackRevisionCards(selected, chapterId)
            } catch(e: CancellationException) {
                throw e
            } catch(e: Exception) {
                if (hasRealMaterials(selected)) applyFallbackRevisionCards(selected, chapterId)
            } finally { revisionCardsGenerating=false }
        }
    }
    fun startChapterCreate() {
        if (subject == null) return
        editingChapterId=null
        chapterFormGeneration++
        go("add_chapter")
    }
    fun startChapterEdit(c: Chapter) {
        val owner = subjects.find { c in it.chapters } ?: return
        subjectId=owner.id
        chapterId=c.id
        editingChapterId=c.id
        chapterFormGeneration++
        go("add_chapter")
    }
    fun deleteChapter(c: Chapter) {
        val owner = subjects.find { c in it.chapters } ?: return
        c.materials.toList().forEach { deleteMaterial(it) }  // also frees them on the backend (Free plan counts uploads)
        owner.chapters.remove(c)
        removeRevisionCards(listOf(c.id))
        removeKeyPoints(listOf(c.id))
        quizAttempts.removeAll { it.chapterId == c.id }
        if (editingChapterId == c.id) editingChapterId=null
        persist()
    }
    fun startMaterialCreate() {
        if (chapter == null) return
        editingMaterialId=null
        materialFormGeneration++
        go("material")
    }
    fun startMaterialEdit(m: Material) {
        val owner=subjects.firstNotNullOfOrNull { s -> s.chapters.find { c -> c.materials.any { it.id == m.id } }?.let { s to it } } ?: return
        subjectId=owner.first.id
        chapterId=owner.second.id
        editingMaterialId=m.id
        materialFormGeneration++
        go("material")
    }
    fun updateMaterial(id: String, name: String, description: String, detail: String, uri: String, mime: String): Boolean {
        val owner=subjects.flatMap { it.chapters }.firstOrNull { c -> c.materials.any { it.id == id } } ?: return false
        val index=owner.materials.indexOfFirst { it.id == id }
        val old=owner.materials[index]
        owner.materials[index]=old.copy(name=name,description=description,detail=detail,uri=uri,mime=mime,cloudPath=if(uri==old.uri) old.cloudPath else "")
        persist()
        if (MATERIAL_CLOUD_ENABLED && old.cloudPath.isNotBlank() && uri != old.uri) {
            val uid = sessionUid
            if (uid != null) {
                viewModelScope.launch {
                    runCatching { MaterialCloudStorage(getApplication(), uid).delete(old.cloudPath) }
                }
            }
        }
        return true
    }
    fun deleteMaterial(m: Material) {
        val owner=subjects.flatMap { it.chapters }.firstOrNull { c -> c.materials.any { it.id == m.id } } ?: return
        owner.materials.removeAll { it.id == m.id }
        if(editingMaterialId == m.id) editingMaterialId=null
        if(viewingMaterial?.id == m.id) viewingMaterial=null
        try {
            val localFile = java.io.File(getApplication<Application>().filesDir, "materials/${m.id}.pdf")
            if (localFile.exists()) localFile.delete()
            if (m.uri.isNotBlank()) {
                val f = java.io.File(m.uri)
                if (f.exists() && f.parentFile?.name == "materials") f.delete()
            }
        } catch (_: Exception) {}
        persist()
        viewModelScope.launch {
            runCatching { apiClient.deleteMaterial(m.id) }
        }
        if (MATERIAL_CLOUD_ENABLED && m.cloudPath.isNotBlank()) {
            val uid = sessionUid
            if (uid != null) {
                viewModelScope.launch {
                    runCatching { MaterialCloudStorage(getApplication(), uid).delete(m.cloudPath) }
                }
            }
        }
    }
    var noteVersions = mutableStateListOf<NoteVersion>()
    var noteSaveStatus by mutableStateOf("Saved")
    var isGeneratingNotes by mutableStateOf(false)
    var isImprovingNote by mutableStateOf(false)
    private var autoSaveJob: kotlinx.coroutines.Job? = null

    fun loadNoteVersions(c: Chapter) {
        val repo = repository ?: return
        viewModelScope.launch {
            val versions = withContext(Dispatchers.IO) {
                repo.noteVersions(c.id).map {
                    NoteVersion(it.id, it.chapterId, it.title, it.content, it.createdAt, it.triggerSource)
                }
            }
            noteVersions.clear()
            noteVersions.addAll(versions)
        }
    }

    fun saveNoteSnapshot(c: Chapter, triggerSource: String = "Manual Edit") {
        if (c.notes.isBlank()) return
        val repo = repository ?: return
        val title = c.noteTitle.ifBlank { "Chapter ${c.number} Notes" }
        val version = NoteVersionEntity(
            id = java.util.UUID.randomUUID().toString(),
            chapterId = c.id,
            title = title,
            content = c.notes,
            createdAt = System.currentTimeMillis(),
            triggerSource = triggerSource
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.saveNoteVersion(version) }
            loadNoteVersions(c)
        }
    }

    fun restoreNoteVersion(c: Chapter, version: NoteVersion, onComplete: () -> Unit) {
        if (c.notes.isNotBlank()) {
            saveNoteSnapshot(c, "Backup before restore")
        }
        c.notes = version.content
        c.noteTitle = version.title
        c.hasNotes = version.content.isNotBlank()
        c.noteUpdatedAt = System.currentTimeMillis()
        c.lastStudiedAt = System.currentTimeMillis()
        recordStudyActivity("notes", c.lastStudiedAt)
        persist()
        loadNoteVersions(c)
        onComplete()
    }

    fun scheduleAutoSave(c: Chapter, content: String, title: String) {
        c.notes = content
        c.noteTitle = title
        c.hasNotes = content.isNotBlank()
        noteSaveStatus = "Saving..."
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            kotlinx.coroutines.delay(1500)
            performSaveNote(c, content, title, isAutoSave = true)
        }
    }

    fun performSaveNote(c: Chapter, content: String, title: String, isAutoSave: Boolean = false) {
        autoSaveJob?.cancel()
        try {
            c.notes = content
            c.noteTitle = title
            c.hasNotes = content.isNotBlank()
            c.noteUpdatedAt = System.currentTimeMillis()
            c.lastStudiedAt = System.currentTimeMillis()
            recordStudyActivity("notes", c.lastStudiedAt)
            persist()
            noteSaveStatus = "Saved"

            val lastVer = noteVersions.firstOrNull()
            val now = System.currentTimeMillis()
            if (content.isNotBlank() && (lastVer == null || (now - lastVer.createdAt > 120_000 && Math.abs(content.length - lastVer.content.length) > 15))) {
                saveNoteSnapshot(c, if (isAutoSave) "Auto-save snapshot" else "Manual edit")
            }
        } catch (e: Exception) {
            noteSaveStatus = "Save Failed"
        }
    }

    fun savePersonalNote(c: Chapter, text: String, title: String? = null) {
        if(subjects.none { c in it.chapters }) return
        val effectiveTitle = title ?: c.noteTitle.ifBlank { "Chapter ${c.number} Notes" }
        performSaveNote(c, text, effectiveTitle, isAutoSave = false)
    }

    fun deletePersonalNote(c: Chapter) {
        if(subjects.none { c in it.chapters }) return
        if (c.notes.isNotBlank()) {
            saveNoteSnapshot(c, "Backup before delete")
        }
        c.notes=""
        c.noteTitle=""
        c.hasNotes=false
        c.lastStudiedAt=System.currentTimeMillis()
        c.noteUpdatedAt=System.currentTimeMillis()
        persist()
    }

    fun generateNotesWithBackend(
        c: Chapter,
        materialId: String? = null,
        topic: String? = null,
        onSuccess: (GeneratedNotesDto) -> Unit,
        onError: (String) -> Unit
    ) {
        if (isGeneratingNotes) return
        isGeneratingNotes = true
        viewModelScope.launch {
            try {
                val res = kotlinx.coroutines.withTimeoutOrNull(120_000) {
                    apiClient.generateNotes(chapterId = c.id, materialId = materialId, topic = topic)
                }
                if (res != null && res.isSuccess) {
                    val dto = res.getOrNull()!!
                    refreshSubscription()
                    onSuccess(dto)
                } else if (res != null && res.exceptionOrNull() is QuotaExceededException) {
                    val quotaEx = res.exceptionOrNull() as QuotaExceededException
                    showLimitDialog("AI Notes Generator", quotaEx.userMessage)
                    refreshSubscription()
                    onError(quotaEx.userMessage)
                } else {
                    val err = res?.exceptionOrNull()?.message ?: "AI Note generation failed. Please verify connection."
                    onError(err)
                }
            } finally {
                isGeneratingNotes = false
            }
        }
    }

    fun improveNoteWithBackend(
        text: String,
        action: String,
        onSuccess: (ImprovedNoteDto) -> Unit,
        onError: (String) -> Unit
    ) {
        if (isImprovingNote) return
        isImprovingNote = true
        viewModelScope.launch {
            try {
                val res = kotlinx.coroutines.withTimeoutOrNull(120_000) {
                    apiClient.improveNote(text = text, action = action)
                }
                if (res != null && res.isSuccess) {
                    val dto = res.getOrNull()!!
                    refreshSubscription()
                    onSuccess(dto)
                } else if (res != null && res.exceptionOrNull() is QuotaExceededException) {
                    val quotaEx = res.exceptionOrNull() as QuotaExceededException
                    showLimitDialog("Improve with AI", quotaEx.userMessage)
                    refreshSubscription()
                    onError(quotaEx.userMessage)
                } else {
                    val err = res?.exceptionOrNull()?.message ?: "AI Note enhancement failed. Please verify connection."
                    onError(err)
                }
            } finally {
                isImprovingNote = false
            }
        }
    }

    fun loadPdfHighlightsAndAnnotations(documentId: String) {
        viewModelScope.launch {
            try {
                val repo = repository ?: return@launch
                pdfHighlights = repo.pdfHighlights(documentId)
                pdfAnnotations = repo.pdfAnnotations(documentId)
            } catch (e: Exception) {
                android.util.Log.e("DemoState", "Failed to load PDF highlights/annotations", e)
            }
        }
    }

    fun savePdfHighlight(
        documentId: String,
        pageNumber: Int,
        text: String,
        colorHex: String,
        rectsJson: String,
        onSaved: ((PdfHighlightEntity) -> Unit)? = null
    ) {
        viewModelScope.launch {
            try {
                val repo = repository ?: return@launch
                val entity = PdfHighlightEntity(
                    id = "hl_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}",
                    documentId = documentId,
                    pageNumber = pageNumber,
                    selectedText = text,
                    colorHex = colorHex,
                    rectsJson = rectsJson,
                    createdAt = System.currentTimeMillis()
                )
                repo.savePdfHighlight(entity)
                pdfHighlights = (pdfHighlights + entity).sortedBy { it.pageNumber }
                onSaved?.invoke(entity)
            } catch (e: Exception) {
                android.util.Log.e("DemoState", "Failed to save PDF highlight", e)
            }
        }
    }

    fun deletePdfHighlight(id: String) {
        viewModelScope.launch {
            try {
                val repo = repository ?: return@launch
                repo.deletePdfHighlight(id)
                pdfHighlights = pdfHighlights.filterNot { it.id == id }
                val associatedAnn = pdfAnnotations.firstOrNull { it.highlightId == id }
                if (associatedAnn != null) {
                    repo.deletePdfAnnotation(associatedAnn.id)
                    pdfAnnotations = pdfAnnotations.filterNot { it.id == associatedAnn.id }
                }
            } catch (e: Exception) {
                android.util.Log.e("DemoState", "Failed to delete PDF highlight", e)
            }
        }
    }

    fun savePdfAnnotation(
        highlightId: String,
        documentId: String,
        pageNumber: Int,
        note: String
    ) {
        viewModelScope.launch {
            try {
                val repo = repository ?: return@launch
                val existing = pdfAnnotations.firstOrNull { it.highlightId == highlightId }
                val now = System.currentTimeMillis()
                val entity = existing?.copy(note = note, updatedAt = now) ?: PdfAnnotationEntity(
                    id = "ann_${now}_${java.util.UUID.randomUUID().toString().take(6)}",
                    highlightId = highlightId,
                    documentId = documentId,
                    pageNumber = pageNumber,
                    note = note,
                    createdAt = now,
                    updatedAt = now
                )
                repo.savePdfAnnotation(entity)
                pdfAnnotations = if (existing != null) {
                    pdfAnnotations.map { if (it.id == entity.id) entity else it }
                } else {
                    (pdfAnnotations + entity).sortedBy { it.pageNumber }
                }
            } catch (e: Exception) {
                android.util.Log.e("DemoState", "Failed to save PDF annotation", e)
            }
        }
    }

    fun deletePdfAnnotation(id: String) {
        viewModelScope.launch {
            try {
                val repo = repository ?: return@launch
                repo.deletePdfAnnotation(id)
                pdfAnnotations = pdfAnnotations.filterNot { it.id == id }
            } catch (e: Exception) {
                android.util.Log.e("DemoState", "Failed to delete PDF annotation", e)
            }
        }
    }


    fun saveHighlightToSmartNotes(
        highlightText: String,
        documentName: String,
        pageNumber: Int,
        targetChapter: Chapter,
        customComment: String? = null
    ): Boolean {
        val trimmed = highlightText.trim()
        if (targetChapter.notes.contains(trimmed)) {
            return false
        }
        val quoteBlock = buildString {
            if (targetChapter.notes.isNotBlank()) append("\n\n")
            append("> \"$trimmed\"\n")
            append("> *— Source: $documentName (Page $pageNumber)*\n")
            if (!customComment.isNullOrBlank()) {
                append("\n**Annotation**: ${customComment.trim()}\n")
            }
        }
        val newNotes = targetChapter.notes + quoteBlock
        val title = targetChapter.noteTitle.ifBlank { "Chapter ${targetChapter.number} Notes" }
        performSaveNote(targetChapter, newNotes, title, isAutoSave = false)
        return true
    }

    fun explainPdfPassageWithBackend(
        selectedText: String,
        chapterId: String?,
        materialId: String?,
        pageNumber: Int,
        style: String = "simple",
        onSuccess: (PdfExplainDto) -> Unit,
        onError: (String) -> Unit
    ) {
        if (isExplainingPdf) return
        isExplainingPdf = true
        viewModelScope.launch {
            try {
                val res = kotlinx.coroutines.withTimeoutOrNull(120_000) {
                    apiClient.explainPdfPassage(
                        selectedText = selectedText,
                        chapterId = chapterId,
                        materialId = materialId,
                        pageNumber = pageNumber,
                        style = style
                    )
                }
                if (res != null && res.isSuccess) {
                    val dto = res.getOrNull()!!
                    refreshSubscription()
                    onSuccess(dto)
                } else if (res != null && res.exceptionOrNull() is QuotaExceededException) {
                    val quotaEx = res.exceptionOrNull() as QuotaExceededException
                    showLimitDialog("Explain with AI", quotaEx.userMessage)
                    refreshSubscription()
                    onError(quotaEx.userMessage)
                } else {
                    val err = res?.exceptionOrNull()?.message ?: "AI explanation failed. Check network connection."
                    onError(err)
                }
            } finally {
                isExplainingPdf = false
            }
        }
    }

    fun ensureChapter(): Boolean {
        if(chapter != null) return true
        if(subject == null) message("Add a subject first", "Create a subject before adding chapters and study materials.")
        else message("Add a chapter first", "Create a chapter and add your study materials to use the study tools.")
        return false
    }
    fun generateChapterSummaryWithBackend(c: Chapter, onComplete: ((Boolean, String) -> Unit)? = null) {
        if (isGeneratingSummary) return
        isGeneratingSummary = true
        message("Generating AI Summary", "Analyzing your chapter documents...")
        viewModelScope.launch {
            try {
                val res = withTimeoutOrNull(120_000) { apiClient.generateSummary(c.id) }
                if (res != null && res.isSuccess) {
                    val sumDto = res.getOrNull()!!
                    c.summary = sumDto.summary
                    persist()
                    if (dialog?.title == "Generating AI Summary") dialog = null
                    val srcText = if (sumDto.sourcesUsed.isNotEmpty()) "from ${sumDto.sourcesUsed.joinToString(", ")}" else "from chapter documents"
                    message("Summary Updated", "Generated document-grounded summary $srcText.")
                    refreshSubscription()
                    onComplete?.invoke(true, sumDto.summary)
                } else if (res != null && res.exceptionOrNull() is QuotaExceededException) {
                    if (dialog?.title == "Generating AI Summary") dialog = null
                    val quotaEx = res.exceptionOrNull() as QuotaExceededException
                    showLimitDialog("AI Summary", quotaEx.userMessage)
                    refreshSubscription()
                    onComplete?.invoke(false, c.summary)
                } else {
                    if (dialog?.title == "Generating AI Summary") dialog = null
                    message("AI Backend Unavailable", "Could not reach the RAG backend. Your existing summary was kept intact.")
                    onComplete?.invoke(false, c.summary)
                }
            } catch (e: Exception) {
                if (dialog?.title == "Generating AI Summary") dialog = null
                message("AI Backend Unavailable", "Could not reach the RAG backend. Your existing summary was kept intact.")
                onComplete?.invoke(false, c.summary)
            } finally {
                isGeneratingSummary = false
            }
        }
    }

    var isGeneratingKeyPoints by mutableStateOf(false)
        private set

    fun generateKeyPointsWithBackend(c: Chapter, onComplete: ((Boolean, List<String>) -> Unit)? = null) {
        if (isGeneratingKeyPoints) return
        isGeneratingKeyPoints = true
        message("Extracting Key Points", "Analyzing your chapter documents...")
        viewModelScope.launch {
            try {
                val res = withTimeoutOrNull(120_000) { apiClient.generateKeyPoints(c.id) }
                if (res != null && res.isSuccess) {
                    val kpDto = res.getOrNull()!!
                    val points = kpDto.keyPoints
                    if (points.isNotEmpty()) {
                        saveKeyPoints(c, points.joinToString("\n"))
                        if (dialog?.title == "Extracting Key Points") dialog = null
                        val srcText = if (kpDto.sourcesUsed.isNotEmpty()) "from ${kpDto.sourcesUsed.joinToString(", ")}" else "from chapter documents"
                        message("Key Points Extracted", "Generated ${points.size} document-grounded key points $srcText.")
                        refreshSubscription()
                        onComplete?.invoke(true, points)
                    } else {
                        if (dialog?.title == "Extracting Key Points") dialog = null
                        message("No Key Points Found", "No key points could be extracted. Please make sure documents are uploaded to this chapter.")
                        onComplete?.invoke(false, emptyList())
                    }
                } else if (res != null && res.exceptionOrNull() is QuotaExceededException) {
                    if (dialog?.title == "Extracting Key Points") dialog = null
                    val quotaEx = res.exceptionOrNull() as QuotaExceededException
                    showLimitDialog("AI Key Points", quotaEx.userMessage)
                    refreshSubscription()
                    onComplete?.invoke(false, keyPoints(c))
                } else {
                    if (dialog?.title == "Extracting Key Points") dialog = null
                    message("AI Backend Unavailable", "Could not reach the RAG backend. Your existing key points were kept intact.")
                    onComplete?.invoke(false, keyPoints(c))
                }
            } catch (e: Exception) {
                if (dialog?.title == "Extracting Key Points") dialog = null
                message("AI Backend Unavailable", "Could not reach the RAG backend. Your existing key points were kept intact.")
                onComplete?.invoke(false, keyPoints(c))
            } finally {
                isGeneratingKeyPoints = false
            }
        }
    }

    fun askAiFromDocument(m: Material, page: Int) {
        val targetChapter = subjects.flatMap { it.chapters }.firstOrNull { c -> c.materials.any { it.id == m.id } }
        if (targetChapter != null) {
            val parentSub = subjects.firstOrNull { targetChapter in it.chapters }
            if (parentSub != null) subjectId = parentSub.id
            chapterId = targetChapter.id
        }
        val query = "Based on ${m.name} (Page $page), what are the key concepts and formulas covered on this page?"
        go("assistant")
        viewModelScope.launch {
            kotlinx.coroutines.delay(250)
            sendChatMessage(query)
        }
    }
    fun startQuiz() {
        if(quizGenerating || !ensureChapter()) return
        val selected = chapter ?: return
        val selectedId=selected.id
        val originRoute=route

        if (!hasRealMaterials(selected)) {
            message("No Study Materials", "This chapter has no study materials or notes. Please upload a PDF document or add study notes first before generating a quiz.")
            return
        }

        quizGenerating=true
        message("Preparing quiz","StudySnap AI is writing questions from your PDF on this laptop. The first quiz for a chapter can take 1–2 minutes; the next one is prepared in the background, so it opens much faster.")
        viewModelScope.launch {
            try {
                // 1. Try real FastAPI RAG quiz endpoint grounded on documents
                prefetchChapter(selectedId); awaitChapterSync(selectedId)
                val backendQuiz = withTimeoutOrNull(240_000) {
                    apiClient.generateQuiz(selectedId, 10)
                }
                if (backendQuiz != null) {
                    if (backendQuiz.isSuccess) {
                        val dtoList = backendQuiz.getOrNull().orEmpty()
                        if (dtoList.size >= 6) { // the local AI may return 6-10 valid questions
                            val questions = dtoList.map { dto ->
                                val cit = if (dto.sourceDocument.isNotBlank()) " [${dto.sourceDocument}${if (dto.locationLabel.isNotBlank()) ", ${dto.locationLabel}" else ""}]" else ""
                                Question(
                                    prompt = dto.prompt,
                                    answers = dto.answers,
                                    correct = dto.correct,
                                    explanation = dto.explanation + cit
                                )
                            }
                            if (chapter?.id == selectedId && route == originRoute) {
                                quizSourceType = "RAG_DOCUMENT"
                                activeQuizQuestions.clear()
                                activeQuizQuestions.addAll(questions)
                                answers.clear()
                                repeat(questions.size) { answers.add(-1) }
                                flags.clear()
                                repeat(questions.size) { flags.add(false) }
                                quizIndex = 0
                                reviewMode = false
                                if (dialog?.title == "Preparing quiz") dialog = null
                                refreshSubscription()
                                go("quiz")
                                return@launch
                            }
                        }
                    } else {
                        val ex = backendQuiz.exceptionOrNull()
                        if (ex is QuotaExceededException) {
                            if (dialog?.title == "Preparing quiz") dialog = null
                            showLimitDialog("Practice Quiz", ex.userMessage)
                            refreshSubscription()
                            return@launch
                        }
                    }
                }

                // 2. The local AI (via the backend) couldn't make a quiz: say so instead of inventing questions
                if (hasRealMaterials(selected)) applyFallbackQuiz(selected, selectedId, originRoute)
                else message("No Study Materials", "This chapter has no study materials or notes. Please upload a PDF document or add study notes first before generating a quiz.")
            } catch(e: TimeoutCancellationException) {
                if(chapter?.id==selectedId && route==originRoute) {
                    if (hasRealMaterials(selected)) applyFallbackQuiz(selected, selectedId, originRoute)
                    else message("Network Timeout", "Quiz generation timed out. Please check your backend connection.")
                }
            } catch(e: CancellationException) {
                throw e
            } catch(e: Exception) {
                if(chapter?.id==selectedId && route==originRoute) {
                    if (hasRealMaterials(selected)) applyFallbackQuiz(selected, selectedId, originRoute)
                    else message("Generation Error", "Failed to generate quiz: ${e.localizedMessage ?: "Unknown error"}")
                }
            } finally {
                if(dialog?.title=="Preparing quiz") dialog=null
                quizGenerating=false
            }
        }
    }

    /**
     * One-time cleanup of data the old offline generator left behind:
     * quiz attempts built from templates or with no saved questions (Review can't show them),
     * and flashcard sets with no source document. Real AI quizzes/cards are kept.
     */
    private fun removeUnusableStudyData() {
        if (prefs.getBoolean("cleanup_offline_data_v1", false)) return
        val details = runCatching { JSONObject(prefs.getString("quiz_attempts_details", "{}") ?: "{}") }.getOrElse { JSONObject() }
        fun isTemplate(id: String): Boolean = runCatching {
            val qs = details.getJSONObject(id).getJSONArray("questions")
            (0 until qs.length()).any { i ->
                val q = qs.getJSONObject(i)
                q.getString("prompt").startsWith("According to the notes for") ||
                    q.getString("explanation").startsWith("Directly stated in your chapter notes") ||
                    q.getString("explanation").startsWith("Academic study principle") ||
                    q.getString("explanation").startsWith("Prinsip pembelajaran")
            }
        }.getOrDefault(false)
        val bad = quizAttempts.filter { !details.has(it.id) || isTemplate(it.id) }.map { it.id }.toSet()
        quizAttempts.removeAll { it.id in bad }
        bad.forEach { details.remove(it) }

        val cards = runCatching { JSONObject(prefs.getString("revision_cards", "{}") ?: "{}") }.getOrElse { JSONObject() }
        cards.keys().asSequence().toList().forEach { chapterId ->
            val set = cards.getJSONArray(chapterId)
            val fromAi = (0 until set.length()).any { set.getJSONObject(it).optString("sourceDocument").isNotBlank() }
            if (!fromAi) cards.remove(chapterId)
        }
        if (!cards.has(revisionCardsChapterId)) revisionCards.clear()

        prefs.edit()
            .putString("quiz_attempts_details", details.toString())
            .putString("revision_cards", cards.toString())
            .putBoolean("cleanup_offline_data_v1", true)
            .apply()
        persist()
    }

    // When the AI can't produce a quiz/cards, say so plainly instead of generating template questions
    // (the old offline generator produced nonsense like "What is the role of Exam revision focus?").
    private fun applyFallbackQuiz(selected: Chapter, selectedId: String, originRoute: String) {
        if (dialog?.title == "Preparing quiz") dialog = null
        message(
            "Couldn't create an AI quiz",
            "StudySnap AI is busy or can't be reached right now. Please try again in a minute. If it keeps happening, check your internet connection or add a PDF to ${selected.title}."
        )
    }

    private fun applyFallbackRevisionCards(selected: Chapter, chapterId: String) {
        message(
            "Couldn't create flashcards",
            "StudySnap AI is busy or can't be reached right now. Please try again in a minute. If it keeps happening, check your internet connection or add a PDF to ${selected.title}."
        )
    }


    fun finishQuiz() {
        val currentSubject=subject ?: return
        val currentChapter=chapter ?: return
        if(activeQuizQuestions.size != answers.size) return
        val now=System.currentTimeMillis()
        currentChapter.quizCompleted=true
        currentChapter.lastStudiedAt=now
        recordStudyActivity("quiz", now)
        val attemptId = "qa$now"
        val attempt = QuizAttempt(attemptId, currentSubject.id, currentChapter.id, score, activeQuizQuestions.size, now)
        quizAttempts.add(0, attempt)
        saveQuizAttemptDetails(attemptId, activeQuizQuestions.toList(), answers.toList())
        persist()
        // Replace the finished quiz so Back from results returns to the chapter, not the submitted quiz
        if (routes.lastOrNull() == "quiz") routes.removeAt(routes.lastIndex)
        go("results")
    }

    fun saveQuizAttemptDetails(attemptId: String, questions: List<Question>, userAnswers: List<Int>) {
        runCatching {
            val root = JSONObject(prefs.getString("quiz_attempts_details", "{}") ?: "{}")
            val obj = JSONObject()
            val qArray = JSONArray()
            questions.forEach { q ->
                val qObj = JSONObject()
                    .put("prompt", q.prompt)
                    .put("answers", JSONArray(q.answers))
                    .put("correct", q.correct)
                    .put("explanation", q.explanation)
                qArray.put(qObj)
            }
            val aArray = JSONArray(userAnswers)
            obj.put("questions", qArray)
            obj.put("answers", aArray)
            root.put(attemptId, obj)
            prefs.edit().putString("quiz_attempts_details", root.toString()).apply()
        }
    }

    fun reviewQuizAttempt(attempt: QuizAttempt) {
        val owner = subjects.find { it.id == attempt.subjectId }
        val ch = owner?.chapters?.find { it.id == attempt.chapterId }
        if (owner != null && ch != null) {
            subjectId = owner.id
            chapterId = ch.id
        }
        val restored = runCatching {
            val root = JSONObject(prefs.getString("quiz_attempts_details", "{}") ?: "{}")
            val obj = root.optJSONObject(attempt.id)
            if (obj != null) {
                val qArray = obj.getJSONArray("questions")
                val aArray = obj.getJSONArray("answers")
                val questions = (0 until qArray.length()).map { i ->
                    val qObj = qArray.getJSONObject(i)
                    val choicesArr = qObj.getJSONArray("answers")
                    val choices = (0 until choicesArr.length()).map { choicesArr.getString(it) }
                    Question(
                        prompt = qObj.getString("prompt"),
                        answers = choices,
                        correct = qObj.getInt("correct"),
                        explanation = qObj.getString("explanation")
                    )
                }
                activeQuizQuestions.clear()
                activeQuizQuestions.addAll(questions)
                answers.clear()
                repeat(questions.size) { i ->
                    answers.add(if (i < aArray.length()) aArray.getInt(i) else -1)
                }
                flags.clear()
                repeat(questions.size) { flags.add(false) }
                quizIndex = 0
                reviewMode = true
                go("results")
                true
            } else false
        }.getOrDefault(false)

        if (!restored) {
            message("Past Attempt", "Score: ${attempt.score} / ${attempt.total} (${attempt.score * 100 / attempt.total}%)\nCompleted: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(attempt.completedAt))}")
        }
    }
    fun markSummaryViewed(c: Chapter) {
        if(subjects.none { c in it.chapters }) return
        if(c.summary.isNotBlank() && !c.summaryViewed) c.summaryViewed=true
        c.lastStudiedAt=System.currentTimeMillis()
        recordStudyActivity("summary", c.lastStudiedAt)
        persist()
    }
    fun showChapter() { val i=routes.indexOfLast { it=="chapter" }; if(i>=0) while(routes.size>i+1) routes.removeAt(routes.lastIndex) else root("chapter") }
    fun message(title: String, body: String) { dialog=DemoDialog(title,body) }
    fun edit(title: String, initial: String, save: (String)->Unit) { dialog=DemoDialog(title,"",initial,save) }
    fun confirm(title: String, body: String, label: String = "Confirm", destructive: Boolean = false, action: ()->Unit) {
        dialog=DemoDialog(title,body,confirm=action,confirmLabel=label,destructive=destructive)
    }
    private fun portableCloudCopy(): PortableStudyCopy {
        val nonDummyConversations = chatHistory.conversations.filterNot {
            (it.context.subjectId == "s1" || it.context.subjectId == "s2") ||
            (it.context.subjectName == "Subject 1" || it.context.subjectName == "Subject 2")
        }
        val nonDummyActive = if (nonDummyConversations.any { it.id == chatHistory.activeId }) chatHistory.activeId else nonDummyConversations.firstOrNull()?.id
        return PortableStudyCopy(buildSnapshot(),
            ChatHistoryJson.encode(nonDummyConversations, nonDummyActive),
            prefs.getString("chapter_key_points", "{}") ?: "{}",
            prefs.getString("revision_cards", "{}") ?: "{}")
    }

    private fun localLibraryIsEmpty(copy: PortableStudyCopy): Boolean {
        // Also inspect the preference copy so a failed Room load cannot hide existing data.
        val subjectsJson = prefs.getString("subjects", null)
        return (subjectsJson == null || JSONArray(subjectsJson).length() == 0) &&
            copy.snapshot.subjects.isEmpty() && copy.snapshot.chapters.isEmpty() &&
            copy.snapshot.materials.isEmpty() && copy.snapshot.quizAttempts.isEmpty() &&
            chatHistory.conversations.isEmpty() && chatHistory.pending.isEmpty() &&
            JSONObject(copy.keyPoints).length() == 0 && JSONObject(copy.revisionCards).length() == 0
    }

    /** Resume an interrupted restore before the library becomes editable. */
    private suspend fun finishCloudRestore(raw: String) {
        val journal = JSONObject(raw)
        check(sessionUid != null && sessionUid == journal.getString("uid") &&
            authentication.restoreSession()?.uid == sessionUid) { "Sign in with the account that started the restore." }
        val revision = journal.getString("revision")
        val copy = CloudSnapshotCodec.decode(journal.getString("payload"))
        val localUris = journal.optJSONObject("localUris") ?: JSONObject()
        val restoredSnapshot = copy.snapshot.copy(materials = copy.snapshot.materials.map { material ->
            material.copy(uri = localUris.optString(material.id, ""))
        })
        val (conversations, active) = ChatHistoryJson.decode(copy.chatHistory)
        val validConversations = conversations.filterNot {
            (it.context.subjectId == "s1" || it.context.subjectId == "s2") ||
            (it.context.subjectName == "Subject 1" || it.context.subjectName == "Subject 2")
        }
        val validActive = if (validConversations.any { it.id == active }) active else validConversations.firstOrNull()?.id
        check(conversations.size == JSONObject(copy.chatHistory).getJSONArray("conversations").length())
        val target = checkNotNull(repository)
        val epoch = databaseGeneration.incrementAndGet()
        withContext(Dispatchers.IO) {
            databaseMutex.withLock {
                check(databaseGeneration.get() == epoch)
                target.replace(restoredSnapshot)
            }
        }
        applySnapshot(restoredSnapshot)
        chatHistory.restore(validConversations, validActive)
        keyPointsByChapter.clear()
        val saved = JSONObject(copy.keyPoints); val ids = saved.keys()
        while (ids.hasNext()) {
            val id = ids.next(); val values = saved.getJSONArray(id)
            keyPointsByChapter[id] = (0 until values.length()).map { values.getString(it) }
        }
        revisionCards.clear(); revisionCardsChapterId = ""
        check(prefs.edit().putString("chapter_key_points", copy.keyPoints)
            .putString("revision_cards", copy.revisionCards).putString("cloud_revision", revision)
            .putString("cloud_base_payload", CloudSnapshotCodec.encode(copy))
            .putBoolean("room_library_ready", true).commit())
        persist()
        // A synchronous commit flushes the preference writes before removing the recovery journal.
        check(prefs.edit().remove("cloud_restore_journal").commit())
        restoreChatContext()
        cloudRestoreError = false; cloudRestoreLocked = false
    }

    fun retryCloudRestore() {
        val journal = prefs.getString("cloud_restore_journal", null) ?: return
        if (cloudSyncInProgress) return
        cloudSyncInProgress = true; cloudRestoreError = false; cloudRestoreLocked = true
        viewModelScope.launch {
            try { finishCloudRestore(journal); libraryReady = true }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { cloudRestoreError = true }
            finally { cloudSyncInProgress = false }
        }
    }

    fun restoreCloudBackup() {
        if (cloudSyncInProgress || cloudRestoreLocked) return
        val uid = sessionUid
        if (uid == null || authentication.restoreSession()?.uid != uid) {
            message("Restore backup", "Please sign in to your account first."); return
        }
        if (!libraryReady || chatHistory.pending.isNotEmpty() || revisionCardsGenerating || quizGenerating) {
            message("Restore backup", "Wait until your library and study tools finish loading, then try again."); return
        }
        cloudSyncInProgress = true
        viewModelScope.launch {
            try {
                val before = portableCloudCopy()
                val beforeEncoded = CloudSnapshotCodec.encode(before)
                val isEmpty = localLibraryIsEmpty(before)
                val base = prefs.getString("cloud_base_payload", null)
                val knownRevision = prefs.getString("cloud_revision", null)
                if (!isEmpty && (knownRevision == null || base == null || beforeEncoded != base)) {
                    message("Restore backup", "This device has local changes or has not been linked to this backup. Nothing was changed. Keep both copies until conflict resolution is available."); return@launch
                }
                val remote = CloudSyncRepository(uid).read()
                if (authentication.restoreSession()?.uid != uid) return@launch
                if (remote == null) { message("Restore backup", "No cloud backup was found for this account."); return@launch }
                val copy = CloudSnapshotCodec.decode(remote.payload)
                val decoded = ChatHistoryJson.decode(copy.chatHistory).first
                check(decoded.size == JSONObject(copy.chatHistory).getJSONArray("conversations").length())
                if (CloudSnapshotCodec.encode(portableCloudCopy()) != beforeEncoded || chatHistory.pending.isNotEmpty() || revisionCardsGenerating || quizGenerating) {
                    message("Restore backup", "The local library changed during restore. Nothing was changed; please try again."); return@launch
                }
                val localUris = JSONObject()
                if (!isEmpty) {
                    // A URI is device-specific. Only retain it if every portable material record is unchanged.
                    val oldMaterials = before.snapshot.materials.map { it.copy(uri = "") }.sortedBy { it.id }
                    val newMaterials = copy.snapshot.materials.sortedBy { it.id }
                    if (oldMaterials != newMaterials) {
                        message("Restore backup", "Materials changed on another device. Nothing was changed here; keep both copies until material conflict handling is available."); return@launch
                    }
                    before.snapshot.materials.forEach { localUris.put(it.id, it.uri) }
                }
                val journal = JSONObject().put("uid", uid).put("revision", remote.revision)
                    .put("payload", remote.payload).put("localUris", localUris).toString()
                check(prefs.edit().putString("cloud_restore_journal", journal).commit())
                cloudRestoreLocked = true
                finishCloudRestore(journal)
                message("Backup restored", if (isEmpty) "Study data and chat history were restored. Backed-up files can be opened when online; older files may need to be selected again." else "Study data and chat history were restored. Existing file links on this device were retained.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (prefs.contains("cloud_restore_journal")) { cloudRestoreLocked = true; cloudRestoreError = true }
                else message("Restore unavailable", "Could not read or validate the backup. Check your connection and Firebase permissions. Your local data was not changed.")
            } finally { cloudSyncInProgress = false }
        }
    }
    /** Inspect the server copy without changing the library on this device. */
    fun inspectCloudBackup() {
        if (cloudSyncInProgress) return
        val uid = sessionUid
        if (uid == null || authentication.restoreSession()?.uid != uid) {
            message("Cloud backup", "Please sign in to your account first."); return
        }
        cloudSyncInProgress = true
        viewModelScope.launch {
            try {
                val remote = CloudSyncRepository(uid).read()
                if (authentication.restoreSession()?.uid != uid) return@launch
                if (remote == null) {
                    message("Cloud backup", "No backup was found for this account.")
                } else {
                    val copy = CloudSnapshotCodec.decode(remote.payload)
                    val count = JSONObject(copy.chatHistory).getJSONArray("conversations").length()
                    val knownRevision = prefs.getString("cloud_revision", null)
                    val base = prefs.getString("cloud_base_payload", null)
                    val status = when {
                        !libraryReady || chatHistory.pending.isNotEmpty() || revisionCardsGenerating || quizGenerating ->
                            "Local status is unavailable while your library or study tools are loading."
                        knownRevision == null || base == null ->
                            "This device is not yet linked to this backup."
                        remote.revision != knownRevision ->
                            "The cloud backup has changed since this device last linked to it."
                        CloudSnapshotCodec.encode(portableCloudCopy()) != base ->
                            "This device has changes that are not in the backup."
                        else -> "The study data on this device matches its last backup."
                    }
                    message("Cloud backup", "Saved: ${copy.snapshot.subjects.size} subjects, ${copy.snapshot.chapters.size} chapters, ${copy.snapshot.materials.size} material records, ${copy.snapshot.quizAttempts.size} quiz attempts and $count conversations.\n\n$status\n\nFiles backed up: ${copy.snapshot.materials.count { it.cloudPath.isNotEmpty() }}.")
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                message("Cloud backup unavailable", "Could not read or validate the cloud copy. Check your connection and Firebase permissions. Your data on this device was not changed.")
            } finally { cloudSyncInProgress = false }
        }
    }
    /** Manual cloud copy: never overwrites a copy last changed on another device. */
    fun syncCloud() {
        if (cloudSyncInProgress) return
        val uid = sessionUid
        if (uid == null || authentication.restoreSession()?.uid != uid) {
            message("Cloud sync", "Please sign in to your account first."); return
        }
        if (!libraryReady || chatHistory.pending.isNotEmpty() || revisionCardsGenerating || quizGenerating) {
            message("Cloud backup", "Wait until your library and study tools finish loading, then try again."); return
        }
        fun portable() = portableCloudCopy()
        cloudSyncInProgress = true
        viewModelScope.launch {
            try {
                val initial = portable()
                val encoded = CloudSnapshotCodec.encode(initial)
                CloudSnapshotCodec.decode(encoded)
                val cloud = CloudSyncRepository(uid)
                val remote = cloud.read()
                if (authentication.restoreSession()?.uid != uid) return@launch
                if (CloudSnapshotCodec.encode(portable()) != encoded || chatHistory.pending.isNotEmpty() || revisionCardsGenerating || quizGenerating) {
                    message("Cloud sync", "Your data changed during sync. Please try again."); return@launch
                }
                val knownRevision = prefs.getString("cloud_revision", null)
                if (remote?.revision != knownRevision) {
                    message("Cloud backup needs attention", "The cloud copy is different from this device. Nothing was overwritten. Keep both devices' data until conflict handling is available."); return@launch
                }
                val storage = MaterialCloudStorage(getApplication(), uid)
                val uploaded = mutableMapOf<String, String>()
                for (material in initial.snapshot.materials) {
                    if (MATERIAL_CLOUD_ENABLED && material.cloudPath.isEmpty() && material.uri.isNotEmpty())
                        uploaded[material.id] = storage.upload(material.uri, material.mime)
                }
                if (authentication.restoreSession()?.uid != uid || portable().snapshot != initial.snapshot || CloudSnapshotCodec.encode(portable()) != encoded || chatHistory.pending.isNotEmpty() || revisionCardsGenerating || quizGenerating) {
                    message("Cloud sync", "Your data changed during upload. Please try again."); return@launch
                }
                if (uploaded.isNotEmpty()) {
                    subjects.forEach { subject -> subject.chapters.forEach { chapter ->
                        chapter.materials.indices.forEach { index ->
                            val material = chapter.materials[index]
                            uploaded[material.id]?.let { chapter.materials[index] = material.copy(cloudPath = it) }
                        }
                    } }
                    persist()
                }
                val updated = CloudSnapshotCodec.encode(portable())
                val revision = cloud.write(remote?.revision, updated)
                if (authentication.restoreSession()?.uid != uid) return@launch
                check(prefs.edit().putString("cloud_revision",revision).putString("cloud_base_payload",updated).commit())
                if (CloudSnapshotCodec.encode(portable()) == updated && chatHistory.pending.isEmpty() && !revisionCardsGenerating && !quizGenerating)
                    message("Cloud backup saved", if (MATERIAL_CLOUD_ENABLED) "Your study data, chat history and available files were backed up. Materials without a selected file are not included." else "Your study data and chat history were backed up. Original files are not included.")
                else message("Cloud backup saved", "A copy was saved, but your data changed during upload. Back up again to save the latest changes.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                message("Cloud sync unavailable", when (e) {
                    is CloudSyncConflict -> "The cloud copy changed on another device. Nothing was overwritten."
                    is CloudCopyTooLarge -> "Your study library is too large for one cloud backup. Your local data has not been changed."
                    is IllegalArgumentException -> "The library could not be saved or restored. It may be too large or contain invalid data."
                    else -> "Could not connect to cloud storage. Check your connection and Firebase permissions, then try again."
                })
            } finally { cloudSyncInProgress = false }
        }
    }
    fun persist() {
        reconcileSelection()
        subjects.forEach { s -> s.chapters.forEach { it.refreshProgress() };s.refreshProgress() }
        val array=JSONArray()
        subjects.forEach { s ->
            val o=JSONObject().put("id",s.id).put("name",s.name).put("code",s.code).put("description",s.description).put("icon",s.icon).put("color",s.color).put("progress",s.progress)
            val chapters=JSONArray()
            s.chapters.forEach { c ->
                val mats=JSONArray(); c.materials.forEach { m -> mats.put(JSONObject().put("id",m.id).put("name",m.name).put("detail",m.detail).put("uri",m.uri).put("mime",m.mime).put("description",m.description).put("cloudPath",m.cloudPath)) }
                chapters.put(JSONObject().put("id",c.id).put("name",c.name).put("number",c.number).put("icon",c.icon).put("description",c.description).put("files",c.files).put("progress",c.progress).put("summary",c.summary).put("notes",c.notes).put("noteTitle",c.noteTitle).put("noteUpdatedAt",c.noteUpdatedAt).put("hasNotes",c.notes.isNotBlank()).put("summaryViewed",c.summaryViewed).put("quizCompleted",c.quizCompleted).put("lastStudiedAt",c.lastStudiedAt).put("materials",mats))
            }
            array.put(o.put("chapters",chapters))
        }
        prefs.edit().putString("subjects",array.toString()).putString("name",displayName).putString("email",email).putString("profile_major",major).putString("profile_university",university).putInt("profile_study_goal",dailyStudyGoalMinutes).putInt("profile_avatar_color",avatarThemeIndex).putString("profile_avatar_path",avatarPhotoPath).putBoolean("pro",pro).putBoolean("notifications",notifications).apply()
        val snapshot=buildSnapshot()
        // Older queued snapshots must not overwrite a newer edit.
        val epoch = databaseGeneration.incrementAndGet()
        if(repository!=null)viewModelScope.launch { runCatching { saveSnapshot(snapshot, epoch) } }
    }
    private fun load() {
        val stored=prefs.getString("subjects",null)
        if(stored!=null) runCatching {
            val a=JSONArray(stored)
            for(i in 0 until a.length()) {
                val o=a.getJSONObject(i)
                val sId=o.getString("id")
                val sName=o.getString("name")
                if((sId == "s1" || sId == "s2") && (sName == "Subject 1" || sName == "Subject 2")) continue
                val s=Subject(sId,sName,o.optString("code"),o.optString("description"),o.getString("icon"),o.getLong("color"),o.getInt("progress"))
                val cc=o.getJSONArray("chapters")
                for(j in 0 until cc.length()) {
                    val x=cc.getJSONObject(j)
                    val c=Chapter(x.getString("id"),x.getString("name"),x.getInt("number"),x.getString("icon"),x.optString("description"),x.getInt("files"),x.getInt("progress"))
                    c.summary=x.getString("summary");c.notes=x.optString("notes");c.noteTitle=x.optString("noteTitle");c.noteUpdatedAt=x.optLong("noteUpdatedAt");c.hasNotes=c.notes.isNotBlank();c.summaryViewed=x.optBoolean("summaryViewed");c.quizCompleted=x.optBoolean("quizCompleted");c.lastStudiedAt=x.optLong("lastStudiedAt")
                    val mm=x.getJSONArray("materials")
                    for(k in 0 until mm.length()) {
                        val m=mm.getJSONObject(k)
                        val mName=m.getString("name")
                        if((mName == "Lecture Notes.pdf" || mName == "Tutorial Notes.pdf" || mName == "Reference Material.docx") && m.optString("uri").isBlank() && m.optString("cloudPath").isBlank()) continue
                        c.materials.add(Material(m.getString("id"),mName,m.getString("detail"),m.optString("uri"),m.optString("mime"),m.optString("description"),m.optString("cloudPath")))
                    }
                    s.chapters.add(c)
                }
                subjects.add(s)
            }
        }.onFailure { subjects.clear() }
        if(prefs.getBoolean("preview_mode",false) && subjects.isEmpty()) {
            for(i in 1..2) {
                val s=Subject("s$i","Subject $i",icon=if(i==1) "menu_book" else "folder", color=if(i==1) 0xFF4338CA else 0xFF712AE2,initialProgress=if(i==1)65 else 40)
                val counts=if(i==1) listOf(4,5,4,3,2) else listOf(3,3,3,3)
                counts.forEachIndexed { j,count ->
                    val c=Chapter("s${i}c${j+1}","",j+1,initialFiles=count,initialProgress=listOf(100,80,60,30,0)[j])
                    c.materials.addAll(listOf(Material("${c.id}m1","Lecture Notes.pdf","2.4 MB • Added 2 days ago"),Material("${c.id}m2","Tutorial Notes.pdf","1.8 MB • Added yesterday"),Material("${c.id}m3","Reference Material.docx","850 KB • Added Oct 12",mime="application/vnd.openxmlformats-officedocument.wordprocessingml.document")).take(count))
                    s.chapters.add(c)
                }
                subjects.add(s)
            }
        }
        subjects.forEach { s -> s.chapters.forEach { it.refreshProgress() };s.refreshProgress() }
        reconcileSelection()
    }

    private fun buildSnapshot(): StudySnapshot {
        val storedSubjects=subjects.map { StoredSubject(it.id,it.name,it.code,it.description,it.icon,it.color) }
        val storedChapters=subjects.flatMap { s -> s.chapters.map { c ->
            StoredChapter(c.id,s.id,c.name,c.number,c.icon,c.description,c.summary,c.notes,c.summaryViewed,c.quizCompleted,c.lastStudiedAt,c.noteTitle,c.noteUpdatedAt)
        } }
        val storedMaterials=subjects.flatMap { s -> s.chapters.flatMap { c -> c.materials.map { m ->
            StoredMaterial(m.id,c.id,m.name,m.detail,m.uri,m.mime,m.description,m.cloudPath)
        } } }
        return StudySnapshot(storedSubjects,storedChapters,storedMaterials,quizAttempts.toList())
    }

    private suspend fun saveSnapshot(snapshot: StudySnapshot, epoch: Long) {
        val target=repository ?: return
        val saved = withContext(Dispatchers.IO) { databaseMutex.withLock {
            if (databaseGeneration.get() != epoch) false else { target.replace(snapshot); true }
        } }
        if (saved) prefs.edit().putBoolean("room_library_ready",true).apply()
    }

    private fun applySnapshot(snapshot: StudySnapshot) {
        val nonDummySubjects = snapshot.subjects.filterNot { (it.id == "s1" || it.id == "s2") && (it.name == "Subject 1" || it.name == "Subject 2") }
        val restored=nonDummySubjects.map { item -> Subject(item.id,item.name,item.code,item.description,item.icon,item.color) }
        val subjectById=restored.associateBy { it.id }
        val chapterById=mutableMapOf<String,Chapter>()
        snapshot.chapters.filter { it.subjectId in subjectById }.forEach { item ->
            val chapter=Chapter(item.id,item.name,item.number,item.icon,item.description).also {
                it.summary=item.summary
                it.notes=item.notes
                it.noteTitle=item.noteTitle
                it.noteUpdatedAt=item.noteUpdatedAt
                it.hasNotes=item.notes.isNotBlank()
                it.summaryViewed=item.summaryViewed
                it.quizCompleted=item.quizCompleted
                it.lastStudiedAt=item.lastStudiedAt
            }
            subjectById[item.subjectId]?.chapters?.add(chapter)
            chapterById[item.id]=chapter
        }
        snapshot.materials.forEach { item ->
            if((item.name == "Lecture Notes.pdf" || item.name == "Tutorial Notes.pdf" || item.name == "Reference Material.docx") && item.uri.isBlank() && item.cloudPath.isBlank()) return@forEach
            chapterById[item.chapterId]?.materials?.add(
                Material(item.id,item.name,item.detail,item.uri,item.mime,item.description,item.cloudPath)
            )
        }
        restored.forEach { s -> s.chapters.forEach { it.refreshProgress() };s.refreshProgress() }
        subjects.clear();subjects.addAll(restored)
        quizAttempts.clear();quizAttempts.addAll(snapshot.quizAttempts.filter { it.subjectId in subjectById }.sortedByDescending { it.completedAt })
        syncStudyActivityDates()
        reconcileSelection()
        if (nonDummySubjects.size != snapshot.subjects.size) {
            persist()
        }
    }
}
data class DemoDialog(val title: String, val body: String, val initial: String? = null, val save: ((String)->Unit)? = null,
    val confirm: (()->Unit)? = null, val confirmLabel: String = "Confirm", val destructive: Boolean = false)
