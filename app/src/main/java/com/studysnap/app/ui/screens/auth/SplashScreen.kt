package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studysnap.app.R
import com.studysnap.app.data.DemoState
import kotlinx.coroutines.delay

@Composable fun Splash(s:DemoState) {
    val preview = LocalInspectionMode.current
    val brandEntrance = rememberBrandEntrance(strong = true)
    val entrance = remember { Animatable(if(preview) 1f else 0f) }
    LaunchedEffect(Unit){
        if(!preview) {
            entrance.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            delay(1380)
            s.root(s.destinationAfterSplash())
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState()).heightIn(min=maxHeight).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween) {
        Spacer(Modifier.height(24.dp))
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.size(160.dp).background(Brush.radialGradient(listOf(Ink.iris.copy(alpha=.2f),Color.Transparent)),CircleShape),contentAlignment=Alignment.Center){Box(brandEntrance.icon()){Logo(88)}}
            Gap(8);Box(brandEntrance.wordmark()){StudyWordmark(34)};Gap(8);StudyText("ORGANIZE • LEARN • SHARE",style=StudyType.metadata,color=Ink.muted)
            Gap(24);StudyText("Your Campus Study Desk",color=Ink.muted)
        }
        Column(Modifier.graphicsLayer { alpha = entrance.value; translationY = (1f - entrance.value) * 12.dp.toPx() },horizontalAlignment=Alignment.CenterHorizontally) {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(Ink.indigo,Ink.violet,Ink.cyan).forEach{Box(Modifier.size(8.dp).background(it,CircleShape))}}
            Gap(24);Caption("v1.0 • For University Students",color=Ink.muted);Gap(4);Caption("Opening your study workspace")
        }
    }
    }
}

@Preview(name = "Splash", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun SplashScreenPreview() = PreviewScreen("splash")



