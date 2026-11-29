package com.studysnap.app.ui

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studysnap.app.data.*
import com.studysnap.app.ui.*
import com.studysnap.app.ui.components.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NotesScreen(s: DemoState) {
    val c = s.chapter ?: return
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val scope = rememberCoroutineScope()

    // Mode: 0 = Reading Mode, 1 = Editing Mode
    var isEditing by rememberSaveable { mutableStateOf(!c.hasNotes) }

    // Editor text state & title
    var noteTitle by remember(c.id) { mutableStateOf(c.noteTitle.ifBlank { "Chapter ${c.number} Notes" }) }
    var textValue by remember(c.id) { mutableStateOf(TextFieldValue(c.notes)) }

    // Undo / Redo stacks
    val undoStack = remember { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember { mutableStateListOf<TextFieldValue>() }

    // Dialog states
    var showAiGenerateDialog by remember { mutableStateOf(false) }
    var showAiImproveDialog by remember { mutableStateOf(false) }
    var showVersionHistorySheet by remember { mutableStateOf(false) }
    var previewVersion by remember { mutableStateOf<NoteVersion?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    // Load versions on chapter change
    LaunchedEffect(c.id) {
        s.loadNoteVersions(c)
        noteTitle = c.noteTitle.ifBlank { "Chapter ${c.number} Notes" }
        textValue = TextFieldValue(c.notes)
        undoStack.clear()
        redoStack.clear()
    }

    // Auto-save on exit or disposal
    DisposableEffect(c.id) {
        onDispose {
            if (textValue.text != c.notes || noteTitle != c.noteTitle) {
                s.performSaveNote(c, textValue.text, noteTitle)
            }
        }
    }

    // TextToSpeech Engine
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var audioReady by remember { mutableStateOf(false) }
    var audio by remember { mutableStateOf(false) }
    var activeUtterance by remember { mutableStateOf("") }

    DisposableEffect(context, preview) {
        var active = true
        if (!preview) {
            val tts = TextToSpeech(context) { status ->
                scope.launch { if (active) audioReady = (status == TextToSpeech.SUCCESS) }
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    scope.launch { if (active && utteranceId == activeUtterance) audio = false }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    scope.launch {
                        if (active && utteranceId == activeUtterance) {
                            audio = false
                            s.message("Audio unavailable", "Unable to read these notes. Check device text-to-speech settings.")
                        }
                    }
                }
            })
            engine = tts
        }
        onDispose {
            active = false
            engine?.stop()
            engine?.shutdown()
            engine = null
            audio = false
        }
    }

    fun toggleAudio() {
        if (audio) {
            engine?.stop()
            audio = false
            activeUtterance = ""
            return
        }
        val content = listOf(noteTitle, c.notes).filter { it.isNotBlank() }.joinToString("\n\n")
        if (content.isBlank()) {
            s.message("No notes to read", "Add notes or a chapter summary first.")
            return
        }
        val tts = engine
        if (!audioReady || tts == null) {
            s.message("Audio unavailable", "Text-to-speech is not ready on this device.")
            return
        }
        val chunks = content.chunked(3000)
        val prefix = java.util.UUID.randomUUID().toString()
        activeUtterance = "$prefix-${chunks.lastIndex}"
        audio = true
        chunks.forEachIndexed { i, chunk ->
            if (tts.speak(chunk, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$prefix-$i") == TextToSpeech.ERROR) {
                tts.stop()
                audio = false
                activeUtterance = ""
            }
        }
    }

    // Push state to Undo Stack
    fun onTextEdited(newValue: TextFieldValue) {
        if (newValue.text != textValue.text) {
            undoStack.add(textValue)
            if (undoStack.size > 50) undoStack.removeAt(0)
            redoStack.clear()
            s.scheduleAutoSave(c, newValue.text, noteTitle)
        }
        textValue = newValue
    }

    fun performUndo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(textValue)
            val previous = undoStack.removeAt(undoStack.lastIndex)
            textValue = previous
            s.scheduleAutoSave(c, previous.text, noteTitle)
        }
    }

    fun performRedo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(textValue)
            val next = redoStack.removeAt(redoStack.lastIndex)
            textValue = next
            s.scheduleAutoSave(c, next.text, noteTitle)
        }
    }

    val points = s.keyPoints(c)
    fun editSummary() { s.edit("Edit Chapter Summary", c.summary) { c.summary = it; s.persist() } }
    fun editPoints() { s.edit("Edit Key Points", points.joinToString("\n")) { s.saveKeyPoints(c, it) } }

    Column(Modifier.fillMaxSize()) {
        StudyPage(Modifier.weight(1f)) {
            // Header Bar
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Caption("Chapter ${c.number}")
                    Txt(if (s.noteTab == 0) "Smart Notes 2.0" else if (s.noteTab == 1) "Chapter Summary" else "Key Points", 16, Ink.indigo, FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Auto-Save Status Badge (When on Notes tab)
                    if (s.noteTab == 0) {
                        val saveTone = when (s.noteSaveStatus) {
                            "Saved" -> Ink.teal
                            "Saving..." -> Color(0xFFFBBF24)
                            else -> Ink.error
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = saveTone.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(saveTone)
                                )
                                Text(
                                    s.noteSaveStatus,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = saveTone
                                )
                            }
                        }

                        // Version History Button
                        IconButton(
                            onClick = {
                                s.loadNoteVersions(c)
                                showVersionHistorySheet = true
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            StudyIcon("history", color = Ink.primary, size = 20)
                        }

                        // Search Toggle
                        IconButton(
                            onClick = { isSearching = !isSearching },
                            modifier = Modifier.size(36.dp)
                        ) {
                            StudyIcon("search", color = if (isSearching) Ink.indigo else Ink.primary, size = 20)
                        }
                        // Read/Edit toggle lives in the bottom action bar
                    }
                }
            }

            // Search Bar (if active)
            AnimatedVisibility(visible = isSearching) {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search notes across library...", fontSize = 13.sp) },
                        leadingIcon = { StudyIcon("search", color = Ink.muted, size = 18) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    StudyIcon("close", color = Ink.muted, size = 16)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Search results dropdown
                    if (searchQuery.length >= 2) {
                        val matchingChapters = remember(searchQuery, s.subjects) {
                            s.subjects.flatMap { sub ->
                                sub.chapters.filter { ch ->
                                    ch.notes.contains(searchQuery, ignoreCase = true) ||
                                    ch.summary.contains(searchQuery, ignoreCase = true) ||
                                    ch.name.contains(searchQuery, ignoreCase = true) ||
                                    s.keyPoints(ch).any { it.contains(searchQuery, ignoreCase = true) }
                                }.map { sub to it }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Ink.surface,
                            border = BorderStroke(1.dp, Ink.border),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            if (matchingChapters.isEmpty()) {
                                Box(Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                                    Text("No matching notes found for '$searchQuery'", fontSize = 12.sp, color = Ink.muted)
                                }
                            } else {
                                Column(Modifier.padding(8.dp)) {
                                    matchingChapters.take(5).forEach { (sub, ch) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    s.subjectId = sub.id
                                                    s.chapterId = ch.id
                                                    isSearching = false
                                                    searchQuery = ""
                                                }
                                                .padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            StudyIcon("description", color = Ink.indigo, size = 18)
                                            Column(Modifier.weight(1f)) {
                                                Text("${sub.name} • ${ch.title}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                val snippet = ch.notes.lines().find { it.contains(searchQuery, ignoreCase = true) }
                                                    ?: ch.summary.lines().find { it.contains(searchQuery, ignoreCase = true) }
                                                    ?: "Matches chapter content"
                                                Text(snippet.take(80), fontSize = 11.sp, color = Ink.muted, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3 Navigation Tabs: Notes | Summary | Key Points
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Ink.low, RoundedCornerShape(18.dp))
                    .padding(4.dp)
            ) {
                listOf("My Notes", "Summary", "Key Points").forEachIndexed { i, title ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (s.noteTab == i) Ink.actionFill else Color.Transparent)
                            .clickable {
                                if (s.noteTab == 0 && isEditing) {
                                    s.performSaveNote(c, textValue.text, noteTitle)
                                }
                                s.noteTab = i
                            }
                            .semantics { selected = (s.noteTab == i); role = Role.Tab }
                            .heightIn(min = 44.dp)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Txt(title, 12, if (s.noteTab == i) Ink.onAction else Ink.muted, FontWeight.SemiBold)
                    }
                }
            }

            // Audio Player Bar
            StudySurface(role = StudySurfaceRole.Callout, padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudyIcon("headphones")
                    Column(Modifier.weight(1f)) {
                        Caption("LISTEN TO STUDY NOTES", color = Ink.primary)
                        Txt("Read note and summary aloud", 12, weight = FontWeight.SemiBold)
                        Caption(if (audio) "Reading aloud..." else "Uses device text-to-speech")
                    }
                    IconTap(if (audio) "pause" else "play_arrow", if (audio) "Stop reading" else "Read notes aloud") {
                        toggleAudio()
                    }
                }
            }

            // TAB 0: SMART NOTES 2.0 (RICH TEXT)
            if (s.noteTab == 0) {
                if (isEditing) {
                    // EDITING MODE
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Ink.surface, RoundedCornerShape(16.dp))
                            .border(1.dp, Ink.border, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        // Editable Note Title
                        OutlinedTextField(
                            value = noteTitle,
                            onValueChange = {
                                noteTitle = it
                                c.noteTitle = it
                                s.scheduleAutoSave(c, textValue.text, it)
                            },
                            label = { Text("Note Title", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(8.dp))

                        // Formatting Toolbar
                        RichNoteToolbar(
                            value = textValue,
                            onValueChange = ::onTextEdited,
                            canUndo = undoStack.isNotEmpty(),
                            canRedo = redoStack.isNotEmpty(),
                            onUndo = ::performUndo,
                            onRedo = ::performRedo,
                            onImproveAi = { showAiImproveDialog = true }
                        )

                        Spacer(Modifier.height(8.dp))

                        // Multi-line Markdown Editor Field
                        OutlinedTextField(
                            value = textValue,
                            onValueChange = ::onTextEdited,
                            placeholder = {
                                Text(
                                    "Write study notes in Markdown...\n\n# Headings\n**Bold text**\n<u>Underline</u>\n<mark>Highlight</mark>\n- [ ] Checklists\n- Bullet points",
                                    fontSize = 13.sp,
                                    color = Ink.muted
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 320.dp, max = 550.dp)
                                .imePadding(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Ink.indigo,
                                unfocusedBorderColor = Ink.border
                            )
                        )

                        Spacer(Modifier.height(10.dp))

                        // Done Editing Action
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${textValue.text.split(Regex("\\s+")).filter { it.isNotBlank() }.size} words • ${textValue.text.length} chars",
                                fontSize = 11.sp,
                                color = Ink.muted
                            )

                            StudyButton("Done (View)", icon = "check", role = StudyButtonRole.Primary) {
                                s.performSaveNote(c, textValue.text, noteTitle)
                                isEditing = false
                            }
                        }
                    }
                } else {
                    // READING MODE
                    StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Reading) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                StudyText("STUDY NOTE", style = StudyType.metadata, color = Ink.indigo)
                                Gap(4)
                                StudyText(
                                    if (noteTitle.isNotBlank()) noteTitle else "Chapter ${c.number} Notes",
                                    style = StudyType.section
                                )
                                val lastEditedFormatted = remember(c.noteUpdatedAt, c.lastStudiedAt) {
                                    val ts = if (c.noteUpdatedAt > 0) c.noteUpdatedAt else c.lastStudiedAt
                                    if (ts > 0) {
                                        val df = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
                                        "Last edited: " + df.format(Date(ts))
                                    } else "Not edited yet"
                                }
                                Text(lastEditedFormatted, fontSize = 11.sp, color = Ink.muted)
                            }

                            // Quick AI Actions Button
                            IconButton(onClick = { showAiImproveDialog = true }) {
                                StudyIcon("auto_awesome", color = Ink.indigo, size = 20)
                            }
                        }

                        Gap(16)

                        if (textValue.text.isNotBlank()) {
                            // Interactive Markdown Viewer with interactive checklists
                            InteractiveNoteViewer(
                                content = textValue.text,
                                onContentChanged = { updatedText ->
                                    textValue = TextFieldValue(updatedText)
                                    s.performSaveNote(c, updatedText, noteTitle)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // Empty State
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.Start
                            ) {
                                StudyText("No notes written yet.", color = Ink.muted)
                                Gap(8)
                                Caption("Create custom revision notes with bold headings, checklists, and highlights, or generate structured notes with StudySnap AI.")
                                Gap(16)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StudyButton("Write Notes", icon = "edit_note") { isEditing = true }
                                    StudyButton("Generate with AI", icon = "auto_awesome", role = StudyButtonRole.Secondary) {
                                        showAiGenerateDialog = true
                                    }
                                }
                            }
                        }

                        Gap(16)

                        // Secondary actions inside reading surface
                        WrappingActions {
                            Link("Edit Note", "edit") { isEditing = true }
                            Link("AI Generate Notes", "auto_awesome", color = Ink.cyan) { showAiGenerateDialog = true }
                            Link("Version History", "history") {
                                s.loadNoteVersions(c)
                                showVersionHistorySheet = true
                            }
                            if (textValue.text.isNotBlank()) {
                                Link("Delete Note", "delete_outline", color = Ink.error) {
                                    s.confirm("Delete Note?", "Are you sure you want to delete your personal note for this chapter? A recovery backup will be archived in Version History.", label = "Delete", destructive = true) {
                                        s.deletePersonalNote(c)
                                        textValue = TextFieldValue("")
                                        noteTitle = ""
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // TAB 1: SUMMARY
            if (s.noteTab == 1) {
                StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Reading) {
                    StudyText("Chapter Summary", style = StudyType.section)
                    WrappingActions {
                        Link("Edit Summary", "edit", onClick = ::editSummary)
                        Link("AI Generate Summary", "auto_awesome", color = Ink.cyan) {
                            s.generateChapterSummaryWithBackend(c)
                        }
                    }
                    Gap(16)
                    if (c.summary.isBlank()) StudyText(
                        "No chapter summary yet. Select Edit Summary or AI Generate Summary to add one.",
                        style = StudyType.reading, color = Ink.muted
                    ) else AssistantResponse(c.summary)
                }
            }

            // TAB 2: KEY POINTS
            if (s.noteTab == 2) {
                StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Reading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StudyText("Key Points", Modifier.weight(1f), style = StudyType.section)
                        StudyText("${points.size} Items", style = StudyType.metadata, color = Ink.muted)
                    }
                    Gap(8)
                    WrappingActions {
                        Link(if (points.isEmpty()) "Add Key Points" else "Edit Key Points", "edit", onClick = ::editPoints)
                        Link("AI Extract Key Points", "auto_awesome", color = Ink.cyan) {
                            s.generateKeyPointsWithBackend(c)
                        }
                        if (points.isNotEmpty()) {
                            Link("Delete Key Points", "delete_outline", Ink.error) {
                                s.confirm("Delete Key Points?", "Delete all key points for this chapter?", label = "Delete", destructive = true) {
                                    s.saveKeyPoints(c, "")
                                }
                            }
                        }
                    }
                    Gap(8)
                    if (points.isEmpty()) Caption("Add one point per line to start your revision list.")
                    points.forEach { point ->
                        key(point) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Glyph("check_circle", Ink.indigo, 18)
                                StudyText(cleanAiText(point).replace("**", ""), Modifier.weight(1f), style = StudyType.reading)
                            }
                            HorizontalDivider(color = Ink.border.copy(alpha = .5f))
                        }
                    }
                }
            }

            Caption("Chapter ${c.number} • ${c.notes.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0} note words")
        }

        // Bottom Action Bar
        Row(
            Modifier.fillMaxWidth().background(Ink.surface).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudyButton(
                if (isEditing) "Done" else if (c.hasNotes) "Edit" else "Create",
                Modifier.weight(1f),
                if (isEditing) "check" else "edit_note"
            ) {
                if (isEditing) s.performSaveNote(c, textValue.text, noteTitle)
                isEditing = !isEditing
            }
            StudyButton("AI Notes", Modifier.weight(1f), "auto_awesome", role = StudyButtonRole.Secondary) {
                showAiGenerateDialog = true
            }
            StudyIconButton("share", "Share notes", Ink.indigo) { s.go("share") }
            StudyIconButton("picture_as_pdf", "Export PDF", Ink.indigo) { s.go("export") }
        }
    }

    // =========================================================================
    // MODAL: AI NOTES GENERATOR
    // =========================================================================
    if (showAiGenerateDialog) {
        var selectedSourceMode by remember { mutableStateOf(if (c.materials.isNotEmpty()) 0 else 2) } // 0: specific doc, 1: all docs, 2: topic
        var selectedMaterialId by remember { mutableStateOf(c.materials.firstOrNull()?.id.orEmpty()) }
        var topicPrompt by remember { mutableStateOf("") }
        var generatedResult by remember { mutableStateOf<GeneratedNotesDto?>(null) }
        var isGenerating by remember { mutableStateOf(false) }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!isGenerating) showAiGenerateDialog = false },
            containerColor = Ink.reading,
            title = { Title(if (generatedResult == null) "Generate Notes with AI" else "Preview Generated Notes") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (generatedResult == null) {
                        Text(
                            "StudySnap AI will synthesize comprehensive, structured study notes with clear definitions, concepts, and revision summaries.",
                            fontSize = 13.sp,
                            color = Ink.muted
                        )
                        Spacer(Modifier.height(14.dp))

                        Text("Select Source:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink.primary)
                        Spacer(Modifier.height(6.dp))

                        // Source Options
                        if (c.materials.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().clickable { selectedSourceMode = 0 }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(selected = selectedSourceMode == 0, onClick = { selectedSourceMode = 0 })
                                Column {
                                    Text("Specific Uploaded Document", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text("Ground notes exclusively in one document", fontSize = 11.sp, color = Ink.muted)
                                }
                            }

                            if (selectedSourceMode == 0) {
                                Column(Modifier.fillMaxWidth().padding(start = 28.dp, bottom = 8.dp)) {
                                    c.materials.forEach { m ->
                                        Row(
                                            Modifier.fillMaxWidth().clickable { selectedMaterialId = m.id }.padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            RadioButton(selected = selectedMaterialId == m.id, onClick = { selectedMaterialId = m.id })
                                            Text(m.name, fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }

                            Row(
                                Modifier.fillMaxWidth().clickable { selectedSourceMode = 1 }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(selected = selectedSourceMode == 1, onClick = { selectedSourceMode = 1 })
                                Column {
                                    Text("All Chapter Materials", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text("Cross-synthesize all ${c.materials.size} documents", fontSize = 11.sp, color = Ink.muted)
                                }
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth().clickable { selectedSourceMode = 2 }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(selected = selectedSourceMode == 2, onClick = { selectedSourceMode = 2 })
                            Column {
                                Text("Chapter Topic / Custom Prompt", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text("General academic AI knowledge synthesis", fontSize = 11.sp, color = Ink.muted)
                            }
                        }

                        if (selectedSourceMode == 2) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = topicPrompt,
                                onValueChange = { topicPrompt = it },
                                placeholder = { Text("e.g. Newton's Laws, Binary Trees, Microeconomics", fontSize = 12.sp) },
                                label = { Text("Topic name or prompt", fontSize = 11.sp) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (errorMsg != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(errorMsg!!, fontSize = 12.sp, color = Ink.error)
                        }

                        if (isGenerating) {
                            Spacer(Modifier.height(14.dp))
                            Row(
                                Modifier.fillMaxWidth().padding(8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Ink.indigo)
                                Spacer(Modifier.width(10.dp))
                                Text("Writing notes with StudySnap AI...", fontSize = 12.sp, color = Ink.indigo)
                            }
                        }
                    } else {
                        // RESULT PREVIEW
                        val result = generatedResult!!
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (result.isDocumentGrounded) Color(0xFFDCFCE7) else Color(0xFFFEF3C7),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StudyIcon(if (result.isDocumentGrounded) "verified" else "info", color = if (result.isDocumentGrounded) Color(0xFF16A34A) else Color(0xFFD97706), size = 16)
                                Text(
                                    if (result.isDocumentGrounded) "Document Grounded: ${result.sourcesUsed.joinToString(", ")}" else "General AI Knowledge (no documents)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (result.isDocumentGrounded) Color(0xFF166534) else Color(0xFF92400E)
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(result.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink.primary)
                        Spacer(Modifier.height(8.dp))
                        InteractiveNoteViewer(content = result.content, onContentChanged = {}, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                if (generatedResult == null) {
                    TextButton(
                        onClick = {
                            isGenerating = true
                            errorMsg = null
                            val matId = if (selectedSourceMode == 0) selectedMaterialId else null
                            val topic = if (selectedSourceMode == 2) topicPrompt.ifBlank { c.name.ifBlank { "Chapter ${c.number}" } } else null

                            s.generateNotesWithBackend(
                                c = c,
                                materialId = matId,
                                topic = topic,
                                onSuccess = { dto ->
                                    isGenerating = false
                                    generatedResult = dto
                                },
                                onError = { err ->
                                    isGenerating = false
                                    errorMsg = err
                                }
                            )
                        },
                        enabled = !isGenerating
                    ) {
                        Text("Generate", color = Ink.indigo, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            val res = generatedResult!!
                            s.saveNoteSnapshot(c, "Backup before AI Note replacement")
                            noteTitle = res.title
                            textValue = TextFieldValue(res.content)
                            s.performSaveNote(c, res.content, res.title)
                            showAiGenerateDialog = false
                            isEditing = false
                        }) {
                            Text("Replace Note", color = Ink.indigo, fontWeight = FontWeight.Bold)
                        }

                        if (textValue.text.isNotBlank()) {
                            TextButton(onClick = {
                                val res = generatedResult!!
                                s.saveNoteSnapshot(c, "Backup before AI Note append")
                                val appended = textValue.text + "\n\n---\n\n" + res.content
                                textValue = TextFieldValue(appended)
                                s.performSaveNote(c, appended, noteTitle)
                                showAiGenerateDialog = false
                                isEditing = false
                            }) {
                                Text("Append", color = Ink.cyan, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showAiGenerateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // =========================================================================
    // MODAL: IMPROVE WITH AI
    // =========================================================================
    if (showAiImproveDialog) {
        val selectedText = if (textValue.selection.start != textValue.selection.end) {
            textValue.text.substring(textValue.selection.start, textValue.selection.end)
        } else ""
        val targetText = selectedText.ifBlank { textValue.text }
        var selectedAction by remember { mutableStateOf("clarity") }
        var improvedResult by remember { mutableStateOf<ImprovedNoteDto?>(null) }
        var isImproving by remember { mutableStateOf(false) }
        var improveError by remember { mutableStateOf<String?>(null) }

        val actions = listOf(
            "clarity" to "Improve Clarity",
            "grammar" to "Fix Grammar & Spelling",
            "simplify" to "Simplify Explanation",
            "expand" to "Expand Details",
            "summarize" to "Summarize",
            "bullet_points" to "Convert to Bullet Points",
            "examples" to "Add Concrete Examples"
        )

        AlertDialog(
            onDismissRequest = { if (!isImproving) showAiImproveDialog = false },
            containerColor = Ink.reading,
            title = { Title(if (improvedResult == null) "Improve with AI" else "Preview Improvement") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (improvedResult == null) {
                        Text(
                            if (selectedText.isNotBlank()) "Improving selected text (${selectedText.split(Regex("\\s+")).size} words):" else "Improving full note content:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink.indigo
                        )
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Ink.low,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        ) {
                            Text(
                                targetText.take(150) + if (targetText.length > 150) "..." else "",
                                fontSize = 11.sp,
                                color = Ink.muted,
                                modifier = Modifier.padding(8.dp)
                            )
                        }

                        Text("Select AI Action:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink.primary)
                        Spacer(Modifier.height(6.dp))

                        actions.forEach { (key, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectedAction = key }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(selected = selectedAction == key, onClick = { selectedAction = key })
                                Text(label, fontSize = 13.sp)
                            }
                        }

                        if (improveError != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(improveError!!, fontSize = 12.sp, color = Ink.error)
                        }

                        if (isImproving) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.fillMaxWidth().padding(8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Ink.indigo)
                                Spacer(Modifier.width(8.dp))
                                Text("Refining text with StudySnap AI...", fontSize = 12.sp, color = Ink.indigo)
                            }
                        }
                    } else {
                        // PREVIEW IMPROVEMENT
                        val res = improvedResult!!
                        Text("AI Enhanced Result:", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink.indigo)
                        Spacer(Modifier.height(6.dp))
                        InteractiveNoteViewer(content = res.improvedText, onContentChanged = {}, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                if (improvedResult == null) {
                    TextButton(
                        onClick = {
                            isImproving = true
                            improveError = null
                            s.improveNoteWithBackend(
                                text = targetText,
                                action = selectedAction,
                                onSuccess = { dto ->
                                    isImproving = false
                                    improvedResult = dto
                                },
                                onError = { err ->
                                    isImproving = false
                                    improveError = err
                                }
                            )
                        },
                        enabled = !isImproving && targetText.isNotBlank()
                    ) {
                        Text("Improve Text", color = Ink.indigo, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            val res = improvedResult!!
                            s.saveNoteSnapshot(c, "Backup before AI Improvement")
                            if (selectedText.isNotBlank()) {
                                val current = textValue.text
                                val start = textValue.selection.start
                                val end = textValue.selection.end
                                val newFull = current.substring(0, start) + res.improvedText + current.substring(end)
                                textValue = TextFieldValue(newFull, selection = TextRange(start + res.improvedText.length))
                                s.performSaveNote(c, newFull, noteTitle)
                            } else {
                                textValue = TextFieldValue(res.improvedText)
                                s.performSaveNote(c, res.improvedText, noteTitle)
                            }
                            showAiImproveDialog = false
                        }) {
                            Text(if (selectedText.isNotBlank()) "Replace Selection" else "Replace Note", color = Ink.indigo, fontWeight = FontWeight.Bold)
                        }

                        TextButton(onClick = {
                            val res = improvedResult!!
                            s.saveNoteSnapshot(c, "Backup before AI Insertion")
                            val newFull = if (selectedText.isNotBlank()) {
                                val current = textValue.text
                                val end = textValue.selection.end
                                current.substring(0, end) + "\n\n" + res.improvedText + current.substring(end)
                            } else {
                                textValue.text + "\n\n" + res.improvedText
                            }
                            textValue = TextFieldValue(newFull)
                            s.performSaveNote(c, newFull, noteTitle)
                            showAiImproveDialog = false
                        }) {
                            Text("Insert Below", color = Ink.cyan, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showAiImproveDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // =========================================================================
    // BOTTOM SHEET: NOTE VERSION HISTORY
    // =========================================================================
    if (showVersionHistorySheet) {
        val versions = s.noteVersions
        val dateFormat = remember { SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()) }

        AlertDialog(
            onDismissRequest = {
                showVersionHistorySheet = false
                previewVersion = null
            },
            containerColor = Ink.reading,
            title = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Title(if (previewVersion == null) "Note Version History" else "Preview Past Version")
                    IconButton(onClick = {
                        if (previewVersion != null) previewVersion = null
                        else showVersionHistorySheet = false
                    }, modifier = Modifier.size(28.dp)) {
                        StudyIcon("close", color = Ink.muted, size = 18)
                    }
                }
            },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    if (previewVersion == null) {
                        Text(
                            "StudySnap automatically archives meaningful editing milestones and safety snapshots before AI modifications.",
                            fontSize = 12.sp,
                            color = Ink.muted
                        )
                        Spacer(Modifier.height(10.dp))

                        if (versions.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("No prior versions saved yet for this note.", fontSize = 12.sp, color = Ink.muted)
                            }
                        } else {
                            versions.forEach { ver ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Ink.surface,
                                    border = BorderStroke(1.dp, Ink.border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { previewVersion = ver }
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(dateFormat.format(Date(ver.createdAt)), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Ink.low
                                            ) {
                                                Text(
                                                    ver.triggerSource,
                                                    fontSize = 10.sp,
                                                    color = Ink.indigo,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            ver.content.take(90).replace("\n", " ") + "...",
                                            fontSize = 11.sp,
                                            color = Ink.muted,
                                            maxLines = 2
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "${ver.content.split(Regex("\\s+")).size} words • Tap to preview",
                                            fontSize = 10.sp,
                                            color = Ink.actionFill
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // PREVIEW VERSION
                        val ver = previewVersion!!
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(dateFormat.format(Date(ver.createdAt)), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink.indigo)
                            Text(ver.triggerSource, fontSize = 11.sp, color = Ink.muted)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(ver.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        InteractiveNoteViewer(content = ver.content, onContentChanged = {}, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                if (previewVersion != null) {
                    val ver = previewVersion!!
                    TextButton(onClick = {
                        s.confirm(
                            "Restore this version?",
                            "A backup copy of your current note will be saved before restoring to version from ${dateFormat.format(Date(ver.createdAt))}.",
                            label = "Restore",
                            destructive = false
                        ) {
                            s.restoreNoteVersion(c, ver) {
                                textValue = TextFieldValue(ver.content)
                                noteTitle = ver.title
                                previewVersion = null
                                showVersionHistorySheet = false
                                isEditing = false
                                s.message("Version Restored", "Successfully restored note from ${dateFormat.format(Date(ver.createdAt))}.")
                            }
                        }
                    }) {
                        Text("Restore This Version", color = Ink.indigo, fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(onClick = {
                        s.saveNoteSnapshot(c, "Manual snapshot")
                        s.message("Snapshot Saved", "Current note state saved to version history.")
                    }) {
                        Text("Save Snapshot Now", color = Ink.indigo)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (previewVersion != null) previewVersion = null
                    else showVersionHistorySheet = false
                }) {
                    Text(if (previewVersion != null) "Back" else "Close")
                }
            }
        )
    }
}
