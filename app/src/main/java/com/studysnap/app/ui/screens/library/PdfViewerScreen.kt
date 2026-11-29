package com.studysnap.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.studysnap.app.data.Chapter
import com.studysnap.app.data.DemoState
import com.studysnap.app.data.Material
import com.studysnap.app.data.PdfAnnotationEntity
import com.studysnap.app.data.PdfExplainDto
import com.studysnap.app.data.PdfHighlightEntity
import com.studysnap.app.util.PdfPageText
import com.studysnap.app.util.PdfTextExtractor
import com.studysnap.app.util.PdfWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

data class NormRect(val l: Float, val t: Float, val r: Float, val b: Float)

fun parseRectsJson(jsonStr: String): List<NormRect> {
    if (jsonStr.isBlank()) return emptyList()
    val list = mutableListOf<NormRect>()
    try {
        val arr = JSONArray(jsonStr)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                NormRect(
                    l = obj.getDouble("l").toFloat(),
                    t = obj.getDouble("t").toFloat(),
                    r = obj.getDouble("r").toFloat(),
                    b = obj.getDouble("b").toFloat()
                )
            )
        }
    } catch (_: Exception) {}
    return list
}

fun wordsToMergedRects(words: List<PdfWord>): List<NormRect> {
    if (words.isEmpty()) return emptyList()
    val sorted = words.sortedWith(compareBy({ it.normTop }, { it.normLeft }))
    val lines = mutableListOf<MutableList<PdfWord>>()
    for (w in sorted) {
        val currentLine = lines.lastOrNull()
        if (currentLine != null && abs(currentLine.first().normTop - w.normTop) < 0.018f) {
            currentLine.add(w)
        } else {
            lines.add(mutableListOf(w))
        }
    }
    return lines.map { lineWords ->
        NormRect(
            l = lineWords.minOf { it.normLeft },
            t = lineWords.minOf { it.normTop },
            r = lineWords.maxOf { it.normRight },
            b = lineWords.maxOf { it.normBottom }
        )
    }
}

fun rectsToJson(rects: List<NormRect>): String {
    val arr = JSONArray()
    for (r in rects) {
        val obj = JSONObject()
        obj.put("l", r.l.toDouble())
        obj.put("t", r.t.toDouble())
        obj.put("r", r.r.toDouble())
        obj.put("b", r.b.toDouble())
        arr.put(obj)
    }
    return arr.toString()
}

data class HighlightColorOption(
    val id: String,
    val name: String,
    val hex: String,
    val color: Color,
    val borderColor: Color
)

val HighlightColors = listOf(
    HighlightColorOption("yellow", "Yellow", "#FEF08A", Color(0xFFFEF08A), Color(0xFFEAB308)),
    HighlightColorOption("green", "Green", "#BBF7D0", Color(0xFFBBF7D0), Color(0xFF22C55E)),
    HighlightColorOption("pink", "Pink", "#FBCFE8", Color(0xFFFBCFE8), Color(0xFFEC4899)),
    HighlightColorOption("blue", "Blue", "#BFDBFE", Color(0xFFBFDBFE), Color(0xFF3B82F6))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(s: DemoState) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val material = s.viewingMaterial

    if (material == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Ink.bg),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("No document selected.", 16, Ink.text, FontWeight.SemiBold)
                Gap(12)
                StudyButton("Go Back", icon = "arrow_back") { s.back() }
            }
        }
        return
    }

    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var renderedPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var extractedPagesText by remember { mutableStateOf<List<PdfPageText>>(emptyList()) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val listState = rememberLazyListState()

    // Selection State
    var selectedPageIndex by remember { mutableStateOf<Int?>(null) }
    var selStartIndex by remember { mutableStateOf<Int?>(null) }
    var selEndIndex by remember { mutableStateOf<Int?>(null) }
    var scannedWarningPage by remember { mutableStateOf<Int?>(null) }

    // Dialog & Sheet States
    var showExplainDialog by remember { mutableStateOf(false) }
    var explainTextTarget by remember { mutableStateOf("") }
    var explainPageNumber by remember { mutableIntStateOf(1) }

    var showSaveNotesDialog by remember { mutableStateOf(false) }
    var saveNotesPassage by remember { mutableStateOf("") }
    var saveNotesPageNumber by remember { mutableIntStateOf(1) }

    var showAnnotationEditorDialog by remember { mutableStateOf(false) }
    var activeHighlightForAnnotation by remember { mutableStateOf<PdfHighlightEntity?>(null) }

    var showHighlightActionSheet by remember { mutableStateOf(false) }
    var activeTappedHighlight by remember { mutableStateOf<PdfHighlightEntity?>(null) }

    var showLibrarySheet by remember { mutableStateOf(false) }

    val currentVisiblePage by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        }
    }

    // Load PDF highlights and annotations from Room
    LaunchedEffect(material.id) {
        s.loadPdfHighlightsAndAnnotations(material.id)
    }

    // Load and render PDF pages in background + extract selectable text
    LaunchedEffect(material.id) {
        isLoading = true
        errorMessage = null
        withContext(Dispatchers.IO) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                val localMaterialsDir = File(context.filesDir, "materials").apply { mkdirs() }
                val cachedFile = File(localMaterialsDir, "${material.id}.pdf")

                val targetFile: File = if (cachedFile.exists() && cachedFile.length() > 0) {
                    cachedFile
                } else if (material.uri.isNotBlank() && File(material.uri).canRead() && File(material.uri).length() > 0) {
                    // canRead, not exists: shared-storage paths exist but are blocked by scoped storage (EACCES)
                    File(material.uri)
                } else if (material.uri.isNotBlank() && material.uri.startsWith("content://")) {
                    val uri = Uri.parse(material.uri)
                    context.contentResolver.openInputStream(uri)?.use { inStream ->
                        cachedFile.outputStream().use { outStream ->
                            inStream.copyTo(outStream)
                        }
                    }
                    cachedFile
                } else {
                    val downloadRes = s.apiClient.downloadMaterial(material.id, cachedFile)
                    if (downloadRes.isSuccess && cachedFile.exists() && cachedFile.length() > 0) {
                        cachedFile
                    } else {
                        throw IllegalStateException("Document file could not be found locally or downloaded.")
                    }
                }

                // 1. Extract text coordinates asynchronously
                val textPages = PdfTextExtractor.extractAllPages(context, targetFile)
                withContext(Dispatchers.Main) {
                    extractedPagesText = textPages
                }

                // 2. Render bitmaps for visual display
                pfd = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val count = renderer.pageCount
                pageCount = count

                val bitmaps = mutableListOf<Bitmap>()
                for (i in 0 until count) {
                    val page = renderer.openPage(i)
                    val renderWidth = (page.width * 1.5f).toInt().coerceIn(720, 1080)
                    val renderHeight = ((page.height.toFloat() / page.width.toFloat()) * renderWidth).toInt()

                    // PdfRenderer only accepts ARGB_8888; RGB_565 throws "Unsupported pixel format"
                    val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmaps.add(bitmap)
                    page.close()

                    if (i == 0) {
                        withContext(Dispatchers.Main) {
                            renderedPages = bitmaps.toList()
                            isLoading = false
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    renderedPages = bitmaps.toList()
                    isLoading = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    errorMessage = e.message ?: "Failed to open PDF document."
                    isLoading = false
                }
            } finally {
                renderer?.close()
                pfd?.close()
            }
        }
    }

    // Selected text computation
    val selectedWords: List<PdfWord> = remember(selectedPageIndex, selStartIndex, selEndIndex, extractedPagesText) {
        val pIndex = selectedPageIndex ?: return@remember emptyList()
        val pageText = extractedPagesText.getOrNull(pIndex) ?: return@remember emptyList()
        val start = selStartIndex ?: return@remember emptyList()
        val end = selEndIndex ?: return@remember emptyList()
        val sIdx = minOf(start, end)
        val eIdx = maxOf(start, end)
        if (sIdx in pageText.words.indices && eIdx in pageText.words.indices) {
            pageText.words.subList(sIdx, eIdx + 1)
        } else emptyList()
    }

    val selectedTextString: String = remember(selectedWords) {
        selectedWords.joinToString(" ") { it.text }
    }

    fun clearSelection() {
        selectedPageIndex = null
        selStartIndex = null
        selEndIndex = null
    }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTap("arrow_back", "Back") { s.back() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    ) {
                        Txt(
                            material.name,
                            16,
                            Ink.text,
                            FontWeight.Bold,
                            lines = 1
                        )
                        Txt(
                            if (pageCount > 0) "Page ${currentVisiblePage + 1} of $pageCount" else "Loading...",
                            12,
                            Ink.muted
                        )
                    }

                    if (scale > 1.05f) {
                        TextButton(onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        }) {
                            Txt("Reset", 13, Ink.indigo, FontWeight.SemiBold)
                        }
                    }

                    // Highlights & Annotations Library Panel Button
                    IconButton(onClick = { showLibrarySheet = true }) {
                        BadgedBox(
                            badge = {
                                if (s.pdfHighlights.isNotEmpty()) {
                                    Badge(containerColor = Ink.indigo) {
                                        Text("${s.pdfHighlights.size}", fontSize = 10.sp, color = Color.White)
                                    }
                                }
                            }
                        ) {
                            StudyIcon("collections_bookmark", Ink.text, size = 22)
                        }
                    }

                    // Ask AI button
                    IconTap("auto_awesome", "Ask Study Assistant") {
                        s.askAiFromDocument(material, currentVisiblePage + 1)
                    }
                }
                HorizontalDivider(color = Ink.border)
            }
        },
        containerColor = Ink.bg
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = Ink.indigo,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(40.dp)
                        )
                        Gap(16)
                        Txt("Rendering document & extracting selectable text...", 14, Ink.muted)
                    }
                }
                errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        StudyIcon("error_outline", Ink.error, size = 48)
                        Gap(16)
                        Txt("Unable to open document", 18, Ink.text, FontWeight.Bold)
                        Gap(8)
                        Txt(
                            errorMessage ?: "Unknown error",
                            13,
                            Ink.muted,
                            align = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Gap(24)
                        StudyButton("Go Back", icon = "arrow_back") { s.back() }
                    }
                }
                renderedPages.isNotEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4.0f)
                                    scale = newScale
                                    if (newScale > 1f) {
                                        offset = Offset(offset.x + pan.x, offset.y + pan.y)
                                    } else {
                                        offset = Offset.Zero
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (scale > 1.2f) {
                                            scale = 1f
                                            offset = Offset.Zero
                                        } else {
                                            scale = 2.0f
                                        }
                                    },
                                    onTap = {
                                        clearSelection()
                                        scannedWarningPage = null
                                    }
                                )
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(renderedPages, key = { index, _ -> "${material.id}_page_$index" }) { pageIndex, bitmap ->
                                val pageText = extractedPagesText.getOrNull(pageIndex)
                                val pageHighlights = s.pdfHighlights.filter { it.pageNumber == pageIndex + 1 }
                                val isPageSelected = selectedPageIndex == pageIndex

                                InteractivePdfPage(
                                    pageIndex = pageIndex,
                                    bitmap = bitmap,
                                    pageText = pageText,
                                    highlights = pageHighlights,
                                    annotations = s.pdfAnnotations,
                                    isPageSelected = isPageSelected,
                                    selectedWords = if (isPageSelected) selectedWords else emptyList(),
                                    onStartSelection = { startWordIdx ->
                                        selectedPageIndex = pageIndex
                                        selStartIndex = startWordIdx
                                        selEndIndex = startWordIdx
                                    },
                                    onUpdateSelection = { newWordIdx ->
                                        selEndIndex = newWordIdx
                                    },
                                    onTapHighlight = { hl ->
                                        activeTappedHighlight = hl
                                        showHighlightActionSheet = true
                                    },
                                    onScannedPageTapped = {
                                        scannedWarningPage = pageIndex + 1
                                    }
                                )
                            }
                        }
                    }

                    // Scanned PDF Warning Banner
                    AnimatedVisibility(
                        visible = scannedWarningPage != null,
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFFEF3C7),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                            shadowElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StudyIcon("info", Color(0xFFB45309), size = 20)
                                Column(modifier = Modifier.weight(1f)) {
                                    Txt("Scanned / Image Page", 13, Color(0xFF92400E), FontWeight.Bold)
                                    Txt(
                                        "Page ${scannedWarningPage ?: 1} contains scanned image content. Text selection is not available for scanned documents.",
                                        11,
                                        Color(0xFFB45309)
                                    )
                                }
                                IconButton(onClick = { scannedWarningPage = null }, modifier = Modifier.size(24.dp)) {
                                    StudyIcon("close", Color(0xFFB45309), size = 16)
                                }
                            }
                        }
                    }

                    // Floating Action Menu on Text Selection
                    AnimatedVisibility(
                        visible = selectedWords.isNotEmpty() && selectedPageIndex != null,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 72.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = Ink.surface,
                            border = BorderStroke(1.dp, Ink.border),
                            shadowElevation = 10.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // 4 Highlighting Color Dots
                                HighlightColors.forEach { col ->
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(col.color)
                                            .border(1.5.dp, col.borderColor, CircleShape)
                                            .clickable {
                                                val pIndex = selectedPageIndex ?: return@clickable
                                                val rects = wordsToMergedRects(selectedWords)
                                                val rectsJson = rectsToJson(rects)
                                                s.savePdfHighlight(
                                                    documentId = material.id,
                                                    pageNumber = pIndex + 1,
                                                    text = selectedTextString,
                                                    colorHex = col.hex,
                                                    rectsJson = rectsJson
                                                )
                                                Toast.makeText(context, "Highlighted in ${col.name}", Toast.LENGTH_SHORT).show()
                                                clearSelection()
                                            }
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(20.dp)
                                        .background(Ink.border)
                                )

                                // Annotate button
                                IconButton(
                                    onClick = {
                                        val pIndex = selectedPageIndex
                                        if (pIndex != null) {
                                            val rects = wordsToMergedRects(selectedWords)
                                            val rectsJson = rectsToJson(rects)
                                            s.savePdfHighlight(
                                                documentId = material.id,
                                                pageNumber = pIndex + 1,
                                                text = selectedTextString,
                                                colorHex = "#FEF08A",
                                                rectsJson = rectsJson
                                            ) { newHl ->
                                                activeHighlightForAnnotation = newHl
                                                showAnnotationEditorDialog = true
                                            }
                                            clearSelection()
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {

                                    StudyIcon("edit_note", Ink.indigo, size = 20)
                                }

                                // Explain with AI button
                                IconButton(
                                    onClick = {
                                        explainTextTarget = selectedTextString
                                        explainPageNumber = (selectedPageIndex ?: 0) + 1
                                        showExplainDialog = true
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    StudyIcon("auto_awesome", Ink.indigo, size = 20)
                                }

                                // Save to Notes button
                                IconButton(
                                    onClick = {
                                        saveNotesPassage = selectedTextString
                                        saveNotesPageNumber = (selectedPageIndex ?: 0) + 1
                                        showSaveNotesDialog = true
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    StudyIcon("bookmark_add", Ink.indigo, size = 20)
                                }

                                // Copy button
                                IconButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(selectedTextString))
                                        Toast.makeText(context, "Text copied to clipboard", Toast.LENGTH_SHORT).show()
                                        clearSelection()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    StudyIcon("content_copy", Ink.text, size = 18)
                                }

                                // Clear selection button
                                IconButton(
                                    onClick = { clearSelection() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    StudyIcon("close", Ink.muted, size = 18)
                                }
                            }
                        }
                    }

                    // Floating bottom page pill indicator
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 16.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Ink.low.copy(alpha = 0.94f),
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, Ink.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Txt(
                                    "${currentVisiblePage + 1} / $pageCount",
                                    12,
                                    Ink.text,
                                    FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(14.dp)
                                        .background(Ink.border)
                                )
                                TextButton(
                                    onClick = { s.askAiFromDocument(material, currentVisiblePage + 1) },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    StudyIcon("auto_awesome", Ink.indigo, size = 14)
                                    Spacer(Modifier.width(4.dp))
                                    Txt("Ask AI", 12, Ink.indigo, FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // DIALOGS & PANELS
    // -------------------------------------------------------------

    // 1. Explain with AI Dialog (Feature 4)
    if (showExplainDialog) {
        ExplainWithAiDialog(
            s = s,
            selectedText = explainTextTarget,
            material = material,
            pageNumber = explainPageNumber,
            onDismiss = { showExplainDialog = false }
        )
    }

    // 2. Save Highlight to Smart Notes Dialog (Feature 5)
    if (showSaveNotesDialog) {
        SaveToSmartNotesDialog(
            s = s,
            material = material,
            passage = saveNotesPassage,
            pageNumber = saveNotesPageNumber,
            onDismiss = { showSaveNotesDialog = false }
        )
    }

    // 3. Annotation Editor Dialog (Feature 3)
    if (showAnnotationEditorDialog && activeHighlightForAnnotation != null) {
        val hl = activeHighlightForAnnotation!!
        val existingAnnotation = s.pdfAnnotations.firstOrNull { it.highlightId == hl.id }
        AnnotationEditorDialog(
            highlight = hl,
            existingNote = existingAnnotation?.note.orEmpty(),
            onSave = { noteText ->
                s.savePdfAnnotation(
                    highlightId = hl.id,
                    documentId = hl.documentId,
                    pageNumber = hl.pageNumber,
                    note = noteText
                )
                showAnnotationEditorDialog = false
                activeHighlightForAnnotation = null
            },
            onDelete = {
                if (existingAnnotation != null) {
                    s.deletePdfAnnotation(existingAnnotation.id)
                }
                showAnnotationEditorDialog = false
                activeHighlightForAnnotation = null
            },
            onDismiss = {
                showAnnotationEditorDialog = false
                activeHighlightForAnnotation = null
            }
        )
    }

    // 4. Highlight Actions Sheet (when tapping existing highlight)
    if (showHighlightActionSheet && activeTappedHighlight != null) {
        val hl = activeTappedHighlight!!
        val ann = s.pdfAnnotations.firstOrNull { it.highlightId == hl.id }
        HighlightActionsBottomSheet(
            highlight = hl,
            annotation = ann,
            onChangeColor = { newColorHex ->
                s.savePdfHighlight(
                    documentId = hl.documentId,
                    pageNumber = hl.pageNumber,
                    text = hl.selectedText,
                    colorHex = newColorHex,
                    rectsJson = hl.rectsJson
                )
                s.deletePdfHighlight(hl.id)
                showHighlightActionSheet = false
                activeTappedHighlight = null
            },
            onEditAnnotation = {
                showHighlightActionSheet = false
                activeHighlightForAnnotation = hl
                showAnnotationEditorDialog = true
            },
            onExplainWithAi = {
                showHighlightActionSheet = false
                explainTextTarget = hl.selectedText
                explainPageNumber = hl.pageNumber
                showExplainDialog = true
            },
            onSaveToNotes = {
                showHighlightActionSheet = false
                saveNotesPassage = hl.selectedText
                saveNotesPageNumber = hl.pageNumber
                showSaveNotesDialog = true
            },
            onDeleteHighlight = {
                s.deletePdfHighlight(hl.id)
                showHighlightActionSheet = false
                activeTappedHighlight = null
            },
            onDismiss = {
                showHighlightActionSheet = false
                activeTappedHighlight = null
            }
        )
    }

    // 5. Highlights & Annotations Library Panel (Feature 6)
    if (showLibrarySheet) {
        HighlightsLibrarySheet(
            s = s,
            material = material,
            onJumpToPage = { targetPage ->
                showLibrarySheet = false
                scope.launch {
                    listState.animateScrollToItem((targetPage - 1).coerceAtLeast(0))
                }
            },
            onDismiss = { showLibrarySheet = false }
        )
    }
}

// -------------------------------------------------------------
// INTERACTIVE PDF PAGE COMPONENT (Features 1 & 2)
// -------------------------------------------------------------

@Composable
fun InteractivePdfPage(
    pageIndex: Int,
    bitmap: Bitmap,
    pageText: PdfPageText?,
    highlights: List<PdfHighlightEntity>,
    annotations: List<PdfAnnotationEntity>,
    isPageSelected: Boolean,
    selectedWords: List<PdfWord>,
    onStartSelection: (Int) -> Unit,
    onUpdateSelection: (Int) -> Unit,
    onTapHighlight: (PdfHighlightEntity) -> Unit,
    onScannedPageTapped: () -> Unit
) {
    var pageSize by remember { mutableStateOf(IntSize.Zero) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight(),
        shape = RoundedCornerShape(8.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF1F5F9))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Txt(
                    "Page ${pageIndex + 1}",
                    11,
                    Color(0xFF475569),
                    FontWeight.Bold
                )
                if (pageText != null && !pageText.hasExtractableText) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StudyIcon("image", Color(0xFFF59E0B), size = 12)
                        Spacer(Modifier.width(4.dp))
                        Txt("Scanned", 10, Color(0xFFD97706), FontWeight.Medium)
                    }
                } else if (highlights.isNotEmpty()) {
                    Txt("${highlights.size} highlight${if (highlights.size > 1) "s" else ""}", 10, Color(0xFF6366F1), FontWeight.SemiBold)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .onSizeChanged { pageSize = it }
                    .pointerInput(pageText) {
                        detectTapGestures(
                            onLongPress = { offset ->
                                if (pageText == null || !pageText.hasExtractableText) {
                                    onScannedPageTapped()
                                    return@detectTapGestures
                                }
                                val normX = offset.x / pageSize.width.toFloat()
                                val normY = offset.y / pageSize.height.toFloat()
                                val closest = pageText.words.minByOrNull { w ->
                                    val dx = (normX - (w.normLeft + w.normRight) / 2f)
                                    val dy = (normY - (w.normTop + w.normBottom) / 2f)
                                    dx * dx + dy * dy
                                }
                                if (closest != null) {
                                    onStartSelection(closest.index)
                                }
                            },
                            onTap = { offset ->
                                val normX = offset.x / pageSize.width.toFloat()
                                val normY = offset.y / pageSize.height.toFloat()
                                // Check if user tapped inside any highlight
                                val tapped = highlights.firstOrNull { hl ->
                                    val rects = parseRectsJson(hl.rectsJson)
                                    rects.any { r ->
                                        normX >= r.l - 0.02f && normX <= r.r + 0.02f &&
                                        normY >= r.t - 0.015f && normY <= r.b + 0.015f
                                    }
                                }
                                if (tapped != null) {
                                    onTapHighlight(tapped)
                                } else if (pageText != null && !pageText.hasExtractableText) {
                                    onScannedPageTapped()
                                }
                            }
                        )
                    }
                    .pointerInput(pageText, isPageSelected) {
                        if (isPageSelected && pageText != null && pageText.hasExtractableText) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val normX = change.position.x / pageSize.width.toFloat()
                                val normY = change.position.y / pageSize.height.toFloat()
                                val closest = pageText.words.minByOrNull { w ->
                                    val dx = (normX - (w.normLeft + w.normRight) / 2f)
                                    val dy = (normY - (w.normTop + w.normBottom) / 2f)
                                    dx * dx + dy * dy
                                }
                                if (closest != null) {
                                    onUpdateSelection(closest.index)
                                }
                            }
                        }
                    }
            ) {
                // Background rendered page image
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    contentScale = ContentScale.FillWidth
                )

                // Overlaid Canvas for highlights and text selection
                Canvas(modifier = Modifier.matchParentSize()) {
                    val pageW = size.width
                    val pageH = size.height

                    // 1. Draw existing highlights
                    highlights.forEach { hl ->
                        val rects = parseRectsJson(hl.rectsJson)
                        val colorInt = runCatching { AndroidColor.parseColor(hl.colorHex) }.getOrDefault(0xFFFEF08A.toInt())
                        val hlFill = Color(colorInt).copy(alpha = 0.48f)
                        val hlBorder = Color(colorInt).copy(alpha = 0.85f)

                        rects.forEach { r ->
                            val left = r.l * pageW
                            val top = r.t * pageH
                            val width = (r.r - r.l) * pageW
                            val height = (r.b - r.t) * pageH

                            drawRoundRect(
                                color = hlFill,
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(width, height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                            )
                            drawRoundRect(
                                color = hlBorder,
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(width, height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f)
                            )
                        }
                    }

                    // 2. Draw current text selection
                    if (isPageSelected && selectedWords.isNotEmpty()) {
                        val selectionRects = wordsToMergedRects(selectedWords)
                        selectionRects.forEach { r ->
                            val left = r.l * pageW
                            val top = r.t * pageH
                            val width = (r.r - r.l) * pageW
                            val height = (r.b - r.t) * pageH

                            drawRoundRect(
                                color = Color(0x666366F1), // Semi-transparent Indigo
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(width, height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                            )
                            drawRoundRect(
                                color = Color(0xFF6366F1),
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(width, height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f)
                            )
                        }

                        // Draw selection handles at start and end
                        val firstWord = selectedWords.first()
                        val lastWord = selectedWords.last()

                        val startX = firstWord.normLeft * pageW
                        val startY = firstWord.normBottom * pageH
                        val endX = lastWord.normRight * pageW
                        val endY = lastWord.normBottom * pageH

                        // Start handle teardrop
                        drawCircle(
                            color = Color(0xFF4F46E5),
                            radius = 10f,
                            center = Offset(startX, startY + 10f)
                        )
                        drawLine(
                            color = Color(0xFF4F46E5),
                            start = Offset(startX, firstWord.normTop * pageH),
                            end = Offset(startX, startY + 10f),
                            strokeWidth = 3f
                        )

                        // End handle teardrop
                        drawCircle(
                            color = Color(0xFF4F46E5),
                            radius = 10f,
                            center = Offset(endX, endY + 10f)
                        )
                        drawLine(
                            color = Color(0xFF4F46E5),
                            start = Offset(endX, lastWord.normTop * pageH),
                            end = Offset(endX, endY + 10f),
                            strokeWidth = 3f
                        )
                    }
                }

                // Note badges for highlights that have annotations
                if (pageSize.width > 0 && pageSize.height > 0) {
                    highlights.forEach { hl ->
                        val hasAnnotation = annotations.any { it.highlightId == hl.id && it.note.isNotBlank() }
                        if (hasAnnotation) {
                            val rects = parseRectsJson(hl.rectsJson)
                            val firstRect = rects.firstOrNull()
                            if (firstRect != null) {
                                val badgeX = (firstRect.r * pageSize.width.toFloat()).coerceAtMost(pageSize.width.toFloat() - 24)
                                val badgeY = (firstRect.t * pageSize.height.toFloat()).coerceAtLeast(0f)
                                Box(
                                    modifier = Modifier
                                        .offset(x = (badgeX / LocalContext.current.resources.displayMetrics.density).dp,
                                                y = (badgeY / LocalContext.current.resources.displayMetrics.density).dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Ink.indigo)
                                        .clickable { onTapHighlight(hl) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    StudyIcon("description", Color.White, size = 11)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// EXPLAIN WITH AI DIALOG (Feature 4)
// -------------------------------------------------------------

@Composable
fun ExplainWithAiDialog(
    s: DemoState,
    selectedText: String,
    material: Material,
    pageNumber: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Simple", "Detailed", "Example", "Key Terms")
    var explainResult by remember { mutableStateOf<PdfExplainDto?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun fetchExplanation() {
        isLoading = true
        errorMessage = null
        s.explainPdfPassageWithBackend(
            selectedText = selectedText,
            chapterId = s.chapterId.ifBlank { null },
            materialId = material.id,
            pageNumber = pageNumber,
            style = "simple",
            onSuccess = { dto ->
                explainResult = dto
                isLoading = false
            },
            onError = { err ->
                errorMessage = err
                isLoading = false
            }
        )
    }

    LaunchedEffect(selectedText) {
        fetchExplanation()
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Ink.surface),
            border = BorderStroke(1.dp, Ink.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudyIcon("auto_awesome", Ink.indigo, size = 22)
                        Txt("Explain with AI", 17, Ink.text, FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        StudyIcon("close", Ink.muted, size = 20)
                    }
                }

                Gap(10)

                // Selected passage preview
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Ink.low,
                    border = BorderStroke(1.dp, Ink.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Txt("Selected Passage (Page $pageNumber):", 11, Ink.muted, FontWeight.SemiBold)
                        Gap(4)
                        Txt("\"${selectedText.take(180)}${if (selectedText.length > 180) "..." else ""}\"", 12, Ink.text, lines = 3)
                    }
                }

                Gap(12)

                // 4 Tabs (Simple, Detailed, Example, Key Terms)
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Ink.surface,
                    contentColor = Ink.indigo,
                    divider = { HorizontalDivider(color = Ink.border) }
                ) {

                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = {
                                Txt(
                                    title,
                                    12,
                                    if (selectedTab == index) Ink.indigo else Ink.muted,
                                    if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }

                Gap(12)

                // Content area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 260.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when {
                        isLoading -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(color = Ink.indigo, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                                Gap(12)
                                Txt("Analyzing passage with StudySnap AI...", 13, Ink.muted)
                            }
                        }
                        errorMessage != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                StudyIcon("error_outline", Ink.error, size = 32)
                                Gap(8)
                                Txt("AI Explanation Failed", 14, Ink.text, FontWeight.Bold)
                                Gap(4)
                                Txt(errorMessage ?: "Unknown error", 12, Ink.muted, align = androidx.compose.ui.text.style.TextAlign.Center)
                                Gap(14)
                                StudyButton("Try Again", icon = "refresh") { fetchExplanation() }
                            }
                        }
                        explainResult != null -> {
                            val res = explainResult!!
                            val tabContent = when (selectedTab) {
                                0 -> res.simple
                                1 -> res.detailed
                                2 -> res.example
                                3 -> res.terms
                                else -> res.explanation
                            }

                            Column {
                                Txt(
                                    tabContent.ifBlank { res.explanation },
                                    13,
                                    Ink.text,
                                    FontWeight.Normal
                                )

                                // Genuine Document Citations
                                if (res.citations.isNotEmpty()) {
                                    Gap(14)
                                    HorizontalDivider(color = Ink.border)
                                    Gap(8)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StudyIcon("menu_book", Ink.indigo, size = 14)
                                        Spacer(Modifier.width(6.dp))
                                        Txt("Grounded Document Citations", 11, Ink.indigo, FontWeight.Bold)
                                    }
                                    Gap(6)
                                    res.citations.take(2).forEach { cit ->
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Ink.low,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                Txt("${cit.filename} • ${cit.locationLabel}", 10, Ink.indigo, FontWeight.SemiBold)
                                                if (cit.excerpt.isNotBlank()) {
                                                    Txt(cit.excerpt, 10, Ink.muted, lines = 2)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Gap(16)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (explainResult != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val res = explainResult!!
                                    val tabContent = when (selectedTab) {
                                        0 -> res.simple
                                        1 -> res.detailed
                                        2 -> res.example
                                        3 -> res.terms
                                        else -> res.explanation
                                    }
                                    clipboardManager.setText(AnnotatedString(tabContent.ifBlank { res.explanation }))
                                    Toast.makeText(context, "Explanation copied to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                StudyIcon("content_copy", Ink.indigo, size = 15)
                                Spacer(Modifier.width(4.dp))
                                Txt("Copy", 11, Ink.indigo, FontWeight.Medium)
                            }

                            OutlinedButton(
                                onClick = {
                                    val res = explainResult!!
                                    val tabContent = when (selectedTab) {
                                        0 -> res.simple
                                        1 -> res.detailed
                                        2 -> res.example
                                        3 -> res.terms
                                        else -> res.explanation
                                    }
                                    val tabName = tabs.getOrElse(selectedTab) { "Explanation" }
                                    val comment = "### AI Explanation ($tabName)\n\n${tabContent.ifBlank { res.explanation }}"
                                    val targetChapter = s.subjects.flatMap { it.chapters }.find { it.id == s.chapterId } ?: s.subjects.flatMap { it.chapters }.firstOrNull()
                                    if (targetChapter != null) {
                                        val saved = s.saveHighlightToSmartNotes(
                                            highlightText = selectedText,
                                            documentName = material.name,
                                            pageNumber = pageNumber,
                                            targetChapter = targetChapter,
                                            customComment = comment
                                        )
                                        if (saved) {
                                            Toast.makeText(context, "Saved explanation to ${targetChapter.name} notes!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Already in notes.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                StudyIcon("bookmark_add", Ink.indigo, size = 15)
                                Spacer(Modifier.width(4.dp))
                                Txt("Save to Notes", 11, Ink.indigo, FontWeight.Medium)
                            }
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    StudyButton("Done", icon = "check") { onDismiss() }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// SAVE TO SMART NOTES DIALOG (Feature 5)
// -------------------------------------------------------------

@Composable
fun SaveToSmartNotesDialog(
    s: DemoState,
    material: Material,
    passage: String,
    pageNumber: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var customComment by remember { mutableStateOf("") }
    val availableChapters = remember(s.subjects) {
        s.subjects.flatMap { it.chapters }
    }
    var selectedChapter by remember {
        mutableStateOf(
            availableChapters.find { it.id == s.chapterId } ?: availableChapters.firstOrNull()
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Ink.surface),
            border = BorderStroke(1.dp, Ink.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudyIcon("bookmark_add", Ink.indigo, size = 22)
                        Txt("Save to Smart Notes", 17, Ink.text, FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        StudyIcon("close", Ink.muted, size = 20)
                    }
                }

                Gap(12)

                Txt("Target Chapter:", 12, Ink.muted, FontWeight.SemiBold)
                Gap(4)
                if (availableChapters.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(availableChapters) { ch ->
                            val isSel = ch.id == selectedChapter?.id
                            FilterChip(
                                selected = isSel,
                                onClick = { selectedChapter = ch },
                                label = { Txt(ch.name.ifBlank { "Chapter ${ch.number}" }, 11, if (isSel) Ink.indigo else Ink.text) }
                            )
                        }
                    }
                }

                Gap(12)

                Txt("Passage to Insert:", 12, Ink.muted, FontWeight.SemiBold)
                Gap(4)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Ink.low,
                    border = BorderStroke(1.dp, Ink.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Txt("\"${passage.take(180)}${if (passage.length > 180) "..." else ""}\"", 12, Ink.text, lines = 3)
                        Gap(4)
                        Txt("Source: ${material.name} (Page $pageNumber)", 10, Ink.indigo, FontWeight.Medium)
                    }
                }

                Gap(12)

                Txt("Personal Commentary / Notes (Optional):", 12, Ink.muted, FontWeight.SemiBold)
                Gap(4)
                OutlinedTextField(
                    value = customComment,
                    onValueChange = { customComment = it },
                    placeholder = { Txt("Add your personal study thoughts or key takeaways...", 12, Ink.muted) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Ink.indigo,
                        unfocusedBorderColor = Ink.border,
                        focusedTextColor = Ink.text,
                        unfocusedTextColor = Ink.text
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                Gap(18)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Txt("Cancel", 13, Ink.muted)
                    }
                    StudyButton("Save to Notes", icon = "check") {
                        val ch = selectedChapter
                        if (ch != null) {
                            val success = s.saveHighlightToSmartNotes(
                                highlightText = passage,
                                documentName = material.name,
                                pageNumber = pageNumber,
                                targetChapter = ch,
                                customComment = customComment.ifBlank { null }
                            )
                            if (success) {
                                Toast.makeText(context, "Saved to ${ch.name} notes!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else {
                                Toast.makeText(context, "This passage is already in notes.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// ANNOTATION EDITOR DIALOG (Feature 3)
// -------------------------------------------------------------

@Composable
fun AnnotationEditorDialog(
    highlight: PdfHighlightEntity,
    existingNote: String,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var noteText by remember { mutableStateOf(existingNote) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Ink.surface),
            border = BorderStroke(1.dp, Ink.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudyIcon("edit_note", Ink.indigo, size = 22)
                        Txt("Annotation Note", 17, Ink.text, FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        StudyIcon("close", Ink.muted, size = 20)
                    }
                }

                Gap(10)

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Ink.low,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Txt("Highlighted Passage (Page ${highlight.pageNumber}):", 11, Ink.muted, FontWeight.SemiBold)
                        Gap(2)
                        Txt("\"${highlight.selectedText.take(140)}${if (highlight.selectedText.length > 140) "..." else ""}\"", 12, Ink.text, lines = 2)
                    }
                }

                Gap(12)

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    placeholder = { Txt("Write your study notes, reflections, or reminders here...", 13, Ink.muted) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Ink.indigo,
                        unfocusedBorderColor = Ink.border,
                        focusedTextColor = Ink.text,
                        unfocusedTextColor = Ink.text
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                Gap(18)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (existingNote.isNotBlank()) {
                        TextButton(onClick = onDelete) {
                            Txt("Delete Note", 12, Ink.error)
                        }
                    } else {
                        Spacer(Modifier.width(8.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss) {
                            Txt("Cancel", 12, Ink.muted)
                        }
                        StudyButton("Save Note", icon = "check") {
                            onSave(noteText)
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// HIGHLIGHT ACTIONS BOTTOM SHEET
// -------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HighlightActionsBottomSheet(
    highlight: PdfHighlightEntity,
    annotation: PdfAnnotationEntity?,
    onChangeColor: (String) -> Unit,
    onEditAnnotation: () -> Unit,
    onExplainWithAi: () -> Unit,
    onSaveToNotes: () -> Unit,
    onDeleteHighlight: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Ink.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Txt("Highlight Actions (Page ${highlight.pageNumber})", 16, Ink.text, FontWeight.Bold)
            Gap(6)
            Txt("\"${highlight.selectedText.take(140)}${if (highlight.selectedText.length > 140) "..." else ""}\"", 12, Ink.muted, lines = 2)

            if (annotation != null && annotation.note.isNotBlank()) {
                Gap(8)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Ink.low,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        StudyIcon("description", Ink.indigo, size = 16)
                        Spacer(Modifier.width(8.dp))
                        Txt(annotation.note, 12, Ink.text, lines = 2)
                    }
                }
            }

            Gap(14)
            Txt("Change Color:", 12, Ink.muted, FontWeight.SemiBold)
            Gap(6)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                HighlightColors.forEach { col ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(col.color)
                            .border(2.dp, if (hlMatchesColor(highlight.colorHex, col.hex)) Ink.indigo else col.borderColor, CircleShape)
                            .clickable { onChangeColor(col.hex) }
                    )
                }
            }

            Gap(16)
            HorizontalDivider(color = Ink.border)
            Gap(8)

            // Actions list
            ListItem(
                headlineContent = { Txt(if (annotation != null) "Edit Annotation Note" else "Add Annotation Note", 14, Ink.text, FontWeight.Medium) },
                leadingContent = { StudyIcon("edit_note", Ink.indigo, size = 20) },
                modifier = Modifier.clickable { onEditAnnotation() }
            )

            ListItem(
                headlineContent = { Txt("Explain with AI", 14, Ink.text, FontWeight.Medium) },
                leadingContent = { StudyIcon("auto_awesome", Ink.indigo, size = 20) },
                modifier = Modifier.clickable { onExplainWithAi() }
            )

            ListItem(
                headlineContent = { Txt("Save to Smart Notes", 14, Ink.text, FontWeight.Medium) },
                leadingContent = { StudyIcon("bookmark_add", Ink.indigo, size = 20) },
                modifier = Modifier.clickable { onSaveToNotes() }
            )

            ListItem(
                headlineContent = { Txt("Remove Highlight", 14, Ink.error, FontWeight.Medium) },
                leadingContent = { StudyIcon("delete_outline", Ink.error, size = 20) },
                modifier = Modifier.clickable { onDeleteHighlight() }
            )

            Gap(20)
        }
    }
}

fun hlMatchesColor(hex1: String, hex2: String): Boolean =
    hex1.trim().replace("#", "").equals(hex2.trim().replace("#", ""), ignoreCase = true)

// -------------------------------------------------------------
// HIGHLIGHTS & ANNOTATIONS LIBRARY PANEL (Feature 6)
// -------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HighlightsLibrarySheet(
    s: DemoState,
    material: Material,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterColor by remember { mutableStateOf<String?>(null) }
    var onlyWithNotes by remember { mutableStateOf(false) }

    val filteredHighlights = remember(s.pdfHighlights, s.pdfAnnotations, searchQuery, selectedFilterColor, onlyWithNotes) {
        s.pdfHighlights.filter { hl ->
            val matchesQuery = searchQuery.isBlank() ||
                hl.selectedText.contains(searchQuery, ignoreCase = true) ||
                s.pdfAnnotations.any { it.highlightId == hl.id && it.note.contains(searchQuery, ignoreCase = true) }

            val matchesColor = selectedFilterColor == null || hlMatchesColor(hl.colorHex, selectedFilterColor!!)
            val matchesNotes = !onlyWithNotes || s.pdfAnnotations.any { it.highlightId == hl.id && it.note.isNotBlank() }

            matchesQuery && matchesColor && matchesNotes
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Ink.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .fillMaxHeight(0.85f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudyIcon("collections_bookmark", Ink.indigo, size = 22)
                    Txt("Highlights & Annotations", 17, Ink.text, FontWeight.Bold)
                }
                Surface(
                    shape = CircleShape,
                    color = Ink.low,
                    border = BorderStroke(1.dp, Ink.border)
                ) {
                    Txt("${filteredHighlights.size} found", 11, Ink.muted, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }

            Gap(12)

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Txt("Search highlights or notes...", 13, Ink.muted) },
                leadingIcon = { StudyIcon("search", Ink.muted, size = 18) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            StudyIcon("close", Ink.muted, size = 16)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Ink.indigo,
                    unfocusedBorderColor = Ink.border,
                    focusedTextColor = Ink.text,
                    unfocusedTextColor = Ink.text
                ),
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            Gap(10)

            // Filter chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    FilterChip(
                        selected = selectedFilterColor == null && !onlyWithNotes,
                        onClick = {
                            selectedFilterColor = null
                            onlyWithNotes = false
                        },
                        label = { Txt("All", 11) }
                    )
                }
                items(HighlightColors) { col ->
                    val isSel = selectedFilterColor != null && hlMatchesColor(selectedFilterColor!!, col.hex)
                    FilterChip(
                        selected = isSel,
                        onClick = {
                            selectedFilterColor = if (isSel) null else col.hex
                        },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(col.color)
                                        .border(1.dp, col.borderColor, CircleShape)
                                )
                                Spacer(Modifier.width(6.dp))
                                Txt(col.name, 11)
                            }
                        }
                    )
                }
                item {
                    FilterChip(
                        selected = onlyWithNotes,
                        onClick = { onlyWithNotes = !onlyWithNotes },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StudyIcon("description", Ink.indigo, size = 12)
                                Spacer(Modifier.width(4.dp))
                                Txt("With Notes", 11)
                            }
                        }
                    )
                }
            }

            Gap(12)
            HorizontalDivider(color = Ink.border)
            Gap(8)

            // List of Highlights
            if (filteredHighlights.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StudyIcon("bookmark_border", Ink.muted, size = 40)
                        Gap(8)
                        Txt("No highlights found", 14, Ink.text, FontWeight.SemiBold)
                        Txt("Long-press text in the PDF viewer to highlight and annotate.", 12, Ink.muted)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    items(filteredHighlights, key = { it.id }) { hl ->
                        val ann = s.pdfAnnotations.firstOrNull { it.highlightId == hl.id }
                        val colorInt = runCatching { AndroidColor.parseColor(hl.colorHex) }.getOrDefault(0xFFFEF08A.toInt())

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToPage(hl.pageNumber) },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Ink.low),
                            border = BorderStroke(1.dp, Ink.border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Left color bar
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(colorInt))
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Ink.surface,
                                            border = BorderStroke(0.5.dp, Ink.border)
                                        ) {
                                            Txt("Page ${hl.pageNumber}", 10, Ink.indigo, FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    val targetChapter = s.subjects.flatMap { it.chapters }.find { it.id == s.chapterId } ?: s.subjects.flatMap { it.chapters }.firstOrNull()
                                                    if (targetChapter != null) {
                                                        val saved = s.saveHighlightToSmartNotes(
                                                            highlightText = hl.selectedText,
                                                            documentName = material.name,
                                                            pageNumber = hl.pageNumber,
                                                            targetChapter = targetChapter,
                                                            customComment = ann?.note
                                                        )
                                                        if (saved) {
                                                            Toast.makeText(context, "Saved to ${targetChapter.name} notes!", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, "Already in notes.", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                StudyIcon("bookmark_add", Ink.indigo, size = 16)
                                            }
                                            IconButton(
                                                onClick = { s.deletePdfHighlight(hl.id) },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                StudyIcon("delete_outline", Ink.muted, size = 16)
                                            }
                                        }
                                    }

                                    Gap(4)
                                    Txt("\"${hl.selectedText}\"", 12, Ink.text, FontWeight.Normal, lines = 3)

                                    if (ann != null && ann.note.isNotBlank()) {
                                        Gap(6)
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Ink.surface,
                                            border = BorderStroke(0.5.dp, Ink.border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.Top) {
                                                StudyIcon("edit_note", Ink.indigo, size = 14)
                                                Spacer(Modifier.width(6.dp))
                                                Txt(ann.note, 11, Ink.text, FontWeight.Normal)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Gap(16)
        }
    }
}
