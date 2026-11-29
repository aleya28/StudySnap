package com.studysnap.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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

@Composable fun MaterialRow(name:String,subtitle:String,trailing:String="",pdf:Boolean=true,options:(()->Unit)?=null,optionsContent:(@Composable ()->Unit)?=null,flat:Boolean=false,onClick:()->Unit) {
    val content: @Composable ColumnScope.()->Unit = {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(flat)Stamp(if(pdf)"picture_as_pdf" else "description",if(pdf)Ink.error else Ink.indigo,if(pdf)Ink.errorBg.copy(alpha=.35f) else Ink.low,36)
            else Stamp(if(pdf)"picture_as_pdf" else "description",if(pdf)Ink.error else Ink.indigo,if(pdf)Ink.errorBg else Ink.container)
            Column(Modifier.weight(1f)){Txt(name,14,weight=FontWeight.SemiBold,lines=2);Txt(subtitle,12,Ink.muted,lines=2);if(trailing.isNotEmpty()){Gap(4);Caption(trailing)}}
            if(optionsContent!=null)optionsContent() else if(options!=null)IconTap("more_vert","Options for $name",action=options)
            Glyph("chevron_right",Ink.outline,18)
        }
    }
    if(flat)StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Flat,padding=8,onClick=onClick) {
        content()
        Gap(8);HorizontalDivider(color=Ink.border.copy(alpha=.7f))
    }
    else Panel(Modifier.fillMaxWidth(),padding=10,onClick=onClick,content=content)
}
@Composable fun MaterialOptions(s:DemoState,material:Material,onOpen:()->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconTap("more_vert","Options for ${material.name}"){expanded=true}
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            DropdownMenuItem(text={Txt("Open / View")},leadingIcon={Glyph("open_in_new",Ink.indigo,20)},onClick={expanded=false;onOpen()})
            DropdownMenuItem(text={Txt("Edit")},leadingIcon={Glyph("edit",Ink.indigo,20)},onClick={expanded=false;s.startMaterialEdit(material)})
            DropdownMenuItem(text={Txt("Delete",color=Ink.error)},leadingIcon={Glyph("delete",Ink.error,20)},onClick={
                expanded=false
                s.confirm("Delete Study Material?","Are you sure you want to remove \"${material.name}\" from this chapter?",label="Delete",destructive=true){s.deleteMaterial(material)}
            })
        }
    }
}
@Composable fun Stats(s:DemoState, consolidated:Boolean=false) {
    if(consolidated){
        Column(Modifier.fillMaxWidth().background(Ink.low,RoundedCornerShape(16.dp)).padding(16.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                listOf("Subjects" to s.subjects.size,"Chapters" to s.subjects.sumOf{it.chapters.size},"Files" to s.subjects.sumOf{it.files}).forEach{(label,count)->
                    Column(Modifier.weight(1f)){StudyText("$count",style=StudyType.section,color=Ink.indigo);StudyText(label,style=StudyType.metadata,color=Ink.muted)}
                }
            }
            
        }
        return
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        listOf("Subjects" to s.subjects.size,"Chapters" to s.subjects.sumOf{it.chapters.size},"Files" to s.subjects.sumOf{it.files}).forEach{(label,count)->
            Panel(Modifier.weight(1f),padding=14){Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){Txt("$count",26,Ink.primary,FontWeight.SemiBold);Caption(label)}}
        }
    }
}
@Composable fun SubjectOptions(s:DemoState,subject:Subject,label:String="${subject.name} options") {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconTap("more_vert",label){expanded=true}
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            DropdownMenuItem(text={Txt("Edit")},leadingIcon={Glyph("edit",Ink.indigo,20)},onClick={expanded=false;s.startSubjectEdit(subject)})
            DropdownMenuItem(text={Txt("Delete",color=Ink.error)},leadingIcon={Glyph("delete",Ink.error,20)},onClick={
                expanded=false
                s.confirm("Delete Subject?","Are you sure you want to delete \"${subject.name}\"?\n\nAll chapters, study materials and notes inside this subject will also be removed.",label="Delete",destructive=true){s.deleteSubject(subject)}
            })
        }
    }
}
@Composable fun ChapterOptions(s:DemoState,chapter:Chapter,label:String="${chapter.title} options") {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconTap("more_vert",label){expanded=true}
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            DropdownMenuItem(text={Txt("Edit")},leadingIcon={Glyph("edit",Ink.indigo,20)},onClick={expanded=false;s.startChapterEdit(chapter)})
            DropdownMenuItem(text={Txt("Delete",color=Ink.error)},leadingIcon={Glyph("delete",Ink.error,20)},onClick={
                expanded=false
                s.confirm("Delete Chapter?","Are you sure you want to delete \"${chapter.title}\"?\n\nAll study materials and personal notes inside this chapter will also be removed.",label="Delete",destructive=true){s.deleteChapter(chapter)}
            })
        }
    }
}
@Composable fun SubjectCard(subject:Subject,s:DemoState,onClick:()->Unit) {
    // Compact list card: icon, name, meta, slim progress; options + chevron on the right
    Panel(Modifier.fillMaxWidth().testTag("subject_${subject.id}"),color=Ink.surface,radius=20,elevation=0.dp,padding=14,onClick=onClick) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Stamp(subject.icon,Ink.subjectAccent(subject.color),Ink.subjectAccent(subject.color).copy(alpha=.14f),44)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                StudyText(subject.name,style=StudyType.item,maxLines=2)
                StudyText("${plural(subject.chapters.size,"chapter")} · ${plural(subject.files,"file")} · ${subject.progress}%",style=StudyType.metadata,color=Ink.muted)
                Progress(subject.progress,height=4)
            }
            SubjectOptions(s,subject)
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun IconPicker(icons:List<String>,selected:String,onPick:(String)->Unit) {
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){icons.forEach{icon->Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(if(icon==selected)Ink.actionFill else Ink.surface).clickable{onPick(icon)}.semantics{contentDescription=icon.replace('_',' ');this.selected=icon==selected;role=Role.RadioButton}.testTag("icon_$icon"),contentAlignment=Alignment.Center){Glyph(icon,if(icon==selected)Ink.onAction else Ink.muted,22)}}}
}


