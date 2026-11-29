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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*

@Composable fun AddSubjectScreen(s:DemoState) {
    val editing=s.editingSubjectId?.let{id->s.subjects.find{it.id==id}}
    if(s.editingSubjectId!=null && editing==null) return
    var name by rememberSaveable(s.subjectFormGeneration){mutableStateOf(editing?.name.orEmpty())};var code by rememberSaveable(s.subjectFormGeneration){mutableStateOf(editing?.code.orEmpty())};var desc by rememberSaveable(s.subjectFormGeneration){mutableStateOf(editing?.description.orEmpty())}
    var icon by rememberSaveable(s.subjectFormGeneration){mutableStateOf(editing?.icon?:"menu_book")};var color by rememberSaveable(s.subjectFormGeneration){mutableLongStateOf(editing?.color?:0xFF4338CA)};var error by rememberSaveable(s.subjectFormGeneration){mutableStateOf(false)}
    StudyPage {
        Column{StudyText(if(editing==null)"Add New Subject" else "Edit Subject",style=StudyType.screen);Txt(if(editing==null)"Create a subject to organize your study materials" else "Update your subject details",14,Ink.muted)}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Caption("SUBJECT PREVIEW");Caption("Preview",color=Ink.indigo)}
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Standard) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){Stamp(icon,Ink.subjectAccent(color),Ink.subjectAccent(color).copy(alpha=.12f),44);Column(Modifier.weight(1f)){Title(name.ifEmpty{"Subject Name"},16);Caption("${editing?.chapters?.size?:0} Chapters • ${editing?.files?:0} Files");StudyText(code.ifEmpty{"New Subject"},style=StudyType.metadata,color=Ink.muted)}};Gap(12);Txt(desc.ifEmpty{"No description added yet."},14,Ink.muted)
        }
        HorizontalDivider(color=Ink.border)
        Field(name,{name=it;error=false},"Enter subject name","Subject Name *","folder_open",max=60,tag="subject_name",error=if(error)"Enter a subject name" else null)
        Field(code,{code=it.uppercase()},"Enter subject code","Subject Code (Optional)","tag",max=12)
        Field(desc,{desc=it},"Add a short description","Description (Optional)",multiline=true,max=160)
        Column {Txt("Subject Icon",12,weight=FontWeight.SemiBold);Caption("Select an icon to identify this subject");Gap(8);IconPicker(listOf("menu_book","folder","bookmark","description","school"),icon){icon=it}}
        Column{Txt("Subject Colour",12,weight=FontWeight.SemiBold);Caption("Choose a highlight colour");Gap(10)
            WrappingActions{listOf(0xFF4338CA,0xFF7C3AED,0xFF1E40AF,0xFFC2410C,0xFFE11D48,0xFF4F46E5).forEach{c->Box(Modifier.size(48.dp).clip(CircleShape).clickable{color=c}.semantics{contentDescription=when(c){0xFF4338CA->"Indigo";0xFF7C3AED->"Violet";0xFF1E40AF->"Blue";0xFFC2410C->"Orange";0xFFE11D48->"Rose";else->"Iris"};selected=color==c;role=Role.RadioButton}.border(if(color==c)2.dp else 0.dp,Color(c),CircleShape).padding(4.dp).clip(CircleShape).background(Color(c)),contentAlignment=Alignment.Center){if(color==c)Glyph("check",Color.White,20)}}}}
        StudyButton(if(editing==null)"Create Subject" else "Save Changes",Modifier.testTag(if(editing==null)"create_subject" else "save_subject"),if(editing==null)"add_circle" else "check"){
            if(name.isBlank())error=true
            else if(editing!=null){
                if(editing in s.subjects){editing.name=name.trim();editing.code=code.trim();editing.description=desc.trim();editing.icon=icon;editing.color=color;s.persist();s.back()}
            } else {val sub=Subject("s${System.currentTimeMillis()}",name.trim(),code,desc,icon,color);s.subjects.add(sub);s.subjectId=sub.id;s.persist();s.back();if(s.route=="home")s.tab("subjects")}
        }
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Link("Cancel",onClick=s::back)}
        Caption(if(editing==null)"You can add chapters and study materials once created." else "Your chapters and study materials will remain in this subject.")
    }
}

@Preview(name = "Add Subject", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun AddSubjectScreenPreview() = PreviewScreen("add_subject")


