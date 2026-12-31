package com.hamza.cevirbak2

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ekran çevirisi: MediaProjection + ImageReader ile ekran alınır, ML Kit ile metin kutuları bulunur,
 * TYPE_APPLICATION_OVERLAY penceresine Compose ile yerinde çeviri katmanı çizilir.
 */
class OverlayService : LifecycleService(), SavedStateRegistryOwner {
    companion object {
        var running by mutableStateOf(false)
        const val ACTION_STOP = "stop"; const val ACTION_FULL = "full"; const val ACTION_AREA = "area"
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, OverlayService::class.java).setAction(ACTION_STOP)) }
    }
    enum class Layer { NONE, SELECT, LOADING, RESULT }
    data class Card(val block: Block, val word: String? = null, val entry: Translate.Entry? = null, val loading: Boolean = false)

    private val ssrc = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = ssrc.savedStateRegistry

    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val imgThread = HandlerThread("cb-img").apply { start() }
    private val lock = Any()
    private var latest: Image? = null
    @Volatile private var latestAt = 0L
    private var sw = 0; private var sh = 0; private var dpi = 0

    private var bubble: ComposeView? = null; private lateinit var bubbleLp: WindowManager.LayoutParams
    private var layer: ComposeView? = null; private lateinit var layerLp: WindowManager.LayoutParams
    private var bar: ComposeView? = null
    private var clip: ComposeView? = null

    // durum (Compose)
    private var mode by mutableStateOf(Store.s.mode)
    private var layerState by mutableStateOf(Layer.NONE)
    private val blocks = mutableStateListOf<Block>()
    private var showOriginal by mutableStateOf(false)
    private var area by mutableStateOf<Rect?>(null)
    private var autoOn by mutableStateOf(false)
    private var autoPaused by mutableStateOf(false)
    private var card by mutableStateOf<Card?>(null)
    private var fg by mutableStateOf<String?>(null)
    private var hiddenForSensitive by mutableStateOf(false)
    private var clipText by mutableStateOf<Pair<String, String>?>(null)
    private var autoJob: Job? = null
    private var lastBmp: Bitmap? = null
    private var sessionFrom = Store.s.from; private var sessionTo = Store.s.to; private var sessionEngine = Store.s.engine
    private var srcLang = "auto"

    override fun onCreate() {
        ssrc.performAttach(); ssrc.performRestore(null)
        super.onCreate()
        Store.init(this)
        wm = getSystemService(WindowManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_FULL -> { translateNow(null, mode == Mode.MANGA); return START_NOT_STICKY }
            ACTION_AREA -> { startSelect(); return START_NOT_STICKY }
        }
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION") val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) { if (projection == null) stopSelf(); return START_NOT_STICKY }
        val n = notification()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(1, n)
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection = runCatching { mpm.getMediaProjection(code, data) }.getOrNull()
        if (projection == null) { stopSelf(); return START_NOT_STICKY }
        projection!!.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stopSelf() } }, Handler(mainLooper))
        setupDisplay()
        showBubble()
        running = true
        watchForeground()
        if (Store.s.clipBubble) listenClipboard()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val stop = PendingIntent.getService(this, 2, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val full = PendingIntent.getService(this, 3, Intent(this, OverlayService::class.java).setAction(ACTION_FULL), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, Notif.RUN).setSmallIcon(R.drawable.ic_notif).setContentTitle("Dilmaç hazır")
            .setContentText("Baloncuğa dokun · ${langName(Store.s.from)} → ${langName(Store.s.to)}").setOngoing(true).setSilent(true).setContentIntent(open)
            .addAction(0, "Tüm ekran", full).addAction(0, "Durdur", stop).setColor(0xFF2FA193.toInt()).build()
    }

    // ============================ Ekran alma ============================
    private fun realSize(): Triple<Int, Int, Int> {
        val dm = resources.displayMetrics
        return if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { Triple(it.width(), it.height(), dm.densityDpi) }
        else { val m = android.util.DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m); Triple(m.widthPixels, m.heightPixels, m.densityDpi) }
    }

    @SuppressLint("WrongConstant")
    private fun setupDisplay() {
        val (w, h, d) = realSize(); sw = w; sh = h; dpi = d
        reader?.close()
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ r ->
                val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                synchronized(lock) { latest?.close(); latest = img; latestAt = System.nanoTime() }
            }, Handler(imgThread.looper))
        }
        if (vd == null) vd = projection?.createVirtualDisplay("cevirbak", w, h, d, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, null)
        else { vd?.resize(w, h, d); vd?.surface = reader!!.surface }
    }

    /** Ekranın görüntüsü; çeviri katmanı ve baloncuk bir anlığına gizlenir. */
    private suspend fun grab(): Bitmap? {
        if (hiddenForSensitive) return null
        val (w, h, _) = realSize(); if (w != sw || h != sh) { synchronized(lock) { latest?.close(); latest = null }; setupDisplay(); delay(250) }
        val views = listOfNotNull(layer, bubble, bar, clip)
        withContext(Dispatchers.Main) { views.forEach { it.alpha = 0f } }
        val t0 = System.nanoTime()
        var waited = 0
        while (latestAt < t0 && waited < 500) { delay(30); waited += 30 }
        val bmp = synchronized(lock) {
            val img = latest ?: return@synchronized null
            runCatching {
                val p = img.planes[0]; val ps = p.pixelStride; val rs = p.rowStride; val pad = rs - ps * img.width
                val b = Bitmap.createBitmap(img.width + pad / ps, img.height, Bitmap.Config.ARGB_8888)
                p.buffer.rewind(); b.copyPixelsFromBuffer(p.buffer)
                if (pad > 0) Bitmap.createBitmap(b, 0, 0, img.width, img.height).also { b.recycle() } else b
            }.getOrNull()
        }
        withContext(Dispatchers.Main) { views.forEach { it.alpha = 1f }; bubble?.alpha = Store.s.bubbleAlpha.coerceIn(0.25f, 1f) }
        return bmp
    }

    // ============================ Çeviri akışı ============================
    private fun translateNow(r: Rect?, manga: Boolean, auto: Boolean = false) {
        if (hiddenForSensitive) { toast("Bu uygulamada çeviri kapalı (hassas uygulama koruması)"); return }
        area = r
        if (!auto) { layerState = Layer.LOADING; ensureLayer(); setLayerTouchable(true) }
        lifecycleScope.launch {
            val ok = runPipeline(r, manga)
            if (!ok && !auto) { layerState = Layer.NONE; removeLayer() }
            if (auto) startAuto()
        }
    }

    private suspend fun runPipeline(r: Rect?, manga: Boolean): Boolean {
        val full = grab() ?: run { toast("Ekran alınamadı"); return false }
        val rr = r?.let { Rect(it.left.coerceIn(0, full.width - 1), it.top.coerceIn(0, full.height - 1), it.right.coerceIn(1, full.width), it.bottom.coerceIn(1, full.height)) }
        val crop = rr?.takeIf { it.width() > 8 && it.height() > 8 }?.let { Bitmap.createBitmap(full, it.left, it.top, it.width(), it.height()) } ?: full
        val found = withContext(Dispatchers.Default) { Ocr.read(crop, sessionFrom, manga, rr) }
        if (found.isEmpty()) { toast("Bu alanda metin bulunamadı"); if (crop !== full) crop.recycle(); return false }
        srcLang = if (sessionFrom == "auto") LangId.detect(found.joinToString(" ") { it.text }) else sessionFrom
        val used = runCatching { Translate.blocks(found, srcLang, sessionTo, sessionEngine) }.getOrElse { toast(it.message ?: "Çeviri başarısız"); return false }
        // arka plan rengini kutunun kenarından örnekle
        found.forEach { b -> b.tr = b.tr.ifBlank { b.text } }
        val colored = found.map { it to sample(full, it.box) }
        bgColors.clear(); colored.forEach { (b, c) -> bgColors[b.box] = c }
        lastBmp?.recycle(); lastBmp = if (crop !== full) { full.recycle(); crop } else full
        blocks.clear(); blocks.addAll(found)
        layerState = Layer.RESULT; ensureLayer(); setLayerTouchable(!autoOn || autoPaused); showBar()
        Store.addHistory(Tr(now(), found.joinToString("\n") { it.text }, found.joinToString("\n") { it.tr }, srcLang, sessionTo, fg ?: "", fg?.let { appLabel(it) } ?: "",
            mode = if (manga) "manga" else if (autoOn) "otomatik" else "yerinde", blocks = found.size, engine = used.name))
        rr?.let { b -> Store.update { d -> d.copy(regions = d.regions + ((fg ?: "_") to Box(b.left, b.top, b.right, b.bottom)) + ("_" to Box(b.left, b.top, b.right, b.bottom))) } }
        return true
    }

    private val bgColors = HashMap<Rect, Int>()
    private fun sample(b: Bitmap, r: Rect): Int {
        var rs = 0L; var gs = 0L; var bs = 0L; var n = 0
        val pts = listOf(r.left to r.top, r.right - 1 to r.top, r.left to r.bottom - 1, r.right - 1 to r.bottom - 1, r.centerX() to r.top, r.centerX() to r.bottom - 1, r.left to r.centerY(), r.right - 1 to r.centerY())
        pts.forEach { (x, y) -> if (x in 0 until b.width && y in 0 until b.height) { val c = b.getPixel(x, y); rs += (c shr 16) and 255; gs += (c shr 8) and 255; bs += c and 255; n++ } }
        if (n == 0) return 0xFFFFFFFF.toInt()
        return (0xFF shl 24) or ((rs / n).toInt() shl 16) or ((gs / n).toInt() shl 8) or (bs / n).toInt()
    }

    // ============================ Otomatik mod ============================
    private fun startAuto() {
        autoOn = true; autoPaused = false; setLayerTouchable(false); showBar()
        autoJob?.cancel()
        autoJob = lifecycleScope.launch {
            var sig = lastBmp?.let { signature(it) }
            while (isActive && autoOn) {
                delay(Store.s.autoInterval.toLong().coerceIn(500, 5000))
                if (autoPaused || hiddenForSensitive) continue
                val full = grab() ?: continue
                val r = area
                val crop = r?.let { runCatching { Bitmap.createBitmap(full, it.left, it.top, it.width().coerceAtMost(full.width - it.left), it.height().coerceAtMost(full.height - it.top)) }.getOrNull() } ?: full
                val s = signature(crop)
                val changed = sig == null || diff(s, sig!!) > 7
                if (crop !== full) full.recycle()
                if (!changed) { crop.recycle(); continue }
                sig = s
                // fark algılandı: yeniden tanı ve çevir (pil dostu: değişmeyen karede OCR yapılmaz)
                val found = withContext(Dispatchers.Default) { Ocr.read(crop, sessionFrom, mode == Mode.MANGA, r) }
                if (found.isNotEmpty()) {
                    runCatching { Translate.blocks(found, srcLang.takeIf { it != "auto" } ?: sessionFrom, sessionTo, sessionEngine) }
                    found.forEach { b -> bgColors[b.box] = sample(crop, Rect(b.box).apply { r?.let { offset(-it.left, -it.top) } }); b.tr = b.tr.ifBlank { b.text } }
                    blocks.clear(); blocks.addAll(found); layerState = Layer.RESULT
                }
                lastBmp?.recycle(); lastBmp = crop
            }
        }
    }
    private fun stopAuto() { autoOn = false; autoJob?.cancel(); autoJob = null }

    /** 24×24 gri tonlu küçük kopya: kareler arası fark eşiği için. */
    private fun signature(b: Bitmap): IntArray {
        val s = Bitmap.createScaledBitmap(b, 24, 24, true)
        val out = IntArray(576) { val c = s.getPixel(it % 24, it / 24); (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10 }
        s.recycle(); return out
    }
    private fun diff(a: IntArray, b: IntArray) = a.indices.sumOf { abs(a[it] - b[it]) } / a.size

    // ============================ Pencereler ============================
    private fun params(w: Int, h: Int, touchable: Boolean = true) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (!touchable) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0) or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private fun compose(content: @Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@OverlayService); setViewTreeSavedStateRegistryOwner(this@OverlayService)
        setContent { CbTheme(content) }
    }

    private fun bubblePx() = (listOf(46, 56, 68)[Store.s.bubbleSize.coerceIn(0, 2)] * resources.displayMetrics.density).roundToInt()

    private fun showBubble() {
        val size = bubblePx()
        bubbleLp = params(size, size).apply { y = Store.data.lastBubbleY.coerceIn(0, sh - size); x = if (Store.data.lastBubbleRight) sw - size else 0; snapX(this, size) }
        bubble = compose { Bubble() }.also { it.alpha = Store.s.bubbleAlpha.coerceIn(0.25f, 1f); wm.addView(it, bubbleLp) }
    }
    private fun snapX(lp: WindowManager.LayoutParams, size: Int) {
        val right = lp.x + size / 2 > sw / 2
        val hide = if (Store.s.edgeHide) (size * 0.35f).toInt() else 0
        lp.x = if (right) sw - size + hide else -hide
    }

    @Composable
    private fun Bubble() {
        val t = rememberInfiniteTransition(label = "glow")
        val glow by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "g")
        val busy = layerState == Layer.LOADING
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures(onDragEnd = {
                snapX(bubbleLp, bubblePx()); runCatching { wm.updateViewLayout(bubble, bubbleLp) }
                Store.update { it.copy(lastBubbleY = bubbleLp.y, lastBubbleRight = bubbleLp.x > sw / 2) }
                bubble?.alpha = Store.s.bubbleAlpha.coerceIn(0.25f, 1f)
            }) { ch, d -> ch.consume(); bubble?.alpha = 1f; bubbleLp.x += d.x.roundToInt(); bubbleLp.y = (bubbleLp.y + d.y.roundToInt()).coerceIn(0, sh - bubblePx()); runCatching { wm.updateViewLayout(bubble, bubbleLp) } }
        }.pointerInput(Unit) {
            detectTapGestures(onTap = { onBubbleTap() }, onDoubleTap = { onBubbleDouble() }, onLongPress = { cycleMode() })
        }, contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize(0.92f).scale(if (busy) glow else 1f).clip(CircleShape).background(Brush.radialGradient(listOf(C.Green, C.Teal.copy(alpha = 0.85f), C.Teal.copy(alpha = 0.35f)))), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator(Modifier.fillMaxSize(0.55f), color = C.OnAccent, strokeWidth = 2.dp)
                else Text(when (mode) { Mode.AREA -> "文"; Mode.FULL -> "A"; Mode.AUTO -> "⟳"; Mode.MANGA -> "漫" }, color = C.OnAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
    }

    private fun onBubbleTap() {
        if (layerState == Layer.RESULT || layerState == Layer.SELECT) { closeLayer(); return }
        when (mode) { Mode.AREA, Mode.AUTO -> startSelect(); Mode.FULL -> translateNow(null, false); Mode.MANGA -> translateNow(null, true) }
    }
    private fun onBubbleDouble() {
        val last = Store.data.regions[fg ?: "_"] ?: Store.data.regions["_"]
        when (Store.s.doubleTap) {
            "last" -> if (last != null) translateNow(Rect(last.l, last.t, last.r, last.b), mode == Mode.MANGA) else startSelect()
            "auto" -> if (autoOn) { stopAuto(); closeLayer() } else if (last != null) { mode = Mode.AUTO; translateNow(Rect(last.l, last.t, last.r, last.b), false, auto = true) } else { mode = Mode.AUTO; startSelect() }
            else -> translateNow(null, mode == Mode.MANGA)
        }
    }
    private fun cycleMode() { mode = Mode.entries[(mode.ordinal + 1) % Mode.entries.size]; toast("Mod: ${mode.label}") }

    private fun startSelect() { stopAuto(); blocks.clear(); card = null; layerState = Layer.SELECT; ensureLayer(); setLayerTouchable(true); removeBar() }

    private fun ensureLayer() {
        if (layer != null) return
        layerLp = params(sw, sh)
        layer = compose { LayerUi() }.also { wm.addView(it, layerLp) }
    }
    private fun setLayerTouchable(t: Boolean) {
        val l = layer ?: return
        val f = if (t) layerLp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else layerLp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (f != layerLp.flags) { layerLp.flags = f; runCatching { wm.updateViewLayout(l, layerLp) } }
    }
    private fun removeLayer() { layer?.let { runCatching { wm.removeView(it) } }; layer = null }
    private fun closeLayer() { stopAuto(); layerState = Layer.NONE; blocks.clear(); card = null; removeLayer(); removeBar() }

    private fun showBar() {
        if (bar != null) return
        val lp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (36 * resources.displayMetrics.density).toInt() }
        bar = compose { BarUi() }.also { wm.addView(it, lp) }
    }
    private fun removeBar() { bar?.let { runCatching { wm.removeView(it) } }; bar = null }

    @Composable
    private fun LayerUi() {
        val density = LocalDensity.current
        when (layerState) {
            Layer.SELECT -> SelectUi()
            Layer.LOADING -> Box(Modifier.fillMaxSize()) {
                area?.let { r -> Box(Modifier.offset { IntOffset(r.left, r.top) }.size(with(density) { r.width().toDp() }, with(density) { r.height().toDp() }).border(2.dp, C.Green, RoundedCornerShape(6.dp))) }
                Row(Modifier.align(Alignment.TopCenter).padding(top = 60.dp).clip(CircleShape).background(C.Surface.copy(alpha = 0.95f)).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = C.Green, strokeWidth = 2.dp); Text("  Çevriliyor…", fontSize = 14.sp)
                }
            }
            Layer.RESULT -> Box(Modifier.fillMaxSize().pointerInput(autoOn) { detectTapGestures { if (card != null) card = null else if (!autoOn) closeLayer() } }) {
                blocks.toList().forEach { b -> TranslatedBlock(b) }
                card?.let { CardUi(it) }
            }
            Layer.NONE -> {}
        }
    }

    @Composable
    private fun TranslatedBlock(b: Block) {
        val density = LocalDensity.current
        val manga = mode == Mode.MANGA || b.vertical
        val bg = if (manga) Color.White else Color(bgColors[b.box] ?: 0xFFFFFFFF.toInt())
        val lum = (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f)
        val fgc = if (lum > 0.55f) Color(0xFF101413) else Color(0xFFF4FFFA)
        val pad = with(density) { 2.dp.roundToPx() }
        val w = with(density) { (b.box.width() + pad * 2).toDp() }; val h = with(density) { (b.box.height() + pad * 2).toDp() }
        Box(Modifier.offset { IntOffset(b.box.left - pad, b.box.top - pad) }.size(w, h).clip(RoundedCornerShape(if (manga) 14.dp else 4.dp))
            .background(bg.copy(alpha = 0.97f)).clickable { card = Card(b) }.padding(horizontal = 3.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
            BasicText(if (showOriginal) b.text else b.tr, style = TextStyle(color = fgc, fontFamily = Inter, fontWeight = FontWeight.Medium, textAlign = if (manga) TextAlign.Center else TextAlign.Start, lineHeight = 1.1.em()),
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 34.sp, stepSize = 0.5.sp), modifier = Modifier.fillMaxWidth())
        }
    }

    @Composable
    private fun SelectUi() {
        var start by remember { mutableStateOf<Offset?>(null) }
        var end by remember { mutableStateOf<Offset?>(null) }
        val density = LocalDensity.current
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).pointerInput(Unit) {
            detectDragGestures(onDragStart = { start = it; end = it }, onDragEnd = {
                val a = start; val e = end
                if (a != null && e != null) {
                    val r = Rect(minOf(a.x, e.x).toInt(), minOf(a.y, e.y).toInt(), maxOf(a.x, e.x).toInt(), maxOf(a.y, e.y).toInt())
                    if (r.width() > 40 && r.height() > 24) { start = null; end = null; translateNow(r, mode == Mode.MANGA, auto = mode == Mode.AUTO) }
                }
            }) { ch, d -> ch.consume(); end = (end ?: Offset.Zero) + d }
        }) {
            val a = start; val e = end
            if (a != null && e != null) {
                val l = minOf(a.x, e.x); val t = minOf(a.y, e.y)
                Box(Modifier.offset { IntOffset(l.toInt(), t.toInt()) }.size(with(density) { abs(e.x - a.x).toDp() }, with(density) { abs(e.y - a.y).toDp() })
                    .background(Color.White.copy(alpha = 0.12f)).border(2.dp, Color.White, RoundedCornerShape(6.dp)))
            }
            Column(Modifier.align(Alignment.TopCenter).padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (mode == Mode.AUTO) "Otomatik çevrilecek alanı çiz" else "Çevrilecek alanı çiz", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                    modifier = Modifier.clip(CircleShape).background(C.Panel.copy(alpha = 0.95f)).padding(horizontal = 16.dp, vertical = 9.dp))
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val last = Store.data.regions[fg ?: "_"]
                    if (last != null) MiniBtn("Son alan") { translateNow(Rect(last.l, last.t, last.r, last.b), mode == Mode.MANGA, auto = mode == Mode.AUTO) }
                    MiniBtn("Tüm ekran") { translateNow(null, mode == Mode.MANGA, auto = mode == Mode.AUTO) }
                    MiniBtn("Vazgeç") { closeLayer() }
                }
            }
        }
    }

    @Composable
    private fun MiniBtn(t: String, on: Boolean = false, onClick: () -> Unit) =
        Text(t, fontSize = 13.sp, color = if (on) C.OnAccent else C.Ink, fontWeight = FontWeight.Medium, modifier = Modifier.clip(CircleShape).background(if (on) C.Green else C.Surface.copy(alpha = 0.95f)).border(1.dp, C.Line, CircleShape).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))

    @Composable
    private fun BarUi() {
        Row(Modifier.clip(CircleShape).background(C.Surface.copy(alpha = 0.96f)).border(1.dp, C.Line, CircleShape).padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (autoOn) {
                Text(if (autoPaused) "  Duraklatıldı" else "  Otomatik · ${"%.1f".format(Store.s.autoInterval / 1000f)} sn", fontSize = 13.sp, color = if (autoPaused) C.Amber else C.Green)
                BarIcon(if (autoPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (autoPaused) "Devam" else "Duraklat") { autoPaused = !autoPaused; setLayerTouchable(autoPaused) }
            } else {
                BarIcon(Icons.Rounded.ContentCopy, "Kopyala") { copy(blocks.joinToString("\n") { it.tr }) }
                BarIcon(Icons.Rounded.Crop, "Yeni seçim") { startSelect() }
                BarIcon(if (showOriginal) Icons.Rounded.Translate else Icons.Rounded.TextFields, if (showOriginal) "Çeviriyi göster" else "Orijinali göster") { showOriginal = !showOriginal }
                BarIcon(Icons.Rounded.Edit, "Düzelt") { openResult(blocks.joinToString("\n") { it.text }); closeLayer() }
                BarIcon(Icons.Rounded.VolumeUp, "Seslendir") { Speak.say(this@OverlayService, blocks.joinToString(". ") { it.tr }, sessionTo) }
            }
            BarIcon(Icons.Rounded.Close, "Kapat") { closeLayer() }
        }
    }

    @Composable
    private fun BarIcon(ic: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) =
        IconButton(onClick = onClick, Modifier.size(42.dp)) { Icon(ic, desc, tint = C.Ink, modifier = Modifier.size(20.dp)) }

    /** Kelimeye dokun: orijinal metnin kelimeleri, sözlük kartı, telaffuz, deftere ekleme. */
    @Composable
    private fun BoxScope.CardUi(c: Card) {
        val scope = rememberCoroutineScope()
        val words = remember(c.block) { splitWords(c.block.text) }
        Column(Modifier.align(Alignment.BottomCenter).padding(12.dp).padding(bottom = 64.dp).fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(24.dp)).background(C.Surface).border(1.dp, C.Line, RoundedCornerShape(24.dp))
            .pointerInput(Unit) { detectTapGestures { } }.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cap("${langName(srcLang).uppercase()} → ${langName(sessionTo).uppercase()}", C.Green, Modifier.weight(1f))
                IconButton(onClick = { Speak.say(this@OverlayService, c.block.text, srcLang) }, Modifier.size(34.dp)) { Icon(Icons.Rounded.VolumeUp, "Orijinali seslendir", tint = C.Muted) }
                IconButton(onClick = { card = null }, Modifier.size(34.dp)) { Icon(Icons.Rounded.Close, "Kapat", tint = C.Muted) }
            }
            Text(c.block.text, color = C.Muted, fontSize = 14.sp)
            Text(c.block.tr, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            Text("Kelimeye dokun", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                words.take(30).forEach { w -> Pill(w, c.word == w, C.Teal) { card = c.copy(word = w, entry = null, loading = true); scope.launch { val e = Translate.word(w, srcLang, sessionTo); if (card?.word == w) card = card?.copy(entry = e, loading = false) } } }
            }
            c.word?.let { w ->
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface2).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w, fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { Speak.say(this@OverlayService, w, srcLang) }) { Icon(Icons.Rounded.VolumeUp, "Telaffuz", tint = C.Green) }
                    }
                    val e = c.entry
                    if (c.loading || e == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = C.Green)
                    else {
                        val meta = listOf(e.pos, e.reading.takeIf { it.isNotBlank() }?.let { "/$it/" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
                        if (meta.isNotBlank()) Text(meta, color = C.Muted, fontSize = 13.sp)
                        Text((listOf(e.meaning) + e.alts).joinToString(", "), fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
                        var added by remember(w) { mutableStateOf(Store.data.words.any { it.word.equals(w, true) }) }
                        TextButton(onClick = {
                            if (!added) { added = Store.addWord(Word(now(), w, (listOf(e.meaning) + e.alts).joinToString(", "), srcLang, c.block.text.take(240), fg?.let { appLabel(it) } ?: "Ekran", pos = e.pos, ipa = e.reading)); toast(if (added) "Kelime defterine eklendi" else "Zaten defterde") }
                        }, contentPadding = PaddingValues(0.dp)) { Text(if (added) "✓ Kelime defterinde" else "+ Kelime defterine ekle", color = C.Green, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }

    private fun splitWords(t: String): List<String> {
        val cjk = t.any { Character.UnicodeScript.of(it.code) in setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA) }
        return if (cjk) {
            // CJK'da boşluk yok: yazı türü değişimlerinden parçala (kanji öbekleri, kana öbekleri)
            val out = mutableListOf<String>(); val sb = StringBuilder(); var last: Character.UnicodeScript? = null
            t.forEach { ch -> val s = Character.UnicodeScript.of(ch.code); if (!ch.isLetterOrDigit()) { if (sb.isNotEmpty()) out += sb.toString(); sb.clear(); last = null } else { if (last != null && s != last && sb.isNotEmpty()) { out += sb.toString(); sb.clear() }; sb.append(ch); last = s } }
            if (sb.isNotEmpty()) out += sb.toString(); out.distinct()
        } else t.split(Regex("[\\s,.;:!?()\"“”‘’«»…—-]+")).map { it.trim('\'') }.filter { it.length > 1 }.distinct()
    }

    // ============================ Pano baloncuğu ============================
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private fun listenClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            val t = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull()?.trim() ?: return@OnPrimaryClipChangedListener
            if (t.length !in 2..600 || hiddenForSensitive) return@OnPrimaryClipChangedListener
            lifecycleScope.launch {
                val lang = LangId.detect(t)
                if (lang == Store.s.to) return@launch
                val tr = runCatching { Translate.run(t, lang, Store.s.to, Engine.MLKIT).first }.getOrNull() ?: return@launch
                clipText = t to tr; showClip()
                delay(7000); if (clipText?.first == t) { clipText = null; removeClip() }
            }
        }
        cm.addPrimaryClipChangedListener(clipListener)
    }
    private fun showClip() {
        if (clip != null) return
        val lp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (48 * resources.displayMetrics.density).toInt() }
        clip = compose {
            clipText?.let { (src, tr) ->
                Row(Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(20.dp)).background(C.Surface.copy(alpha = 0.97f)).border(1.dp, C.Green.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .clickable { openResult(src); clipText = null; removeClip() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("📋", fontSize = 18.sp)
                    Column(Modifier.padding(start = 10.dp).weight(1f, false)) { Cap("Panodan çeviri", C.Green); Text(tr, fontSize = 14.sp, maxLines = 3) }
                }
            }
        }.also { wm.addView(it, lp) }
    }
    private fun removeClip() { clip?.let { runCatching { wm.removeView(it) } }; clip = null }

    // ============================ Ön plan uygulaması: profiller ve hassas koruma ============================
    private fun watchForeground() {
        lifecycleScope.launch {
            val um = getSystemService(UsageStatsManager::class.java)
            var lastQ = now() - 60_000
            while (isActive) {
                val p = runCatching {
                    val q = um.queryEvents(lastQ - 2000, now()); val e = UsageEvents.Event(); var r: String? = null
                    while (q.hasNextEvent()) { q.getNextEvent(e); if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) r = e.packageName }
                    r
                }.getOrNull()
                lastQ = now()
                if (p != null && p != packageName && p != fg) onForeground(p)
                delay(1200)
            }
        }
    }
    private fun onForeground(p: String) {
        if (p.contains("launcher") || p == "com.android.systemui") { fg = p; setSensitive(false); return }
        fg = p
        setSensitive(Store.isSensitive(p))
        val prof = Store.profileFor(p)
        if (prof != null && !prof.off) { sessionFrom = prof.from; sessionTo = prof.to; sessionEngine = prof.engine; if (!autoOn) mode = prof.mode }
        else { sessionFrom = Store.s.from; sessionTo = Store.s.to; sessionEngine = Store.s.engine; if (!autoOn) mode = Store.s.mode }
    }
    private fun setSensitive(on: Boolean) {
        if (on == hiddenForSensitive) return
        hiddenForSensitive = on
        bubble?.visibility = if (on) View.GONE else View.VISIBLE
        if (on) closeLayer()
    }

    // ============================ Yardımcılar ============================
    private fun appLabel(p: String) = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() }.getOrDefault(p.substringAfterLast('.'))
    private fun toast(t: String) { Handler(mainLooper).post { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() } }
    private fun copy(t: String) { getSystemService(ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Çeviri", t)); toast("Kopyalandı") }
    private fun openResult(t: String) { startActivity(Intent(this, ResultActivity::class.java).putExtra(Intent.EXTRA_TEXT, t).putExtra("app", fg?.let { appLabel(it) } ?: "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    override fun onDestroy() {
        running = false
        stopAuto()
        clipListener?.let { runCatching { getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(it) } }
        listOfNotNull(bubble, layer, bar, clip).forEach { runCatching { wm.removeView(it) } }
        bubble = null; layer = null; bar = null; clip = null
        runCatching { vd?.release() }; runCatching { reader?.close() }; runCatching { projection?.stop() }
        synchronized(lock) { latest?.close(); latest = null }
        imgThread.quitSafely()
        lastBmp?.recycle(); lastBmp = null
        CbTile.refresh(this)
        super.onDestroy()
    }
}

private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)
