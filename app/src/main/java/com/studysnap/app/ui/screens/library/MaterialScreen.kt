package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import android.content.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*

@Composable fun MaterialScreen(s:DemoState) {
    val context=LocalContext.current;val c=s.chapter?:return
    val editing=s.editingMaterialId?.let{id->c.materials.find{it.id==id}}
    if(s.editingMaterialId!=null && editing==null)return
    var name by rememberSaveable(s.materialFormGeneration){mutableStateOf(editing?.name.orEmpty())};var desc by rememberSaveable(s.materialFormGeneration){mutableStateOf(editing?.description.orEmpty())}
    var uri by rememberSaveable(s.materialFormGeneration){mutableStateOf(editing?.uri.orEmpty())};var mime by rememberSaveable(s.materialFormGeneration){mutableStateOf(editing?.mime?:"application/pdf")};var selected by rememberSaveable(s.materialFormGeneration){mutableStateOf(editing!=null && (editing.uri.isNotBlank() || editing.cloudPath.isNotBlank()))}
    var size by rememberSaveable(s.materialFormGeneration){mutableStateOf(editing?.detail?.substringBefore(" • ").orEmpty())};var error by rememberSaveable(s.materialFormGeneration){mutableStateOf("")}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){picked->if(picked!=null)runCatching {
        val (filename,bytes)=fileInfo(context,picked)
        if(bytes>20L*1024*1024){error="Choose a file smaller than 20 MB.";return@runCatching}
        context.contentResolver.takePersistableUriPermission(picked,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        uri=picked.toString();name=filename.take(60);size=if(bytes<0)"Size unavailable" else if(bytes<1024*1024)"${bytes/1024} KB" else String.format(java.util.Locale.US,"%.1f MB",bytes/1048576f)
        mime=context.contentResolver.getType(picked)?:"application/octet-stream";selected=true;error=""
    }.onFailure{error="Could not access this file. Please select it again."}}
    fun choose(){picker.launch(arrayOf("application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document","text/plain"))} // only formats backend/document_parser.py can read
    StudyPage {
        Row{Column(Modifier.weight(1f)){Caption(s.contextLabel.uppercase());StudyText(if(editing==null)"Add Study Material" else "Edit Study Material",style=StudyType.screen)};IconTap("help_outline","Upload guidelines"){s.message("Upload Guidelines","Choose a PDF, Word document, slide deck, JPG or PNG up to 20 MB. StudySnap links to the original file on your device or selected storage provider.")}}
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Hero,padding=24){Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){Box(Modifier.size(72.dp).background(Brush.radialGradient(listOf(Ink.iris.copy(alpha=.14f),Color.Transparent))),contentAlignment=Alignment.Center){StudyIcon("cloud_upload",size=32)};Gap(16);StudyText(if(editing==null)"Upload Study Material" else "Replace File (Optional)",style=StudyType.section.copy(textAlign=androidx.compose.ui.text.style.TextAlign.Center));Gap(4);Txt("Choose a document to add to this chapter.",14,Ink.muted,align=androidx.compose.ui.text.style.TextAlign.Center);Gap(20);Pill("Choose File",Ink.primary,Ink.bg,"attach_file",::choose);Gap(14);Caption("or browse device storage & cloud drive")}}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Caption("ACCEPTED FILE FORMATS");Caption("◈ Max 20 MB")}
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("PDF" to "Documents","DOCX" to "Word files","TXT" to "Plain text").forEach{(a,b)->StudySurface(Modifier.weight(1f),role=StudySurfaceRole.Flat,padding=4){Txt(a,11,Ink.indigo,FontWeight.Bold);Caption(b)}}}
        if(selected){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Caption("SELECTED FILE");StudyText(if(editing==null)"File selected" else "Current file",style=StudyType.metadata,color=Ink.muted)}
            StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Standard){Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){Stamp("picture_as_pdf",Ink.error,Ink.errorBg,size=48);Column(Modifier.weight(1f)){Txt(name,16,weight=FontWeight.SemiBold);Caption("${name.substringAfterLast('.').uppercase()} • $size • Selected")};Caption("Ready",color=Ink.primary)};Gap(12);Progress(100);WrappingActions{Link("Change file","swap_horiz",onClick=::choose);Link("Remove","delete_outline",Ink.error){selected=false;name="";uri=""}}}
        }
        HorizontalDivider(color=Ink.border)
        Title("Material Details",18)
        Field(name,{name=it},"e.g. Chapter 1 Summary","Material Name *",max=60)
        Caption("Displayed to identify this file in Chapter ${c.number}.")
        Field(desc,{desc=it},"Add a short description (e.g. covered in Week 2, formulas on page 4)...","Description (Optional)",multiline=true)
        Caption("Brief note about lecture dates, key topics, or review points.")
        if(error.isNotEmpty())Txt(error,12,Ink.error)
        if (s.isIndexingMaterial || s.materialIndexingStatus != null) {
            StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Callout, padding = 10) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.isIndexingMaterial) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Ink.cyan, strokeWidth = 2.dp)
                    } else {
                        Glyph("check_circle", Ink.teal, 16)
                    }
                    Txt(s.materialIndexingStatus ?: "Processing document for study assistant...", 12, Ink.text)
                }
            }
        }
        StudyButton(if(editing==null)"Upload Material" else "Save Changes",icon=if(editing==null)"file_upload" else "check"){
            if(!selected||name.isBlank()||(editing==null&&uri.isBlank()))error="Choose a file and enter a material name."
            else if(editing!=null){
                val detail=if(uri==editing.uri)editing.detail else "$size • Added ${addedDate()}"
                if(s.updateMaterial(editing.id,name.trim(),desc.trim(),detail,uri,mime)){
                    if (uri.isNotBlank() && uri != editing.uri) {
                        runCatching { android.net.Uri.parse(uri) }.getOrNull()?.let { parsedUri ->
                            s.uploadMaterialDocument(c.id, editing.copy(uri=uri, name=name.trim()), parsedUri)
                        }
                    }
                    s.back()
                } else error="This material is no longer available."
            } else {
                if(s.subjects.any{c in it.chapters}){
                    val newMat = Material("m${System.currentTimeMillis()}",name.trim(),"$size • Added ${addedDate()}",uri,mime,desc.trim())
                    c.materials.add(newMat)
                    s.persist()
                    if (uri.isNotBlank()) {
                        runCatching { android.net.Uri.parse(uri) }.getOrNull()?.let { parsedUri ->
                            s.uploadMaterialDocument(c.id, newMat, parsedUri)
                        }
                    }
                    s.back()
                } else error="This chapter is no longer available."
            }
        }
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Link("Cancel",onClick=s::back)}
    }
}

@Preview(name = "Add Material", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun MaterialScreenPreview() = PreviewScreen("material")

