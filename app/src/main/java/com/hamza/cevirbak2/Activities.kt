package com.hamza.cevirbak2

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================ Ekran izni ============================
/** Saydam etkinlik: ekran yakalama iznini ister, sonra baloncuk servisini başlatır. */
class ProjectionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Önce \"Diğer uygulamaların üzerinde göster\" iznini ver", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); return
        }
        val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK && r.data != null) ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java).putExtra("code", r.resultCode).putExtra("data", r.data))
            else Toast.makeText(this, "Ekran yakalama izni verilmedi", Toast.LENGTH_SHORT).show()
            CbTile.refresh(this); finish()
        }
        launcher.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }
}

fun startBubble(ctx: Context) { ctx.startActivity(Intent(ctx, ProjectionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

// ============================ Hızlı ayar kutucuğu ============================
class CbTile : TileService() {
    companion object { fun refresh(ctx: Context) { runCatching { requestListeningState(ctx, android.content.ComponentName(ctx, CbTile::class.java)) } } }
    override fun onStartListening() { qsTile?.apply { state = if (OverlayService.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = "Çevir Bak"; subtitle = if (OverlayService.running) "Açık" else "Kapalı"; updateTile() } }
    override fun onClick() {
        if (OverlayService.running) { OverlayService.stop(this); qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }; return }
        val i = Intent(this, ProjectionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE)) else @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(i)
    }
}

// ============================ Metin sonucu (seçili metin, pano, düzeltme) ============================
/** "Çevir Bak ile çevir" menüsü, paylaşılan metin ve OCR düzeltme ekranı. */
class ResultActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val text = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: "").toString()
        val from = when { intent.hasExtra(Intent.EXTRA_PROCESS_TEXT) -> callingPackage?.let { appName(this, it) } ?: "Seçili metin"; else -> intent.getStringExtra("app") ?: "" }
        setContent { CbTheme { ResultSheet(text, from) { finish() } } }
    }
}

fun appName(ctx: Context, p: String) = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(p, 0)).toString() }.getOrDefault(p)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultSheet(text0: String, source: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(text0) }
    var from by remember { mutableStateOf(Store.s.from) }
    var to by remember { mutableStateOf(Store.s.to) }
    var results by remember { mutableStateOf<Map<Engine, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var detected by remember { mutableStateOf("") }
    var compare by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    fun go() {
        if (text.isBlank()) return
        busy = true
        scope.launch {
            detected = if (from == "auto") LangId.detect(text) else from
            val engines = if (compare) Engine.entries.filter { it != Engine.DEEPL || Store.s.deeplKey.isNotBlank() } else listOf(Store.s.engine)
            val out = LinkedHashMap<Engine, String>()
            engines.forEach { e -> out[e] = runCatching { Translate.run(text, detected, to, e).let { (t, used) -> if (used != e) "$t\n(${used.label} ile)" else t } }.getOrElse { "— ${it.message ?: "hata"}" } }
            results = out; busy = false
            out.values.firstOrNull()?.let { Store.addHistory(Tr(now(), text, it, detected, to, appLabel = source, mode = "metin", engine = out.keys.first().name)) }
        }
    }
    LaunchedEffect(Unit) { go() }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.Surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cap((if (detected.isNotBlank()) langName(detected) else langName(from)) + " → " + langName(to) + if (source.isNotBlank()) " · $source" else "", C.Green, Modifier.weight(1f))
                IconButton(onClick = { val f = from; if (f != "auto") { from = to; to = f; go() } }) { Icon(Icons.Rounded.SwapHoriz, "Dilleri değiştir", tint = C.Muted) }
            }
            if (editing) OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("OCR düzeltme") }, minLines = 2)
            else Text(text, color = C.Muted, fontSize = 15.sp, modifier = Modifier.clickable { editing = true })
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = { if (editing) { editing = false; go() } else editing = true }, label = { Text(if (editing) "Yeniden çevir" else "Düzelt") }, leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)) })
                AssistChip(onClick = { Speak.say(ctx, text, detected.ifBlank { from }) }, label = { Text("Orijinal") }, leadingIcon = { Icon(Icons.Rounded.VolumeUp, null, Modifier.size(16.dp)) })
                AssistChip(onClick = { compare = !compare; go() }, label = { Text(if (compare) "Tek motor" else "Karşılaştır") }, leadingIcon = { Icon(Icons.Rounded.CompareArrows, null, Modifier.size(16.dp)) })
            }
            Spacer(Modifier.height(12.dp))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Green)
            results.forEach { (e, r) ->
                Panel(Modifier.fillMaxWidth().padding(bottom = 8.dp), accent = if (e == Store.s.engine) C.Green else null) {
                    if (results.size > 1) Cap(e.label, C.Teal)
                    Text(r, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp))
                    Row {
                        TextButton(onClick = { val cm = ctx.getSystemService(android.content.ClipboardManager::class.java); cm.setPrimaryClip(android.content.ClipData.newPlainText("Çeviri", r)); Toast.makeText(ctx, "Kopyalandı", Toast.LENGTH_SHORT).show() }) { Text("Kopyala") }
                        TextButton(onClick = { Speak.say(ctx, r, to) }) { Text("Seslendir") }
                        if (text.trim().split(Regex("\\s+")).size <= 3) TextButton(onClick = {
                            val ok = Store.addWord(Word(now(), text.trim(), r.substringBefore("\n("), detected.ifBlank { "en" }, "", source.ifBlank { "Metin" }))
                            Toast.makeText(ctx, if (ok) "Kelime defterine eklendi" else "Zaten defterde", Toast.LENGTH_SHORT).show()
                        }) { Text("+ Deftere") }
                    }
                }
            }
            Text("Motor: ${Store.s.engine.label} · ${Store.s.engine.privacy}", color = C.Muted, fontSize = 12.sp)
        }
    }
}

// ============================ Görselden çeviri ============================
class ImageActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        @Suppress("DEPRECATION") val shared = if (intent?.action == Intent.ACTION_SEND) intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) else intent?.data
        setContent { CbTheme { ImageScreen(shared) { finish() } } }
    }
}

fun loadBitmap(ctx: Context, uri: Uri, max: Int = 2200): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
        val s = maxOf(info.size.width, info.size.height); if (s > max) d.setTargetSize(info.size.width * max / s, info.size.height * max / s)
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    } else ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
}.getOrNull()

@Composable
fun ImageScreen(initial: Uri?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var blocks by remember { mutableStateOf<List<Block>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }
    var manga by remember { mutableStateOf(Store.s.mode == Mode.MANGA) }
    var tapped by remember { mutableStateOf<Block?>(null) }
    fun run(b: Bitmap) {
        bmp = b; blocks = emptyList(); busy = true
        scope.launch {
            val found = withContext(Dispatchers.Default) { Ocr.read(b, Store.s.from, manga) }
            if (found.isEmpty()) Toast.makeText(ctx, "Görselde metin bulunamadı", Toast.LENGTH_SHORT).show()
            val src = if (Store.s.from == "auto") LangId.detect(found.joinToString(" ") { it.text }) else Store.s.from
            runCatching { Translate.blocks(found, src, Store.s.to) }
            found.forEach { it.tr = it.tr.ifBlank { it.text } }
            blocks = found; busy = false
            if (found.isNotEmpty()) Store.addHistory(Tr(now(), found.joinToString("\n") { it.text }, found.joinToString("\n") { it.tr }, src, Store.s.to, appLabel = "Görsel", mode = "görsel", blocks = found.size))
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) loadBitmap(ctx, u)?.let { run(it) } else if (bmp == null) onClose() }
    LaunchedEffect(Unit) { if (initial != null) loadBitmap(ctx, initial)?.let { run(it) } ?: onClose() else pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        bmp?.let { b -> TranslatedImage(b, blocks, original, manga) { tapped = it } }
        if (busy) Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 16.dp).clip(CircleShape).background(C.Surface).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), color = C.Green, strokeWidth = 2.dp); Text("  Çevriliyor…")
        }
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).clip(CircleShape).background(C.Surface.copy(alpha = 0.95f)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Rounded.Image, "Başka görsel") }
            IconButton(onClick = { original = !original }) { Icon(if (original) Icons.Rounded.Translate else Icons.Rounded.TextFields, "Orijinal/çeviri") }
            IconButton(onClick = { manga = !manga; bmp?.let { run(it) } }) { Text("漫", color = if (manga) C.Green else C.Ink, fontWeight = FontWeight.Bold) }
            IconButton(onClick = { val t = blocks.joinToString("\n") { it.tr }; ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Çeviri", t)); Toast.makeText(ctx, "Kopyalandı", Toast.LENGTH_SHORT).show() }) { Icon(Icons.Rounded.ContentCopy, "Kopyala") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Kapat") }
        }
    }
    tapped?.let { b -> ResultSheet(b.text, "Görsel") { tapped = null } }
}

/** Görseli ekrana sığdırıp blokları aynı ölçekle yerinde çizer. */
@Composable
fun TranslatedImage(b: Bitmap, blocks: List<Block>, original: Boolean, manga: Boolean, onTap: (Block) -> Unit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (size.width > 0) {
            val sc = minOf(size.width / b.width.toFloat(), size.height / b.height.toFloat())
            val ox = (size.width - b.width * sc) / 2; val oy = (size.height - b.height * sc) / 2
            blocks.forEach { bl ->
                val r = bl.box
                val bg = if (manga || bl.vertical) Color.White else runCatching { Color(b.getPixel(r.left.coerceIn(0, b.width - 1), r.top.coerceIn(0, b.height - 1))) }.getOrDefault(Color.White)
                val lum = bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f
                Box(Modifier.offset { IntOffset((ox + r.left * sc).toInt(), (oy + r.top * sc).toInt()) }.size(with(density) { (r.width() * sc).toDp() }, with(density) { (r.height() * sc).toDp() })
                    .clip(RoundedCornerShape(if (manga) 12.dp else 3.dp)).background(bg.copy(alpha = 0.96f)).clickable { onTap(bl) }.padding(2.dp), contentAlignment = Alignment.Center) {
                    BasicText(if (original) bl.text else bl.tr, style = TextStyle(color = if (lum > 0.55f) Color(0xFF101413) else Color(0xFFF4FFFA), fontFamily = Inter, textAlign = if (manga) TextAlign.Center else TextAlign.Start),
                        autoSize = TextAutoSize.StepBased(5.sp, 30.sp, 0.5.sp), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ============================ Kamera ile çeviri ============================
class CameraActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        setContent { CbTheme { CameraScreen { finish() } } }
    }
}

@Composable
fun CameraScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; if (!it) onClose() }
    LaunchedEffect(Unit) { if (!granted) perm.launch(android.Manifest.permission.CAMERA) }
    var live by remember { mutableStateOf(true) }
    var frozen by remember { mutableStateOf<Bitmap?>(null) }
    var blocks by remember { mutableStateOf<List<Block>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var tapped by remember { mutableStateOf<Block?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val renkler = remember { mutableStateMapOf<String, Int>() }; var asil by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    if (!granted) { Box(Modifier.fillMaxSize().background(C.Bg)); return }
    val controller = remember { LifecycleCameraController(ctx) }
    val bellek = remember { HashMap<String, String>() }; val istenen = remember { HashSet<String>() }
    DisposableEffect(Unit) {
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        controller.setImageAnalysisAnalyzer(ContextCompat.getMainExecutor(ctx), MlKitAnalyzer(listOf(rec), COORDINATE_SYSTEM_VIEW_REFERENCED, ContextCompat.getMainExecutor(ctx)) { res ->
            if (!live) return@MlKitAnalyzer
            val t = res.getValue(rec) ?: return@MlKitAnalyzer
            val found = t.textBlocks.mapNotNull { b -> b.boundingBox?.let { Block(b.lines.joinToString(" ") { it.text }, Rect(it), b.lines.size, false) } }.filter { it.text.length > 1 }
            // yer her karede güncellenir; çeviri bellekten gelir
            blocks = Tabela.esle(blocks, found, bellek); val yeni = found.map { it.text }.filter { it !in bellek && it !in istenen }
            if (yeni.isEmpty() || busy) return@MlKitAnalyzer
            busy = true; istenen += yeni; val resim = previewView?.bitmap
            scope.launch {
                val src = if (Store.s.from == "auto") LangId.detect(yeni.joinToString(" ")) else Store.s.from
                val l = yeni.map { x -> Block(x, Rect(), 1, false) }
                if (src == Store.s.to) l.forEach { it.tr = it.text } else runCatching { Translate.blocks(l, src, Store.s.to, Engine.MLKIT) }
                l.forEach { bellek[it.text] = it.tr.ifBlank { it.text } }
                if (resim != null) found.forEach { b -> renkler[b.text] = withContext(Dispatchers.Default) { Tabela.renk(resim, b.box) } }
                blocks = Tabela.esle(blocks, blocks, bellek); if (bellek.size > 400) { bellek.clear(); istenen.clear(); renkler.clear() }; busy = false
            }
        })
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind(); rec.close() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ c -> PreviewView(c).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER; previewView = this } }, Modifier.fillMaxSize())
        frozen?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        if (!asil) blocks.filter { it.tr.isNotBlank() }.forEach { b -> val zemin = renkler[b.text] ?: 0xFFFFFFFF.toInt(); val yazi = if (Tabela.parlak(zemin)) Color(0xFF101413) else Color.White
            Box(Modifier.offset { IntOffset(b.box.left, b.box.top) }.size(with(density) { b.box.width().toDp() }, with(density) { b.box.height().toDp() })
                .clip(RoundedCornerShape(4.dp)).background(Color(zemin)).clickable { tapped = b }.padding(2.dp)) {
                BasicText(b.tr, style = TextStyle(color = yazi, fontFamily = Inter, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), autoSize = TextAutoSize.StepBased(5.sp, 28.sp, 0.5.sp))
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (live) if (blocks.isEmpty()) "Kamerayı yazıya tut" else "Çeviri yazının üstünde" else "Donduruldu, yazıya dokun", fontSize = 13.sp, modifier = Modifier.clip(CircleShape).background(C.Surface.copy(alpha = 0.9f)).padding(horizontal = 14.dp, vertical = 7.dp))
        }
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            IconButton(onClick = onClose, Modifier.clip(CircleShape).background(C.Surface)) { Icon(Icons.Rounded.Close, "Kapat") }
            Box(Modifier.size(74.dp).clip(CircleShape).background(C.Green).border(3.dp, C.Ink, CircleShape).clickable {
                if (live) { frozen = previewView?.bitmap; live = false } else { frozen = null; live = true }
            }, contentAlignment = Alignment.Center) { Icon(if (live) Icons.Rounded.PhotoCamera else Icons.Rounded.Videocam, if (live) "Dondur" else "Canlıya dön", tint = C.OnAccent, modifier = Modifier.size(32.dp)) }
            IconButton(onClick = { controller.enableTorch(controller.torchState.value != 1) }, Modifier.clip(CircleShape).background(C.Surface)) { Icon(Icons.Rounded.FlashlightOn, "Fener") }
            IconButton(onClick = { asil = !asil }, Modifier.clip(CircleShape).background(if (asil) C.Green else C.Surface)) { Icon(Icons.Rounded.Translate, if (asil) "Çeviriyi göster" else "Aslını göster", tint = if (asil) C.OnAccent else C.Ink) }
        }
    }
    tapped?.let { b -> ResultSheet(b.text, "Kamera") { tapped = null } }
}

/** Canlı çeviride yazı kutularını izler: aynı metnin kutusu eski yerinden yumuşakça kayar, titremez. */
object Tabela {
    fun esle(eski: List<Block>, yeni: List<Block>, bellek: Map<String, String>): List<Block> = yeni.map { y -> val e = eski.firstOrNull { it.text == y.text && kotlin.math.abs(it.box.centerX() - y.box.centerX()) < y.box.width() && kotlin.math.abs(it.box.centerY() - y.box.centerY()) < y.box.height() * 3 }
        val k = if (e == null) y.box else Rect(ara(e.box.left, y.box.left), ara(e.box.top, y.box.top), ara(e.box.right, y.box.right), ara(e.box.bottom, y.box.bottom)); y.copy(box = k, tr = bellek[y.text] ?: e?.tr ?: "") }
    private fun ara(a: Int, b: Int) = a + ((b - a) * .55f).let { if (it > 0) kotlin.math.ceil(it) else kotlin.math.floor(it) }.toInt()
    /** Yazının hemen çevresindeki zemin rengi: kenar noktalarının ortancası. */
    fun renk(b: Bitmap, r: Rect): Int { val p = ArrayList<Int>(); fun al(x: Int, y: Int) { if (x in 0 until b.width && y in 0 until b.height) p += b.getPixel(x, y) }; for (i in 0..12) { val x = r.left + r.width() * i / 12; al(x, r.top - 3); al(x, r.bottom + 3); val y = r.top + r.height() * i / 12; al(r.left - 3, y); al(r.right + 3, y) }
        if (p.isEmpty()) return 0xFFFFFFFF.toInt(); fun o(s: Int) = p.map { it shr s and 255 }.sorted()[p.size / 2]
 return (0xFF shl 24) or (o(16) shl 16) or (o(8) shl 8) or o(0) }
    fun parlak(c: Int) = .299 * (c shr 16 and 255) + .587 * (c shr 8 and 255) + .114 * (c and 255) > 140
}
