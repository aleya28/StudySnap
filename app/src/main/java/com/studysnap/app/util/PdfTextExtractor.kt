package com.studysnap.app.util

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PdfWord(
    val text: String,
    val normLeft: Float,
    val normTop: Float,
    val normRight: Float,
    val normBottom: Float,
    val index: Int
)

data class PdfPageText(
    val pageIndex: Int,
    val words: List<PdfWord>,
    val fullText: String,
    val hasExtractableText: Boolean
)

object PdfTextExtractor {
    @Volatile
    private var isInitialized = false

    fun init(context: Context) {
        if (!isInitialized) {
            synchronized(this) {
                if (!isInitialized) {
                    try {
                        PDFBoxResourceLoader.init(context.applicationContext)
                        isInitialized = true
                    } catch (e: Exception) {
                        android.util.Log.w("PdfTextExtractor", "PDFBoxResourceLoader init: ${e.message}")
                    }
                }
            }
        }
    }

    suspend fun extractAllPages(context: Context, pdfFile: File): List<PdfPageText> = withContext(Dispatchers.IO) {
        init(context)
        val pages = mutableListOf<PdfPageText>()
        var document: PDDocument? = null
        try {
            document = PDDocument.load(pdfFile)
            val numPages = document.numberOfPages
            for (p in 0 until numPages) {
                val page = document.getPage(p)
                val cropBox = page.cropBox ?: page.mediaBox
                val pageWidth = cropBox.width.coerceAtLeast(1f)
                val pageHeight = cropBox.height.coerceAtLeast(1f)

                val words = mutableListOf<PdfWord>()
                val fullTextSb = StringBuilder()

                val stripper = object : PDFTextStripper() {
                    private var currentWord = StringBuilder()
                    private var wordLeft = 0f
                    private var wordTop = 0f
                    private var wordRight = 0f
                    private var wordBottom = 0f
                    private var inWord = false

                    init {
                        sortByPosition = true
                        startPage = p + 1
                        endPage = p + 1
                    }

                    override fun processTextPosition(text: TextPosition?) {
                        if (text == null) return
                        val ch = text.unicode
                        if (ch.isBlank()) {
                            flushWord()
                        } else {
                            val x = text.xDirAdj
                            val y = text.yDirAdj
                            val w = text.widthDirAdj
                            val h = text.heightDir


                            // Normalized coordinates [0.0, 1.0] relative to page dimensions
                            val charLeft = (x / pageWidth).coerceIn(0f, 1f)
                            val charTop = ((y - h) / pageHeight).coerceIn(0f, 1f)
                            val charRight = ((x + w) / pageWidth).coerceIn(0f, 1f)
                            val charBottom = (y / pageHeight).coerceIn(0f, 1f)

                            if (!inWord) {
                                inWord = true
                                wordLeft = charLeft
                                wordTop = charTop
                                wordRight = charRight
                                wordBottom = charBottom
                                currentWord.setLength(0)
                            } else {
                                wordLeft = minOf(wordLeft, charLeft)
                                wordTop = minOf(wordTop, charTop)
                                wordRight = maxOf(wordRight, charRight)
                                wordBottom = maxOf(wordBottom, charBottom)
                            }
                            currentWord.append(ch)
                        }
                        super.processTextPosition(text)
                    }

                    private fun flushWord() {
                        if (inWord && currentWord.isNotBlank()) {
                            val wordStr = currentWord.toString().trim()
                            if (wordStr.isNotEmpty()) {
                                val wordIdx = words.size
                                words.add(
                                    PdfWord(
                                        text = wordStr,
                                        normLeft = wordLeft,
                                        normTop = wordTop,
                                        normRight = wordRight,
                                        normBottom = wordBottom,
                                        index = wordIdx
                                    )
                                )
                                fullTextSb.append(wordStr).append(" ")
                            }
                        }
                        inWord = false
                        currentWord.setLength(0)
                    }

                    override fun writeParagraphEnd() {
                        flushWord()
                        super.writeParagraphEnd()
                    }

                    override fun writeLineSeparator() {
                        flushWord()
                        super.writeLineSeparator()
                    }
                }

                try {
                    stripper.getText(document)
                } catch (e: Exception) {
                    android.util.Log.w("PdfTextExtractor", "Page $p extraction warning: ${e.message}")
                }

                val hasExtractable = words.isNotEmpty()
                pages.add(
                    PdfPageText(
                        pageIndex = p,
                        words = words,
                        fullText = fullTextSb.toString().trim(),
                        hasExtractableText = hasExtractable
                    )
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("PdfTextExtractor", "Failed to extract PDF text", e)
        } finally {
            try {
                document?.close()
            } catch (ignored: Exception) {}
        }
        pages
    }
}
