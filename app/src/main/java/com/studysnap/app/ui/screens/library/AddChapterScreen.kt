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

@Composable fun AddChapterScreen(s:DemoState) {
    val subject=s.subject ?: return
    val editing=s.editingChapterId?.let{id->subject.chapters.find{it.id==id}}
    if(s.editingChapterId!=null && editing==null) return
    var name by rememberSaveable(s.chapterFormGeneration){mutableStateOf(editing?.name.orEmpty())};var desc by rememberSaveable(s.chapterFormGeneration){mutableStateOf(editing?.description.orEmpty())};var icon by rememberSaveable(s.chapterFormGeneration){mutableStateOf(editing?.icon?:"bookmark")};var error by rememberSaveable(s.chapterFormGeneration){mutableStateOf(false)}
    val n=editing?.number ?: (subject.chapters.maxOfOrNull{it.number}?:0)+1
    StudyPage {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){StudyText(if(editing==null)"Adding to ${subject.name}" else "Editing in ${subject.name}",Modifier.weight(1f),style=StudyType.metadata,color=Ink.muted);Caption("Chapter details")}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Caption("◉  PREVIEW IN SUBJECT");Caption("Preview",color=Ink.violet)}
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Standard){Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){Stamp(icon);Column(Modifier.weight(1f)){Title("Chapter $n: ${name.ifEmpty{"New Chapter"}}",16);Caption("${editing?.files?:0} Files • ${if(editing?.hasNotes==true)1 else 0} Notes")};Glyph("chevron_right",Ink.muted)};Gap(12);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Caption("Progress");Caption("${editing?.progress?:0}%")};Gap(6);Progress(editing?.progress?:0)}
        Caption("ⓘ This is how Chapter $n will appear in ${subject.name}")
        HorizontalDivider(color=Ink.border)
        Column{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Txt("Chapter Number",12);Pill(if(editing==null)"Automatic number" else "Existing chapter",Ink.violet)};Gap(6);StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Callout,padding=12){Row{Glyph("tag");Spacer(Modifier.width(8.dp));Title("Chapter $n",16,Modifier.weight(1f));Glyph("lock",Ink.outline,18)}};Gap(6);Caption(if(editing==null)"Next chapter number in this subject" else "Chapter number remains unchanged when editing")}
        Field(name,{name=it;error=false},"e.g., Introduction to Topic","Chapter Name *",max=60,tag="chapter_name",error=if(error)"Enter a chapter name" else null)
        Column{Field(desc,{desc=it},"Brief overview of topics, references, or key questions covered...","Description (Optional)",multiline=true);Gap(6);Caption("Add a short description of this chapter.")}
        Column{Txt("Chapter Icon",12);Caption("Choose a visual marker to identify this chapter");Gap(8);IconPicker(listOf("bookmark","description","menu_book","folder","school","layers"),icon){icon=it}}
        StudyButton(if(editing==null)"Create Chapter" else "Save Changes",Modifier.testTag(if(editing==null)"create_chapter" else "save_chapter"),if(editing==null)"add_circle" else "check"){
            if(name.isBlank())error=true
            else if(subject in s.subjects){
                if(editing!=null){if(editing in subject.chapters){editing.name=name.trim();editing.description=desc.trim();editing.icon=icon;s.persist();s.back()}}
                else {val c=Chapter("c${System.currentTimeMillis()}",name.trim(),n,icon,desc);subject.chapters.add(c);s.persist();s.back()}
            }
        }
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Link("Cancel",onClick=s::back)}
        Caption(if(editing==null)"You can add files, notes, and study materials after creating this chapter." else "Your study materials and notes will remain in this chapter.")
    }
}

@Preview(name = "Add Chapter", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun AddChapterScreenPreview() = PreviewScreen("add_chapter")

