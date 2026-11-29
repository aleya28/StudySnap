package com.studysnap.app.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studysnap.app.ui.StudyIcon
import com.studysnap.app.ui.StudyText
import com.studysnap.app.ui.StudyType
import com.studysnap.app.ui.Ink
import java.util.regex.Pattern

/**
 * Parses markdown annotations into Compose AnnotatedString with rich styling:
 * Headings (H1, H2, H3), Bold, Italic, Underline, and Highlighting.
 */
fun parseMarkdownToAnnotatedString(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    val lines = text.split("\n")

    lines.forEachIndexed { index, line ->
        val trimmed = line.trimStart()
        when {
            trimmed.startsWith("# ") -> {
                val content = trimmed.removePrefix("# ").trim()
                builder.pushStyle(SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink.primary))
                appendFormattedInline(builder, content)
                builder.pop()
            }
            trimmed.startsWith("## ") -> {
                val content = trimmed.removePrefix("## ").trim()
                builder.pushStyle(SpanStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink.indigo))
                appendFormattedInline(builder, content)
                builder.pop()
            }
            trimmed.startsWith("### ") -> {
                val content = trimmed.removePrefix("### ").trim()
                builder.pushStyle(SpanStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink.actionFill))
                appendFormattedInline(builder, content)
                builder.pop()
            }
            trimmed.startsWith("> ") -> {
                val content = trimmed.removePrefix("> ").trim()
                builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = Ink.muted))
                appendFormattedInline(builder, content)
                builder.pop()
            }
            trimmed.startsWith("- [ ] ") || trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") -> {
                val isChecked = !trimmed.startsWith("- [ ] ")
                val content = trimmed.substring(6).trim()
                builder.append(if (isChecked) "☑ " else "☐ ")
                if (isChecked) {
                    builder.pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = Ink.muted))
                    appendFormattedInline(builder, content)
                    builder.pop()
                } else {
                    appendFormattedInline(builder, content)
                }
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                val content = trimmed.substring(2).trim()
                builder.append("• ")
                appendFormattedInline(builder, content)
            }
            Pattern.compile("^\\d+\\.\\s+").matcher(trimmed).find() -> {
                val match = Pattern.compile("^(\\d+\\.\\s+)").matcher(trimmed)
                if (match.find()) {
                    val prefix = match.group(1) ?: ""
                    val content = trimmed.substring(prefix.length).trim()
                    builder.append(prefix)
                    appendFormattedInline(builder, content)
                } else {
                    appendFormattedInline(builder, line)
                }
            }
            else -> {
                appendFormattedInline(builder, line)
            }
        }
        if (index < lines.size - 1) {
            builder.append("\n")
        }
    }

    return builder.toAnnotatedString()
}

/**
 * Formats inline bold (**), italic (*), underline (<u>), and highlight (<mark> or ==).
 */
private fun appendFormattedInline(builder: AnnotatedString.Builder, text: String) {
    // Regex for bold, italic, underline, highlight, citations
    val regex = Regex("""(\*\*([^*]+)\*\*)|(\*([^*]+)\*)|(<u>([^<]+)</u>)|(<mark>([^<]+)</mark>)|(==([^=]+)==)|(\[Doc:\s*([^\]]+)\])""")
    var currentIndex = 0

    val matches = regex.findAll(text)
    for (match in matches) {
        if (match.range.first > currentIndex) {
            builder.append(text.substring(currentIndex, match.range.first))
        }

        when {
            // Bold: **...**
            match.groups[1] != null -> {
                val content = match.groups[2]?.value.orEmpty()
                builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Ink.primary))
                builder.append(content)
                builder.pop()
            }
            // Italic: *...*
            match.groups[3] != null -> {
                val content = match.groups[4]?.value.orEmpty()
                builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                builder.append(content)
                builder.pop()
            }
            // Underline: <u>...</u>
            match.groups[5] != null -> {
                val content = match.groups[6]?.value.orEmpty()
                builder.pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                builder.append(content)
                builder.pop()
            }
            // Highlight: <mark>...</mark> or ==...==
            match.groups[7] != null || match.groups[9] != null -> {
                val content = (match.groups[8] ?: match.groups[10])?.value.orEmpty()
                builder.pushStyle(SpanStyle(
                    background = Color(0xFFFEF08A),
                    color = Color(0xFF1E293B),
                    fontWeight = FontWeight.Medium
                ))
                builder.append(" $content ")
                builder.pop()
            }
            // Citation: [Doc: ...]
            match.groups[11] != null -> {
                val content = match.groups[12]?.value.orEmpty()
                builder.pushStyle(SpanStyle(
                    background = Ink.low,
                    color = Ink.indigo,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                ))
                builder.append(" [Doc: $content] ")
                builder.pop()
            }
        }

        currentIndex = match.range.last + 1
    }

    if (currentIndex < text.length) {
        builder.append(text.substring(currentIndex))
    }
}

/**
 * Interactive Markdown Viewer for clean reading mode.
 * Checklists are interactive: tapping toggles the item directly in the markdown.
 */
@Composable
fun InteractiveNoteViewer(
    content: String,
    onContentChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lines = remember(content) { content.split("\n") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEachIndexed { lineIndex, line ->
            val trimmed = line.trimStart()
            val isChecklist = trimmed.startsWith("- [ ] ") || trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ")

            if (isChecklist) {
                val isChecked = !trimmed.startsWith("- [ ] ")
                val itemText = trimmed.substring(6).trim()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val newPrefix = if (isChecked) "- [ ] " else "- [x] "
                            val updatedLines = lines.toMutableList()
                            updatedLines[lineIndex] = newPrefix + itemText
                            onContentChanged(updatedLines.joinToString("\n"))
                        }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudyIcon(
                        if (isChecked) "check_circle" else "radio_button_unchecked",
                        color = if (isChecked) Ink.indigo else Ink.muted,
                        size = 20
                    )
                    Text(
                        text = parseMarkdownToAnnotatedString(itemText),
                        style = TextStyle(
                            fontSize = 14.sp,
                            color = if (isChecked) Ink.muted else Ink.primary,
                            textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
                            lineHeight = 20.sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (trimmed.startsWith("# ")) {
                val h1Text = trimmed.removePrefix("# ").trim()
                Text(
                    text = parseMarkdownToAnnotatedString(h1Text),
                    style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink.primary),
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
            } else if (trimmed.startsWith("## ")) {
                val h2Text = trimmed.removePrefix("## ").trim()
                Text(
                    text = parseMarkdownToAnnotatedString(h2Text),
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink.indigo),
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            } else if (trimmed.startsWith("### ")) {
                val h3Text = trimmed.removePrefix("### ").trim()
                Text(
                    text = parseMarkdownToAnnotatedString(h3Text),
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink.actionFill),
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            } else if (trimmed.isNotBlank()) {
                Text(
                    text = parseMarkdownToAnnotatedString(line),
                    style = TextStyle(fontSize = 14.sp, color = Ink.primary, lineHeight = 22.sp)
                )
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/**
 * Rich Formatting Toolbar for Editing Mode.
 */
@Composable
fun RichNoteToolbar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onImproveAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Ink.surface)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarTextBtn("H1") { onValueChange(toggleLinePrefix(value, "# ")) }
        ToolbarTextBtn("H2") { onValueChange(toggleLinePrefix(value, "## ")) }
        ToolbarTextBtn("H3") { onValueChange(toggleLinePrefix(value, "### ")) }

        ToolbarIconBtn("format_bold", "Bold") {
            onValueChange(wrapSelection(value, "**", "**"))
        }
        ToolbarIconBtn("format_italic", "Italic") {
            onValueChange(wrapSelection(value, "*", "*"))
        }
        ToolbarIconBtn("format_underlined", "Underline") {
            onValueChange(wrapSelection(value, "<u>", "</u>"))
        }
        ToolbarIconBtn("highlight", "Highlight", tint = Color(0xFFD97706)) {
            onValueChange(wrapSelection(value, "<mark>", "</mark>"))
        }

        Box(Modifier.width(1.dp).height(20.dp).background(Ink.border))

        ToolbarIconBtn("format_list_bulleted", "Bullet List") {
            onValueChange(toggleLinePrefix(value, "- "))
        }
        ToolbarIconBtn("format_list_numbered", "Numbered List") {
            onValueChange(toggleLinePrefix(value, "1. "))
        }
        ToolbarIconBtn("checklist", "Checklist") {
            onValueChange(toggleLinePrefix(value, "- [ ] "))
        }

        Box(Modifier.width(1.dp).height(20.dp).background(Ink.border))

        ToolbarIconBtn("undo", "Undo", enabled = canUndo, onClick = onUndo)
        ToolbarIconBtn("redo", "Redo", enabled = canRedo, onClick = onRedo)

        Box(Modifier.width(1.dp).height(20.dp).background(Ink.border))

        // AI Improve Button
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Ink.low,
            border = BorderStroke(1.dp, Ink.indigo.copy(alpha = 0.3f)),
            modifier = Modifier.clickable(onClick = onImproveAi)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StudyIcon("auto_awesome", color = Ink.indigo, size = 16)
                Text("Improve", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink.indigo)
            }
        }
    }
}

@Composable
private fun ToolbarIconBtn(
    icon: String,
    contentDescription: String,
    enabled: Boolean = true,
    tint: Color = Ink.primary,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(36.dp)
    ) {
        StudyIcon(
            icon,
            color = if (enabled) tint else Ink.muted.copy(alpha = 0.4f),
            size = 18
        )
    }
}

@Composable
private fun ToolbarTextBtn(
    text: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink.primary)
    }
}

/**
 * Wraps currently selected text with prefix and suffix.
 * If no text is selected, inserts prefix and suffix at cursor.
 */
fun wrapSelection(value: TextFieldValue, prefix: String, suffix: String): TextFieldValue {
    val text = value.text
    val selection = value.selection

    return if (selection.start != selection.end) {
        val selectedText = text.substring(selection.start, selection.end)
        val newText = text.replaceRange(selection.start, selection.end, "$prefix$selectedText$suffix")
        TextFieldValue(
            text = newText,
            selection = TextRange(selection.start + prefix.length, selection.end + prefix.length)
        )
    } else {
        val insertPos = selection.start
        val newText = text.substring(0, insertPos) + prefix + suffix + text.substring(insertPos)
        TextFieldValue(
            text = newText,
            selection = TextRange(insertPos + prefix.length)
        )
    }
}

/**
 * Toggles line prefix (such as "# ", "## ", "- ", "- [ ] ") at the current line.
 */
fun toggleLinePrefix(value: TextFieldValue, linePrefix: String): TextFieldValue {
    val text = value.text
    val cursor = value.selection.start

    val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)).let { if (it == -1) 0 else it + 1 }
    val lineEnd = text.indexOf('\n', cursor).let { if (it == -1) text.length else it }
    val currentLine = text.substring(lineStart, lineEnd)

    val updatedLine = if (currentLine.startsWith(linePrefix)) {
        currentLine.removePrefix(linePrefix)
    } else {
        linePrefix + currentLine
    }

    val newText = text.substring(0, lineStart) + updatedLine + text.substring(lineEnd)
    val diff = updatedLine.length - currentLine.length
    return TextFieldValue(
        text = newText,
        selection = TextRange((cursor + diff).coerceIn(0, newText.length))
    )
}
