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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*

@Composable fun ChaptersScreen(s:DemoState) {
    var search by rememberSaveable {mutableStateOf("")};var reverse by rememberSaveable {mutableStateOf(false)}
    val subject=s.subject ?: return
    StudyPage {
        // Header already shows the subject name; this is the compact summary (matches the Chapter screen)
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                StudyText("${plural(subject.chapters.size,"Chapter")} • ${plural(subject.files,"File")}",Modifier.weight(1f),style=StudyType.label,color=Ink.subjectAccent(subject.color))
                Link("Edit","edit"){s.startSubjectEdit(subject)}
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)){Progress(subject.progress,height=8)}
                StudyText("${subject.progress}%",style=StudyType.label)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically){StudyText("Chapters",Modifier.weight(1f),style=StudyType.section);Link(if(reverse)"Newest first" else "In order","swap_vert"){reverse=!reverse}}
        Field(search,{search=it},"Search chapters...",icon="search")
        subject.chapters.filter{it.title.contains(search,true)}.let{if(reverse)it.reversed() else it}.forEach{c->
            Panel(Modifier.fillMaxWidth().testTag("chapter_${c.id}"),color=Ink.surface,radius=20,elevation=0.dp,padding=14,onClick={s.openChapter(c)}) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Box(Modifier.size(44.dp).background(Ink.iris.copy(alpha=.16f),RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){Txt("${c.number}",17,Ink.primary,FontWeight.Bold)}
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        StudyText(c.title.substringAfter(": "),style=StudyType.item,maxLines=2)
                        StudyText("${plural(c.files,"file")}${if(c.hasNotes) " · notes" else ""} · ${c.progress}%",style=StudyType.metadata,color=Ink.muted)
                        Progress(c.progress,height=4)
                    }
                    ChapterOptions(s,c)
                }
            }
        }
        if(subject.chapters.isEmpty()) {
            StudyEmptyState(
                icon = "folder_open",
                title = "No Chapters Yet",
                description = "Chapters let you structure topics, lectures, and revision flashcards for ${subject.name}.",
                actionLabel = "Add First Chapter",
                onAction = { s.startChapterCreate() }
            )
        } else if(subject.chapters.none{it.title.contains(search,true)}) {
            StudyEmptyState(
                icon = "search_off",
                title = "No Chapters Found",
                description = "No chapter matched \"$search\". Try a different search keyword.",
                actionLabel = "Clear Search",
                onAction = { search = "" }
            )
        } else {
            StudyButton("Add New Chapter",icon="add"){s.startChapterCreate()}
        }
    }
}

@Preview(name = "Subject Chapters", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ChaptersScreenPreview() = PreviewScreen("subject")
