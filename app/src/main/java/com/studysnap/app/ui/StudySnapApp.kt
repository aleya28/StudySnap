package com.studysnap.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studysnap.app.R
import com.studysnap.app.data.DemoState
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudySnapApp(s: DemoState) {
    BackHandler(s.dialog != null || s.routes.size > 1) {
        if (s.dialog != null) {
            s.dialog = null
        } else if (s.routes.size > 1) {
            s.back()
        }
    }
    val route=s.route
    val isImeVisible = WindowInsets.isImeVisible
    val selectedSubject=s.subject
    val selectedChapter=s.chapter
    LaunchedEffect(route, selectedSubject, selectedChapter) {
        if (route in listOf("subject","add_chapter","chapter","material","notes","quiz","results","export","share","flashcards") && selectedSubject == null) s.root("subjects")
        else if (route in listOf("chapter","material","notes","quiz","results","export","share","flashcards") && selectedChapter == null) s.root("subject")
    }
    // Plan changes made on the server (e.g. upgraded to Pro) show up without restarting the app:
    // re-check whenever the app comes back to the foreground or Profile/Pro is opened
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) s.refreshSubscription()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(route) { if (route == "profile" || route == "pro") s.refreshSubscription() }
    val rootTabs=listOf("home","subjects","assistant","profile")
    Box(Modifier.fillMaxSize().background(StudyAmbient.workspace).background(StudyAmbient.auroraViolet).background(StudyAmbient.auroraCyan).safeDrawingPadding().imePadding(), contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=600.dp).fillMaxSize().testTag("screen_$route")) {
            when(route) {
                "home" -> Header("StudySnap",logo=true,optionsIcon="notifications",options={s.message("Notifications","You're all caught up. Your local study materials are ready.")},profile={s.go("profile")},profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "subjects" -> Header("StudySnap",logo=true)
                "profile" -> Header("Profile",logo=true)
                "subject" -> Header(selectedSubject?.name ?: "My Subjects",back=s::back,profile={s.go("profile")},
                    optionsContent=if(selectedSubject!=null) {{SubjectOptions(s,selectedSubject,"More options")}} else null,profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "add_subject" -> Header(if(s.editingSubjectId==null)"Add New Subject" else "Edit Subject",back=s::back,profile={s.go("profile")},profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "add_chapter" -> Header(if(s.editingChapterId==null)"Add New Chapter" else "Edit Chapter",selectedSubject?.name.orEmpty(),back=s::back,profile={s.go("profile")},profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "chapter" -> Header(selectedSubject?.name ?: "Chapter",back=s::back,profile={s.go("profile")},
                    optionsContent=if(selectedChapter!=null) {{ChapterOptions(s,selectedChapter,"More options")}} else null,profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "material" -> Header(selectedChapter?.title ?: "Chapter",selectedSubject?.name?.uppercase().orEmpty(),s::back,{s.go("profile")},{s.message("Chapter options","Use Edit to rename this chapter, or choose Share and Export PDF below.")},profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "notes","quiz","results","export","flashcards" -> Header(when(route){"notes"->"Chapter Notes";"quiz"->"Practice Quiz";"results"->"Quiz Results";"flashcards"->"Flashcards";else->"Export as PDF"},s.contextLabel.uppercase(),s::back,{s.go("profile")},{s.message("Study tools", "${s.contextLabel}\nYour changes are saved on this device.")},profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "share" -> Header("Share","Share your study materials with friends",s::back,{s.go("profile")},logo=true,profileName=s.displayName,profilePhoto=s.avatarPhotoPath)
                "assistant", "pdf_viewer" -> Unit
                "chat_history" -> Header("Chat History",back=s::back)
                "pro" -> Header("StudySnap Pro",back=s::back,logo=true)
            }
            Box(Modifier.weight(1f)) {
                AnimatedContent(targetState = route, modifier = Modifier.fillMaxSize(),
                    transitionSpec = { fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(120)) },
                    label = "StudySnap screen") { screenRoute ->
                when(screenRoute) {
                    "splash" -> Splash(s)
                    "welcome" -> Welcome(s)
                    "login" -> LoginScreen(s)
                    "signup" -> SignUpScreen(s)
                    "home" -> HomeScreen(s)
                    "subjects" -> SubjectsScreen(s)
                    "subject" -> ChaptersScreen(s)
                    "add_subject" -> AddSubjectScreen(s)
                    "add_chapter" -> AddChapterScreen(s)
                    "chapter" -> ChapterScreen(s)
                    "material" -> MaterialScreen(s)
                    "pdf_viewer" -> PdfViewerScreen(s)
                    "notes" -> NotesScreen(s)
                    "assistant" -> AssistantScreen(s)
                    "chat_history" -> AssistantHistoryScreen(s)
                    "quiz" -> QuizScreen(s)
                    "results" -> ResultsScreen(s)
                    "flashcards" -> FlashcardsScreen(s)
                    "export" -> ExportScreen(s)
                    "share" -> ShareScreen(s)
                    "profile" -> ProfileScreen(s)
                    "pro" -> ProScreen(s)
                }
                }
            }
            if (route in rootTabs && !isImeVisible) BottomNav(route, s::tab)
        }
    }
    if (s.cloudRestoreLocked && route !in listOf("splash", "welcome", "login", "signup")) {
        AlertDialog(onDismissRequest={}, containerColor=Ink.reading,
            title={Title(if(s.cloudRestoreError) "Restore needs attention" else "Restoring study data")},
            text={Txt(if(s.cloudRestoreError) "Restore could not finish. Sign in with the same account and retry. Your recovery copy is still on this device." else "Please wait while your study data is restored.")},
            confirmButton={if(s.cloudRestoreError) TextButton(onClick=s::retryCloudRestore){Txt("Retry",color=Ink.indigo)}},
            dismissButton={if(s.cloudRestoreError) TextButton(onClick=s::signOut){Txt("Sign in again")}})
    }
    s.dialog?.let { d ->
        var value by remember(d) { mutableStateOf(d.initial.orEmpty()) }
        AlertDialog(onDismissRequest={s.dialog=null},containerColor=Ink.reading,
            title={Title(d.title)},text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState())){if(d.initial!=null) Field(value,{value=it},"Enter text",multiline=d.title.contains("Note")||d.title.contains("Summary")||d.title.contains("Key Points")) else Txt(d.body)}},
            confirmButton={TextButton(onClick={if(d.save!=null && value.isBlank()) return@TextButton;d.save?.invoke(value.trim());d.confirm?.invoke();s.dialog=null}) { Txt(if(d.save!=null)"Save" else if(d.confirm!=null)d.confirmLabel else "OK",color=if(d.destructive)Ink.error else Ink.indigo,weight=FontWeight.SemiBold) }},
            dismissButton={if(d.save!=null||d.confirm!=null) TextButton(onClick={s.dialog=null}){Txt("Cancel")} })
    }
}


