package com.studysnap.app.data

import androidx.compose.runtime.*
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class ChatContext(val subjectId: String, val chapterId: String, val subjectName: String, val chapterName: String)
data class ChatConversation(
    val id: String, val title: String, val context: ChatContext,
    val createdAt: Long, val updatedAt: Long, val messages: List<ChatMessage>,
    val mode: String = "tutor"
)

/** Local conversation state. Blank drafts and pending response flags are not saved as history. */
class ChatHistory(
    initial: List<ChatConversation> = emptyList(), activeId: String? = null,
    private val save: (List<ChatConversation>, String?) -> Unit = { _, _ -> },
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    val conversations = mutableStateListOf<ChatConversation>().apply { addAll(initial) }
    var activeId by mutableStateOf(activeId?.takeIf { id -> initial.any { it.id == id } })
        private set
    var generation by mutableIntStateOf(0)
        private set
    val messages = mutableStateListOf<ChatMessage>()
    val pending = mutableStateListOf<String>()
    /** Answer text received so far for a conversation whose reply is still streaming in. */
    val streaming = mutableStateMapOf<String, String>()

    fun appendStreaming(id: String, piece: String) { streaming[id] = (streaming[id] ?: "") + piece }
    init { resume() }

    fun resume() {
        val saved = conversations.find { it.id == activeId }?.messages.orEmpty()
        if(messages.toList() != saved) { messages.clear(); messages.addAll(saved) }
    }

    internal fun restore(items: List<ChatConversation>, id: String?) {
        check(pending.isEmpty())
        conversations.clear(); conversations.addAll(items)
        activeId = id?.takeIf { active -> items.any { it.id == active } }
        resume(); generation++; persist()
    }

    fun startNew() {
        activeId=null; messages.clear(); generation++; persist()
    }

    fun open(id: String): ChatConversation? {
        val conversation=conversations.find { it.id == id } ?: return null
        activeId=id; resume(); generation++; persist()
        return conversation
    }

    fun rename(id: String, newTitle: String): Boolean {
        val clean = newTitle.trim().replace(Regex("\\s+"), " ").let { if (it.length > 80) it.take(79) + "…" else it }
        if (clean.isBlank()) return false
        val conversation = conversations.find { it.id == id } ?: return false
        update(conversation.copy(title = clean, updatedAt = now()))
        return true
    }

    fun send(text: String, context: ChatContext, mode: String = "tutor"): String? {
        if(text.isBlank() || activeId in pending) return null
        var conversation=conversations.find { it.id == activeId }
        if(conversation == null) {
            val time=now()
            val title=text.trim().replace(Regex("\\s+"), " ").let { if(it.length > 64) it.take(63)+"…" else it }
            conversation=ChatConversation(newId(),title,context,time,time,emptyList(),mode)
            conversations.add(conversation); activeId=conversation.id
        }
        update(conversation.copy(context=context, updatedAt=now(), mode=mode, messages=conversation.messages+ChatMessage(true,text)))
        pending.add(conversation.id)
        return conversation.id
    }

    fun reply(id: String, text: String, citations: List<CitationDto> = emptyList(), isRagAnswer: Boolean = false) {
        // A delayed reply must not recreate a deleted conversation or enter another chat.
        val conversation=conversations.find { it.id == id }
        if(conversation != null) {
            update(conversation.copy(
                updatedAt=now(),
                messages=conversation.messages+ChatMessage(false, text, citations, isRagAnswer)
            ))
        }
        pending.remove(id)
        streaming.remove(id)
    }

    fun changeContext(context: ChatContext) {
        val conversation=conversations.find { it.id == activeId } ?: return
        update(conversation.copy(context=context))
    }

    fun delete(id: String) {
        if(!conversations.removeAll { it.id == id }) return
        pending.remove(id)
        streaming.remove(id)
        if(activeId == id) { activeId=null; messages.clear(); generation++ }
        persist()
    }

    private fun update(conversation: ChatConversation) {
        val index=conversations.indexOfFirst { it.id == conversation.id }
        if(index < 0) return
        conversations[index]=conversation
        if(activeId == conversation.id) resume()
        persist()
    }

    private fun persist() = save(conversations.toList(),activeId)
}

internal object ChatHistoryJson {
    fun encode(conversations: List<ChatConversation>, activeId: String?): String {
        val items=JSONArray()
        conversations.forEach { c ->
            val messages=JSONArray()
            c.messages.forEach { m ->
                val mObj = JSONObject().put("user", m.user).put("text", m.text)
                if (m.citations.isNotEmpty() || m.isRagAnswer) {
                    val citArr = JSONArray()
                    m.citations.forEach { cit ->
                        citArr.put(JSONObject().apply {
                            put("filename", cit.filename)
                            put("pageNumber", cit.pageNumber ?: -1)
                            put("locationLabel", cit.locationLabel)
                            put("excerpt", cit.excerpt)
                            put("similarityScore", cit.similarityScore.toDouble())
                        })
                    }
                    mObj.put("citations", citArr)
                    mObj.put("isRagAnswer", m.isRagAnswer)
                }
                messages.put(mObj)
            }
            items.put(JSONObject().put("id",c.id).put("title",c.title)
                .put("subjectId",c.context.subjectId).put("chapterId",c.context.chapterId)
                .put("subjectName",c.context.subjectName).put("chapterName",c.context.chapterName)
                .put("createdAt",c.createdAt).put("updatedAt",c.updatedAt)
                .put("mode", c.mode)
                .put("messages",messages))
        }
        return JSONObject().put("conversations",items).put("activeId",activeId ?: "").toString()
    }

    fun decode(raw: String?): Pair<List<ChatConversation>,String?> = runCatching {
        val root=JSONObject(raw ?: "{}"); val array=root.optJSONArray("conversations") ?: JSONArray()
        val conversations=(0 until array.length()).mapNotNull { index -> runCatching {
            val c=array.getJSONObject(index); val entries=c.getJSONArray("messages")
            val messages=(0 until entries.length()).map { i ->
                val mObj = entries.getJSONObject(i)
                val user = mObj.getBoolean("user")
                val text = mObj.getString("text")
                val isRag = mObj.optBoolean("isRagAnswer", false)
                val citArr = mObj.optJSONArray("citations")
                val citList = mutableListOf<CitationDto>()
                if (citArr != null) {
                    for (ci in 0 until citArr.length()) {
                        val citObj = citArr.getJSONObject(ci)
                        val pageNum = citObj.optInt("pageNumber", -1)
                        citList.add(CitationDto(
                            filename = citObj.optString("filename", "Document"),
                            pageNumber = if (pageNum >= 0) pageNum else null,
                            locationLabel = citObj.optString("locationLabel", "Page 1"),
                            excerpt = citObj.optString("excerpt", ""),
                            similarityScore = citObj.optDouble("similarityScore", 0.0).toFloat()
                        ))
                    }
                }
                ChatMessage(user, text, citList, isRag)
            }
            ChatConversation(c.getString("id"),c.getString("title"),
                ChatContext(c.optString("subjectId"),c.optString("chapterId"),c.optString("subjectName"),c.optString("chapterName")),
                c.getLong("createdAt"),c.getLong("updatedAt"),messages,
                c.optString("mode", "tutor"))
        }.getOrNull() }.filter { it.id.isNotBlank() && it.messages.isNotEmpty() }.distinctBy { it.id }
        conversations to root.optString("activeId").takeIf { id -> conversations.any { it.id == id } }
    }.getOrElse { emptyList<ChatConversation>() to null }
}
