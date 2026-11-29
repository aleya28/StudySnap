package com.studysnap.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.DemoState
import java.text.DateFormat
import java.util.Date

@Composable fun AssistantHistoryScreen(s: DemoState) {
    val conversations=s.chatHistory.conversations.sortedByDescending { it.updatedAt }
    val dateFormat=remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=20.dp,vertical=16.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Column {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){StudyIcon("schedule",size=24);StudyText("Conversations",style=StudyType.screen)}
            Gap(8)
            StudyText("${conversations.size} saved study chats",style=StudyType.metadata,color=Ink.muted)
        } }
        if(conversations.isEmpty()) item {
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                StudyText("No previous conversations yet.",color=Ink.muted)
                StudyButton("Start a New Chat",icon="add_comment",onClick=s::newChat)
            }
        }
        items(conversations,key={it.id}) { conversation ->
            var menu by remember { mutableStateOf(false) }
            var showRenameDialog by remember { mutableStateOf(false) }
            var renameTitle by remember(conversation.title) { mutableStateOf(conversation.title) }
            val current=conversation.id==s.chatHistory.activeId
            StudySurface(Modifier.fillMaxWidth().testTag("chat_${conversation.id}").semantics{selected=current},
                role=StudySurfaceRole.Interactive,color=if(current)Ink.container else Ink.surface,padding=16,onClick={s.openChat(conversation.id)}) {
                Row(verticalAlignment=Alignment.Top) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        StudyText(conversation.title,style=StudyType.item,maxLines=2)
                        // Keep the context snapshot readable even if its source is later deleted.
                        StudyText(listOf(conversation.context.subjectName,conversation.context.chapterName)
                            .filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "General study conversation" },
                            style=StudyType.metadata,color=Ink.muted,maxLines=2)
                        StudyText(conversation.messages.lastOrNull()?.text.orEmpty(),color=Ink.muted,maxLines=2)
                        StudyText(dateFormat.format(Date(conversation.updatedAt)),style=StudyType.metadata,color=Ink.muted)
                        if(current) StudyText("CURRENT CONVERSATION",style=StudyType.metadata,color=Ink.indigo)
                    }
                    Box {
                        IconTap("more_vert","Options for ${conversation.title}"){menu=true}
                        DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                            DropdownMenuItem(text={Txt("Rename",color=Ink.text)},leadingIcon={Glyph("edit",Ink.primary)},onClick={
                                menu=false
                                showRenameDialog=true
                            })
                            DropdownMenuItem(text={Txt("Delete",color=Ink.error)},leadingIcon={Glyph("delete",Ink.error)},onClick={
                                menu=false
                                s.confirm("Delete conversation?","Delete \"${conversation.title}\"? Only this conversation and its messages will be removed.",label="Delete",destructive=true) {
                                    s.deleteChat(conversation.id)
                                }
                            })
                        }
                    }
                }
            }
            if (showRenameDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showRenameDialog = false },
                    title = { Txt("Rename Conversation", 16, Ink.text, androidx.compose.ui.text.font.FontWeight.Bold) },
                    text = {
                        androidx.compose.material3.OutlinedTextField(
                            value = renameTitle,
                            onValueChange = { renameTitle = it },
                            label = { Txt("Conversation Title", 12, Ink.muted) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            if (renameTitle.isNotBlank()) {
                                s.renameChat(conversation.id, renameTitle.trim())
                            }
                            showRenameDialog = false
                        }) {
                            Txt("Save", color = Ink.primary, weight = androidx.compose.ui.text.font.FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = { showRenameDialog = false }) {
                            Txt("Cancel", color = Ink.muted)
                        }
                    }
                )
            }
            
        }
    }
}

@Preview(name="Chat History",group="StudySnap",widthDp=390,heightDp=844,showBackground=true)
@Composable private fun AssistantHistoryPreview() = PreviewScreen("chat_history")



