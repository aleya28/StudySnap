package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.app.Activity
import android.speech.RecognizerIntent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.draw.shadow
import com.studysnap.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun AssistantHeader(
    s: DemoState,
    onOpenDrawer: () -> Unit = {},
    onSelectChapter: () -> Unit = {}
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: 3-line hamburger menu button (≡) for Chat History Drawer
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable { onOpenDrawer() },
            contentAlignment = Alignment.Center
        ) {
            Glyph("menu", Ink.text, 22)
        }

        // Center: Single Clean Chapter / Topic Selector Capsule 
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Ink.surface)
                .border(1.dp, Ink.border.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                .clickable { onSelectChapter() }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Glyph("menu_book", Ink.primary, 14)
                Txt(
                    s.chapter?.let { "Ch ${it.number} · ${it.title.substringAfter(": ")}" } ?: "Select chapter",
                    12,
                    Ink.text,
                    FontWeight.SemiBold,
                    lines = 1
                )
                Glyph("expand_more", Ink.muted, 14)
            }
        }

        // Right: Quick New Chat button & Profile Avatar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Ink.surface)
                    .border(1.dp, Ink.border.copy(alpha = 0.5f), CircleShape)
                    .clickable { s.newChat() },
                contentAlignment = Alignment.Center
            ) {
                Glyph("edit_square", Ink.primary, 17)
            }
            Avatar(30, name = s.displayName, photoPath = s.avatarPhotoPath) { s.go("profile") }
        }
    }
}

@Composable
private fun DrawerShortcutItem(
    icon: String,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Glyph(icon, Ink.muted, 18)
        Txt(title, 13, Ink.text, FontWeight.Medium)
    }
}

@Composable
private fun AssistantDrawerContent(s: DemoState, onClose: () -> Unit) {
    var searchQuery by remember { mutableStateOf("") }
    var renamingConv by remember { mutableStateOf<ChatConversation?>(null) }
    var newTitleInput by remember { mutableStateOf("") }
    val conversations = remember(s.chatHistory.conversations.toList(), searchQuery) {
        val list = s.chatHistory.conversations.sortedByDescending { it.updatedAt }
        if (searchQuery.isBlank()) list
        else list.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
            it.context.chapterName.contains(searchQuery, ignoreCase = true) ||
            it.context.subjectName.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(310.dp)
            .background(Color(0xFF0B132B))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // Header Row: StudySnap AI + Close Icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(Brush.linearGradient(listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Glyph("auto_awesome", Color.White, 15)
                }
                Txt("StudySnap AI", 17, Ink.text, FontWeight.Bold)
            }
            IconTap("close", "Close drawer", color = Ink.muted, targetSize = 34) {
                onClose()
            }
        }

        Spacer(Modifier.height(14.dp))

        // Search Input Bar (ChatGPT style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Ink.surface)
                .border(1.dp, Ink.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Glyph("search", Ink.muted, 16)
            Box(Modifier.weight(1f)) {
                Field(
                    searchQuery,
                    { searchQuery = it },
                    "Search chats...",
                    embedded = true
                )
            }
            if (searchQuery.isNotBlank()) {
                IconTap("close", "Clear search", color = Ink.muted, targetSize = 20) {
                    searchQuery = ""
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Shortcuts: Home, Library, Revision Cards, Active Notes
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            DrawerShortcutItem(
                icon = "home",
                title = "Home Dashboard",
                onClick = { s.go("home"); onClose() }
            )
            DrawerShortcutItem(
                icon = "library_books",
                title = "Library & Subjects",
                onClick = { s.go("subjects"); onClose() }
            )
            DrawerShortcutItem(
                icon = "style",
                title = "Revision Cards",
                onClick = { onClose(); s.openFlashcards() }
            )
            DrawerShortcutItem(
                icon = "description",
                title = "Active Notes",
                onClick = { if (s.ensureChapter()) s.go("notes"); onClose() }
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Ink.border.copy(alpha = 0.4f), thickness = 0.8.dp)
        Spacer(Modifier.height(8.dp))

        // Section Title: Chats / History
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Txt("CHATS", 11, Ink.muted, FontWeight.SemiBold)
            Txt("${conversations.size}", 11, Ink.muted, FontWeight.Medium)
        }

        // Chat History List
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (conversations.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Txt(
                            if (searchQuery.isBlank()) "No chat history yet." else "No matching chats found.",
                            12,
                            Ink.muted,
                            align = TextAlign.Center
                        )
                    }
                }
            } else {
                items(conversations.size, key = { conversations[it].id }) { index ->
                    val conv = conversations[index]
                    val isCurrent = conv.id == s.chatHistory.activeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) Ink.primary.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable {
                                s.openChat(conv.id)
                                onClose()
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Glyph(
                            if (isCurrent) "chat" else "chat_bubble_outline",
                            if (isCurrent) Ink.primary else Ink.muted,
                            16
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Txt(
                                conv.title,
                                13,
                                if (isCurrent) Ink.primary else Ink.text,
                                if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                lines = 1
                            )
                            val ctx = listOf(conv.context.chapterName, conv.context.subjectName)
                                .filter { it.isNotBlank() }.joinToString(" • ")
                            if (ctx.isNotBlank()) {
                                Txt(ctx, 10, Ink.muted, lines = 1)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTap("edit", "Rename", color = Ink.muted.copy(alpha = 0.6f), targetSize = 28) {
                                renamingConv = conv
                                newTitleInput = conv.title
                            }
                            IconTap("delete_outline", "Delete", color = Ink.muted.copy(alpha = 0.5f), targetSize = 28) {
                                s.confirm(
                                    "Delete conversation?",
                                    "Delete \"${conv.title}\"?",
                                    label = "Delete",
                                    destructive = true
                                ) {
                                    s.deleteChat(conv.id)
                                }
                            }
                        }
                    }
                }
            }
        }

        renamingConv?.let { c ->
            AlertDialog(
                onDismissRequest = { renamingConv = null },
                title = { Txt("Rename Conversation", 16, Ink.text, FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = newTitleInput,
                        onValueChange = { newTitleInput = it },
                        label = { Txt("Conversation Title", 12, Ink.muted) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (newTitleInput.isNotBlank()) {
                            s.renameChat(c.id, newTitleInput.trim())
                        }
                        renamingConv = null
                    }) {
                        Txt("Save", color = Ink.primary, weight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renamingConv = null }) {
                        Txt("Cancel", color = Ink.muted)
                    }
                }
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Ink.border.copy(alpha = 0.4f), thickness = 0.8.dp)
        Spacer(Modifier.height(10.dp))

        // Bottom Action Row (ChatGPT Blue New Chat Button + Settings)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Ink.gradient)
                    .clickable {
                        s.newChat()
                        onClose()
                    }
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Glyph("edit_square", Color.White, 16)
                    Txt("New Chat", 13, Color.White, FontWeight.SemiBold)
                }
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Ink.surface)
                    .border(1.dp, Ink.border.copy(alpha = 0.5f), CircleShape)
                    .clickable {
                        s.go("profile")
                        onClose()
                    },
                contentAlignment = Alignment.Center
            ) {
                Glyph("settings", Ink.muted, 20)
            }
        }
    }
}

// Liquid "AI orb" for the empty state: colour blobs drifting inside a glass sphere,
// a rotating light halo, a slow breathing scale and a glass highlight.
@Composable
fun AnimatedAssistantOrb(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "assistant_orb")
    // One slow clock drives everything so motion stays smooth and in sync
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "orb_clock"
    )
    val halo by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing)),
        label = "orb_halo"
    )
    val breath = 1f + 0.04f * sin(t * 2)

    val violet = Color(0xFF8B5CF6)
    val cyan = Color(0xFF22D3EE)
    val pink = Color(0xFFEC4899)
    val blue = Color(0xFF3B82F6)

    androidx.compose.foundation.Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.30f * breath

        // 1. Soft ambient glow behind the orb
        drawCircle(
            Brush.radialGradient(
                listOf(violet.copy(alpha = 0.45f), blue.copy(alpha = 0.18f), Color.Transparent),
                center = c, radius = r * 2.3f
            ),
            radius = r * 2.3f, center = c
        )

        // 2. Rotating light halo (layered strokes fake a blur)
        rotate(halo, pivot = c) {
            val ring = Brush.sweepGradient(
                listOf(violet, cyan, Color.Transparent, pink, violet), center = c
            )
            listOf(14f to 0.10f, 8f to 0.22f, 2.5f to 0.9f).forEach { (w, a) ->
                drawCircle(ring, radius = r * 1.18f, center = c, alpha = a, style = Stroke(width = w.dp.toPx() * 0.5f))
            }
        }

        // 3. Liquid core: drifting colour blobs clipped to the sphere
        val sphere = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        clipPath(sphere) {
            drawCircle(Color(0xFF1E1B4B), radius = r, center = c)
            fun blob(color: Color, speed: Float, phase: Float, orbit: Float, size: Float) {
                val a = t * speed + phase
                val p = Offset(c.x + cos(a) * r * orbit, c.y + sin(a * 1.3f) * r * orbit)
                drawCircle(
                    Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = p, radius = r * size),
                    radius = r * size, center = p
                )
            }
            blob(violet, 1f, 0f, 0.45f, 1.1f)
            blob(cyan, -1.4f, 2.1f, 0.55f, 0.85f)
            blob(pink, 0.8f, 4.2f, 0.5f, 0.75f)
            blob(blue, -0.6f, 1.0f, 0.35f, 0.9f)
        }

        // 4. Glass: top-left highlight + thin rim
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(c.x - r * 0.35f, c.y - r * 0.45f), radius = r * 0.55f
            ),
            radius = r, center = c
        )
        drawCircle(Color.White.copy(alpha = 0.18f), radius = r, center = c, style = Stroke(width = 1.dp.toPx()))
    }
}

data class AssistantPromptCard(
    val icon: String,
    val iconColor: Color,
    val title: String,
    val description: String,
    val prompt: String
)

@Composable
fun AssistantPromptCardView(card: AssistantPromptCard, modifier: Modifier = Modifier, onClick: (String) -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Ink.surface)
            .border(1.dp, Ink.border.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .clickable { onClick(card.prompt) }
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(card.iconColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Glyph(card.icon, card.iconColor, 16)
            }
            Txt(card.title, 13, Ink.text, FontWeight.SemiBold, lines = 1)
            Txt(card.description, 11, Ink.muted, lines = 2)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun AssistantScreen(s: DemoState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    var input by rememberSaveable(s.chatHistory.generation) { mutableStateOf("") }
    val thinking = s.chatHistory.activeId in s.chatHistory.pending
    var chooseSource by remember { mutableStateOf(false) }
    var composerFocused by remember { mutableStateOf(false) }
    var attachment by remember(s.chatHistory.generation) { mutableStateOf<Uri?>(null) }
    var attachmentName by remember(s.chatHistory.generation) { mutableStateOf("") }
    var attachmentMime by remember(s.chatHistory.generation) { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val selected = withContext(Dispatchers.IO) {
                runCatching {
                    val info = fileInfo(context, uri)
                    Triple(context.contentResolver.getType(uri).orEmpty(), info.first, info.second)
                }.getOrNull()
            }
            if (selected == null || selected.first !in chatAttachmentTypes || selected.third > 8L * 1024 * 1024) {
                s.message("Attachment unavailable", "Choose an image (JPG, PNG, WebP) or a PDF, DOCX or TXT file up to 8 MB.")
            } else {
                attachment = uri
                attachmentName = selected.second
                attachmentMime = selected.first
            }
        }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) input = listOf(input.trim(), spoken).filter { it.isNotBlank() }.joinToString(" ")
        }
    }

    fun send(text: String, useDraft: Boolean = true) {
        if (text.isBlank() || thinking) return
        if (s.sendChatMessage(text, if (useDraft) attachment else null, if (useDraft) attachmentMime else "", if (useDraft) attachmentName else "")) {
            if (useDraft) {
                input = ""
                attachment = null
                attachmentName = ""
                attachmentMime = ""
            }
            scope.launch {
                delay(100)
                scroll.animateScrollTo(scroll.maxValue)
            }
        }
    }

    LaunchedEffect(s.chatHistory.generation) {
        s.chatHistory.resume()
        scroll.scrollTo(0)
    }
    val isImeVisible = WindowInsets.isImeVisible
    LaunchedEffect(s.chatHistory.activeId, s.chats.size, isImeVisible) {
        if (s.chats.isNotEmpty()) {
            delay(60)
            scroll.animateScrollTo(scroll.maxValue)
        }
    }
    // Follow the answer while it streams in
    val streamingLength = s.chatHistory.streaming[s.chatHistory.activeId]?.length ?: 0
    LaunchedEffect(streamingLength / 80) {
        if (streamingLength > 0) scroll.scrollTo(scroll.maxValue)
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Color(0xFF0B132B),
                drawerTonalElevation = 0.dp,
                modifier = Modifier.width(310.dp)
            ) {
                AssistantDrawerContent(s = s, onClose = { scope.launch { drawerState.close() } })
            }
        }
    ) {
        Column(Modifier.fillMaxSize()) {
            AssistantHeader(
                s = s,
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onSelectChapter = { chooseSource = true }
            )

        // Chat or Clean Welcome Area
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Non-blocking chapter context notice
            if (s.chapter == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink.surface.copy(alpha = 0.8f))
                        .border(1.dp, Ink.iris.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Glyph("menu_book", Ink.primary, 18)
                        Column(modifier = Modifier.weight(1f)) {
                            Txt("No chapter selected", 12, Ink.text, FontWeight.SemiBold)
                            Txt("AI will answer generally. Pick a chapter for answers from your notes.", 11, Ink.muted)
                        }
                        Pill("Pick chapter", color = Ink.primary, bg = Ink.container) {
                            chooseSource = true
                        }
                    }
                }
            } else if (s.chapter?.notes.isNullOrBlank() && s.chapter?.summary.isNullOrBlank()) {
                val warnColor = Color(0xFFF59E0B)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink.surface.copy(alpha = 0.8f))
                        .border(1.dp, warnColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Glyph("note_add", warnColor, 18)
                        Column(modifier = Modifier.weight(1f)) {
                            Txt("No chapter notes added yet", 12, Ink.text, FontWeight.SemiBold)
                            Txt("Add notes or summary for deeper study assistant responses.", 11, Ink.muted)
                        }
                        Pill("Open Notes", color = warnColor, bg = warnColor.copy(alpha = 0.15f)) {
                            if (s.ensureChapter()) s.go("notes")
                        }
                    }
                }
            }

            // Error Banner with Retry
            if (s.lastChatError != null) {
                val isNetwork = s.lastChatError == "NETWORK_ERROR"
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink.errorBg)
                        .border(1.dp, Ink.error.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Glyph(if (isNetwork) "wifi_off" else "error_outline", Ink.error, 18)
                            Txt(
                                if (isNetwork) "No Network Connection" else "AI Generation Failed",
                                13,
                                Ink.error,
                                FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { s.dismissChatError() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Glyph("close", Ink.muted, 16)
                            }
                        }
                        Txt(
                            if (isNetwork)
                                "Unable to reach the StudySnap AI backend. Check your phone's network connection and tap Retry."
                            else
                                "The AI assistant encountered an error while processing your response. Tap Retry to try again.",
                            12,
                            Ink.text
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Button(
                                onClick = { s.retryLastChat() },
                                colors = ButtonDefaults.buttonColors(containerColor = Ink.primary),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Glyph("refresh", Color.White, 14)
                                Spacer(Modifier.width(6.dp))
                                Txt("Retry", 12, Color.White, FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            if (s.chats.isEmpty()) {
                // Production-grade Empty State with Animated AI Core
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AnimatedAssistantOrb(Modifier.size(150.dp))

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt("Ask StudySnap AI", 20, weight = FontWeight.Bold, align = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Txt(
                            "Grounded in your syllabus & study notes",
                            13,
                            Ink.muted,
                            align = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    val promptCards = listOf(
                        AssistantPromptCard("summarize", Color(0xFF6366F1), "Smart Summary", "3 key points & takeaways", "Summarize this chapter into 3 main points and key takeaways"),
                        AssistantPromptCard("lightbulb", Color(0xFFF59E0B), "Explain Simply", "Real-world analogies", "Explain the core concepts of this chapter using simple analogies"),
                        AssistantPromptCard("quiz", Color(0xFF10B981), "Exam Practice", "3 exam-style questions", "Create 3 practice quiz questions based on this chapter"),
                        AssistantPromptCard("key", Color(0xFF06B6D4), "Key Formulas", "Core definitions & rules", "List the key definitions and formulas from this chapter")
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AssistantPromptCardView(promptCards[0], Modifier.weight(1f)) { send(it) }
                            AssistantPromptCardView(promptCards[1], Modifier.weight(1f)) { send(it) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AssistantPromptCardView(promptCards[2], Modifier.weight(1f)) { send(it) }
                            AssistantPromptCardView(promptCards[3], Modifier.weight(1f)) { send(it) }
                        }
                    }
                }
            } else {
                // Render chat history
                s.chats.forEachIndexed { index, m ->
                    key(s.chatHistory.activeId, index) {
                        ChatBubble(m, s, context) {
                            val question = s.chats.take(index).lastOrNull { it.user }?.text
                            if (question == null) s.message("Cannot regenerate", "No original question was found for this response.")
                            else if (question.contains("\n\n[Attachment: ")) s.message("Attach the file again", "Attachments are sent only once. Please attach the original file again and resend your question.")
                            else send(question, useDraft = false)
                        }
                    }
                }
            }

            if (thinking) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AiAuthorRow("StudySnap AI")
                    val partial = s.chatHistory.streaming[s.chatHistory.activeId].orEmpty()
                    Box(Modifier.padding(start = 34.dp)) {
                        // Show the answer as it streams in; the dots only until the first words arrive
                        if (partial.isBlank()) StudyTypingIndicator() else AssistantResponse(partial)
                    }
                }
            }

            // Revision cards live on the Flashcards screen; the chat stays chat-only
        }

        // Floating Bottom Composer
        val isTyping = isImeVisible || composerFocused
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Ink.bg.copy(alpha = 0.9f), Ink.bg)))
                .padding(horizontal = 14.dp, vertical = if (isTyping) 6.dp else 8.dp)
        ) {
            if (attachment != null) {
                Row(
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink.low)
                        .border(1.dp, Ink.indigo.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Glyph("attachment", Ink.primary, 14)
                    Txt(attachmentName, 11, Ink.text, FontWeight.Medium, lines = 1, modifier = Modifier.weight(1f, fill = false))
                    IconTap("close", "Remove attachment", color = Ink.muted, targetSize = 24) {
                        attachment = null
                        attachmentName = ""
                        attachmentMime = ""
                    }
                }
            }

            if (s.chats.isNotEmpty() && !isTyping) {
                run {
                    // Teaching actions send a teaching_action hint the backend turns into specific guidance
                    val tutorActions = listOf(
                        Triple("Simplify", "lightbulb", "explain_simply"),
                        Triple("Example", "psychology", "give_example"),
                        Triple("Step by step", "format_list_numbered", "step_by_step"),
                        Triple("Quiz me", "quiz", "quiz_me"),
                        Triple("More detail", "menu_book", "explain_detailed"),
                        Triple("I don't get it", "help_outline", "dont_understand")
                    )
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(tutorActions.size) { i ->
                            val (label, icon, action) = tutorActions[i]
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Ink.iris.copy(alpha = 0.12f))
                                    .border(1.dp, glassEdge(Ink.iris.copy(alpha = 0.5f)), RoundedCornerShape(16.dp))
                                    .clickable(enabled = !thinking) { s.requestTutorAction(action) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Glyph(icon, Ink.primary, 14)
                                    Txt(label, 12, Ink.text, FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(if (composerFocused) 14.dp else 6.dp, RoundedCornerShape(26.dp), spotColor = Ink.iris.copy(alpha = 0.5f))
                    .clip(RoundedCornerShape(26.dp))
                    .background(Ink.surface) // must match Field's own fill, or it shows as a box-in-a-box
                    .border(
                        if (composerFocused) 1.5.dp else 1.dp,
                        if (composerFocused) SolidColor(Ink.primary) else glassEdge(Ink.border),
                        RoundedCornerShape(26.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTap("attach_file", "Attach image or document", color = Ink.muted, targetSize = 38) {
                    picker.launch(chatAttachmentTypes.toTypedArray())
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                        .onFocusChanged { composerFocused = it.hasFocus }
                ) {
                    Field(
                        input,
                        { input = it },
                        "Ask anything about your notes...",
                        tag = "chat_input",
                        embedded = true
                    )
                }
                IconTap("mic", "Speak message", color = if (input.isBlank()) Ink.primary else Ink.muted, targetSize = 38) {
                    runCatching {
                        speech.launch(
                            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your question")
                        )
                    }.onFailure {
                        s.message("Voice input unavailable", "No speech recognition app is available on this device.")
                    }
                }
                val canSend = input.isNotBlank() || attachment != null
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (canSend) Ink.gradient else Brush.linearGradient(listOf(Ink.container, Ink.container)))
                        .semantics { contentDescription = "Send message" }
                        .clickable(enabled = canSend && !thinking) { send(input) },
                    contentAlignment = Alignment.Center
                ) {
                    Glyph("arrow_upward", if (canSend) Color.White else Ink.muted, 16)
                }
            }
        }
    }
    }

    if (chooseSource) {
        AlertDialog(
            onDismissRequest = { chooseSource = false },
            title = { Title("Choose Study Source") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    s.subjects.forEach { sub ->
                        Title(sub.name, 16)
                        sub.chapters.forEach { c ->
                            Link(c.title, icon = "menu_book") {
                                s.subjectId = sub.id
                                s.chapterId = c.id
                                s.chatHistory.changeContext(s.currentChatContext())
                                chooseSource = false
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chooseSource = false }) { Txt("Done") }
            }
        )
    }
}

@Composable private fun ChatBubble(
    message: ChatMessage,
    s: DemoState,
    context: Context,
    onRetry: () -> Unit
) {
    val user = message.user
    val text = message.text
    val citations = message.citations
    val isRagAnswer = message.isRagAnswer
    var helpful by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var activeCitationDialog by remember { mutableStateOf<CitationDto?>(null) }

    val (cleanText, attachName) = remember(text) {
        if (text.contains("\n\n[Attachment: ")) {
            val prompt = text.substringBefore("\n\n[Attachment: ")
            val att = text.substringAfter("\n\n[Attachment: ").removeSuffix("]")
            prompt to att
        } else {
            text to null
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalAlignment = if (user) Alignment.End else Alignment.Start
    ) {
        if (user) {
            Box(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .shadow(10.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp), spotColor = Ink.iris.copy(alpha = 0.6f))
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
                    .background(Ink.gradient)
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Column {
                    if (attachName != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Glyph("attachment", Color.White, 13)
                            Txt(attachName, 10, Color.White, FontWeight.Medium, lines = 1)
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                    Txt(cleanText, 14, Color.White)
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AiAuthorRow("StudySnap AI", verified = isRagAnswer)
                // Open layout: answer sits on the page (no boxed card), indented under the avatar
                Column(
                    Modifier.fillMaxWidth().padding(start = 34.dp, top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AssistantResponse(text)

                    if (citations.isNotEmpty()) {
                        Txt("SOURCES", 10, Ink.muted, FontWeight.Bold)
                        citations.groupBy { it.filename }.forEach { (file, cits) ->
                          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                              Glyph("description", Ink.cyan, 14)
                              Txt(file, 11, Ink.muted, FontWeight.Medium, lines = 1)
                          }
                          WrappingActions {
                            cits.forEach { cit ->
                                Row(
                                    Modifier
                                        .padding(vertical = 2.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Ink.cyan.copy(alpha = 0.08f))
                                        .border(1.dp, glassEdge(Ink.cyan.copy(alpha = 0.35f)), RoundedCornerShape(12.dp))
                                        .clickable { activeCitationDialog = cit }
                                        .semantics { contentDescription = "Quote from ${cit.filename}, ${cit.locationLabel}" }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Glyph("format_quote", Ink.cyan, 14)
                                    Txt(cit.locationLabel, 11, Ink.cyan, FontWeight.SemiBold, lines = 1)
                                }
                            }
                          }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTap(if (copied) "check" else "content_copy", if (copied) "Copied" else "Copy response", if (copied) Ink.teal else Ink.muted, targetSize = 40) {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(
                                ClipData.newPlainText("StudySnap response", text)
                            )
                            copied = true
                            android.widget.Toast.makeText(context, "Copied response to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        IconTap("thumb_up", if (helpful) "Marked helpful" else "Mark helpful", if (helpful) Ink.primary else Ink.muted, targetSize = 40) {
                            helpful = !helpful
                        }
                        IconTap("refresh", "Regenerate response", Ink.muted, targetSize = 40) { onRetry() }
                        Spacer(Modifier.weight(1f))
                        Pill("Save to Notes", color = Ink.teal, bg = Ink.teal.copy(alpha = 0.12f), icon = "bookmark_add") {
                            s.saveExplanationToNotes(text, citations)
                        }
                    }
                }
            }
        }
    }

    activeCitationDialog?.let { cit ->
        AlertDialog(
            onDismissRequest = { activeCitationDialog = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stamp("menu_book", Ink.cyan, Ink.cyan.copy(alpha = 0.15f), 32)
                    Column {
                        Title(cit.filename, 15)
                        Caption(cit.locationLabel, color = Ink.cyan)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt("VERBATIM SOURCE EXCERPT", 10, Ink.muted, FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Ink.low)
                            .padding(12.dp)
                    ) {
                        Txt("\"${cit.excerpt}\"", 13, Ink.text)
                    }
                    Caption("Found by StudySnap AI search in your PDF")
                }
            },
            confirmButton = {
                TextButton(onClick = { activeCitationDialog = null }) {
                    Txt("Close", color = Ink.primary, weight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                val matchingMaterial = s.chapter?.materials?.find {
                    it.name.equals(cit.filename, ignoreCase = true) || cit.filename.contains(it.name, ignoreCase = true)
                }
                if (matchingMaterial != null) {
                    TextButton(onClick = {
                        activeCitationDialog = null
                        s.viewingMaterial = matchingMaterial
                        s.go("pdf_viewer")
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Glyph("visibility", Ink.primary, 14)
                            Txt("Open Document", color = Ink.primary, weight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        )
    }
}

// Files the backend's /api/chat/attachment can read (images -> vision model, documents -> text)
internal val chatAttachmentTypes = listOf(
    "image/jpeg", "image/png", "image/webp", "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain"
)

@Composable private fun AiAuthorRow(name: String, verified: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(26.dp).shadow(8.dp, CircleShape, spotColor = Ink.iris).background(Ink.gradient, CircleShape),
            contentAlignment = Alignment.Center
        ) { Glyph("auto_awesome", Color.White, 14) }
        Txt(name, 13, Ink.text, FontWeight.Bold)
        if (verified) Pill("From your PDF", Ink.teal, Ink.teal.copy(alpha = 0.12f))
    }
}

private val bulletLine = Regex("""\s*([-*•]|\d+\.)\s.*""")

// Drops markdown rules (---), leading/duplicate blank lines, and blank lines between list items
// Inline "[Doc: file.pdf, Page 1]" markers; the same sources are listed as chips under the answer
private val inlineDocRef = Regex("""\s*\[(?:Doc|Dokumen):[^\]]*\]""")

internal fun tidyMarkdownLines(text: String): List<String> {
    val lines = text.replace(inlineDocRef, "").trim().lines().map { if (it.trim().matches(Regex("""[-*_]{3,}"""))) "" else it }
    return lines.filterIndexed { i, l ->
        !(l.isBlank() && (i == 0 || lines[i - 1].isBlank() ||
            (lines[i - 1].matches(bulletLine) && lines.getOrNull(i + 1)?.matches(bulletLine) == true)))
    }.dropLastWhile { it.isBlank() }
}

// $x$ / $$x$$ with no space just inside the delimiters, so "$5 and $10" is left alone
internal val latexInline = Regex("""\$\$?(?!\s)([^$\n]+?)(?<!\s)\$\$?""")

private val latexSymbols = mapOf("times" to "×", "cdot" to "·", "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥",
    "neq" to "≠", "approx" to "≈", "infty" to "∞", "rightarrow" to "→", "to" to "→", "pm" to "±", "in" to "∈")
private val latexCommand = Regex("""\\([a-zA-Z]+)""")

// NOTE: plain-text approximation of common LaTeX; real rendering needs a math view
internal fun plainMath(s: String) = s.replace(latexInline, "$1")
    .replace(latexCommand) { latexSymbols[it.groupValues[1]] ?: it.groupValues[1] }
    .replace("\\{", "{").replace("\\}", "}")

/** AI text ready for display/export: no [Doc: ...] markers, no LaTeX. */
internal fun cleanAiText(s: String) = plainMath(s.replace(inlineDocRef, ""))

// Format AI markdown responses with clean headings, bullets, and typography
// Shared markdown renderer: also used by the Notes summary tab
@Composable internal fun AssistantResponse(text: String) {
    val formatted = remember(text) {
        buildAnnotatedString {
            tidyMarkdownLines(text).forEachIndexed { index, line ->
                if (index > 0) append("\n")
                val isH1 = line.startsWith("# ")
                val isH2 = line.startsWith("## ")
                val isH3 = line.startsWith("### ")
                val isHeading = isH1 || isH2 || isH3
                val content = if (isHeading) line.dropWhile { it == '#' }.trimStart() else line
                val bullet = content.startsWith("- ") || content.startsWith("* ")
                val display = if (bullet) "• " + content.drop(2) else content
                val parts = plainMath(display).split("**")
                parts.forEachIndexed { partIndex, part ->
                    if (isHeading || (partIndex % 2 == 1 && partIndex < parts.lastIndex)) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = if (isHeading) Ink.primary else Ink.text, fontSize = if (isHeading) 16.sp else TextUnit.Unspecified)) {
                            append(part)
                        }
                    } else {
                        append(part)
                    }
                }
            }
        }
    }
    Text(
        text = formatted,
        style = StudyType.reading,
        color = Ink.text
    )
}

@Preview(name = "Study Assistant", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun AssistantScreenPreview() = PreviewScreen("assistant")
