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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File
import android.graphics.Bitmap

@Composable fun ExportScreen(s:DemoState) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val preview=LocalInspectionMode.current
    var summary by rememberSaveable{mutableStateOf(true)};var points by rememberSaveable{mutableStateOf(false)};var notes by rememberSaveable{mutableStateOf(false)}
    val chapterPoints=s.chapter?.let { s.keyPoints(it) }.orEmpty()
    var name by rememberSaveable{mutableStateOf("Chapter ${s.chapter?.number?:1} Study Notes")}
    val options=PdfOptions(summary,points,notes,name)

    var file by remember { mutableStateOf<File?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isGeneratingPreview by remember { mutableStateOf(false) }

    LaunchedEffect(preview, options, s.chapter?.summary, s.chapter?.notes, chapterPoints) {
        if (preview) {
            file = null
            bitmap = null
            return@LaunchedEffect
        }
        isGeneratingPreview = true
        withContext(Dispatchers.IO) {
            val genFile = runCatching { makePdf(context, s, options) }.getOrNull()
            val rendered = genFile?.let { runCatching { renderPdf(it) }.getOrNull() }
            withContext(Dispatchers.Main) {
                file = genFile
                bitmap = rendered
                isGeneratingPreview = false
            }
        }
    }

    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->if(uri!=null)file?.let{currentFile->runCatching{context.contentResolver.openOutputStream(uri)?.use{out->currentFile.inputStream().use{it.copyTo(out)}}?:error("No output stream");s.message("PDF exported","$name.pdf has been saved to the location you selected.")}.onFailure{s.message("Export failed","Could not save the PDF. Please choose another location.")}}}
    StudyPage {
        Column{Title("Choose Content",18);Txt("Select items to include in the exported document",13,Ink.muted)}
        listOf(Triple("Chapter Summary","Overview and core chapter themes",summary),Triple("Key Points","Your saved chapter key points",points),Triple("My Notes","Personal annotations and remarks",notes)).forEachIndexed{i,(label,detail,checked)->
            StudySurface(Modifier.fillMaxWidth().semantics{toggleableState=if(checked)androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off;role=Role.Checkbox},role=StudySurfaceRole.Standard,color=if(checked)Ink.low else Ink.surface,padding=12,onClick={when(i){0->summary=!summary;1->points=!points;else->notes=!notes}}){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){StudyIcon(listOf("subject","format_list_bulleted","edit_note")[i],size=20);Column(Modifier.weight(1f)){Txt(label,14,weight=FontWeight.SemiBold);Txt(detail,12,Ink.muted)};CheckMark(checked)}}
        }
        Column { Caption("DOCUMENT WORKSPACE",color=Ink.indigo);Gap(4);Row(verticalAlignment=Alignment.CenterVertically){Title("PDF Preview",18,Modifier.weight(1f));StudyText("Live • Page 1",style=StudyType.metadata,color=Ink.muted)} }
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Callout,color=Ink.container,padding=16){
            if(preview) Column(Modifier.fillMaxWidth().aspectRatio(1/1.414f).background(Color.White).padding(20.dp)) {
                Txt("Chapter 1 Study Notes",16,Color(0xFF18213A),FontWeight.SemiBold);Gap(12);Txt("Subject 1 • Chapter 1",12,Color(0xFF55566F))
                Gap(20);Txt("Chapter Summary",14,Color(0xFF18213A),FontWeight.SemiBold);Gap(8)
                Txt("Sample Note: Review the core ideas and definitions in Chapter 1.",12,Color(0xFF18213A))
            }
            else if(isGeneratingPreview) {
                Box(Modifier.fillMaxWidth().aspectRatio(1/1.414f).background(Color.White), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Ink.indigo, strokeWidth = 2.dp, modifier = Modifier.size(32.dp))
                }
            }
            else if(bitmap!=null)Image(bitmap!!.asImageBitmap(),"Live PDF preview",Modifier.fillMaxWidth().aspectRatio(1/1.414f).shadow(4.dp,RectangleShape).background(Color.White))
            else Txt("Preview unavailable. Please try again.",color=Ink.error)
        }
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Flat) {Column(Modifier.fillMaxWidth()){Txt("File Name",12);Link(name,"edit"){s.edit("File Name",name){name=it}}};HorizontalDivider(color=Ink.container);Gap(12);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Txt("Paper Size",12);Pill("A4 (210 × 297 mm)")}}
        Pill("PDF • A4 • ${if(summary||points||notes)"Ready to export" else "Choose content"}",icon="verified")
        StudyButton("Save to Device (PDF)",icon="download",enabled=(summary||points||notes)&&file!=null){
            if (s.isPro) {
                save.launch("$name.pdf")
            } else {
                scope.launch {
                    val res = s.apiClient.trackPdfExport()
                    if (res.isSuccess) {
                        s.refreshSubscription()
                        save.launch("$name.pdf")
                    } else {
                        val ex = res.exceptionOrNull()
                        if (ex is QuotaExceededException) {
                            s.showLimitDialog("PDF Export", ex.userMessage)
                        } else {
                            save.launch("$name.pdf")
                        }
                    }
                }
            }
        }
        StudyButton("Open in PDF Viewer",icon="visibility",role=StudyButtonRole.Secondary,enabled=(summary||points||notes)&&file!=null){file?.let{openPdfInViewer(context,s,it)}}
        StudyButton("Share PDF",icon="share",role=StudyButtonRole.Secondary,enabled=(summary||points||notes)&&file!=null){
            if (s.isPro) {
                sharePdf(context,s,options)
            } else {
                scope.launch {
                    val res = s.apiClient.trackPdfExport()
                    if (res.isSuccess) {
                        s.refreshSubscription()
                        sharePdf(context,s,options)
                    } else {
                        val ex = res.exceptionOrNull()
                        if (ex is QuotaExceededException) {
                            s.showLimitDialog("PDF Export", ex.userMessage)
                        } else {
                            sharePdf(context,s,options)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Link("Cancel",onClick=s::back)}
    }
}

@Preview(name = "Export PDF", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ExportScreenPreview() = PreviewScreen("export")


