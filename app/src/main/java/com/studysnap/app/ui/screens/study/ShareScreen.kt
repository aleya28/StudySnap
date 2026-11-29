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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun ShareScreen(s:DemoState) {
    val context=LocalContext.current;var permission by rememberSaveable{mutableStateOf(0)};var query by rememberSaveable{mutableStateOf("")};var error by remember{mutableStateOf("")}
    val title="Chapter ${s.chapter?.number?:1} Study Notes"
    StudyPage {
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Hero){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){StudyIcon("description",size=32);Column(Modifier.weight(1f)){Pill("PDF sharing");Gap(4);Title(title,18);Txt(s.contextLabel,13,Ink.muted)}}}
        Column{Txt("Access Permission • Preview",14,weight=FontWeight.SemiBold);Txt("These choices do not restrict access to a shared PDF. Anyone receiving the file can copy or edit it.",13,Ink.muted)}
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("View Only" to "Can view and download notes","Can Edit" to "Can add notes and annotations").forEachIndexed{i,(a,b)->Panel(Modifier.fillMaxWidth().semantics{selected=permission==i;role=Role.RadioButton},border=if(permission==i)Ink.indigo else Ink.border,color=if(permission==i)Ink.low else Ink.surface,elevation=0.dp,padding=14,onClick={permission=i}){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){StudyIcon(if(i==0)"visibility" else "edit_note");Column(Modifier.weight(1f)){Txt(a,14,weight=FontWeight.SemiBold);Txt(b,13,Ink.muted)};CheckMark(permission==i,true)}}}
        }
        Section("Share with a Friend")
        Field(query,{query=it;error=""},"Friend's email address",icon="mail",email=true,error=error.ifBlank { null })
        Caption("Choose an email app to review and send the PDF. Recipient support depends on the app.")
        StudyButton("Share by Email",icon="send",role=StudyButtonRole.Secondary){
            val email=query.trim()
            if(!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches())error="Enter a valid email address."
            else sharePdf(context,s,recipient=email)
        }
        HorizontalDivider(color=Ink.border);Title("Share Link",14)
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Callout,padding=12){Row(verticalAlignment=Alignment.CenterVertically){Glyph("link",Ink.outline,18);Txt("Public web links disabled for privacy",11,modifier=Modifier.weight(1f).padding(horizontal=8.dp));Link("Privacy Info","security"){s.message("Private Document Security","Direct cloud links are disabled to safeguard your private study documents. To share learning materials, use Share by Email or Open Share Menu to export a standalone offline copy.")}}}
        Title("Share to Other Apps",14)
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Standard,onClick={sharePdf(context,s)}){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){Stamp("share");Column(Modifier.weight(1f)){Txt("Open Share Menu",14,weight=FontWeight.SemiBold);Txt("Send via messaging, email, or nearby share",13,Ink.muted)};Glyph("chevron_right",Ink.muted)}}
        Gap(12);StudyButton("Done",onClick=s::back)
    }
}

@Preview(name = "Share", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ShareScreenPreview() = PreviewScreen("share")


