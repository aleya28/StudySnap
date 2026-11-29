package com.studysnap.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Portable study data. Device-specific document URIs are deliberately excluded. */
internal data class PortableStudyCopy(
    val snapshot: StudySnapshot,
    val chatHistory: String,
    val keyPoints: String,
    val revisionCards: String
)

/** Strictly validates relationships before a cloud copy can be considered for restoration. */
internal object CloudSnapshotCodec {
    fun encode(copy: PortableStudyCopy): String {
        val s = copy.snapshot
        fun array(items: List<JSONObject>) = JSONArray().apply { items.forEach { put(it) } }
        val root = JSONObject().put("schema", 1)
            .put("subjects", array(s.subjects.map { JSONObject().put("id",it.id).put("name",it.name).put("code",it.code).put("description",it.description).put("icon",it.icon).put("color",it.color) }))
            .put("chapters", array(s.chapters.map { JSONObject().put("id",it.id).put("subjectId",it.subjectId).put("name",it.name).put("number",it.number).put("icon",it.icon).put("description",it.description).put("summary",it.summary).put("notes",it.notes).put("summaryViewed",it.summaryViewed).put("quizCompleted",it.quizCompleted).put("lastStudiedAt",it.lastStudiedAt) }))
            .put("materials", array(s.materials.map { m -> JSONObject().put("id",m.id).put("chapterId",m.chapterId).put("name",m.name).put("detail",m.detail).put("mime",m.mime).put("description",m.description).apply { if(m.cloudPath.isNotEmpty()) put("cloudPath",m.cloudPath) } }))
            .put("quizAttempts", array(s.quizAttempts.map { JSONObject().put("id",it.id).put("subjectId",it.subjectId).put("chapterId",it.chapterId).put("score",it.score).put("total",it.total).put("completedAt",it.completedAt) }))
            .put("chatHistory", JSONObject(copy.chatHistory))
            .put("keyPoints", JSONObject(copy.keyPoints))
            .put("revisionCards", JSONObject(copy.revisionCards))
        return root.toString()
    }

    fun decode(payload: String): PortableStudyCopy {
        val root = JSONObject(payload)
        require(root.getInt("schema") == 1) { "Unsupported cloud data version" }
        fun <T> read(name: String, transform: (JSONObject) -> T): List<T> {
            val array = root.getJSONArray(name)
            return (0 until array.length()).map { transform(array.getJSONObject(it)) }
        }
        val subjects = read("subjects") { StoredSubject(it.getString("id"),it.getString("name"),it.getString("code"),it.getString("description"),it.getString("icon"),it.getLong("color")) }
        val chapters = read("chapters") { StoredChapter(it.getString("id"),it.getString("subjectId"),it.getString("name"),it.getInt("number"),it.getString("icon"),it.getString("description"),it.getString("summary"),it.getString("notes"),it.getBoolean("summaryViewed"),it.getBoolean("quizCompleted"),it.getLong("lastStudiedAt")) }
        val materials = read("materials") { StoredMaterial(it.getString("id"),it.getString("chapterId"),it.getString("name"),it.getString("detail"),"",it.getString("mime"),it.getString("description"),it.optString("cloudPath")) }
        val attempts = read("quizAttempts") { QuizAttempt(it.getString("id"),it.getString("subjectId"),it.getString("chapterId"),it.getInt("score"),it.getInt("total"),it.getLong("completedAt")) }
        fun unique(ids: List<String>) = ids.all { it.isNotBlank() } && ids.toSet().size == ids.size
        require(unique(subjects.map { it.id }) && unique(chapters.map { it.id }) && unique(materials.map { it.id }) && unique(attempts.map { it.id })) { "Invalid or duplicate record IDs" }
        val subjectIds = subjects.map { it.id }.toSet()
        val chaptersById = chapters.associateBy { it.id }
        require(chapters.all { it.subjectId in subjectIds } && materials.all { it.chapterId in chaptersById }) { "Invalid study data relationships" }
        require(attempts.all { chaptersById[it.chapterId]?.subjectId == it.subjectId && it.total > 0 && it.score in 0..it.total }) { "Invalid quiz records" }
        val history = root.getJSONObject("chatHistory")
        val chats = history.getJSONArray("conversations")
        val ids = mutableListOf<String>()
        for (i in 0 until chats.length()) {
            val chat = chats.getJSONObject(i)
            ids.add(chat.getString("id")); chat.getString("title"); chat.getLong("createdAt"); chat.getLong("updatedAt")
            val messages = chat.getJSONArray("messages")
            require(messages.length() > 0)
            for (j in 0 until messages.length()) messages.getJSONObject(j).also { it.getBoolean("user"); it.getString("text") }
        }
        require(unique(ids)) { "Invalid conversation IDs" }
        val activeId = history.optString("activeId")
        require(activeId.isEmpty() || activeId in ids) { "Invalid active conversation" }
        val keyPoints = root.getJSONObject("keyPoints")
        val pointsKeys = keyPoints.keys()
        while (pointsKeys.hasNext()) {
            val entries = keyPoints.getJSONArray(pointsKeys.next())
            for (i in 0 until entries.length()) entries.getString(i)
        }
        val cards = root.getJSONObject("revisionCards")
        val cardKeys = cards.keys()
        while (cardKeys.hasNext()) {
            val entries = cards.getJSONArray(cardKeys.next())
            for (i in 0 until entries.length()) entries.getJSONObject(i).also {
                it.getString("question"); it.getString("answer")
            }
        }
        return PortableStudyCopy(StudySnapshot(subjects,chapters,materials,attempts),history.toString(),keyPoints.toString(),cards.toString())
    }
}
