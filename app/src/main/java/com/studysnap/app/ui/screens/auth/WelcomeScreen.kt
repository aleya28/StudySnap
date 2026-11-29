package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.activity.compose.BackHandler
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

@Composable fun Welcome(s:DemoState) {
    StudyPage {
        Brand()
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){StudyIcon("auto_awesome",Ink.violet,20)}
        Box(Modifier.fillMaxWidth().background(Brush.radialGradient(listOf(Ink.iris.copy(alpha=.09f),Color.Transparent))),contentAlignment=Alignment.Center) {
            Image(painterResource(R.drawable.organized_notes),"Organized subjects and study notes",
                Modifier.widthIn(max=310.dp).fillMaxWidth().aspectRatio(1f))
        }
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
            StudyText("Your Study Life, Organized.",style=StudyType.hero.copy(textAlign=TextAlign.Center))
            Gap(8);Txt("Keep your subjects, notes and files together.",14,Ink.muted,align=TextAlign.Center)
        }
        StudyButton("Get Started",icon="arrow_forward"){s.go("signup")}
        StudyButton("Log In",role=StudyButtonRole.Outlined){s.go("login")}
        Txt("Made for university and college students",11,Ink.muted,modifier=Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom=StudySpacing.md),align=TextAlign.Center)
    }
}

@Preview(name = "Welcome", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun WelcomeScreenPreview() = PreviewScreen("welcome")


