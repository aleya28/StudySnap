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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun ResultsScreen(s:DemoState) {
    var all by rememberSaveable{mutableStateOf(false)};val score=s.score
    val total = s.activeQuizQuestions.size.coerceAtLeast(1)
    val pct = score * 100 / total
    val history=s.chapter?.let { chapter -> s.quizAttempts.filter { it.chapterId==chapter.id }.take(5) }.orEmpty()
    val tierLabel = when {
        pct >= 90 -> "Mastery Tier 🏆"
        pct >= 70 -> "Strong Performance 🌟"
        pct >= 50 -> "Good Progress 📈"
        else -> "Review Recommended 📖"
    }
    val tierColor = when {
        pct >= 90 -> Ink.primary
        pct >= 70 -> Ink.teal
        pct >= 50 -> Ink.indigo
        else -> Ink.error
    }
    val tierBg = when {
        pct >= 90 -> Ink.container
        pct >= 70 -> Ink.teal.copy(alpha = 0.15f)
        pct >= 50 -> Ink.low
        else -> Ink.errorBg
    }
    val recTitle = if (pct >= 80) "Ready to Advance!" else if (pct >= 50) "Solid Foundation" else "Targeted Review Needed"
    val recDesc = if (pct >= 80) "Outstanding mastery! You have grasped the key concepts of this chapter with high accuracy." else if (pct >= 50) "You're making steady progress. Review the questions you missed to turn gaps into strengths." else "Take some time to read through the chapter summary and notes before retaking this quiz."

    StudyPage {
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Hero,ambient=StudyAmbient.wash){
            Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
                Stamp("school",Ink.primary,Ink.container,48)
                Gap(12)
                Caption("PRACTICE QUIZ RESULT",color=Ink.indigo)
                Gap(8)
                Pill(tierLabel, color = tierColor, bg = tierBg)
                Gap(10)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Txt("$score / $total",40,Ink.primary,FontWeight.Bold)
                    StudyText("$pct%",style=StudyType.metadata,color=tierColor)
                }
                Gap(4)
                Title("Quiz Completed!",22)
                Txt("Review your answers and performance breakdown below.",13,Ink.muted,align=androidx.compose.ui.text.style.TextAlign.Center)
                Gap(16)
                Progress(pct,height=8)
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf(Triple("Correct",score,Ink.teal),Triple("Incorrect",total-score,Ink.error),Triple("Questions",total,Ink.primary)).forEach{(label,n,color)->
                StudySurface(Modifier.weight(1f),role=StudySurfaceRole.Flat,padding=12){
                    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
                        Glyph(if(label=="Correct")"check_circle" else if(label=="Incorrect")"cancel" else "format_list_numbered",color)
                        Txt("$n",18,color,FontWeight.Bold)
                        Caption(label)
                    }
                }
            }
        }
        val missedQuestions = s.activeQuizQuestions.mapIndexedNotNull { index, question ->
            val userPick = s.answers.getOrElse(index) { -1 }
            if (userPick != question.correct) Triple(index + 1, question, userPick) else null
        }

        // Missed Questions & Explanations
        if (missedQuestions.isNotEmpty()) {
            Column {
                Section("Missed Questions & Explanations", "${missedQuestions.size} Questions Need Review")
                Caption("Review correct answers and concept explanations for missed questions.")
            }
            missedQuestions.forEach { (qNum, question, userPick) ->
                StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard, padding = 12) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Stamp("close", Ink.error, Ink.errorBg, 28)
                            Txt("Question $qNum", 14, Ink.text, FontWeight.Bold)
                        }
                        Txt(cleanAiText(question.prompt).replace("**", ""), 13, Ink.text, FontWeight.Medium)

                        val userAnsText = if (userPick in question.answers.indices) question.answers[userPick] else "No answer / Unanswered"
                        val correctAnsText = question.answers.getOrElse(question.correct) { "" }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Ink.errorBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Glyph("close", Ink.error, 16)
                            Txt("Your answer: $userAnsText", 12, Ink.error)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Ink.teal.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Glyph("check", Ink.teal, 16)
                            Txt("Correct answer: $correctAnsText", 12, Ink.teal, FontWeight.SemiBold)
                        }

                        if (question.explanation.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Ink.surface)
                                    .border(1.dp, Ink.border.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .padding(10.dp)
                            ) {
                                Txt("Explanation: ${question.explanation}", 12, Ink.muted)
                            }
                        }
                    }
                }
            }
        }

        // Topics for Review
        StudySurface(role = StudySurfaceRole.Callout) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Stamp("menu_book", bg = Ink.surface, size = 36)
                    Column(Modifier.weight(1f)) {
                        Caption("TOPICS FOR REVIEW")
                        Title(if (missedQuestions.isEmpty()) "All Concepts Mastered! 🎉" else "${missedQuestions.size} Concepts Need Review", 16)
                    }
                }
                if (missedQuestions.isNotEmpty()) {
                    missedQuestions.take(4).forEach { (qNum, question, _) ->
                        val summaryWord = question.prompt.split("?").firstOrNull().orEmpty().trim().take(75)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                            Txt("•", 13, Ink.primary)
                            Txt("Question $qNum: $summaryWord", 12, Ink.muted)
                        }
                    }
                    Gap(4)
                    Txt("Recommendation: Review the chapter notes and summary to solidify understanding before retaking the quiz.", 12, Ink.muted)
                } else {
                    Txt("Great job! You answered all questions correctly and are ready to advance to the next chapter.", 13, Ink.muted)
                }
            }
        }

        Column{
            Section("Review Answers",if(all)"$total of $total" else "${minOf(4,total)} of $total")
            Caption("Select a question to inspect details and explanations.")
        }
        StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Standard,padding=8){
            (0 until if(all)total else minOf(4,total)).forEach{i->
                val correct=s.answers[i]==s.activeQuizQuestions.getOrNull(i)?.correct
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.Transparent).clickable{s.quizIndex=i;s.reviewMode=true;s.go("quiz")}.padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Glyph(if(correct)"check" else "close",if(correct)Ink.teal else Ink.error,20)
                    Column(Modifier.weight(1f)){
                        Txt("Question ${i+1}",14,weight=FontWeight.SemiBold)
                        Txt(if(s.answers[i]<0)"Unanswered" else if(correct)"Correct" else "Incorrect",12,if(correct)Ink.teal else Ink.error)
                    }
                    Glyph("chevron_right",Ink.outline,18)
                }
                Gap(6)
            }
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
                Link(if(all)"Show Fewer Answers" else "View All Answers","arrow_forward"){all=!all}
            }
        }
        StudySurface(role=StudySurfaceRole.Callout){
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Stamp("lightbulb",bg=Ink.surface,size=36)
                Column(Modifier.weight(1f)){
                    Caption("STUDY RECOMMENDATION")
                    Title(recTitle,18)
                    Gap(4)
                    Txt(recDesc,13,Ink.muted)
                }
            }
        }
        if(history.isNotEmpty()) {
            Section("Quiz History","${history.size} ${if(history.size==1)"Attempt" else "Attempts"}")
            StudySurface(Modifier.fillMaxWidth(),role=StudySurfaceRole.Standard,padding=12) {
                history.forEachIndexed { index,attempt ->
                    if(index>0) HorizontalDivider(color=Ink.border.copy(alpha=.6f))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { s.reviewQuizAttempt(attempt) }.padding(vertical=10.dp, horizontal=6.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(12.dp)
                    ) {
                        Stamp("history",if(attempt.score*100/attempt.total>=70)Ink.teal else Ink.violet,Ink.high,36)
                        Column(Modifier.weight(1f)) {
                            StudyText("${attempt.score} / ${attempt.total}",style=StudyType.item)
                            StudyText(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(java.util.Date(attempt.completedAt)),style=StudyType.metadata,color=Ink.muted)
                        }
                        Pill("${attempt.score*100/attempt.total}%")
                        Glyph("chevron_right", Ink.outline, 18)
                    }
                }
            }
        }
        StudyButton("Retake Quiz",icon="replay"){s.startQuiz()}
        StudyButton("Open Chapter Notes",icon="description",role=StudyButtonRole.Secondary){if(s.ensureChapter())s.go("notes")}
        StudyButton("Back to Chapter",icon="arrow_back",role=StudyButtonRole.Secondary){s.showChapter()}
    }
}

@Preview(name = "Quiz Results", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ResultsScreenPreview() = PreviewScreen("results")
