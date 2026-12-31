@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.hamza.cevirbak2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Işıklı kâğıdın içindeyken yazılar koyulaşır. */
val LocalIsik = compositionLocalOf { false }
@Composable fun isikta(r: Color): Color = if (!LocalIsik.current) r else when (r) { C.Ink -> Color(0xFF03201C); C.Muted, C.Soluk -> Color(0xFF0E4640); C.Green -> Color(0xFF04463F); else -> r }
val Nane = Brush.verticalGradient(listOf(Color(0xFFC9FBF2), Color(0xFF56CDBC)))
val Kagit = Brush.linearGradient(listOf(Color(0xFFD9FCF5), Color(0xFF7FDCCE), Color(0xFF4DB8A9)))
val Acik = Color(0xFFE3F7F3)
val KOYU3 = R3(Color(0xFF04463F), Color(0xFF2E9A8B), Color(0xFF04211D))

/** Ekranın ışıklı kartı: çeviri ve çalışılan kelime burada durur. */
@Composable fun IsikKart(modifier: Modifier = Modifier, kose: Int = 38, ic: Int = 24, tikla: (() -> Unit)? = null, icerik: @Composable ColumnScope.() -> Unit) { val s = RoundedCornerShape(kose.dp); CompositionLocalProvider(LocalIsik provides true) { Column(modifier.fillMaxWidth().shadow(16.dp, s, ambientColor = Color(0xFF28AA96), spotColor = Color(0xFF28AA96)).clip(s).background(Kagit).then(if (tikla != null) Modifier.clickable(onClick = tikla) else Modifier).padding(ic.dp), content = icerik) } }
@Composable fun Geri(tikla: () -> Unit) = Icon(Icons.Rounded.ArrowBackIosNew, "Geri", Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = tikla).padding(14.dp), tint = C.Ink)
/** Alt sayfaysa başında geri düğmesi olan başlık. */
@Composable fun UstBaslik(ad: String, alt: String = "", geri: (() -> Unit)? = LocalGeri.current, sag: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (geri != null) Geri(geri) else Spacer(Modifier.width(0.dp)); Column(Modifier.weight(1f)) { Baslik(ad, boy = if (geri != null) 31 else 35); if (alt.isNotEmpty()) Yazi(alt, 17, C.Muted) }; sag() }
val LocalGeri = compositionLocalOf<(() -> Unit)?> { null }
@Composable fun Hale(i: ImageVector, acik: Boolean = false, boy: Int = 44) = Box(Modifier.size(boy.dp).clip(CircleShape).background(if (acik) Nane else SolidColor(C.Surface2)), contentAlignment = Alignment.Center) { Icon(i, null, Modifier.size((boy * .5f).dp), tint = if (acik) C.OnAccent else C.Green) }
@Composable fun Satirlik(ad: String, alt: String = "", ikon: ImageVector? = null, sag: String = "", modifier: Modifier = Modifier, bas: (@Composable () -> Unit)? = null, ok: Boolean = true, tikla: () -> Unit) = Row(modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tikla).heightIn(min = 64.dp).padding(18.dp, 7.dp), verticalAlignment = Alignment.CenterVertically) { if (bas != null) bas() else if (ikon != null) Hale(ikon)
    Column(Modifier.weight(1f).padding(start = if (bas != null || ikon != null) 14.dp else 0.dp, end = 10.dp)) { Yazi(ad, 18, kalin = true, satir = 2); if (alt.isNotBlank()) Yazi(alt, 16, C.Muted, satir = 2) }; if (sag.isNotBlank()) Yazi(sag, 16, C.Green, true, satir = 1); if (ok) Icon(Icons.Rounded.ChevronRight, null, tint = C.Muted) }
@Composable fun Halka(oran: Float, boy: Int, kalin: Int, modifier: Modifier = Modifier, ic: @Composable ColumnScope.() -> Unit) { val a = remember { Animatable(if (Store.s.reduceMotion) 1f else 0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }; Box(modifier.size(boy.dp), contentAlignment = Alignment.Center) { Canvas(Modifier.fillMaxSize()) { val w = kalin.dp.toPx(); val s = Size(size.width - w, size.height - w); drawArc(C.Surface2, 0f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w)); if (oran > 0) drawArc(C.Green, -90f, 360 * oran.coerceIn(0f, 1f) * a.value, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round)) }; Column(horizontalAlignment = Alignment.CenterHorizontally, content = ic) } }
@Composable fun Ilerleme(oran: Float, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(C.Surface2)) { Box(Modifier.fillMaxWidth(oran.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(C.Green)) }
/** Ses dalgası; [guc] 0 iken kendi hâlinde salınır. */
@Composable fun Dalga(n: Int, modifier: Modifier = Modifier, dolu: Int = n, guc: Float = 0f) { val t = dongu(2600); Canvas(modifier.semantics { }) { val a = size.width / n; for (i in 0 until n) { val b = kotlin.math.abs(kotlin.math.sin(i * .55f + t.value * 6.2832f) * kotlin.math.sin(i * .21f + .5f)); val h = (size.height * b * (if (guc > 0) .35f + guc * .65f else 1f)).coerceIn(a * .55f, size.height); drawRoundRect(if (i < dolu) C.Green else C.Bos, Offset(i * a + a * .22f, (size.height - h) / 2), Size(a * .52f, h), androidx.compose.ui.geometry.CornerRadius(a)) } } }
/** Mikrofon küresi. */
@Composable fun Kure(boy: Int, ad: String, ikon: ImageVector = Icons.Rounded.Mic, acik: Boolean = true, tikla: () -> Unit) = Box(Modifier.size(boy.dp).shadow(14.dp, CircleShape, ambientColor = C.Green, spotColor = C.Green).clip(CircleShape).drawBehind { drawRect(Brush.radialGradient(listOf(Color(0xFFCFFBF3), Color(0xFF4CC5B4), Color(0xFF23897D)), Offset(size.width * .35f, size.height * .2f), size.width * .95f)) }.clickable(enabled = acik, role = Role.Button, onClickLabel = ad, onClick = tikla).semantics { contentDescription = ad }, contentAlignment = Alignment.Center) { Icon(ikon, null, Modifier.size((boy * .42f).dp), tint = C.OnAccent) }
/** Karşılıklı duran iki kişi. */
@Composable fun IkiKisi(modifier: Modifier = Modifier) = Cizim(300f, 96f, modifier) { val st = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val y = { d: String -> androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath() }
    drawPath(y("M12 74V20Q12 12 20 12H62"), Color(0xFFC9FBF2), style = st); drawPath(y("M288 74V20Q288 12 280 12H238"), Color(0xFFC9FBF2), style = st)
    listOf(105f to Color(0xFFD9FCF5), 195f to Color(0xFF0E3F3C)).forEach { (x, c) -> drawCircle(c, 18f, Offset(x, 34f)); drawPath(y("M${x - 32} 92C${x - 32} 66 ${x - 16} 58 $x 58S${x + 32} 66 ${x + 32} 92Z"), c) } }
