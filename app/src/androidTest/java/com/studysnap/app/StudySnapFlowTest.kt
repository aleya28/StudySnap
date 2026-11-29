package com.studysnap.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.studysnap.app.data.*
import com.studysnap.app.ui.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

class StudySnapFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val state get() = ViewModelProvider(ui.activity)[DemoState::class.java]
    private fun route(name: String) { ui.runOnIdle { state.root(name) }; ui.waitForIdle(); ui.onNodeWithTag("screen_$name").assertIsDisplayed() }
    private fun click(text: String) { val node=ui.onNodeWithText(text); runCatching { node.performScrollTo() }; node.performClick(); ui.waitForIdle() }
    private fun hideKeyboard(){androidx.test.espresso.Espresso.closeSoftKeyboard();ui.waitForIdle();android.os.SystemClock.sleep(250)}
    private fun back() { ui.runOnIdle { state.back() }; ui.waitForIdle() }
    private fun capture(name: String) {
        ui.waitForIdle()
        android.os.SystemClock.sleep(250)
        val shot=ui.onRoot().captureToImage().asAndroidBitmap()
        val dir=File(ui.activity.filesDir,"qa").apply{mkdirs()}
        val overflow=mutableListOf<String>()
        val nodes=ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true).fetchSemanticsNodes()
        ui.runOnIdle { nodes.forEach { n ->
            val layouts=mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.filter{it.layoutInput.maxLines==Int.MAX_VALUE && (it.multiParagraph.height>it.size.height+1f || (0 until it.lineCount).any { line -> it.getLineRight(line)-it.getLineLeft(line)>it.size.width+1f })}.forEach{overflow.add("${it.layoutInput.text.text} [${it.size} vs ${it.multiParagraph.width}x${it.multiParagraph.height}]")}
        } }
        File(dir,"overflow.txt").appendText("$name: ${overflow.joinToString(" | ")}\n")
        File(dir,"${InstrumentationRegistry.getArguments().getString("capturePrefix","")}$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Before fun isolate(){ ui.runOnIdle{state.subjects.removeAll{it.name=="Runtime Test Subject"};state.subjectId="s1";state.chapterId="s1c1";state.pro=false;state.persist()} }
    @After fun cleanup() { ui.runOnIdle { state.subjects.removeAll{it.name=="Runtime Test Subject"};state.subjectId="s1";state.chapterId="s1c1";state.pro=false;state.chats.clear();state.persist() } }
    @Test fun allScreensRenderAndScroll() {
        ui.waitUntil(10000) { state.route=="welcome" }
        val screens=listOf("splash","welcome","login","signup","home","subjects","add_subject","subject","add_chapter","chapter","material","notes","assistant","quiz","results","export","share","profile","pro")
        for(screen in screens) {
            route(screen);capture(screen)
            ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().indices.forEach { i ->
                runCatching { ui.onAllNodes(hasScrollAction())[i].performTouchInput { swipeUp() } }
            }
            ui.waitForIdle();capture("${screen}_scrolled")
        }
    }
    @Test fun authLibraryQuizAndPlansFlow() {
        ui.waitUntil(10000){state.route=="welcome"}
        click("Get Started");ui.onNodeWithTag("screen_signup").assertIsDisplayed()
        ui.onNodeWithTag("auth_name").performTextInput("Alex Morgan")
        ui.onNodeWithTag("auth_email").performTextInput("student@university.edu")
        ui.onNodeWithTag("auth_password").performTextInput("demo123")
        ui.onNodeWithTag("auth_confirm").performScrollTo().performTextInput("demo123")
        ui.onNodeWithTag("terms").performScrollTo().performClick()
        ui.onNodeWithTag("auth_submit").performScrollTo().performClick()
        ui.onNodeWithTag("screen_home").assertIsDisplayed()
        for(tab in listOf("subjects","assistant","profile","home")) {ui.onNodeWithTag("nav_$tab").performClick();ui.onNodeWithTag("screen_$tab").assertIsDisplayed();ui.onNodeWithTag("nav_$tab").assertIsSelected()}
        click("Add Subject");ui.onNodeWithTag("create_subject").performScrollTo().performClick();ui.onNodeWithText("Enter a subject name").assertExists()
        ui.onNodeWithTag("subject_name").performScrollTo().performTextInput("Runtime Test Subject")
        hideKeyboard();ui.onNodeWithTag("create_subject").performScrollTo().performClick();ui.waitUntil(5000){state.route=="subjects"}
        ui.onNodeWithText("Runtime Test Subject").performScrollTo().performClick()
        click("Add New Chapter");ui.onNodeWithTag("chapter_name").performScrollTo().performTextInput("Runtime Chapter")
        hideKeyboard();ui.onNodeWithTag("create_chapter").performScrollTo().performClick();ui.waitUntil(5000){state.route=="subject"}
        click("Chapter 1: Runtime Chapter");click("Add Material");click("Upload Material")
        ui.waitUntil(10000){state.route=="chapter"}
        ui.runOnIdle{assertEquals(1,state.chapter!!.materials.size)}
        click("Lecture Notes.pdf");ui.onNodeWithTag("screen_notes").assertIsDisplayed()
        click("Share");ui.onNodeWithTag("screen_share").assertIsDisplayed();click("Done")
        click("Export");ui.onNodeWithTag("screen_export").assertIsDisplayed()
        ui.runOnIdle{val pdf=makePdf(ui.activity,state,PdfOptions());assertTrue(pdf.length()>100);assertNotNull(renderPdf(pdf))}
        back();back()
        click("Practice Quiz")
        for(i in 0..9) {ui.onNodeWithTag("answer_${quizQuestions[i].correct}").performScrollTo().performClick();click(if(i==9)"Finish Quiz" else "Next Question")}
        ui.onNodeWithTag("screen_results").assertIsDisplayed();ui.runOnIdle{assertEquals(10,state.score)}
        click("Try Again");ui.runOnIdle{assertEquals(0,state.quizIndex);assertTrue(state.answers.all{it==-1})}
        ui.runOnIdle{state.showChapter()};ui.onNodeWithTag("screen_chapter").assertIsDisplayed()
        route("profile");click("View Plans →");ui.onNodeWithTag("screen_pro").assertIsDisplayed();click("Upgrade to Pro");click("Confirm");ui.runOnIdle{assertTrue(state.pro)}
        route("profile");click("Notifications");click("Done");click("Account Settings");click("Cancel")
        click("Log Out");click("Confirm");ui.onNodeWithTag("screen_welcome").assertIsDisplayed()
        click("Log In");ui.onNodeWithTag("auth_submit").performScrollTo().performClick();ui.onNodeWithText("Enter a valid email address.").assertExists()
        ui.onNodeWithTag("auth_email").performScrollTo().performTextInput("student@university.edu");ui.onNodeWithTag("auth_password").performScrollTo().performTextInput("demo123");ui.onNodeWithTag("auth_submit").performScrollTo().performClick();ui.onNodeWithTag("screen_home").assertIsDisplayed()
        ui.runOnIdle{state.subjects.removeAll{it.name=="Runtime Test Subject"};state.subjectId="s1";state.chapterId="s1c1";state.pro=false;state.persist()}
    }
}

