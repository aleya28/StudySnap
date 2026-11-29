package com.studysnap.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class CitationDto(
    val filename: String,
    val pageNumber: Int?,
    val locationLabel: String,
    val excerpt: String,
    val similarityScore: Float
)

data class RagAnswerDto(
    val answer: String,
    val citations: List<CitationDto>,
    val sourceChunksFound: Int,
    val language: String,
    val engineMode: String,
    val modelUsed: String
)

data class QuizQuestionDto(
    val prompt: String,
    val answers: List<String>,
    val correct: Int,
    val explanation: String,
    val sourceDocument: String,
    val locationLabel: String,
    val pageNumber: Int?
)

data class FlashcardDto(
    val front: String,
    val back: String,
    val sourceDocument: String,
    val locationLabel: String,
    val pageNumber: Int?
)

data class SummaryDto(
    val summary: String,
    val sourcesUsed: List<String>,
    val engineMode: String
)

data class KeyPointsDto(
    val keyPoints: List<String>,
    val sourcesUsed: List<String>,
    val engineMode: String
)

data class GeneratedNotesDto(
    val title: String,
    val content: String,
    val isDocumentGrounded: Boolean,
    val sourcesUsed: List<String>,
    val engineMode: String,
    val modelUsed: String
)

data class ImprovedNoteDto(
    val improvedText: String,
    val action: String,
    val modelUsed: String
)

data class PdfExplainDto(
    val explanation: String,
    val style: String,
    val simple: String,
    val detailed: String,
    val example: String,
    val terms: String,
    val citations: List<CitationDto>,
    val grounded: Boolean,
    val modelUsed: String
)


class QuotaExceededException(val userMessage: String) : IOException(userMessage)

data class SubscriptionQuotaStatus(
    val userId: String = "",
    val tier: String = "FREE",
    val status: String = "ACTIVE",
    val resetPeriod: String = "DAILY_UTC",
    val resetAtUtc: String = "",
    val limits: Map<String, Int> = emptyMap(),
    val usage: Map<String, Int> = emptyMap(),
    val remaining: Map<String, Int> = emptyMap(),
    val featureLabels: Map<String, String> = emptyMap()
) {
    val isPro: Boolean get() = tier.equals("PRO", ignoreCase = true)
    fun getRemaining(feature: String): Int = remaining[feature] ?: if (isPro) 999999 else 0
    fun getLimit(feature: String): Int = limits[feature] ?: if (isPro) 999999 else 0
    fun getUsed(feature: String): Int = usage[feature] ?: 0
}

data class UploadResultDto(
    val status: String,
    val materialId: String,
    val filename: String,
    val totalUnits: Int,
    val chunksIndexed: Int,
    val message: String
)

class StudyApiClient(
    private val context: Context,
    private val prefs: SharedPreferences
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // The laptop address belongs to the device, not the account, so every account on this phone shares it
    private val net: SharedPreferences = context.getSharedPreferences("studysnap_device", Context.MODE_PRIVATE)

    // Short timeouts: only used to find which address (Wi-Fi or USB) is answering
    private val probe = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS) // local Ollama can take ~1-2 min for a 10-question quiz
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        // No silent retries: a retried AI request was processed twice and doubled the wait
        .retryOnConnectionFailure(false)
        // USB unplugged or Wi-Fi changed: the request never reached the laptop, so it is safe to
        // find the address that answers now and send it there instead
        .addInterceptor { chain ->
            val req = chain.request()
            try {
                chain.proceed(req)
            } catch (e: IOException) {
                val neverConnected = e is java.net.ConnectException || e is java.net.NoRouteToHostException ||
                    (e is java.net.SocketTimeoutException && e.message.orEmpty().contains("connect", true))
                val origin = "${req.url.scheme}://${req.url.host}:${req.url.port}"
                val alt = if (neverConnected) findBackend(exclude = origin) else null
                if (alt == null) throw e
                chain.proceed(req.newBuilder().url(req.url.toString().replaceFirst(origin, alt)).build())
            }
        }
        .build()

    private fun isStudySnap(target: String, client: OkHttpClient = probe) = runCatching {
        client.newCall(Request.Builder().url("$target/health").get().build()).execute()
            .use { it.isSuccessful && it.body?.string().orEmpty().contains("StudySnap") }
    }.getOrDefault(false)

    private val scanProbe = OkHttpClient.Builder()
        .connectTimeout(700, TimeUnit.MILLISECONDS).readTimeout(1500, TimeUnit.MILLISECONDS).build()

    /** No setup screen: look for the laptop on every local network this phone is on (Wi-Fi or hotspot). */
    private fun scanLocalNetwork(): String? {
        val prefixes = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<java.net.Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress?.substringBeforeLast('.') }
                .distinct()
        }.getOrDefault(emptyList())
        if (prefixes.isEmpty()) return null
        val pool = java.util.concurrent.Executors.newFixedThreadPool(64)
        return try {
            val tasks = prefixes.flatMap { p -> (1..254).map { "http://$p.$it:8001" } }.map { url ->
                java.util.concurrent.Callable { if (isStudySnap(url, scanProbe)) url else throw IOException("no") }
            }
            runCatching { pool.invokeAny(tasks, 8, TimeUnit.SECONDS) }.getOrNull()
        } finally { pool.shutdownNow() }
    }

    /** Last working address, then USB (adb reverse), then the emulator host, then a scan of the Wi-Fi. */
    private fun findBackend(exclude: String? = null): String? {
        val quick = listOfNotNull(net.getString("active_backend_ip", null), "http://127.0.0.1:8001", "http://10.0.2.2:8001")
            .distinct().filter { it != exclude }
        val found = quick.firstOrNull { isStudySnap(it) } ?: scanLocalNetwork()?.takeIf { it != exclude }
        if (found != null) net.edit().putString("active_backend_ip", found).apply()
        return found
    }

    val baseUrl: String
        get() {
            val cached = net.getString("active_backend_ip", null)
            if (!cached.isNullOrBlank()) return cached
            val isEmulator = Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("google_sdk") || Build.MODEL.contains("Emulator")
            return if (isEmulator) "http://10.0.2.2:8001" else "http://127.0.0.1:8001"
        }

    suspend fun getAuthToken(): String = withContext(Dispatchers.IO) {
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        if (user == null || prefs.getBoolean("preview_mode", false)) {
            return@withContext "demo_local_token"
        }
        suspendCancellableCoroutine { cont ->
            user.getIdToken(false)
                .addOnSuccessListener { res ->
                    val token = res.token
                    if (cont.isActive) {
                        cont.resume(token ?: "demo_local_token")
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) {
                        cont.resume("demo_local_token")
                    }
                }
        }
    }

    suspend fun checkHealth(): Result<Boolean> = withContext(Dispatchers.IO) {
        if (findBackend() != null) Result.success(true) else Result.failure(IOException("Cannot reach StudySnap backend"))
    }

    /** Ask a question about a file attached in chat. Returns the AI's answer text. */
    suspend fun askAboutAttachment(uri: Uri, filename: String, mime: String, question: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IOException("Could not read the attached file.")
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", filename.ifBlank { "attachment" }, bytes.toRequestBody(mime.ifBlank { "application/octet-stream" }.toMediaType()))
                .addFormDataPart("question", question)
                .build()
            val req = Request.Builder()
                .url("$baseUrl/api/chat/attachment")
                .addHeader("Authorization", "Bearer ${getAuthToken()}")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "Couldn't read the attachment")
                JSONObject(bodyStr).optString("answer")
            }
        }
    }

    suspend fun uploadMaterial(
        uri: Uri,
        filename: String,
        mime: String,
        chapterId: String,
        materialId: String
    ): Result<UploadResultDto> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = if (uri.scheme == "content") {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } else {
                val f = File(uri.path ?: uri.toString())
                if (f.exists()) f.readBytes() else context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: throw IOException("Could not read document bytes from URI: $uri")

            val token = getAuthToken()
            val mediaType = (mime.ifBlank { "application/octet-stream" }).toMediaType()
            val filePart = bytes.toRequestBody(mediaType)

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", filename, filePart)
                .addFormDataPart("chapter_id", chapterId)
                .addFormDataPart("material_id", materialId)
                .build()

            val req = Request.Builder()
                .url("$baseUrl/api/documents/upload")
                .addHeader("Authorization", "Bearer $token")
                .post(body)
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "Upload failed")
                val json = JSONObject(bodyStr)
                UploadResultDto(
                    status = json.optString("status", "success"),
                    materialId = json.optString("material_id", materialId),
                    filename = json.optString("filename", filename),
                    totalUnits = json.optInt("total_units", 1),
                    chunksIndexed = json.optInt("chunks_indexed", 0),
                    message = json.optString("message", "Document indexed successfully.")
                )
            }
        }
    }

    suspend fun queryRag(
        query: String,
        chapterId: String,
        chatHistory: List<ChatMessage> = emptyList(),
        mode: String = "ask_ai",
        teachingAction: String? = null
    ): Result<RagAnswerDto> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val historyJson = JSONArray()
            chatHistory.takeLast(6).forEach { msg ->
                val obj = JSONObject()
                obj.put("user", msg.user)
                obj.put("text", msg.text)
                historyJson.put(obj)
            }

            val payload = JSONObject()
            payload.put("query", query)
            payload.put("chapter_id", chapterId)
            payload.put("chat_history", historyJson)
            payload.put("mode", mode)
            if (teachingAction != null) {
                payload.put("teaching_action", teachingAction)
            }

            val req = Request.Builder()
                .url("$baseUrl/api/chat/query")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "RAG query failed")
                parseRagAnswer(JSONObject(bodyStr))
            }
        }
    }

    private fun parseRagAnswer(json: JSONObject): RagAnswerDto {
        val citationsArray = json.optJSONArray("citations") ?: JSONArray()
        val citations = mutableListOf<CitationDto>()
        for (i in 0 until citationsArray.length()) {
            val c = citationsArray.getJSONObject(i)
            citations.add(
                CitationDto(
                    filename = c.optString("filename", "Document"),
                    pageNumber = if (c.isNull("page_number")) null else c.optInt("page_number"),
                    locationLabel = c.optString("location_label", "Page 1"),
                    excerpt = c.optString("excerpt", ""),
                    similarityScore = c.optDouble("similarity_score", 0.0).toFloat()
                )
            )
        }

        return RagAnswerDto(
            answer = json.optString("answer", ""),
            citations = citations,
            sourceChunksFound = json.optInt("source_chunks_found", 0),
            language = json.optString("language", "ms"),
            engineMode = json.optString("engine_mode", "ai_rag"),
            modelUsed = json.optString("model_used", "")
        )
    }

    /**
     * Streaming chat: onToken receives answer text as it is written (called on a background thread);
     * the result is the full answer with citations.
     */
    suspend fun streamRag(
        query: String,
        chapterId: String,
        chatHistory: List<ChatMessage> = emptyList(),
        mode: String = "ask_ai",
        teachingAction: String? = null,
        onToken: (String) -> Unit
    ): Result<RagAnswerDto> = withContext(Dispatchers.IO) {
        runCatching {
            val historyJson = JSONArray()
            chatHistory.takeLast(6).forEach { historyJson.put(JSONObject().put("user", it.user).put("text", it.text)) }
            val payload = JSONObject().put("query", query).put("chapter_id", chapterId)
                .put("chat_history", historyJson).put("mode", mode)
            if (teachingAction != null) payload.put("teaching_action", teachingAction)
            val req = Request.Builder()
                .url("$baseUrl/api/chat/stream")
                .addHeader("Authorization", "Bearer ${getAuthToken()}")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) checkResponseError(resp, resp.body?.string().orEmpty(), "RAG query failed")
                val source = resp.body?.source() ?: throw IOException("Empty response")
                var result: RagAnswerDto? = null
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    if (line.isBlank()) continue
                    val json = JSONObject(line)
                    when {
                        json.has("t") -> onToken(json.getString("t"))
                        json.has("error") -> throw IOException(json.getString("error"))
                        json.optBoolean("done") -> result = parseRagAnswer(json)
                    }
                }
                result ?: throw IOException("Answer stream ended early")
            }
        }
    }

    /** Ask the backend to prepare this chapter's quiz in the background (fire and forget). */
    /** Starts quiz preparation; the result says whether the backend has this chapter's documents. */
    suspend fun prefetch(chapterId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/api/prefetch")
                .addHeader("Authorization", "Bearer ${getAuthToken()}")
                .post(JSONObject().put("chapter_id", chapterId).toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                checkResponseError(resp, body, "Prefetch failed")
                JSONObject(body).optBoolean("indexed", true)
            }
        }
    }

    suspend fun generateSummary(chapterId: String): Result<SummaryDto> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply { put("chapter_id", chapterId) }

            val req = Request.Builder()
                .url("$baseUrl/api/generate/summary")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "Summary generation failed")
                val json = JSONObject(bodyStr)
                val sourcesArray = json.optJSONArray("sources_used") ?: JSONArray()
                val sources = mutableListOf<String>()
                for (i in 0 until sourcesArray.length()) {
                    sources.add(sourcesArray.getString(i))
                }
                SummaryDto(
                    summary = json.optString("summary", ""),
                    sourcesUsed = sources,
                    engineMode = json.optString("engine_mode", "ai_rag")
                )
            }
        }
    }

    suspend fun generateKeyPoints(chapterId: String): Result<KeyPointsDto> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply { put("chapter_id", chapterId) }

            val req = Request.Builder()
                .url("$baseUrl/api/generate/key_points")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "Key points generation failed")
                val json = JSONObject(bodyStr)
                val pointsArray = json.optJSONArray("key_points") ?: JSONArray()
                val points = mutableListOf<String>()
                for (i in 0 until pointsArray.length()) {
                    points.add(pointsArray.getString(i))
                }
                val sourcesArray = json.optJSONArray("sources_used") ?: JSONArray()
                val sources = mutableListOf<String>()
                for (i in 0 until sourcesArray.length()) {
                    sources.add(sourcesArray.getString(i))
                }
                KeyPointsDto(
                    keyPoints = points,
                    sourcesUsed = sources,
                    engineMode = json.optString("engine_mode", "ai_rag")
                )
            }
        }
    }

    suspend fun generateQuiz(chapterId: String, questionCount: Int = 10): Result<List<QuizQuestionDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply {
                put("chapter_id", chapterId)
                put("question_count", questionCount)
            }

            val req = Request.Builder()
                .url("$baseUrl/api/generate/quiz")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            // A quiz may wait on a background prefetch plus one AI call (~3 min worst case)
            client.newBuilder().readTimeout(240, TimeUnit.SECONDS).callTimeout(240, TimeUnit.SECONDS).build().newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "Quiz generation failed")
                val arr = JSONArray(bodyStr)
                val list = mutableListOf<QuizQuestionDto>()
                for (i in 0 until arr.length()) {
                    val q = arr.getJSONObject(i)
                    val answersArr = q.getJSONArray("answers")
                    val answersList = mutableListOf<String>()
                    for (j in 0 until answersArr.length()) {
                        answersList.add(answersArr.getString(j))
                    }
                    list.add(
                        QuizQuestionDto(
                            prompt = q.getString("prompt"),
                            answers = answersList,
                            correct = q.getInt("correct"),
                            explanation = q.getString("explanation"),
                            sourceDocument = q.optString("source_document", "Document"),
                            locationLabel = q.optString("location_label", "Page 1"),
                            pageNumber = if (q.isNull("page_number")) null else q.optInt("page_number")
                        )
                    )
                }
                list
            }
        }
    }

    suspend fun generateFlashcards(chapterId: String, count: Int = 6): Result<List<FlashcardDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply {
                put("chapter_id", chapterId)
                put("count", count)
            }

            val req = Request.Builder()
                .url("$baseUrl/api/generate/flashcards")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "Flashcards generation failed")
                val arr = JSONArray(bodyStr)
                val list = mutableListOf<FlashcardDto>()
                for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    list.add(
                        FlashcardDto(
                            front = f.getString("front"),
                            back = f.getString("back"),
                            sourceDocument = f.optString("source_document", "Document"),
                            locationLabel = f.optString("location_label", "Page 1"),
                            pageNumber = if (f.isNull("page_number")) null else f.optInt("page_number")
                        )
                    )
                }
                list
            }
        }
    }

    suspend fun generateNotes(
        chapterId: String,
        materialId: String? = null,
        topic: String? = null
    ): Result<GeneratedNotesDto> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply {
                put("chapter_id", chapterId)
                if (!materialId.isNullOrBlank()) put("material_id", materialId)
                if (!topic.isNullOrBlank()) put("topic", topic)
            }

            val req = Request.Builder()
                .url("$baseUrl/api/notes/generate")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "AI notes generation failed")
                val json = JSONObject(bodyStr)
                val sourcesArray = json.optJSONArray("sources_used") ?: JSONArray()
                val sources = mutableListOf<String>()
                for (i in 0 until sourcesArray.length()) {
                    sources.add(sourcesArray.getString(i))
                }
                GeneratedNotesDto(
                    title = json.optString("title", "AI Generated Notes"),
                    content = json.optString("content", ""),
                    isDocumentGrounded = json.optBoolean("is_document_grounded", false),
                    sourcesUsed = sources,
                    engineMode = json.optString("engine_mode", "ai_rag"),
                    modelUsed = json.optString("model_used", "")
                )
            }
        }
    }

    suspend fun improveNote(text: String, action: String): Result<ImprovedNoteDto> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply {
                put("text", text)
                put("action", action)
            }

            val req = Request.Builder()
                .url("$baseUrl/api/notes/improve")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "AI note enhancement failed")
                val json = JSONObject(bodyStr)
                ImprovedNoteDto(
                    improvedText = json.optString("improved_text", text),
                    action = json.optString("action", action),
                    modelUsed = json.optString("model_used", "")
                )
            }
        }
    }

    suspend fun explainPdfPassage(
        selectedText: String,
        chapterId: String? = null,
        materialId: String? = null,
        pageNumber: Int? = null,
        style: String = "simple"
    ): Result<PdfExplainDto> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply {
                put("selected_text", selectedText)
                if (!chapterId.isNullOrBlank()) put("chapter_id", chapterId)
                if (!materialId.isNullOrBlank()) put("material_id", materialId)
                if (pageNumber != null) put("page_number", pageNumber)
                put("style", style)
            }

            val req = Request.Builder()
                .url("$baseUrl/api/pdf/explain")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "AI explanation failed")
                val json = JSONObject(bodyStr)
                val citationsArr = json.optJSONArray("citations") ?: JSONArray()
                val citations = mutableListOf<CitationDto>()
                for (i in 0 until citationsArr.length()) {
                    val c = citationsArr.getJSONObject(i)
                    citations.add(
                        CitationDto(
                            filename = c.optString("filename", "Document"),
                            pageNumber = if (c.isNull("page_number")) null else c.optInt("page_number"),
                            locationLabel = c.optString("location_label", "Page 1"),
                            excerpt = c.optString("excerpt", ""),
                            similarityScore = c.optDouble("similarity_score", 0.0).toFloat()
                        )
                    )
                }
                PdfExplainDto(
                    explanation = json.optString("explanation", ""),
                    style = json.optString("style", style),
                    simple = json.optString("simple", ""),
                    detailed = json.optString("detailed", ""),
                    example = json.optString("example", ""),
                    terms = json.optString("terms", ""),
                    citations = citations,
                    grounded = json.optBoolean("grounded", false),
                    modelUsed = json.optString("model_used", "")
                )
            }
        }
    }


    suspend fun getSubscriptionStatus(): Result<SubscriptionQuotaStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val req = Request.Builder()
                .url("$baseUrl/api/subscription/status")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("Failed to fetch subscription status (${resp.code}): $bodyStr")
                }
                parseSubscriptionJson(bodyStr)
            }
        }
    }

    suspend fun devSetSubscriptionTier(tier: String, devSecret: String): Result<SubscriptionQuotaStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val payload = JSONObject().apply {
                put("tier", tier)
            }
            val req = Request.Builder()
                .url("$baseUrl/api/subscription/dev/set-tier")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("X-Dev-Secret", devSecret)
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("Failed to set tier (${resp.code}): $bodyStr")
                }
                parseSubscriptionJson(bodyStr)
            }
        }
    }

    suspend fun trackPdfExport(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val req = Request.Builder()
                .url("$baseUrl/api/subscription/track/pdf-export")
                .addHeader("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                checkResponseError(resp, bodyStr, "PDF export limit check failed")
                val json = JSONObject(bodyStr)
                json.optInt("remaining", 0)
            }
        }
    }


    private fun parseSubscriptionJson(jsonStr: String): SubscriptionQuotaStatus {
        val json = JSONObject(jsonStr)
        val limitsObj = json.optJSONObject("limits") ?: JSONObject()
        val usageObj = json.optJSONObject("usage") ?: JSONObject()
        val remainingObj = json.optJSONObject("remaining") ?: JSONObject()
        val labelsObj = json.optJSONObject("feature_labels") ?: JSONObject()

        val limitsMap = mutableMapOf<String, Int>()
        val usageMap = mutableMapOf<String, Int>()
        val remainingMap = mutableMapOf<String, Int>()
        val labelsMap = mutableMapOf<String, String>()

        limitsObj.keys().forEach { k -> limitsMap[k] = limitsObj.getInt(k) }
        usageObj.keys().forEach { k -> usageMap[k] = usageObj.getInt(k) }
        remainingObj.keys().forEach { k -> remainingMap[k] = remainingObj.getInt(k) }
        labelsObj.keys().forEach { k -> labelsMap[k] = labelsObj.getString(k) }

        return SubscriptionQuotaStatus(
            userId = json.optString("user_id", ""),
            tier = json.optString("tier", "FREE"),
            status = json.optString("status", "ACTIVE"),
            resetPeriod = json.optString("reset_period", "DAILY_UTC"),
            resetAtUtc = json.optString("reset_at_utc", ""),
            limits = limitsMap,
            usage = usageMap,
            remaining = remainingMap,
            featureLabels = labelsMap
        )
    }

    private fun sanitizeErrorMessage(rawMsg: String): String {
        var cleaned = rawMsg
            .replace(Regex("http://[0-9a-zA-Z.:]+"), "")
            .replace(Regex("([A-Za-z]:\\\\[^\\s,]+)"), "")
            .replace(Regex("(/[^\\s,]+/backend/[^\\s,]+)"), "")
            .replace(Regex("(?i)Traceback \\(most recent call last\\):[\\s\\S]*"), "")
            .trim()
        if (cleaned.isBlank() || cleaned.length < 3) {
            cleaned = "The study assistant is temporarily unavailable. Please try again."
        }
        return cleaned
    }

    private fun checkResponseError(resp: Response, bodyStr: String, defaultMsg: String) {
        if (!resp.isSuccessful) {
            val detail = try {
                val obj = JSONObject(bodyStr)
                obj.optString("detail", "")
            } catch (e: Exception) {
                ""
            }
            if (resp.code == 429) {
                val quotaMsg = if (detail.isNotBlank()) detail else "You have reached your daily limit for this feature. Upgrade to Pro for unlimited access."
                throw QuotaExceededException(quotaMsg)
            }
            if (resp.code == 401 || resp.code == 403) {
                throw SecurityException(if (detail.isNotBlank()) sanitizeErrorMessage(detail) else "You do not have permission to perform this action.")
            }
            if (resp.code == 404) {
                throw IOException(if (detail.isNotBlank()) sanitizeErrorMessage(detail) else "The requested study resource could not be found.")
            }
            if (resp.code >= 500) {
                throw IOException("The study assistant server is temporarily busy. Please try again shortly.")
            }
            val userMsg = if (detail.isNotBlank()) sanitizeErrorMessage(detail) else defaultMsg
            throw IOException(userMsg)
        }
    }

    suspend fun <T> executeWithRetry(
        maxRetries: Int = 2,
        initialDelayMs: Long = 1000L,
        block: suspend () -> T
    ): T {
        var currentDelay = initialDelayMs
        for (attempt in 0..maxRetries) {
            try {
                return block()
            } catch (e: Exception) {
                if (e is QuotaExceededException || e is SecurityException || attempt == maxRetries) {
                    throw e
                }
                val isTransient = e is java.net.SocketException ||
                                  e is java.net.SocketTimeoutException ||
                                  e is java.net.ConnectException ||
                                  (e is IOException && e !is QuotaExceededException)
                if (!isTransient) {
                    throw e
                }
                kotlinx.coroutines.delay(currentDelay)
                currentDelay *= 2
            }
        }
        throw IOException("Request failed after retries")
    }

    companion object {
        fun toFriendlyMessage(e: Throwable): String {
            return when {
                e is QuotaExceededException -> e.userMessage
                e is java.net.SocketTimeoutException -> "The study assistant request timed out. Please try again."
                e is java.net.ConnectException || e is java.net.UnknownHostException -> "Unable to connect to the study assistant. Please check your network connection."
                e is SecurityException -> e.message ?: "Authentication or permission error."
                e.message?.contains("Unable to resolve host", ignoreCase = true) == true -> "Network offline. Please check your internet connection."
                else -> e.message?.let {
                    it.replace(Regex("http://[0-9a-zA-Z.:]+"), "")
                        .replace(Regex("([A-Za-z]:\\\\[^\\s,]+)"), "")
                        .trim()
                }?.takeIf { it.isNotBlank() } ?: "An unexpected error occurred. Please try again."
            }
        }
    }

    /** Removes every document, AI index entry and usage record the backend holds for this account. */
    suspend fun deleteAccountData(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/api/account")
                .addHeader("Authorization", "Bearer ${getAuthToken()}").delete().build()
            client.newCall(req).execute().use { resp -> checkResponseError(resp, resp.body?.string().orEmpty(), "Account cleanup failed") }
        }
    }

    suspend fun deleteMaterial(materialId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val req = Request.Builder()
                .url("$baseUrl/api/documents/$materialId")
                .addHeader("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        }
    }

    suspend fun downloadMaterial(materialId: String, destinationFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAuthToken()
            val req = Request.Builder()
                .url("$baseUrl/api/documents/download/$materialId")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Download failed (${resp.code})")
                val body = resp.body ?: throw IOException("Empty response body")
                destinationFile.parentFile?.mkdirs()
                destinationFile.outputStream().use { out ->
                    body.byteStream().copyTo(out)
                }
                destinationFile
            }
        }
    }
}
