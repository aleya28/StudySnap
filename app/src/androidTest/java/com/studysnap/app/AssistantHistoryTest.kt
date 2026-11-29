package com.studysnap.app

import android.app.Application
import android.content.SharedPreferences
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.studysnap.app.data.DemoState
import com.studysnap.app.ui.StudySnapApp
import com.studysnap.app.ui.StudySnapTheme
import org.junit.*
import org.junit.Assert.*

/** Uses its own preferences, never the user's library or conversation history. */
class AssistantHistoryTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private lateinit var app: Application
    private lateinit var prefs: SharedPreferences
    private val current=mutableStateOf<DemoState?>(null)
    private val state get()=current.value!!

    @Before fun setup() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        prefs=context.getSharedPreferences("studysnap_chat_history_uat",0)
        prefs.edit().clear().commit()
        app=object:Application(){override fun getSharedPreferences(name:String?,mode:Int)=prefs}
        ui.runOnUiThread {
            current.value=DemoState(app).apply{root("assistant")}
            ui.activity.setContent { StudySnapTheme { StudySnapApp(current.value!!) } }
        }
        ui.waitForIdle()
    }
    @After fun cleanup() { prefs.edit().clear().commit() }
    private fun click(text:String) {
        ui.onNodeWithText(text).let { node->runCatching{node.performScrollTo()};node.performClick() }
        ui.waitForIdle()
    }
    private fun send(text:String,expected:Int) {
        ui.onNodeWithTag("chat_input").performTextInput(text)
        ui.onNodeWithContentDescription("Send message").performClick()
        ui.waitUntil(10000){state.chats.size==expected && state.chatHistory.pending.isEmpty()}
        androidx.test.espresso.Espresso.closeSoftKeyboard()
    }
    @Test fun completeHistoryFlowAndPreferencesRecreation() {
        send("Summarize my chapter",2)
        val first=state.chatHistory.activeId!!
        click("New Chat");click("Cancel");assertEquals(first,state.chatHistory.activeId)
        click("New Chat");click("Confirm")
        assertTrue(state.chats.isEmpty())
        send("Show key terms",2)
        val second=state.chatHistory.activeId!!
        click("History")
        ui.onNodeWithTag("chat_$first").assertExists();ui.onNodeWithTag("chat_$second").assertExists()
        ui.onNodeWithTag("chat_$first").performClick()
        ui.onNodeWithTag("screen_assistant").assertExists()
        assertEquals(first,state.chatHistory.activeId);assertEquals(2,state.chats.size)
        send("Explain in more detail",4)
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        ui.onNodeWithTag("nav_home").performClick();ui.onNodeWithTag("nav_assistant").performClick()
        assertEquals(4,state.chats.size)
        ui.runOnIdle { current.value=DemoState(app).apply{root("assistant")} }
        ui.waitForIdle()
        assertEquals(first,state.chatHistory.activeId);assertEquals(4,state.chats.size)
        assertEquals(2,state.chatHistory.conversations.size)
        click("History")
        ui.onNodeWithContentDescription("Go back").performClick()
        ui.onNodeWithTag("screen_assistant").assertExists()
        click("History")
        ui.onNodeWithContentDescription("Options for Show key terms").performClick();click("Delete");click("Cancel")
        assertEquals(2,state.chatHistory.conversations.size)
        ui.onNodeWithContentDescription("Options for Show key terms").performClick();click("Delete");click("Delete")
        assertEquals(listOf(first),state.chatHistory.conversations.map{it.id})
        ui.runOnIdle { current.value=DemoState(app).apply{root("assistant")} }
        ui.waitForIdle()
        assertEquals(listOf(first),state.chatHistory.conversations.map{it.id})
        assertEquals(4,state.chats.size)
        // Missing/deleted sources must not crash history reopening.
        ui.runOnIdle { state.subjects.clear();state.openChat(first) }
        assertNull(state.subject);assertNull(state.chapter)
        click("History")
        ui.onNodeWithContentDescription("Options for Summarize my chapter").performClick();click("Delete");click("Delete")
        ui.onNodeWithText("No previous conversations yet.").assertExists()
        click("Start a New Chat")
        ui.onNodeWithTag("screen_assistant").assertExists();assertTrue(state.chats.isEmpty())
        ui.runOnIdle { current.value=DemoState(app).apply{root("assistant")} }
        assertTrue(state.chatHistory.conversations.isEmpty())
    }
}
