package com.studysnap.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import kotlin.math.sin

// Opt-in roles: legacy Txt, Panel, Action and Page keep their existing defaults.
object StudySpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val page = 20.dp
    val touch = 48.dp
}

object StudyRadius {
    const val small = 8
    const val control = 18
    const val card = 22
    const val hero = 30
    const val dialog = 20
}

object StudyIcons {
    const val small = 16
    const val inline = 20
    const val standard = 24
    const val feature = 32
}

object StudyType {
    private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
        TextStyle(fontFamily = Jakarta, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)
    val hero = style(32, 40, FontWeight.ExtraBold, -0.8f)
    val screen = style(26, 34, FontWeight.Bold, -0.6f)
    val section = style(20, 28, FontWeight.Bold, -0.4f)
    val item = style(16, 24, FontWeight.SemiBold)
    val body = style(14, 22)
    val reading = style(16, 26)
    val metadata = style(12, 18)
    val label = style(13, 20, FontWeight.SemiBold)
}

/** One-line preview of markdown: drops headings and rules, strips bullet/bold markers. */
fun plainPreview(md: String): String =
    md.lines().map { it.trim() }
        .filter { it.isNotBlank() && !it.startsWith("#") && !it.matches(Regex("[-*_]{3,}")) }
        .joinToString(" ") { it.trimStart('-', '*', '•', ' ').replace("**", "") }
        .ifBlank { md.replace("#", "").trim() }

/** "24 Nov 2026" for the given time (default now). */
fun addedDate(millis: Long = System.currentTimeMillis()): String =
    java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(millis))

/** Older materials were saved with a frozen "Added just now"; show their real date from the m<epoch> id. */
fun materialDetail(id: String, detail: String): String {
    val millis = id.removePrefix("m").takeWhile(Char::isDigit).toLongOrNull()
    return if (detail.contains("Added just now") && millis != null && millis > 1_000_000_000_000L)
        detail.replace("Added just now", "Added ${addedDate(millis)}") else detail
}

/** "1 File", "2 Files" */
fun plural(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"

@Composable fun StudyText(text: String, modifier: Modifier = Modifier,
    style: TextStyle = StudyType.body, color: Color = Ink.text, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color = color, style = style, maxLines = maxLines,
        overflow = if(maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis)
}

object StudyAmbient {
    // Static, controlled backgrounds; no backdrop blur or extra animation layers.
    val wash = Brush.linearGradient(listOf(Color(0xFF202B49), Color(0xFF2B2850), Color(0xFF1B233D)))
    val workspace = Brush.verticalGradient(listOf(Ink.cool, Ink.bg, Ink.bg))
    val flagship = Brush.linearGradient(listOf(Color(0xFF29214B), Color(0xFF131D37), Color(0xFF242B60)))
    val luminousEdge = Brush.linearGradient(listOf(Ink.violet.copy(alpha=.65f), Ink.border.copy(alpha=.3f), Ink.cyan.copy(alpha=.28f)))
    val cyanEdge = Brush.horizontalGradient(listOf(Color.Transparent, Ink.cyan.copy(alpha=.22f), Color.Transparent))
    val glass = Brush.linearGradient(listOf(Ink.reading, Ink.surface))
    // Soft aurora glows behind every screen (infinite x resolves to the right edge)
    val auroraViolet = Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(alpha=.30f), Color.Transparent), center=Offset(0f,0f), radius=1150f)
    val auroraCyan = Brush.radialGradient(listOf(Color(0xFF06B6D4).copy(alpha=.16f), Color.Transparent), center=Offset(Float.POSITIVE_INFINITY,280f), radius=950f)
}

enum class StudySurfaceRole { Flat, Standard, Interactive, Hero, Flagship, Reading, Callout, Glass }

@Composable fun StudySurface(modifier: Modifier = Modifier, role: StudySurfaceRole = StudySurfaceRole.Standard,
    onClick: (() -> Unit)? = null, ambient: Brush? = null, color: Color? = null, padding: Int? = null,
    content: @Composable ColumnScope.() -> Unit) {
    val elevation = when(role) {
        StudySurfaceRole.Interactive -> 1.dp
        StudySurfaceRole.Flagship -> 8.dp
        StudySurfaceRole.Hero -> 4.dp
        StudySurfaceRole.Glass -> 2.dp
        else -> 0.dp
    }
    val radius = when(role) {
        StudySurfaceRole.Flat -> StudyRadius.small
        StudySurfaceRole.Reading -> StudyRadius.card
        StudySurfaceRole.Hero, StudySurfaceRole.Flagship -> StudyRadius.hero
        StudySurfaceRole.Callout -> StudyRadius.control
        else -> StudyRadius.card
    }
    val fill = when(role) {
        StudySurfaceRole.Flat -> Color.Transparent
        StudySurfaceRole.Reading -> Ink.reading
        StudySurfaceRole.Callout -> Ink.low
        else -> Ink.surface
    }
    val border = when(role) {
        StudySurfaceRole.Standard, StudySurfaceRole.Interactive -> Ink.border.copy(alpha=.65f)
        StudySurfaceRole.Glass, StudySurfaceRole.Hero -> Ink.outline.copy(alpha=.35f)
        StudySurfaceRole.Reading -> Ink.border.copy(alpha=.5f)
        else -> Color.Transparent
    }
    Panel(modifier, color=color ?: fill, radius=radius, border=border,
        padding=padding ?: if(role==StudySurfaceRole.Flat)0 else if(role==StudySurfaceRole.Hero)24 else 16,
        onClick=onClick, elevation=elevation,
        borderBrush=if(role==StudySurfaceRole.Flagship)StudyAmbient.luminousEdge else null,
        backgroundBrush=ambient ?: when(role){StudySurfaceRole.Glass->StudyAmbient.glass;StudySurfaceRole.Flagship->StudyAmbient.flagship;else->null}, content=content)
}

enum class StudyButtonRole { Primary, Secondary, Outlined, Tertiary, Destructive }

@Composable fun StudyButton(text: String, modifier: Modifier = Modifier, icon: String? = null,
    role: StudyButtonRole = StudyButtonRole.Primary, enabled: Boolean = true, onClick: () -> Unit) {
    val quiet = role in listOf(StudyButtonRole.Secondary, StudyButtonRole.Outlined, StudyButtonRole.Tertiary)
    Action(text, modifier, icon, secondary=quiet, enabled=enabled, gradient=role==StudyButtonRole.Primary,
        color=if(role==StudyButtonRole.Destructive)Ink.dangerFill else Ink.actionFill,
        radius=StudyRadius.control, secondaryColor=Ink.indigo,
        secondaryBackground=when(role) {
            StudyButtonRole.Tertiary -> Color.Transparent
            StudyButtonRole.Outlined -> Ink.surface
            else -> Ink.high
        },
        outline=if(role==StudyButtonRole.Outlined)Ink.indigo.copy(alpha=.45f) else null,
        elevation=if(quiet)0.dp else 2.dp, onClick=onClick)
}

@Composable fun StudyPage(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Page(modifier, padding=StudySpacing.page.value.toInt(), content=content)

@Composable fun StudyIcon(name: String, color: Color = Ink.indigo, size: Int = StudyIcons.standard) =
    Glyph(name, color, size)

// Allocates real space instead of expanding invisible targets into adjacent controls.
@Composable fun StudyIconButton(icon: String, label: String, color: Color = Ink.muted, onClick: () -> Unit) =
    IconTap(icon, label, color, targetSize=StudySpacing.touch.value.toInt(), action=onClick)


// Static Compose artwork: decorative only, with no image, network or animation dependency.
@Composable fun StudyAcademicArt(modifier: Modifier = Modifier, books: Boolean = false) {
    androidx.compose.foundation.Canvas(modifier) {
        val unit = size.minDimension / 120f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(Ink.iris.copy(alpha=.09f), size.minDimension * .48f)
        if(books) {
            for(i in 0..2) {
                val y = cy + (22 - i * 25) * unit
                drawRoundRect(Ink.indigo.copy(alpha=.14f), androidx.compose.ui.geometry.Offset(cx-40*unit,y+5*unit), androidx.compose.ui.geometry.Size(82*unit,23*unit), androidx.compose.ui.geometry.CornerRadius(5*unit))
                drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Ink.iris,Ink.indigo)), androidx.compose.ui.geometry.Offset(cx-43*unit,y), androidx.compose.ui.geometry.Size(82*unit,23*unit), androidx.compose.ui.geometry.CornerRadius(5*unit))
                drawRoundRect(Color(0xFFBBB9D7), androidx.compose.ui.geometry.Offset(cx-39*unit,y+4*unit), androidx.compose.ui.geometry.Size(65*unit,14*unit), androidx.compose.ui.geometry.CornerRadius(3*unit))
                drawLine(Ink.iris.copy(alpha=.22f), androidx.compose.ui.geometry.Offset(cx-34*unit,y+11*unit), androidx.compose.ui.geometry.Offset(cx+22*unit,y+11*unit), unit)
            }
        } else {
            drawRoundRect(Ink.iris.copy(alpha=.16f), androidx.compose.ui.geometry.Offset(cx-39*unit,cy-29*unit), androidx.compose.ui.geometry.Size(72*unit,79*unit), androidx.compose.ui.geometry.CornerRadius(10*unit))
            drawRoundRect(Ink.high, androidx.compose.ui.geometry.Offset(cx-32*unit,cy-39*unit), androidx.compose.ui.geometry.Size(65*unit,83*unit), androidx.compose.ui.geometry.CornerRadius(8*unit))
            for(i in 0..3) drawRoundRect(Ink.iris.copy(alpha=if(i==0).3f else .16f), androidx.compose.ui.geometry.Offset(cx-21*unit,cy+(-23+i*16)*unit), androidx.compose.ui.geometry.Size((if(i==3)29 else 42)*unit,4*unit), androidx.compose.ui.geometry.CornerRadius(2*unit))
            drawLine(Ink.violet, androidx.compose.ui.geometry.Offset(cx+44*unit,cy-29*unit), androidx.compose.ui.geometry.Offset(cx+21*unit,cy+32*unit),9*unit,cap=androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Ink.cyan, androidx.compose.ui.geometry.Offset(cx+25*unit,cy+23*unit), androidx.compose.ui.geometry.Offset(cx+21*unit,cy+32*unit),9*unit)
        }
    }
}

@Composable fun StudyWordmark(size: Int = 22) {
    Text(androidx.compose.ui.text.buildAnnotatedString {
        append("Study")
        pushStyle(androidx.compose.ui.text.SpanStyle(color=Ink.primary)); append("Snap"); pop()
    },color=Ink.text,fontFamily=Jakarta,fontSize=size.sp,fontWeight=FontWeight.Bold)
}



