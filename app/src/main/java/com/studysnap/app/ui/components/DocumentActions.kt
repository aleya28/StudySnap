package com.studysnap.app.ui

import android.content.*
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.studysnap.app.R
import com.studysnap.app.data.*
import java.io.File

fun DemoState.openMaterial(m:Material) {
    val context=getApplication<android.app.Application>()
    if (m.uri.isBlank() && m.cloudPath.isNotBlank()) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) { message("File unavailable", "Sign in to download this file."); return }
        viewModelScope.launch {
            try {
                val file = MaterialCloudStorage(context, uid).download(m.cloudPath)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,m.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message("Unable to open file", "The file could not be downloaded or opened. Check your connection and try again.") }
        }
        return
    }
    runCatching {context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(m.uri),m.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))}
        .onFailure{message("Unable to open file","No compatible viewer is available, or the file is no longer accessible. Choose the file again from Add Study Material.")}
}
fun fileInfo(context:Context,uri:Uri):Pair<String,Long> {
    var name="Study material";var size=-1L
    context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use {c->if(c.moveToFirst()){name=c.getString(0);if(!c.isNull(1))size=c.getLong(1)}}
    return name to size
}
data class PdfOptions(val summary:Boolean=true,val points:Boolean=false,val notes:Boolean=false,val name:String="Chapter 1 Study Notes")

fun makePdf(context: Context, s: DemoState, options: PdfOptions, filename: String = "studysnap-notes.pdf"): File {
    val file = File(context.cacheDir, "exports/$filename")
    file.parentFile?.mkdirs()
    val document = PdfDocument()
    val normal = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.DEFAULT
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = normal }
    var pageNumber = 0
    var page: PdfDocument.Page? = null
    var y = 0f

    val dateFormatted = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date())
    val studentMeta = "${s.displayName.ifBlank { "Student" }} • ${s.university} • $dateFormatted"

    fun text(value: String, x: Float, yPos: Float, size: Float, color: Int = 0xFF464554.toInt(), bold: Boolean = false) {
        paint.textSize = size
        paint.color = color
        paint.typeface = if (bold) Typeface.create(normal, Typeface.BOLD) else normal
        page?.canvas?.drawText(value, x, yPos, paint)
    }

    fun finish() {
        page?.let { p ->
            paint.color = 0xFFD1D5DB.toInt()
            p.canvas.drawLine(40f, 796f, 555f, 796f, paint)
            text("StudySnap Academic Workspace • Private Student Copy", 40f, 814f, 8f, 0xFF6B7280.toInt(), false)
            text("Page $pageNumber", 515f, 814f, 8f, 0xFF6B7280.toInt(), false)
            document.finishPage(p)
        }
    }

    fun begin() {
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        if (pageNumber == 1) {
            text("▣ STUDYSNAP ACADEMIC NOTES", 40f, 44f, 10f, 0xFF4338CA.toInt(), true)
            text(s.contextLabel.take(45), 320f, 44f, 9f, 0xFF6B7280.toInt(), false)
            paint.color = 0xFF4338CA.toInt()
            page?.canvas?.drawLine(40f, 54f, 555f, 54f, paint)
            text(options.name.take(40), 40f, 82f, 18f, 0xFF111827.toInt(), true)
            text(studentMeta.take(65), 40f, 100f, 9.5f, 0xFF4B5563.toInt(), false)
            paint.color = 0xFFE5E7EB.toInt()
            page?.canvas?.drawLine(40f, 112f, 555f, 112f, paint)
            y = 135f
        } else {
            text("▣ STUDYSNAP • ${options.name.take(35)}", 40f, 44f, 8.5f, 0xFF6B7280.toInt(), false)
            text(s.contextLabel.take(35), 340f, 44f, 8.5f, 0xFF6B7280.toInt(), false)
            paint.color = 0xFFE5E7EB.toInt()
            page?.canvas?.drawLine(40f, 54f, 555f, 54f, paint)
            y = 76f
        }
    }

    fun lineBreak(amount: Float = 6f) {
        y += amount
    }

    fun writeTextWrapped(rawText: String, size: Float = 10.5f, color: Int = 0xFF374151.toInt(), bold: Boolean = false, indent: Float = 40f) {
        fun configure() {
            paint.textSize = size
            paint.typeface = if (bold) Typeface.create(normal, Typeface.BOLD) else normal
            paint.color = color
        }
        fun emit(line: String) {
            if (y > 765f) {
                finish()
                begin()
            }
            text(line, indent, y, size, color, bold)
            y += size * 1.55f
        }

        val maxWidth = 555f - indent
        for (paragraphLine in rawText.split('\n')) {
            val trimmedLine = paragraphLine.trim()
            if (trimmedLine.isEmpty()) {
                y += 6f
                continue
            }
            var current = ""
            for (word in trimmedLine.split(Regex("\\s+"))) {
                configure()
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                    continue
                }
                if (current.isNotEmpty()) {
                    emit(current)
                    current = ""
                }
                configure()
                var remaining = word
                while (remaining.isNotEmpty() && paint.measureText(remaining) > maxWidth) {
                    val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
                    emit(remaining.substring(0, count))
                    remaining = remaining.substring(count)
                    configure()
                }
                current = remaining
            }
            if (current.isNotEmpty()) {
                emit(current)
            }
        }
        y += 4f
    }

    fun sectionHeader(title: String) {
        if (y > 720f) {
            finish()
            begin()
        }
        y += 8f
        paint.color = 0xFFEEF2FF.toInt()
        page?.canvas?.drawRect(40f, y - 14f, 555f, y + 8f, paint)
        text(title.uppercase(), 46f, y, 11f, 0xFF3730A3.toInt(), true)
        y += 22f
    }

    fun formatMarkdown(content: String) {
        for (rawLine in content.lines()) {
            val line = cleanAiText(rawLine).trim()
            if (line.isEmpty()) {
                y += 4f
                continue
            }
            when {
                line.startsWith("# ") -> {
                    val h1 = line.removePrefix("# ").replace("**", "").trim()
                    y += 6f
                    writeTextWrapped(h1, size = 13f, color = 0xFF1E1B4B.toInt(), bold = true, indent = 40f)
                }
                line.startsWith("## ") -> {
                    val h2 = line.removePrefix("## ").replace("**", "").trim()
                    y += 4f
                    writeTextWrapped(h2, size = 12f, color = 0xFF312E81.toInt(), bold = true, indent = 40f)
                }
                line.startsWith("### ") -> {
                    val h3 = line.removePrefix("### ").replace("**", "").trim()
                    y += 3f
                    writeTextWrapped(h3, size = 11f, color = 0xFF4338CA.toInt(), bold = true, indent = 40f)
                }
                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> {
                    val bullet = line.removePrefix("- ").removePrefix("* ").removePrefix("• ").replace("**", "").trim()
                    writeTextWrapped("• $bullet", size = 10.5f, color = 0xFF374151.toInt(), bold = false, indent = 52f)
                }
                else -> {
                    val clean = line.replace("**", "")
                    writeTextWrapped(clean, size = 10.5f, color = 0xFF374151.toInt(), bold = false, indent = 40f)
                }
            }
        }
    }

    begin()

    var hasExportedAny = false

    if (options.summary) {
        val summary = s.chapter?.summary.orEmpty().trim()
        if (summary.isNotBlank() && !summary.contains("No documents uploaded", ignoreCase = true)) {
            sectionHeader("Chapter Summary")
            formatMarkdown(summary)
            hasExportedAny = true
        }
    }

    if (options.points) {
        val points = s.chapter?.let { s.keyPoints(it) }.orEmpty()
        if (points.isNotEmpty()) {
            sectionHeader("Key Points & Core Takeaways")
            points.forEach { pt ->
                writeTextWrapped("• ${pt.removePrefix("•").trim()}", size = 10.5f, color = 0xFF374151.toInt(), bold = false, indent = 52f)
            }
            hasExportedAny = true
        }
    }

    if (options.notes) {
        val notes = s.chapter?.notes.orEmpty().trim()
        if (notes.isNotBlank()) {
            sectionHeader("Personal Study Notes & Annotations")
            formatMarkdown(notes)
            hasExportedAny = true
        }
    }

    if (!hasExportedAny) {
        sectionHeader("Study Notes Overview")
        writeTextWrapped("No specific notes or summary have been saved for this chapter yet. Upload study slides or add chapter notes to include rich academic materials.", 11f, 0xFF6B7280.toInt(), false, 40f)
    }

    finish()
    file.outputStream().use { document.writeTo(it) }
    document.close()
    return file
}

fun renderPdf(file: File): Bitmap {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bitmap
            }
        }
    }
}

fun openPdfInViewer(context: Context, s: DemoState, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF with...").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        val m = Material(
            id = "exported_notes_${System.currentTimeMillis()}",
            name = file.name,
            detail = "Exported Study Notes",
            uri = file.absolutePath,
            mime = "application/pdf"
        )
        s.openMaterialViewer(m)
    }
}

fun sharePdf(context: Context, s: DemoState, options: PdfOptions = PdfOptions(name = "Chapter ${s.chapter?.number ?: 1} Study Notes"), recipient: String? = null) {
    runCatching {
        // Readable name for the recipient, e.g. "Chapter 2 Study Notes.pdf"
        val safeName = options.name.replace(Regex("""[\\/:*?"<>|]"""), "").trim().ifBlank { "StudySnap Notes" }
        val file = makePdf(context, s, options, "$safeName.pdf")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, options.name)
            putExtra(Intent.EXTRA_TEXT, "Here are my study notes for ${s.contextLabel} exported from StudySnap.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!recipient.isNullOrBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            }
        }
        val chooser = Intent.createChooser(intent, "Share Study Notes via...")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }.onFailure {
        s.message("Sharing unavailable", "The PDF could not be prepared for sharing: ${it.localizedMessage}")
    }
}
