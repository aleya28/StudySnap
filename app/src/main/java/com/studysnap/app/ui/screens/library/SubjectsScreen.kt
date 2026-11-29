package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.*

@Composable fun SubjectsScreen(s:DemoState) {
    var query by rememberSaveable {mutableStateOf("")};var reverse by rememberSaveable{mutableStateOf(false)}
    StudyPage {
        Row(verticalAlignment=Alignment.CenterVertically){
            StudyText("Subjects",Modifier.weight(1f),style=StudyType.screen)
            Link(if(reverse)"A–Z" else "Default",icon="swap_vert"){reverse=!reverse}
        }
        Field(query,{query=it},"Search subjects...",icon="search")
        val filtered=s.subjects.filter{it.name.contains(query,true)||it.code.contains(query,true)}.let{if(reverse)it.sortedBy{item->item.name} else it}
        filtered.forEach{sub->key(sub.id){SubjectCard(sub,s,{s.openSubject(sub)})}}
        if(filtered.isEmpty()) {
            StudyEmptyState(
                icon = if (s.subjects.isEmpty()) "auto_stories" else "search_off",
                title = if (s.subjects.isEmpty()) "Your Library is Fresh" else "No Subjects Found",
                description = if (s.subjects.isEmpty())
                    "Create your first subject to start organizing study chapters, lecture notes, and quizzes."
                else
                    "No subjects matched \"$query\". Check your spelling or clear your search query.",
                actionLabel = if (s.subjects.isEmpty()) "Add Subject" else "Clear Search",
                onAction = { if (s.subjects.isEmpty()) s.startSubjectCreate() else query = "" }
            )
        } else {
            StudyButton("Add New Subject",icon="add"){s.startSubjectCreate()}
        }
    }
}

@Preview(name = "My Subjects", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun SubjectsScreenPreview() = PreviewScreen("subjects")
