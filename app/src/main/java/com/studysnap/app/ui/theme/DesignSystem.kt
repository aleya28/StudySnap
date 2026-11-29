package com.studysnap.app.ui

import androidx.compose.animation.core.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.studysnap.app.R

object Ink {
    val primary = Color(0xFFC4B5FD)
    val indigo = Color(0xFFB4B9FF)
    val academic = Color(0xFF332A66)
    val violet = Color(0xFFD8B4FE)
    val iris = Color(0xFF8B5CF6)
    val cyan = Color(0xFF67E8F9)
    val bg = Color(0xFF05060D)
    val cool = Color(0xFF0B0D1F)
    val text = Color(0xFFF5F5FA)
    val muted = Color(0xFFA3A9C4)
    val outline = Color(0xFF6B7394)
    val low = Color(0xFF101426)
    val container = Color(0xFF2A2357)
    val high = Color(0xFF1F2542)
    val border = Color(0xFF2E3558)
    val error = Color(0xFFFFADB8)
    val errorBg = Color(0xFF422334)
    val teal = Color(0xFF5EEAD4)
    val surface = Color(0xFF0F1326)
    val reading = Color(0xFF161B33)
    val actionFill = Color(0xFF7C3AED)
    val dangerFill = Color(0xFF9F1D45)
    val onAction = Color(0xFFFFFFFF)
    fun subjectAccent(value: Long) = lerp(Color(value), Color(0xFFE4DEFF), .42f)
    val gradient = Brush.linearGradient(listOf(Color(0xFF9333EA), Color(0xFF6366F1), Color(0xFF3B82F6)))
    val magenta = Color(0xFFF0ABFC)
    val progressGradient = Brush.horizontalGradient(listOf(Color(0xFFA855F7), Color(0xFF6366F1), Color(0xFF22D3EE)))
    val proGradient = Brush.linearGradient(listOf(Color(0xFF24214D), Color(0xFF353064), Color(0xFF443062)))
}

@OptIn(ExperimentalTextApi::class)
val Jakarta = FontFamily(
    *listOf(400,500,600,700,800).map { weight ->
        Font(R.font.plus_jakarta_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    }.toTypedArray()
)
val Symbols = FontFamily(Font(R.font.material_symbols))

@Composable
private fun pressScale(source: MutableInteractionSource, pressedScale: Float): Float {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, tween(110), label = "Press feedback")
    return scale
}

@Composable
fun StudySnapTheme(content: @Composable () -> Unit) {
    val base = TextStyle(fontFamily = Jakarta, color = Ink.text, fontSize = 14.sp, lineHeight = 22.sp)
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Ink.primary, secondary = Ink.violet, background = Ink.bg,
            surface = Ink.surface, surfaceContainer = Ink.surface, surfaceContainerHigh = Ink.reading,
            surfaceContainerLow = Ink.low, surfaceContainerHighest = Ink.high, surfaceVariant = Ink.low,
            onPrimary = Ink.bg, primaryContainer = Ink.container, onPrimaryContainer = Ink.text,
            onSecondary = Ink.bg, secondaryContainer = Ink.container, onSecondaryContainer = Ink.text,
            onBackground = Ink.text, onSurface = Ink.text, onSurfaceVariant = Ink.muted,
            outline = Ink.border, error = Ink.error, onError = Ink.bg),
        shapes = Shapes(extraSmall = RoundedCornerShape(StudyRadius.control.dp),
            small = RoundedCornerShape(StudyRadius.small.dp), medium = RoundedCornerShape(StudyRadius.card.dp),
            large = RoundedCornerShape(StudyRadius.dialog.dp), extraLarge = RoundedCornerShape(StudyRadius.dialog.dp)),
        typography = Typography(bodyLarge = base, bodyMedium = base, bodySmall = base.copy(fontSize = 12.sp, lineHeight = 18.sp),
            titleLarge = base.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
            labelLarge = base.copy(fontWeight = FontWeight.SemiBold))) { CompositionLocalProvider(LocalIndication provides ripple(color=Ink.indigo), content=content) }
}

@Composable
fun Txt(text: String, size: Int = 14, color: Color = Ink.text, weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier, align: TextAlign? = null, lines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color, fontSize = size.sp, fontWeight = weight, fontFamily = Jakarta,
        lineHeight = (size * 1.45).sp, maxLines = lines, overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        textAlign = align)
}
@Composable fun Title(text: String, size: Int = 20, modifier: Modifier = Modifier) = Txt(text, size, weight = FontWeight.SemiBold, modifier = modifier)
@Composable fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Ink.muted) = Txt(text, 11, color, modifier = modifier)
@Composable fun Gap(height: Int = 16) = Spacer(Modifier.height(height.dp))
@OptIn(ExperimentalLayoutApi::class)
@Composable fun WrappingActions(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalArrangement=Arrangement.spacedBy(4.dp)){content()}
}
@Composable fun Glyph(name: String, color: Color = Ink.indigo, size: Int = 22) {
    val iconTextSize = with(LocalDensity.current) { size.dp.toSp() }
    Text(symbolCodes[name] ?: symbolCodes.getValue("description"), Modifier.size(size.dp).clearAndSetSemantics {},
        color = color, fontFamily = Symbols, fontSize = iconTextSize, lineHeight = iconTextSize,
        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)), textAlign = TextAlign.Center)
}
@Composable fun IconTap(icon: String, label: String, color: Color = Ink.muted, targetSize: Int = 48, action: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = pressScale(interactionSource, .94f)
    Box(Modifier.size(targetSize.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
        .clickable(interactionSource = interactionSource, indication = ripple(color = Ink.indigo), role = Role.Button, onClick = action)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Glyph(icon, color) }
}
@Composable fun Logo(size: Int = 32) = Image(painterResource(R.drawable.studysnap_logo), "StudySnap", Modifier.size(size.dp))
@Composable fun Avatar(
    size: Int = 32,
    name: String = "",
    photoPath: String? = null,
    gradientBrush: Brush? = null,
    action: (() -> Unit)? = null
) {
    val bitmap = remember(photoPath) {
        if (!photoPath.isNullOrBlank()) {
            val file = java.io.File(photoPath)
            if (file.exists() && file.length() > 0L) {
                runCatching {
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                }.getOrNull()
            } else null
        } else null
    }

    Box(Modifier.size((if(action!=null)maxOf(size,48) else size).dp)
        .then(if(action!=null)Modifier.clip(CircleShape).clickable(role=Role.Button,onClick=action) else Modifier),contentAlignment=Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = if (name.isNotBlank()) "$name avatar" else "Profile avatar",
                modifier = Modifier
                    .size(size.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            val initials = name.trim().split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .map { it.first().uppercaseChar() }
                .joinToString("")
                .ifBlank { "S" }
            val gradient = gradientBrush ?: Brush.linearGradient(listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFF4F46E5)))
            Box(Modifier.size(size.dp).clip(CircleShape).background(gradient), contentAlignment = Alignment.Center) {
                Txt(initials, size = (size * 0.38f).toInt().coerceAtLeast(11), color = Color.White, weight = FontWeight.Bold)
            }
        }
    }
}
@Composable fun Stamp(icon: String, tint: Color = Ink.indigo, bg: Color = Ink.container, size: Int = 40) {
    Box(Modifier.size(size.dp).background(bg, RoundedCornerShape((size / 4).dp)), contentAlignment = Alignment.Center) { Glyph(icon, tint, (size * .55f).toInt()) }
}
@Composable fun Pill(text: String, color: Color = Ink.indigo, bg: Color = Ink.container, icon: String? = null, onClick: (() -> Unit)? = null) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = pressScale(interactionSource, .97f)
    Row(Modifier.then(if(onClick!=null)Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp) else Modifier).graphicsLayer { scaleX = if(onClick == null) 1f else scale; scaleY = if(onClick == null) 1f else scale }
        .clip(CircleShape).background(bg).then(if (onClick == null) Modifier else Modifier.clickable(interactionSource = interactionSource, indication = LocalIndication.current, role=Role.Button, onClick = onClick))
        .padding(horizontal = 9.dp, vertical = if(onClick == null) 3.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if(icon != null) Glyph(icon, color, 14)
        Txt(text, 11, color, FontWeight.SemiBold)
    }
}
@Composable fun Panel(modifier: Modifier = Modifier, color: Color = Ink.surface, radius: Int = 20,
    border: Color = Ink.border.copy(alpha = .5f), padding: Int = 16, onClick: (() -> Unit)? = null,
    elevation: Dp = 2.dp, backgroundBrush: Brush? = null, borderBrush: Brush? = null,
    content: @Composable ColumnScope.() -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = pressScale(interactionSource, .985f)
    Column(modifier.graphicsLayer { scaleX = if(onClick == null) 1f else scale; scaleY = if(onClick == null) 1f else scale }
        .shadow(elevation, RoundedCornerShape(radius.dp), ambientColor = Ink.indigo.copy(alpha = .06f), spotColor = Ink.indigo.copy(alpha = .07f))
        .clip(RoundedCornerShape(radius.dp)).then(if(backgroundBrush!=null)Modifier.background(backgroundBrush) else Modifier.background(color)).border(1.dp, borderBrush ?: glassEdge(border), RoundedCornerShape(radius.dp))
        .then(if (onClick == null) Modifier else Modifier.clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)).padding(padding.dp), content = content)
}
// Glass edge: the border color brightens toward the top-left and fades toward the bottom-right
fun glassEdge(border: Color): Brush = Brush.linearGradient(listOf(
    lerp(border, Color.White, .3f).copy(alpha = (border.alpha * 1.5f).coerceAtMost(1f)),
    border.copy(alpha = border.alpha * .3f)))

@Composable fun Action(text: String, modifier: Modifier = Modifier, icon: String? = null, secondary: Boolean = false,
    enabled: Boolean = true, gradient: Boolean = false, color: Color = Ink.actionFill, radius: Int = 24, secondaryColor: Color = Ink.primary, secondaryBackground: Color = Ink.container,
    outline: Color? = null, elevation: Dp = if(secondary)0.dp else 5.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(radius.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val scale = pressScale(interactionSource, .98f)
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 48.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .shadow(if(gradient && !secondary && enabled) elevation + 6.dp else elevation, shape, ambientColor = color.copy(alpha = .35f), spotColor = color.copy(alpha = .7f))
        .clip(shape).then(if(gradient && !secondary && enabled) Modifier.background(Ink.gradient) else Modifier.background(if(!enabled)Ink.low.copy(alpha=.6f) else if(secondary) secondaryBackground else color))
        .then(if(outline!=null)Modifier.border(1.dp,outline,shape) else Modifier)
        .clickable(interactionSource = interactionSource, indication = LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
      val compact = maxWidth < 140.dp
      Row(Modifier.fillMaxWidth().padding(horizontal = if(compact) 6.dp else 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if(icon != null) { Glyph(icon, if(!enabled)Ink.muted else if(secondary) secondaryColor else Ink.onAction, if(compact) 16 else 19); Spacer(Modifier.width(if(compact) 4.dp else 6.dp)) }
        Txt(text, if(compact) 13 else 14, if(!enabled)Ink.muted else if(secondary) secondaryColor else Ink.onAction, FontWeight.SemiBold, align = TextAlign.Center)
      }
    }
}
@Composable fun Link(text: String, icon: String? = null, color: Color = Ink.indigo, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = pressScale(interactionSource, .97f)
    Row(Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(8.dp))
        .clickable(interactionSource = interactionSource, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
        .padding(horizontal = 5.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if(icon != null) Glyph(icon, color, 16)
        Txt(text, 12, color, FontWeight.SemiBold)
    }
}
@Composable fun Progress(value: Int, modifier: Modifier = Modifier, cyan: Boolean = true, height: Int = 6) {
    val fraction by animateFloatAsState((value / 100f).coerceIn(0f, 1f), tween(260), label = "Study progress")
    Box(modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(Ink.high)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(value/100f, 0f..1f) }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(CircleShape)
            .background(if(cyan)Ink.progressGradient else Brush.horizontalGradient(listOf(Ink.indigo,Ink.iris))))
    }
}
@Composable fun Field(value: String, onChange: (String) -> Unit, placeholder: String, label: String = "",
    icon: String? = null, multiline: Boolean = false, password: Boolean = false, max: Int = 2000,
    tag: String = label.ifEmpty { placeholder }, error: String? = null, email: Boolean = false, embedded: Boolean = false) {
    var visible by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if(label.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Txt(label, 12, weight = FontWeight.SemiBold, modifier=Modifier.weight(1f))
                if(max <= 160) Caption("${value.length}/$max")
            }
            Gap(6)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = if(multiline) 96.dp else 48.dp).clip(RoundedCornerShape(StudyRadius.control.dp))
            .background(Ink.surface).then(if(embedded && error==null)Modifier else Modifier.border(if(focused || error!=null)2.dp else 1.dp,
                when { error!=null -> Ink.error; focused -> Ink.indigo; else -> Ink.outline.copy(alpha=.7f) }, RoundedCornerShape(StudyRadius.control.dp)))
            .padding(start = 14.dp, end = if(password) 0.dp else 14.dp, top = if(multiline) 14.dp else 0.dp, bottom = if(multiline) 14.dp else 0.dp),
            verticalAlignment = if(multiline) Alignment.Top else Alignment.CenterVertically) {
            if(icon != null) { Glyph(icon, Ink.indigo, 20); Spacer(Modifier.width(10.dp)) }
            BasicTextField(value, { onChange(it.take(max)) }, Modifier.weight(1f).testTag(tag).onFocusChanged { focused=it.isFocused }
                .semantics { contentDescription = tag; if(error!=null)error(error) },
                textStyle = TextStyle(fontFamily = Jakarta, color = Ink.text, fontSize = 14.sp, lineHeight = 22.sp),
                singleLine = !multiline, minLines = if(multiline) 3 else 1, maxLines = if(multiline)8 else 1,
                keyboardOptions = KeyboardOptions(keyboardType = when { password -> KeyboardType.Password; email -> KeyboardType.Email; else -> KeyboardType.Text }),
                visualTransformation = if(password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
                cursorBrush = SolidColor(Ink.indigo), decorationBox = { inner -> Box { if(value.isEmpty()) Txt(placeholder,14,Ink.muted,lines=if(multiline)Int.MAX_VALUE else 1); inner() } })
            if(password) IconTap(if(visible) "visibility_off" else "visibility", "Toggle $label visibility") { visible = !visible }
        }
        if(error != null) Caption(error, color = Ink.error)
    }
}
@Composable fun Section(text: String, count: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if(maxWidth / LocalDensity.current.fontScale < 280.dp && action!=null) {
            Column { Title(text,20);Row(verticalAlignment=Alignment.CenterVertically){if(count!=null)Pill(count);Link(action,onClick=onAction)} }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Title(text,18, Modifier.weight(1f))
            if(count != null) Pill(count)
            if(action != null) Link(action, icon="chevron_right", onClick = onAction)
        }
    }
}
@Composable fun Header(title: String, subtitle: String = "", back: (() -> Unit)? = null,
    profile: (() -> Unit)? = null, options: (() -> Unit)? = null, logo: Boolean = false, optionsIcon: String = "more_vert",
    optionsContent: (@Composable () -> Unit)? = null, profileName: String = "", profilePhoto: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).background(Color.Transparent).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if(back != null) IconTap("arrow_back", "Go back", Ink.text, action=back)
        if(logo) { Logo(); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            if(subtitle.isNotEmpty()) Txt(subtitle,10,Ink.muted,FontWeight.SemiBold, lines = 1)
            if(title=="StudySnap" && logo) StudyWordmark() else Txt(title,if(subtitle.isEmpty())20 else 18,weight=FontWeight.SemiBold,lines=2)
        }
        if(optionsContent != null) optionsContent()
        else if(options != null) IconTap(optionsIcon, if(optionsIcon == "notifications") "Notifications" else "More options", action = options)
        if(profile != null) { Spacer(Modifier.width(4.dp)); Avatar(action = profile, name = profileName, photoPath = profilePhoto) }
    }
}
@Composable fun BottomNav(active: String, onNavigate: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=6.dp)
        .shadow(16.dp,RoundedCornerShape(30.dp),ambientColor=Ink.iris.copy(alpha=.25f),spotColor=Ink.iris.copy(alpha=.35f))
        .clip(RoundedCornerShape(30.dp)).background(Ink.surface.copy(alpha=.96f)).border(1.dp,glassEdge(Ink.border),RoundedCornerShape(30.dp)).padding(6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Triple("home","Home","home"),Triple("subjects","Subjects","auto_stories"),Triple("assistant","Assistant","auto_awesome"),Triple("profile","Profile","person")).forEach { (route,label,icon) ->
                val selected = route == active
                Column(Modifier.weight(1f).heightIn(min = 60.dp).clip(RoundedCornerShape(22.dp)).background(if(selected)Brush.verticalGradient(listOf(Ink.iris.copy(alpha=.45f),Ink.container.copy(alpha=.6f))) else SolidColor(Color.Transparent)).border(1.dp,if(selected)glassEdge(Ink.iris.copy(alpha=.6f)) else SolidColor(Color.Transparent),RoundedCornerShape(22.dp)).selectable(selected, role = Role.Tab) { onNavigate(route) }
                    .testTag("nav_$route").padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(48.dp).height(24.dp).background(Color.Transparent,
                        RoundedCornerShape(StudyRadius.small.dp)),contentAlignment=Alignment.Center) {
                        Glyph(icon, if(selected) Color.White else Ink.muted,StudyIcons.standard)
                    }
                    Txt(label,11,if(selected) Color.White else Ink.muted,if(selected) FontWeight.Bold else FontWeight.Medium,align=TextAlign.Center)
                }
            }
        }
    }
}
@Composable fun Page(modifier: Modifier = Modifier, padding: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = padding.dp).padding(top = 12.dp,bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}
@Composable fun CheckMark(selected: Boolean, circle: Boolean = false) {
    Box(Modifier.size(22.dp).background(if(selected) Ink.actionFill else Ink.high, if(circle) CircleShape else RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        if(selected) Glyph("check",Ink.onAction,16)
    }
}

@Composable
fun StudyTypingIndicator(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing")
    val dot1Scale by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1200
                0.4f at 0
                1f at 300
                0.4f at 600
                0.4f at 1200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "dot1"
    )
    val dot2Scale by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1200
                0.4f at 200
                1f at 500
                0.4f at 800
                0.4f at 1200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "dot2"
    )
    val dot3Scale by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1200
                0.4f at 400
                1f at 700
                0.4f at 1000
                0.4f at 1200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "dot3"
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Ink.surface)
            .border(1.dp, Ink.border.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Glyph("auto_awesome", Ink.primary, 14)
        Spacer(Modifier.width(2.dp))
        listOf(dot1Scale, dot2Scale, dot3Scale).forEach { scale ->
            Box(
                Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(Ink.primary, CircleShape)
            )
        }
        Spacer(Modifier.width(4.dp))
        Txt("StudySnap AI is thinking...", 11, Ink.muted, FontWeight.Medium)
    }
}

@Composable
fun StudyEmptyState(
    icon: String,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Ink.surface.copy(alpha = 0.65f))
            .border(1.dp, Ink.border.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .background(
                    Brush.radialGradient(listOf(Ink.container, Ink.low)),
                    CircleShape
                )
                .border(1.dp, Ink.iris.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Glyph(icon, Ink.primary, 28)
        }
        Spacer(Modifier.height(14.dp))
        Title(title, size = 16)
        Spacer(Modifier.height(6.dp))
        Txt(
            description,
            size = 12,
            color = Ink.muted,
            align = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Action(actionLabel, onClick = onAction)
        }
    }
}





