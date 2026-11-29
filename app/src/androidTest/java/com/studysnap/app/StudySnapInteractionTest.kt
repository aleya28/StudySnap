package com.studysnap.app

import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.studysnap.app.data.*
import com.studysnap.app.ui.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.regex.Pattern

class StudySnapInteractionTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val s get()=ViewModelProvider(ui.activity)[DemoState::class.java]
    private val device get()=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private fun route(r:String){ui.runOnIdle{s.root(r)};ui.waitForIdle()}
    private fun click(t:String){androidx.test.espresso.Espresso.closeSoftKeyboard();ui.waitForIdle();SystemClock.sleep(200);val n=ui.onNodeWithText(t);runCatching{n.performScrollTo()};n.performClick();ui.waitForIdle()}
    private fun icon(t:String){androidx.test.espresso.Espresso.closeSoftKeyboard();ui.waitForIdle();SystemClock.sleep(200);ui.onNodeWithContentDescription(t).performClick();ui.waitForIdle()}
    @Before fun ready(){ui.waitUntil(10000){s.route=="welcome"}}
    @After fun cleanup(){ui.runOnIdle{s.chats.clear();s.dialog=null;s.subjectId="s1";s.chapterId="s1c1";s.chapter?.materials?.removeAll{it.name.startsWith("RuntimeStudy")};s.persist()}}
    @Test fun assistantNotesSettingsAndAlternativePaths(){
        route("home");click("Continue");ui.runOnIdle{assertEquals("s1c3",s.chapterId)};icon("Go back")
        click("Shared");ui.onNodeWithTag("screen_share").assertIsDisplayed();click("Copy Link");ui.onNodeWithText("Demo link copied").assertExists();click("OK");click("Done")
        click("View All");ui.onNodeWithTag("screen_subjects").assertIsDisplayed()
        ui.onNodeWithTag("Search subjects...").performTextInput("no match");ui.onNodeWithText("No matching subjects").assertExists();ui.onNodeWithTag("Search subjects...").performTextClearance()
        ui.onNodeWithTag("subject_s1").performScrollTo().performClick();ui.onNodeWithTag("chapter_s1c1").performScrollTo().performClick()
        ui.onNodeWithTag("note_1").performScrollTo().performClick();ui.runOnIdle{assertEquals(1,s.noteTab)}
        click("Summary");click("Edit Note");ui.onNodeWithText("Cancel").performClick()
        icon("Go back");click("Study Assistant");ui.onNodeWithTag("screen_assistant").assertIsDisplayed()
        click("Change");ui.onAllNodesWithText("Chapter 2")[0].performClick();ui.runOnIdle{assertEquals("s1c2",s.chapterId)}
        ui.onNodeWithTag("chat_input").performTextInput("Summarize my notes")
        icon("Send message");ui.waitUntil(10000){s.chats.size==2};ui.runOnIdle{assertTrue(s.chats.last().text.contains("chapter digest"))}
        click("Helpful");ui.onNodeWithText("Helpful ✓").assertExists();click("Copy")
        click("Regenerate");ui.waitUntil(10000){s.chats.size==4}
        click("Generate");ui.waitUntil(10000){s.chats.size==6};ui.runOnIdle{assertTrue(s.chats.last().text.contains("Revision cards"))}
        icon("New Chat");click("Confirm");ui.runOnIdle{assertTrue(s.chats.isEmpty())}
        icon("Voice input demo");click("OK");ui.onNodeWithTag("chat_input").assertTextContains("Can you explain this chapter in simple words?")
        icon("Attach notes or photos");ui.onNodeWithTag("screen_material").assertIsDisplayed();click("Cancel");ui.onNodeWithTag("screen_assistant").assertIsDisplayed()
        icon("Assistant options");click("OK")
        route("chapter");click("Practice Quiz");click("Flag for review");ui.runOnIdle{assertTrue(s.flags[0])}
        click("View Question Grid");ui.onNodeWithTag("question_2").performScrollTo().performClick();ui.runOnIdle{assertEquals(2,s.quizIndex)}
        ui.onNodeWithTag("answer_0").performScrollTo().performClick();click("Previous");ui.runOnIdle{assertEquals(1,s.quizIndex)}
        click("View Question Grid");ui.onNodeWithTag("question_9").performScrollTo().performClick();ui.onNodeWithTag("answer_0").performScrollTo().performClick();click("Finish Quiz");click("Confirm");ui.onNodeWithTag("screen_results").assertIsDisplayed()
        click("View All Answers");click("Question 10");ui.runOnIdle{assertTrue(s.reviewMode)};click("Back to Results");click("Back to Chapter");ui.onNodeWithTag("screen_chapter").assertIsDisplayed()
        route("profile")
        for(label in listOf("Appearance","Privacy & Security","Help & Support","About StudySnap")){click(label);click("OK")}
        click("Notifications");ui.onNode(isToggleable()).performClick();click("Done")
        click("Edit Profile");ui.onNodeWithTag("Full Name").performTextReplacement("Alex Morgan");click("Save")
        route("login");click("Forgot Password?");click("OK");click("Sign Up");ui.onNodeWithTag("screen_signup").assertIsDisplayed();click("Continue with Google");click("Confirm");ui.onNodeWithTag("screen_home").assertIsDisplayed()
    }
    @Test fun androidDocumentAndShareInterfaces(){
        route("export");click("Export PDF")
        assertTrue(device.wait(Until.hasObject(By.text(Pattern.compile("save",Pattern.CASE_INSENSITIVE))),10000))
        device.findObject(By.text(Pattern.compile("save",Pattern.CASE_INSENSITIVE))).click()
        SystemClock.sleep(700)
        device.findObject(By.text(Pattern.compile("replace",Pattern.CASE_INSENSITIVE)))?.click()
        ui.waitUntil(10000){ui.onAllNodesWithText("PDF exported").fetchSemanticsNodes().isNotEmpty()}
        click("OK");click("Share PDF")
        assertTrue(device.wait(Until.hasObject(By.textContains("Sharing")),8000)||device.hasObject(By.textContains("Nearby"))||device.hasObject(By.textContains("Bluetooth")))
        device.pressBack();ui.waitForIdle();ui.onNodeWithTag("screen_export").assertIsDisplayed()
        route("share");click("Open Share Menu");SystemClock.sleep(700);device.pressBack();ui.waitForIdle();ui.onNodeWithTag("screen_share").assertIsDisplayed()
        route("chapter");ui.runOnIdle{s.go("material")};click("Choose File")
        assertTrue(device.wait(Until.hasObject(By.text("Recent")),8000)||device.hasObject(By.text("Downloads")))
        device.pressBack();ui.waitForIdle();ui.onNodeWithTag("screen_material").assertIsDisplayed()
        click("Choose File")
        val file=device.wait(Until.findObject(By.text("Chapter 1 Study Notes.pdf")),10000)
        assertNotNull("Saved PDF should be available in Recent",file);file.click()
        ui.waitForIdle();ui.onNodeWithTag("Material Name *").performScrollTo().performTextReplacement("RuntimeStudy.pdf")
        androidx.test.espresso.Espresso.closeSoftKeyboard();ui.waitForIdle();SystemClock.sleep(250)
        click("Upload Material");ui.waitUntil(10000){s.route=="chapter"}
        ui.runOnIdle { assertTrue(s.chapter!!.materials.last().uri.startsWith("content://")) }
        click("RuntimeStudy.pdf");click("Confirm");SystemClock.sleep(500)
        device.pressBack()

    }
    @Test fun editingFilteringAndValidation(){
        var originalSubject="";var originalChapter="";var originalSummary="";var originalNotes=""
        ui.runOnIdle{originalSubject=s.subject!!.name;originalChapter=s.chapter!!.name;originalSummary=s.chapter!!.summary;originalNotes=s.chapter!!.notes}
        try {
            route("subject");click("Edit");ui.onNodeWithTag("Enter text").performTextReplacement("Edited subject");click("Save")
            ui.runOnIdle{assertEquals("Edited subject",s.subject!!.name);assertEquals("Edited subject",DemoState(ui.activity.application).subject!!.name)}
            ui.onNodeWithTag("Search chapters...").performTextInput("not found");ui.onNodeWithTag("chapter_s1c1").assertDoesNotExist();ui.onNodeWithTag("Search chapters...").performTextClearance()
            ui.onNodeWithTag("chapter_s1c1").performScrollTo().performClick();click("Edit");ui.onNodeWithTag("Enter text").performTextReplacement("Edited chapter");click("Save");ui.runOnIdle{assertEquals("Edited chapter",s.chapter!!.name)}
            click("＋ Create Note");ui.onNodeWithTag("Enter text").performTextReplacement("A local revision note.");click("Save");ui.onNodeWithTag("screen_notes").assertIsDisplayed()
            click("Edit Note");ui.onNodeWithTag("Enter text").performTextReplacement("Edited summary for the chapter.");click("Save");ui.runOnIdle{assertEquals("Edited summary for the chapter.",s.chapter!!.summary)}
            route("material");click("Remove");click("Upload Material");ui.onNodeWithText("Choose a file and enter a material name.").assertExists()
            route("export");click("Chapter Summary");click("Key Points");ui.onNodeWithText("Export PDF").assertIsNotEnabled();click("My Notes");ui.onNodeWithText("Export PDF").assertIsEnabled()
            click("Chapter 1 Study Notes");ui.onNodeWithTag("Enter text").performTextReplacement("Revision Notes");click("Save");ui.onNodeWithText("Revision Notes").assertExists()
            route("share");click("Can Edit");ui.onNodeWithTag("Search by name or email").performTextInput("Student 1");ui.onNodeWithText("Student 2").assertDoesNotExist()
            androidx.test.espresso.Espresso.closeSoftKeyboard();ui.waitForIdle();SystemClock.sleep(250);ui.onAllNodes(hasText("Share") and hasClickAction())[0].performScrollTo().performClick();ui.waitForIdle();ui.onNodeWithText("Demo share").assertExists();click("OK");ui.onNodeWithText("Sent").assertExists()
            route("login");ui.onNodeWithTag("auth_email").performTextInput("student@university.edu");ui.onNodeWithTag("auth_password").performTextInput("123");click("Log In");ui.onNodeWithText("Use at least 6 characters for the demo password.").assertExists()
        } finally {
            ui.runOnIdle{s.subjectId="s1";s.chapterId="s1c1";s.subject!!.name=originalSubject;s.chapter!!.name=originalChapter;s.chapter!!.summary=originalSummary;s.chapter!!.notes=originalNotes;s.persist()}
        }
    }

}


