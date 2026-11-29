package com.studysnap.app

import com.studysnap.app.data.*
import org.junit.Assert.*
import org.junit.Test

class ChatHistoryTest {
    private val context=ChatContext("s1","c1","Subject","Chapter 1")

    @Test fun newReopenContinueRestoreAndDelete() {
        var saved=emptyList<ChatConversation>(); var active: String?=null; var clock=0L
        val store=ChatHistory(save={items,id->saved=items;active=id},now={++clock})
        val first=store.send("Explain my chapter",context)!!;store.reply(first,"First answer")
        store.startNew();assertTrue(store.messages.isEmpty());assertEquals(1,saved.size)
        val second=store.send("Practice questions",context)!!;store.reply(second,"Second answer")
        assertEquals(listOf(second,first),store.conversations.sortedByDescending{it.updatedAt}.map{it.id})
        store.open(first);assertEquals(listOf("Explain my chapter","First answer"),store.messages.map{it.text})
        assertEquals(first,store.send("Explain more",context));store.reply(first,"More detail")
        assertEquals(2,saved.size);assertEquals(4,store.messages.size)
        val restored=ChatHistory(saved,active,save={items,id->saved=items;active=id})
        assertEquals(first,restored.activeId);assertEquals(store.messages.toList(),restored.messages.toList())
        restored.delete(second);assertEquals(listOf(first),saved.map{it.id});assertEquals(4,restored.messages.size)
        restored.delete(first);assertTrue(saved.isEmpty());assertNull(active);assertTrue(restored.messages.isEmpty())
        assertTrue(ChatHistory(saved,active).conversations.isEmpty())
    }

    @Test fun pendingReplyNeverLeaksIntoAnotherConversationOrResurrectsDeletedChat() {
        val store=ChatHistory()
        val first=store.send("One",context)!!
        assertNull(store.send("Double tap",context))
        store.startNew();val second=store.send("Two",context)!!
        store.reply(first,"Answer one")
        assertEquals(listOf("Two"),store.messages.map{it.text})
        assertEquals(2,store.conversations.first{it.id==first}.messages.size)
        store.delete(second);store.reply(second,"Late answer")
        assertEquals(listOf(first),store.conversations.map{it.id});assertTrue(store.messages.isEmpty())
    }

    @Test fun blankDraftsTitlesAndContext() {
        val store=ChatHistory()
        store.startNew();store.startNew();assertTrue(store.conversations.isEmpty())
        assertNull(store.send("   ",context))
        val id=store.send("  Explain\n"+"long title ".repeat(20),context)!!
        assertTrue(store.conversations.single().title.length<=64)
        assertFalse(store.conversations.single().title.contains('\n'))
        val changed=context.copy(chapterId="c2",chapterName="Chapter 2")
        store.changeContext(changed);store.reply(id,"Answer")
        assertEquals(changed,store.open(id)!!.context)
    }

    @Test fun invalidActiveIdAndUnknownDeletionAreSafe() {
        val store=ChatHistory(activeId="missing")
        assertNull(store.activeId);assertNull(store.open("missing"));store.delete("missing")
        assertTrue(store.messages.isEmpty());assertTrue(store.conversations.isEmpty())
    }

    @Test fun clearingDisplayBufferDoesNotDeleteSavedHistory() {
        val store=ChatHistory();val id=store.send("Keep this",context)!!;store.reply(id,"Saved")
        store.messages.clear();store.resume()
        assertEquals(2,store.messages.size);assertEquals(1,store.conversations.size)
    }

    @Test fun previousChatContextRelevanceAndFallback() {
        val c1 = ChatConversation("id1", "Photosynthesis topic",
            ChatContext("s1", "c1", "Biology", "Photosynthesis"),
            1000L, 1000L,
            listOf(ChatMessage(true, "How does photosynthesis convert sunlight?"), ChatMessage(false, "Chloroplasts use chlorophyll to absorb photons."))
        )
        val c2 = ChatConversation("id2", "Newton's laws",
            ChatContext("s2", "c2", "Physics", "Mechanics"),
            2000L, 2000L,
            listOf(ChatMessage(true, "What is Newton's third law?"), ChatMessage(false, "For every action there is an equal and opposite reaction."))
        )
        val bioContext = previousChatContext(listOf(c1, c2), "active", "Tell me more about chlorophyll in photosynthesis")
        assertTrue(bioContext.contains("[Biology - Photosynthesis]"))
        assertTrue(bioContext.contains("Chloroplasts use chlorophyll"))

        val fallbackContext = previousChatContext(listOf(c1, c2), "active", "what is this and that?")
        assertTrue(fallbackContext.contains("[Physics - Mechanics]"))
    }
}
