package com.hamza.cevirbak2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Çevir Bak 2.0 paleti: hızlı, hafif, şeffaf. #060b0a #0e1715 #4ade80 #2dd4bf #eafff7 */
object C {
    val Bg = Color(0xFF060B0A); val Surface = Color(0xFF0E1715); val Surface2 = Color(0xFF15221F); val Line = Color(0xFF1F302C)
    val Ink = Color(0xFFEAFFF7); val Muted = Color(0xFF86A39A)
    val Green = Color(0xFF4ADE80); val Teal = Color(0xFF2DD4BF)
    val Red = Color(0xFFF87171); val Amber = Color(0xFFFBBF24); val Sky = Color(0xFF7DD3FC)
    val OnAccent = Color(0xFF03140B)
    val Glow = Brush.linearGradient(listOf(Green, Teal))
}

// Inter (Latin) — Çince/Japonca/Korece için sistemin Noto Sans CJK yazı tipine düşülür.
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(w: Int, opsz: Float) = androidx.compose.ui.text.font.Font(R.font.inter, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", opsz)))
val Inter = FontFamily(inter(400, 14f), inter(500, 14f), inter(600, 14f), inter(700, 14f), inter(800, 14f))
val InterDisplay = FontFamily(inter(600, 32f), inter(700, 32f), inter(800, 32f))

@Composable
fun CbTheme(content: @Composable () -> Unit) {
    val t = Typography().let { t -> Typography(
        displayLarge = t.displayLarge.copy(fontFamily = InterDisplay), displayMedium = t.displayMedium.copy(fontFamily = InterDisplay), displaySmall = t.displaySmall.copy(fontFamily = InterDisplay),
        headlineLarge = t.headlineLarge.copy(fontFamily = InterDisplay), headlineMedium = t.headlineMedium.copy(fontFamily = InterDisplay), headlineSmall = t.headlineSmall.copy(fontFamily = InterDisplay),
        titleLarge = t.titleLarge.copy(fontFamily = InterDisplay), titleMedium = t.titleMedium.copy(fontFamily = Inter), titleSmall = t.titleSmall.copy(fontFamily = Inter),
        bodyLarge = t.bodyLarge.copy(fontFamily = Inter), bodyMedium = t.bodyMedium.copy(fontFamily = Inter), bodySmall = t.bodySmall.copy(fontFamily = Inter),
        labelLarge = t.labelLarge.copy(fontFamily = Inter), labelMedium = t.labelMedium.copy(fontFamily = Inter), labelSmall = t.labelSmall.copy(fontFamily = Inter)) }
    MaterialTheme(colorScheme = darkColorScheme(primary = C.Green, onPrimary = C.OnAccent, secondary = C.Teal, onSecondary = C.OnAccent, background = C.Bg, surface = C.Surface,
        surfaceVariant = C.Surface2, onSurface = C.Ink, onBackground = C.Ink, onSurfaceVariant = C.Muted, outline = C.Line, error = C.Red,
        surfaceContainer = C.Surface, surfaceContainerHigh = C.Surface2, surfaceContainerHighest = C.Surface2, surfaceContainerLow = C.Surface, surfaceContainerLowest = C.Bg), typography = t) {
        CompositionLocalProvider(LocalContentColor provides C.Ink, LocalTextStyle provides TextStyle(fontFamily = Inter), content = content)
    }
}

@Composable
fun Cap(text: String, color: Color = C.Muted, modifier: Modifier = Modifier) =
    Text(text.uppercase(java.util.Locale.forLanguageTag("tr")), color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = modifier)

@Composable
fun Panel(modifier: Modifier = Modifier, pad: Dp = 16.dp, accent: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val sh = RoundedCornerShape(22.dp)
    Column(modifier.clip(sh).background(if (accent != null) Brush.linearGradient(listOf(accent.copy(alpha = 0.14f), C.Surface)) else Brush.linearGradient(listOf(C.Surface, C.Surface)))
        .border(1.dp, accent?.copy(alpha = 0.35f) ?: C.Line, sh).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(pad), content = content)
}

@Composable
fun Pill(text: String, selected: Boolean, color: Color = C.Green, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(text, fontSize = 14.sp, color = if (selected) C.OnAccent else C.Ink, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        modifier = modifier.clip(CircleShape).background(if (selected) color else C.Surface2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

@Composable
fun Row2(icon: ImageVector, title: String, sub: String? = null, color: Color = C.Green, trailing: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)) }
        Column(Modifier.padding(start = 12.dp).weight(1f)) { Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp); if (sub != null) Text(sub, color = C.Muted, fontSize = 13.sp) }
        trailing?.invoke()
    }
}

@Composable
fun Toggle2(icon: ImageVector, title: String, sub: String?, value: Boolean, color: Color = C.Green, onChange: (Boolean) -> Unit) =
    Row2(icon, title, sub, color, { Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = color, checkedThumbColor = Color.White)) }) { onChange(!value) }

/** 5 kademeli öğrenme seviyesi çubukları. */
@Composable
fun Levels(level: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(5) { i -> Box(Modifier.width(12.dp).height(5.dp).clip(CircleShape).background(if (i < level) (if (level >= 4) C.Green else C.Teal) else C.Surface2)) }
    }
}
