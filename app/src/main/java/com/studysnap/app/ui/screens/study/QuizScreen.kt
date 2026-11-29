package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun QuizScreen(s:DemoState) {
    var grid by rememberSaveable{mutableStateOf(false)};val q=s.quizIndex;val n=s.activeQuizQuestions.size.coerceAtLeast(1);val question=s.activeQuizQuestions.getOrNull(q) ?: return
    Column(Modifier.fillMaxSize()) {
        StudyPage(Modifier.weight(1f)) {
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    StudyText("Question ${q+1} of $n",Modifier.weight(1f),style=StudyType.label)
                    StudyText("${n-1-q} left",style=StudyType.metadata,color=Ink.muted)
                }
                Progress((q+1)*100/n,height=6)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Pill(
                        text = if (s.quizSourceType == "RAG_DOCUMENT") "FROM YOUR PDF" else "OFFLINE QUIZ",
                        color = if (s.quizSourceType == "RAG_DOCUMENT") Ink.teal else Ink.muted,
                        bg = if (s.quizSourceType == "RAG_DOCUMENT") Ink.teal.copy(alpha = 0.12f) else Ink.low
                    )
                    Spacer(Modifier.weight(1f))
                    IconTap("grid_view","Question map",Ink.primary,44){grid=!grid}
                    IconTap("bookmark",if(s.flags[q])"Remove flag" else "Flag for review",if(s.flags[q])Ink.teal else Ink.primary,44){s.flags[q]=!s.flags[q]}
                }
            }
            if(grid)StudySurface(role=StudySurfaceRole.Callout){Title("Question Map",16);Caption("${s.answers.count{it>=0}} of $n Answered");Gap(8);(0 until n).toList().chunked(5).forEach{row->WrappingActions{row.forEach{i->Box(Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp).clip(RoundedCornerShape(8.dp)).background(if(s.answers[i]>=0)Ink.actionFill else Ink.surface).clickable{s.quizIndex=i;grid=false}.semantics{contentDescription="Question ${i+1}, ${if(s.answers[i]>=0)"answered" else "unanswered"}${if(s.flags[i])", flagged" else ""}";selected=i==q;role=Role.Button}.testTag("question_$i"),contentAlignment=Alignment.Center){Txt("${i+1}${if(s.flags[i])" •" else ""}",14,if(s.answers[i]>=0)Ink.onAction else Ink.primary)}}};Gap(8)}}
            StudyText(cleanAiText(question.prompt).replace("**",""),style=StudyType.section)
            question.answers.forEachIndexed{i,answer->
                val isSelected = s.answers[q] == i
                val isCorrect = question.correct == i
                val panelBorder = when {
                    s.reviewMode && isCorrect -> Ink.teal
                    s.reviewMode && isSelected && !isCorrect -> Ink.error
                    isSelected -> Ink.iris
                    else -> Ink.border
                }
                val panelColor = when {
                    s.reviewMode && isCorrect -> Ink.teal.copy(alpha = 0.12f)
                    s.reviewMode && isSelected && !isCorrect -> Ink.errorBg
                    isSelected -> Ink.iris.copy(alpha = 0.14f)
                    else -> Ink.surface
                }
                val stampBg = when {
                    s.reviewMode && isCorrect -> Ink.teal
                    s.reviewMode && isSelected && !isCorrect -> Ink.error
                    isSelected -> Ink.actionFill
                    else -> Ink.high
                }
                Panel(
                    Modifier.fillMaxWidth().semantics{selected=isSelected;role=Role.RadioButton}.testTag("answer_$i"),
                    color=panelColor,
                    radius=18,
                    elevation=if(isSelected) 6.dp else 0.dp,
                    border=panelBorder,
                    onClick={if(!s.reviewMode)s.answers[q]=i}
                ) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                        Box(Modifier.size(32.dp).background(if(isSelected && !s.reviewMode) Ink.gradient else SolidColor(stampBg),CircleShape),contentAlignment=Alignment.Center){
                            if(s.reviewMode && isCorrect) Glyph("check",Ink.onAction,18)
                            else if(s.reviewMode && isSelected && !isCorrect) Glyph("close",Ink.onAction,18)
                            else if(isSelected) Glyph("check",Ink.onAction,18)
                            else Txt(('A'+i).toString(),12,Ink.indigo,FontWeight.SemiBold)
                        }
                        Txt(cleanAiText(answer).replace("**",""),15,weight=if(isSelected)FontWeight.SemiBold else FontWeight.Normal,modifier=Modifier.weight(1f))
                    }
                }
            }
            if(s.reviewMode)StudySurface(role=StudySurfaceRole.Callout){Title(if(s.answers[q]==question.correct)"Correct" else "Correct answer: ${'A'+question.correct}",16);Gap(8);Txt(question.explanation)}
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Link("View Questions (${s.answers.count{it>=0}} of $n answered)","format_list_bulleted"){grid=!grid}}
        }
        Row(Modifier.background(Ink.bg).padding(horizontal=16.dp,vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            StudyButton("Previous",Modifier.weight(1f),"arrow_back",role=StudyButtonRole.Secondary,enabled=q>0){s.quizIndex--}
            StudyButton(if(q==n-1)if(s.reviewMode)"Back to Results" else "Finish Quiz" else "Next Question",Modifier.weight(1.6f),"arrow_forward"){
                if(q<n-1)s.quizIndex++ else if(s.reviewMode)s.back() else {
                    val remaining=s.answers.count{it<0}
                    if(remaining>0)s.confirm("Finish quiz?","$remaining questions are unanswered and will count as incorrect."){s.finishQuiz()} else s.finishQuiz()
                }
            }
        }
    }
}

@Preview(name = "Practice Quiz", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun QuizScreenPreview() = PreviewScreen("quiz")
