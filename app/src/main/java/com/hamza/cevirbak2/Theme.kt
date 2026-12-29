package com.hamza.cevirbak2

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Gece tasarımı: kömür zemin, tek soluk mor. Ink yazı, Green vurgu rengidir. */
object C {
    val Bg = Color(0xFF121416); val Surface = Color(0xFF1D2023); val Surface2 = Color(0xFF24282B); val Line = Color(0xFF2C3034); val Bos = Color(0xFF3A3F43)
    val Ink = Color(0xFFE6E8E9); val Muted = Color(0xFF9BA1A5); val Soluk = Color(0xFF868C91)
    val Green = Color(0xFFBBA9CF); val Teal = Green; val Secili = Color(0xFF2E2A36)
    val Red = Color(0xFFE08A80); val Amber = Color(0xFFD69A83); val OnAccent = Color(0xFF121416); val Yanlis = Color(0xFF3A2B27)
}

// Hanken Grotesk (Latin). Çince, Japonca ve Korece için sistemin yazı tipine düşülür.
val Inter = FontFamily(androidx.compose.ui.text.font.Font(R.font.hanken_light, FontWeight.Light), androidx.compose.ui.text.font.Font(R.font.hanken_regular, FontWeight.Normal), androidx.compose.ui.text.font.Font(R.font.hanken_medium, FontWeight.Medium), androidx.compose.ui.text.font.Font(R.font.hanken_semibold, FontWeight.SemiBold), androidx.compose.ui.text.font.Font(R.font.hanken_bold, FontWeight.Bold))
val InterDisplay = Inter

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
    Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = modifier)

@Composable
fun Panel(modifier: Modifier = Modifier, pad: Dp = 16.dp, accent: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(C.Surface).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(pad), content = content)
}

@Composable
fun Pill(text: String, selected: Boolean, color: Color = C.Green, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(text, fontSize = 14.sp, color = if (selected) C.OnAccent else C.Ink, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        modifier = modifier.clip(CircleShape).background(if (selected) color else C.Surface2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

@Composable
fun Row2(icon: ImageVector, title: String, sub: String? = null, color: Color = C.Green, trailing: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(C.Surface2), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (color == C.Red) color else C.Muted, modifier = Modifier.size(20.dp)) }
        Column(Modifier.padding(start = 12.dp, end = 10.dp).weight(1f)) { Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp); if (sub != null) Text(sub, color = C.Muted, fontSize = 13.sp) }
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
