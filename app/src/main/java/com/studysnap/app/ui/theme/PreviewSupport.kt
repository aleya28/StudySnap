package com.studysnap.app.ui

import android.app.Application
import android.content.SharedPreferences
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.LifecycleRegistry
import com.studysnap.app.data.ChatContext
import com.studysnap.app.data.ChatConversation
import com.studysnap.app.data.ChatHistoryJson
import com.studysnap.app.data.ChatMessage
import com.studysnap.app.data.DemoState
import com.studysnap.app.data.Material
import com.studysnap.app.data.QuizAttempt

private class PreviewApplication : Application() {
    private val preferences = PreviewPreferences(mapOf("chat_history" to sampleChatHistory(),"preview_mode" to true))
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = preferences
}

private fun sampleChatHistory(): String {
    val context=ChatContext("s1","s1c1","Subject 1","Chapter 1")
    val now=System.currentTimeMillis()
    val first=ChatConversation("sample-chat-1","Summarize Chapter 1",context,now-3_600_000,now-1_800_000,
        listOf(ChatMessage(true,"Summarize my Chapter 1 notes"),ChatMessage(false,"Here are the key ideas from your chapter notes.")))
    val second=ChatConversation("sample-chat-2","Practice key concepts",context,now-900_000,now-300_000,
        listOf(ChatMessage(true,"Help me practice key concepts"),ChatMessage(false,"Let's review the core definitions together.")))
    return ChatHistoryJson.encode(listOf(first,second),second.id)
}

private class PreviewPreferences(initial: Map<String, Any?>) : SharedPreferences {
    private val values = initial.toMutableMap()

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        @Suppress("UNCHECKED_CAST") (values[key] as? MutableSet<String>) ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = values.containsKey(key)
    override fun edit(): SharedPreferences.Editor = PreviewEditor(values)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
}

private class PreviewEditor(private val values: MutableMap<String, Any?>) : SharedPreferences.Editor {
    override fun putString(key: String?, value: String?): SharedPreferences.Editor = also { if (key != null) values[key] = value }
    override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor =
        also { if (key != null) this.values[key] = values }
    override fun putInt(key: String?, value: Int): SharedPreferences.Editor = also { if (key != null) values[key] = value }
    override fun putLong(key: String?, value: Long): SharedPreferences.Editor = also { if (key != null) values[key] = value }
    override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = also { if (key != null) values[key] = value }
    override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = also { if (key != null) values[key] = value }
    override fun remove(key: String?): SharedPreferences.Editor = also { values.remove(key) }
    override fun clear(): SharedPreferences.Editor = also { values.clear() }
    override fun commit(): Boolean = true
    override fun apply() = Unit
}

// The file picker and PDF saver register launchers while composing. Previews never launch them.
private val previewActivityResults = object : ActivityResultRegistryOwner {
    override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
        ) = Unit
    }
}

private val previewBackNavigation = object : OnBackPressedDispatcherOwner {
    override val lifecycle = LifecycleRegistry(this)
    override val onBackPressedDispatcher = OnBackPressedDispatcher()
}

@Composable
internal fun PreviewScreen(route: String) {
    // This is an isolated in-memory Application: no device preferences or app navigation.
    val state = remember(route) { DemoState(PreviewApplication()).apply {
        chapter?.notes="Sample Note: Review the core ideas in Chapter 1."
        chapter?.hasNotes=true
        chapter?.materials?.apply { clear(); add(Material("sample-material","Sample Material.pdf","1.2 MB • Sample")) }
        for(i in 0..3) answers[i]=com.studysnap.app.data.quizQuestions[i].correct
        quizAttempts.add(QuizAttempt("sample-attempt","s1","s1c1",8,10,System.currentTimeMillis()-86_400_000))
    } }
    CompositionLocalProvider(
        LocalActivityResultRegistryOwner provides previewActivityResults,
        LocalOnBackPressedDispatcherOwner provides previewBackNavigation
    ) {
        StudySnapTheme {
            Column(Modifier.fillMaxSize().background(StudyAmbient.workspace)) {
                when(route) {
                    "home" -> Header("StudySnap",logo=true,optionsIcon="notifications",options={},profile={})
                    "subjects" -> Header("StudySnap",logo=true)
                    "profile" -> Header("Profile",logo=true)
                    "subject" -> Header(state.subject?.name ?: "Subject 1",back={})
                    "add_subject" -> Header("Add New Subject",back={})
                    "add_chapter" -> Header("Add New Chapter",state.subject?.name.orEmpty(),back={})
                    "chapter","material" -> Header(state.chapter?.title ?: "Chapter 1",state.subject?.name.orEmpty(),back={})
                    "notes","quiz","results","export" -> Header(when(route){"notes"->"Chapter Notes";"quiz"->"Practice Quiz";"results"->"Quiz Results";else->"Export as PDF"},state.contextLabel.uppercase(),back={})
                    "share" -> Header("Share","Share your study materials with friends",back={},logo=true)
                    "assistant" -> AssistantHeader(state)
                    "chat_history" -> Header("Chat History",back={})
                    "pro" -> Header("StudySnap Pro",back={},logo=true)
                }
                Box(Modifier.weight(1f)) {
                    when(route) {
                        "splash" -> Splash(state)
                        "welcome" -> Welcome(state)
                        "login" -> LoginScreen(state)
                        "signup" -> SignUpScreen(state)
                        "home" -> HomeScreen(state)
                        "subjects" -> SubjectsScreen(state)
                        "subject" -> ChaptersScreen(state)
                        "add_subject" -> AddSubjectScreen(state)
                        "add_chapter" -> AddChapterScreen(state)
                        "chapter" -> ChapterScreen(state)
                        "material" -> MaterialScreen(state)
                        "notes" -> NotesScreen(state)
                        "assistant" -> AssistantScreen(state)
                        "chat_history" -> AssistantHistoryScreen(state)
                        "quiz" -> QuizScreen(state)
                        "results" -> ResultsScreen(state)
                        "export" -> ExportScreen(state)
                        "share" -> ShareScreen(state)
                        "profile" -> ProfileScreen(state)
                        "pro" -> ProScreen(state)
                    }
                }
                if(route in listOf("home","subjects","assistant","profile")) BottomNav(route) {}
            }
        }
    }
}


