package com.studysnap.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.DemoState
import com.studysnap.app.data.Subject

@Composable fun HomeScreen(s: DemoState) {
    val lastStudied = s.subjects.flatMap { it.chapters }.filter { it.lastStudiedAt > 0L }.maxByOrNull { it.lastStudiedAt }
    val chapter = lastStudied ?: s.chapter ?: s.subjects.firstNotNullOfOrNull { it.chapters.firstOrNull() }
    val owner = s.subjects.find { chapter in it.chapters }
    val materials = s.subjects.flatMap { subject -> subject.chapters.flatMap { c -> c.materials.map { Triple(subject, c, it) } } }.take(3)
    StudyPage {
        // Greeting
        val hour = java.time.LocalTime.now().hour
        val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudyText("$greeting, ${s.displayName.substringBefore(' ')}", color = Ink.muted)
            StudyText("Ready to study?", style = StudyType.hero)
        }

        // Continue learning
        val continueStudy: () -> Unit = { if (chapter != null) s.openChapter(chapter) else s.startSubjectCreate() }
        // Home's Quiz button targets this chapter: have its quiz ready before it is tapped
        androidx.compose.runtime.LaunchedEffect(chapter?.id) { chapter?.id?.let { s.prefetchChapter(it) } }
        val cardShape = RoundedCornerShape(24.dp)
        Column(
            Modifier.fillMaxWidth()
                .shadow(18.dp, cardShape, ambientColor = Ink.iris.copy(alpha = .3f), spotColor = Ink.iris.copy(alpha = .5f))
                .clip(cardShape)
                .background(Brush.linearGradient(listOf(Color(0xFF241D52), Color(0xFF121733))))
                .border(1.dp, glassEdge(Color(0xFF3B3478)), cardShape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StudyText(if (chapter != null) "CONTINUE LEARNING" else "GET STARTED", Modifier.weight(1f), style = StudyType.label, color = Ink.primary)
                if (chapter != null) Pill(plural(chapter.files, "file"), Ink.teal, Ink.teal.copy(alpha = .12f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudyText(chapter?.title?.substringAfter(": ") ?: "Your next chapter starts here", style = StudyType.section)
                StudyText(
                    if (chapter != null) "${owner?.name ?: ""} · Chapter ${chapter.number}" else "Create a subject to begin.",
                    style = StudyType.metadata, color = Ink.muted
                )
            }
            if (chapter != null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    StudyText("Progress", Modifier.weight(1f), style = StudyType.metadata, color = Ink.muted)
                    StudyText("${chapter.progress}%", style = StudyType.label)
                }
                Progress(chapter.progress, height = 8)
            }
            Action(if (chapter != null) "Continue" else "Start studying", icon = if (chapter != null) "play_arrow" else "add",
                gradient = true, radius = 28, onClick = continueStudy)
        }

        // Quick actions act on the chapter shown in the Continue card, not whatever was selected last
        fun focusContinueChapter() { if (chapter != null && owner != null) { s.subjectId = owner.id; s.chapterId = chapter.id } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeQuick("Quiz", "quiz", Ink.primary, Modifier.weight(1f)) { focusContinueChapter(); s.startQuiz() }
            HomeQuick("Flashcards", "style", Ink.teal, Modifier.weight(1f)) { focusContinueChapter(); s.openFlashcards() }
            HomeQuick("Ask AI", "auto_awesome", Ink.cyan, Modifier.weight(1f)) { focusContinueChapter(); if (s.ensureChapter()) s.go("assistant") }
        }

        // This week
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StudyText("This week", Modifier.weight(1f), style = StudyType.item)
                StudyText(if (s.studyStreakDays > 0) "${plural(s.studyStreakDays, "day")} streak" else "Start a streak today",
                    style = StudyType.label, color = Ink.teal)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, d ->
                    val day = i + 1
                    val done = day in s.weeklyStudyDays
                    val today = day == s.currentDayOfWeek
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudyText(d, style = StudyType.metadata, color = if (today) Ink.text else Ink.muted)
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .then(when {
                                    done -> Modifier.background(Ink.gradient)
                                    today -> Modifier.background(Ink.high).border(2.dp, Ink.primary, CircleShape)
                                    else -> Modifier.background(Color(0xFF141933))
                                }),
                            contentAlignment = Alignment.Center
                        ) { if (done) Glyph("check", Color.White, 16) }
                    }
                }
            }
        }
        Section("My Subjects",action="View All",onAction={s.tab("subjects")})
        if (s.subjects.isEmpty()) {
            StudyEmptyState(
                icon = "auto_stories",
                title = "No Subjects Added Yet",
                description = "Organize your study units, lectures, and exams by creating your first subject.",
                actionLabel = "Add Your First Subject",
                onAction = { s.startSubjectCreate() }
            )
            StudyButton("Try a sample subject", icon = "auto_awesome", role = StudyButtonRole.Outlined) { s.addSampleSubject() }
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if(maxWidth / LocalDensity.current.fontScale < 330.dp) {
                    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) { s.subjects.take(2).forEach { HomeSubject(it,Modifier.fillMaxWidth()){s.openSubject(it)} } }
                } else Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    s.subjects.take(2).forEach { HomeSubject(it,Modifier.weight(1f)){s.openSubject(it)} }
                }
            }
            StudyButton("Add Subject",icon="add",role=StudyButtonRole.Outlined){s.startSubjectCreate()}
        }
        Section("Study Materials")
        if(materials.isEmpty()) {
            StudyEmptyState(
                icon = "description",
                title = "No Materials Added",
                description = "Upload lecture slides or revision notes inside a chapter to see them here.",
                actionLabel = if(s.subjects.isNotEmpty()) "Go to Subjects" else null,
                onAction = if(s.subjects.isNotEmpty()) { { s.tab("subjects") } } else null
            )
        } else {
            StudySurface(Modifier.fillMaxWidth(),padding=12) {
                materials.forEachIndexed { index, (subject, c, material) ->
                    if(index>0) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.border.copy(alpha=.65f)))
                    HomeMaterial(material.name, "${subject.name} • ${c.title}",
                        material.description.ifBlank { if(material.cloudPath.isNotBlank()) "Cloud document" else "Saved document" }, material.mime=="application/pdf") {
                        s.openChapter(c)
                    }
                }
            }
        }
    }
}

@Composable private fun HomeQuick(title: String, icon: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Panel(modifier.heightIn(min = 96.dp), color = Ink.surface, radius = 18, elevation = 0.dp, padding = 12, onClick = onClick) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stamp(icon, tint, tint.copy(alpha = .15f), 40)
            StudyText(title, style = StudyType.label)
        }
    }
}

@Composable private fun HomeSubject(subject:Subject,modifier:Modifier,onClick:()->Unit) {
    Panel(modifier.testTag("home_${subject.id}"),color=Ink.surface,border=Ink.subjectAccent(subject.color).copy(alpha=.3f),radius=20,padding=0,elevation=2.dp,onClick=onClick) {
        Column(Modifier.fillMaxWidth().drawBehind { drawRect(Ink.subjectAccent(subject.color),size=androidx.compose.ui.geometry.Size(4.dp.toPx(),size.height)) }.padding(14.dp)) {
            Stamp(subject.icon,Ink.subjectAccent(subject.color),Ink.subjectAccent(subject.color).copy(alpha=.12f),34)
            Gap(10);StudyText(subject.name,style=StudyType.item)
            Gap(4);StudyText("${plural(subject.chapters.size,"Chapter")} • ${plural(subject.files,"File")}",style=StudyType.metadata,color=Ink.muted)
            Gap(12);StudyText("Progress • ${subject.progress}%",style=StudyType.metadata,color=Ink.primary)
            Gap(6);Progress(subject.progress,height=5)
        }
    }
}

@Composable private fun HomeMaterial(name:String,context:String,detail:String,pdf:Boolean,onClick:()->Unit) {
    StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Flat,padding=4,onClick=onClick) {
        Row(Modifier.padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            StudyIcon(if(pdf)"picture_as_pdf" else "description",if(pdf)Ink.error else Ink.primary,26)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudyText(name,style=StudyType.label)
                    Pill(if(pdf) "PDF" else "DOC", if(pdf) Ink.error else Ink.teal, if(pdf) Ink.errorBg else Ink.teal.copy(alpha=0.15f))
                }
                Gap(4);StudyText(context,style=StudyType.metadata,color=Ink.muted)
                Gap(4);StudyText(detail,style=StudyType.metadata,color=Ink.muted)
            }
            Glyph("chevron_right",Ink.muted,18)
        }
    }
}

@Preview(name="Home",group="StudySnap",widthDp=390,heightDp=844,showBackground=true)
@Composable private fun HomeScreenPreview() = PreviewScreen("home")
