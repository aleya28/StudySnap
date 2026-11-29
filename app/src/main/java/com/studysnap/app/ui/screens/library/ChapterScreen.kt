package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*

@Composable fun ChapterScreen(s:DemoState) {
    val c=s.chapter ?: return
    StudyPage {
        // Title + progress (no boxed hero; the header carries the subject name)
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                StudyText("Chapter ${c.number}",Modifier.weight(1f),style=StudyType.label,color=Ink.primary)
                Link("Edit","edit"){s.startChapterEdit(c)}
            }
            StudyText(c.title.substringAfter(": "),style=StudyType.screen)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)){Progress(c.progress,height=8)}
                StudyText("${c.progress}%",style=StudyType.label)
            }
        }

        // Study tools
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            ChapterTool("Practice Quiz","10 questions from your PDF","quiz",Ink.primary,Color(0xFF2A2160),Color(0xFF3B3478),Modifier.weight(1f)){s.startQuiz()}
            ChapterTool("Flashcards","Active recall cards","style",Ink.teal,Color(0xFF0F3A3A),Color(0xFF1F5A58),Modifier.weight(1f)){s.openFlashcards()}
        }
        Panel(Modifier.fillMaxWidth(),color=Ink.surface,radius=20,elevation=0.dp,padding=14,onClick={s.go("assistant")}) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(Ink.gradient,CircleShape),contentAlignment=Alignment.Center){Glyph("auto_awesome",Color.White,18)}
                Column(Modifier.weight(1f)) {
                    StudyText("Ask StudySnap AI",style=StudyType.item)
                    StudyText("Answers grounded in this chapter",style=StudyType.metadata,color=Ink.muted)
                }
                Glyph("chevron_right",Ink.muted,20)
            }
        }

        // Materials
        Row(verticalAlignment=Alignment.CenterVertically) {
            StudyText("Study materials",Modifier.weight(1f),style=StudyType.item)
            Pill("Add",icon="add"){s.startMaterialCreate()}
        }
        if(c.materials.isEmpty()) StudyText("No study materials yet. Add a PDF to unlock AI quizzes and flashcards.",color=Ink.muted)
        else StudySurface(Modifier.fillMaxWidth(),padding=4) {
            c.materials.forEach { m ->
                key(m.id) {
                    val open:()->Unit={ s.openMaterialViewer(m) }
                    MaterialRow(m.name,m.description.ifBlank{materialDetail(m.id,m.detail)},pdf=m.mime=="application/pdf",optionsContent={MaterialOptions(s,m,open)},flat=true,onClick=open)
                }
            }
        }

        // Notes
        Section("Notes", action = if(c.hasNotes) "Open notes" else "Create note") { s.noteTab = 0; s.go("notes") }
        if(c.hasNotes) StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Reading,onClick={s.noteTab=0;s.go("notes")}){
            StudyText(if(c.noteTitle.isNotBlank()) c.noteTitle else "My Notes",style=StudyType.item);Gap(6)
            StudyText(plainPreview(c.notes),style=StudyType.body,color=Ink.muted,maxLines=2)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
            listOf("Summary" to c.summary.ifBlank { "Add your chapter summary." },"Key points" to (s.keyPoints(c).firstOrNull() ?: "Add key points for this chapter.")).forEachIndexed{i,(title,body)->
                Panel(Modifier.weight(1f).testTag("note_$i"),color=Ink.surface,radius=18,elevation=0.dp,padding=14,onClick={s.markSummaryViewed(c);s.noteTab=i+1;s.go("notes")}){
                    StudyText(title,style=StudyType.label);Gap(6);Txt(plainPreview(body),12,Ink.muted,lines=2)
                }
            }
        }
        val chapterAttempts = s.quizAttempts.filter { it.chapterId == c.id }
        if (chapterAttempts.isNotEmpty()) {
            Gap(8)
            Section("Quiz History", "${chapterAttempts.size} ${if(chapterAttempts.size == 1) "Attempt" else "Attempts"}")
            StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard, padding = 12) {
                chapterAttempts.take(3).forEachIndexed { index, attempt ->
                    if (index > 0) HorizontalDivider(color = Ink.border.copy(alpha = .6f))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { s.reviewQuizAttempt(attempt) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Stamp("history", if (attempt.score * 100 / attempt.total >= 70) Ink.teal else Ink.violet, Ink.high, 36)
                        Column(Modifier.weight(1f)) {
                            StudyText("${attempt.score} / ${attempt.total} (${attempt.score * 100 / attempt.total}%)", style = StudyType.item)
                            StudyText(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(attempt.completedAt)), style = StudyType.metadata, color = Ink.muted)
                        }
                        Txt("Review →", 12, Ink.primary, FontWeight.SemiBold)
                    }
                }
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){StudyButton("Share",Modifier.weight(1f),"share",role=StudyButtonRole.Tertiary){s.go("share")};StudyButton("Export PDF",Modifier.weight(1f),"file_download",role=StudyButtonRole.Tertiary){s.go("export")}}
    }
}

@Composable private fun ChapterTool(title:String,detail:String,icon:String,tint:Color,fill:Color,edge:Color,modifier:Modifier,onClick:()->Unit) {
    Panel(modifier.heightIn(min=148.dp),radius=22,elevation=0.dp,padding=16,border=edge,
        backgroundBrush=androidx.compose.ui.graphics.Brush.linearGradient(listOf(fill,Color(0xFF131833))),onClick=onClick) {
        Stamp(icon,tint,tint.copy(alpha=.16f),42);Gap(10)
        StudyText(title,style=StudyType.item);Gap(4)
        StudyText(detail,style=StudyType.metadata,color=Color(0xFFB7BCD6))
    }
}

@Preview(name = "Chapter Details", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ChapterScreenPreview() = PreviewScreen("chapter")


