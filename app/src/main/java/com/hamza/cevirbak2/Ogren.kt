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
import android.app.*
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.core.content.res.ResourcesCompat
import java.time.LocalDate
import java.time.LocalTime

// ============================ Teknik okuma ============================
data class Okuma(val ad: String, val seviye: String, val soru: String, val sik: List<String>, val cumle: List<Pair<String, String>>)
object Okumalar {
    var l = emptyList<Okuma>(); private set
    fun init(c: Context) { if (l.isEmpty()) runCatching { yukle(c.assets.open("okuma.txt").bufferedReader().readText()) } }
    fun yukle(t: String) { val o = mutableListOf<Okuma>(); t.lines().filter { it.isNotBlank() }.forEach { s -> if (s.startsWith("# ")) { val b = s.drop(2).split('|'); o += Okuma(b[0], b[1], b[2], b.drop(3), emptyList()) } else { val (a, b) = s.split('|'); o[o.lastIndex] = o.last().let { it.copy(cumle = it.cumle + (a to b)) } } }; l = o }
    private val sira = listOf("A2", "B1", "B2", "C1")
    /** Günün metni: seviyene uygun ve henüz okumadığın ilk metin; gün içinde değişmez. */
    fun gunun(seviye: String, okunan: Map<String, String>, gun: String = LocalDate.now().toString()): Okuma? { okunan.entries.lastOrNull { it.value == gun }?.let { e -> l.firstOrNull { it.ad == e.key }?.let { return it } }; val h = sira.indexOf(seviye).coerceAtLeast(0)
        return (l.filter { it.ad !in okunan }.ifEmpty { l }).withIndex().minByOrNull { (i, x) -> kotlin.math.abs(sira.indexOf(x.seviye) - h) * 1000 + i }?.value }
}
@Composable
fun OkumaEkrani() {
    val ctx = LocalContext.current; LaunchedEffect(Unit) { Okumalar.init(ctx) }; Okumalar.init(ctx); var secili by rememberSaveable { mutableStateOf<String?>(null) }; val m = Okumalar.l.firstOrNull { it.ad == secili } ?: Okumalar.gunun(Store.s.seviye, Store.data.okunan) ?: return; val okundu = m.ad in Store.data.okunan
    val acik = remember(m) { mutableStateListOf<Int>() }; var kel by remember(m) { mutableStateOf<Pair<String, Word?>?>(null) }; var cevap by remember(m) { mutableIntStateOf(-1) }; var liste by remember { mutableStateOf(false) }; val sik = remember(m) { m.sik.shuffled(kotlin.random.Random(m.ad.hashCode())) }; val def = Store.data.words.map { it.word.lowercase() }.toSet(); val eklenen = remember(m) { mutableStateListOf<String>() }
    fun dokun(k: String, cumle: String) { val x = k.lowercase(); val v = Store.data.words.firstOrNull { it.word.equals(Dersler.bul(x)?.en ?: x, true) }; if (v != null) { kel = x to v; return }; val s = Dersler.bul(x); if (s != null) { val w = Dersler.kelime(s).copy(context = cumle, source = m.ad); Store.addWord(w); eklenen += s.en; kel = x to w; return }
        kel = x to null; Is.launch { val e = Translate.word(x, "en", "tr"); if (kel?.first != x) return@launch; if (e.meaning == "—") { kel = null; Ui.msg = "\"$x\" çevrilemedi. İnternete bağlanıp yeniden dene." } else { val w = Word(now(), x, e.meaning, "en", cumle, m.ad, pos = e.pos); Store.addWord(w); eklenen += x; kel = x to w } } }
    Box(Modifier.fillMaxSize()) { Sayfa(C.Bg) {
        UstBaslik("Teknik okuma", "${m.seviye}, ${(m.cumle.sumOf { it.first.split(' ').size } / 90 + 1)} dakika") { Yuvarlak(Icons.AutoMirrored.Rounded.ListAlt, "Bütün metinler") { liste = true }; Yuvarlak(Icons.AutoMirrored.Rounded.VolumeUp, "Baştan sona dinle") { Speak.say(ctx, m.cumle.joinToString(" ") { it.first }, "en") } }
        val res = remember(m) { m.cumle.flatMap { Regex("[A-Za-z]+").findAll(it.first).map { r -> r.value } }.firstNotNullOfOrNull { k -> Dersler.bul(k)?.en?.takeIf(::cizimVar) } ?: "gear" }
        Column(Modifier.fillMaxWidth().gir().padding(horizontal = 6.dp)) { Baslik(m.ad, boy = 46); KelimeResmi(res, ACIK, Modifier.padding(vertical = 14.dp).align(Alignment.CenterHorizontally).width(230.dp)); Yazi("Bilmediğin kelimeye dokun, karta eklenir.", 16, C.Muted)
            m.cumle.forEachIndexed { i, (en, tr) -> Column(Modifier.padding(vertical = 6.dp)) {
                Text(buildAnnotatedString { var p = 0; Regex("[A-Za-z][A-Za-z'’-]*").findAll(en).forEach { r -> append(en.substring(p, r.range.first)); val k = r.value; val taban = Dersler.bul(k)?.en ?: k.lowercase(); val var_ = taban in def; pushLink(LinkAnnotation.Clickable("k", TextLinkStyles(SpanStyle(color = if (var_) C.Green else C.Ink, background = if (var_) C.Surface2 else Color.Transparent, fontWeight = if (var_) FontWeight.SemiBold else FontWeight.Normal))) { dokun(k, en) }); append(k); pop(); p = r.range.last + 1 }; append(en.substring(p)) }, fontFamily = Inter, fontSize = 21.sp, lineHeight = 33.sp)
                if (i in acik) Yazi(tr, 17, C.Green, modifier = Modifier.padding(top = 2.dp).clickable { acik.remove(i) }) else Box(Modifier.heightIn(min = 36.dp).clickable(onClickLabel = "Cümlenin Türkçesi") { acik.add(i) }, contentAlignment = Alignment.CenterStart) { Yazi("Türkçesi", 15, C.Soluk, true) } } } }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().cam(RoundedCornerShape(32.dp)).padding(20.dp)) { Yazi("Anladın mı?", 16, C.Muted, true); Yazi(m.soru, 20, C.Ink, true); Spacer(Modifier.height(12.dp)); val d = m.sik[0]
            sik.forEachIndexed { i, s -> val r = if (cevap < 0) C.Surface2 else if (s == d) C.Green else if (i == cevap) C.Yanlis else C.Surface2; Box(Modifier.padding(bottom = 8.dp).fillMaxWidth().heightIn(min = 54.dp).clip(CircleShape).background(if (r == C.Green) Nane else SolidColor(r)).clickable(enabled = cevap < 0) { cevap = i; Store.update { x -> x.copy(okunan = x.okunan - m.ad + (m.ad to Store.today())) }; Store.gunIsle() }.padding(18.dp, 10.dp), contentAlignment = Alignment.CenterStart) { Yazi(s, 18, if (cevap >= 0 && s == d) C.OnAccent else C.Ink, cevap >= 0 && s == d) } }
            if (cevap >= 0) Yazi((if (sik[cevap] == d) "Doğru." else "Doğrusu işaretli olan.") + if (eklenen.isNotEmpty()) " ${eklenen.size} yeni kelime kartlarına eklendi." else "", 17, C.Ink) }
        if (okundu) { Spacer(Modifier.height(14.dp)); Dugme("Bir metin daha", Modifier.fillMaxWidth(), C.Green) { secili = (Okumalar.l.filter { it.ad !in Store.data.okunan && it.ad != m.ad }.ifEmpty { Okumalar.l.filter { it.ad != m.ad } }).first().ad } }
        Spacer(Modifier.height(if (kel != null) 110.dp else 10.dp)); Yazi("${Store.data.okunan.count { e -> Okumalar.l.any { it.ad == e.key } }} / ${Okumalar.l.size} metin okundu", 16, C.Muted) }
        kel?.let { (k, w) -> Row(Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 122.dp).fillMaxWidth().cam(RoundedCornerShape(30.dp), C.Surface2, C.Surface, 14.dp).padding(20.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Baslik(w?.word ?: k, boy = 25); Yazi(w?.meaning ?: "Çevriliyor", 18, C.Green, true, satir = 2); if (w != null) Yazi("Kartlarında", 15, C.Muted) }; Yuvarlak(Icons.AutoMirrored.Rounded.VolumeUp, "Dinle") { Speak.say(ctx, w?.word ?: k, "en") }; if (w != null) { Spacer(Modifier.width(8.dp)); Yuvarlak(Icons.Rounded.Delete, "Karttan çıkar") { Store.data.words.firstOrNull { it.word.equals(w.word, true) }?.let { Store.silKelime(setOf(it.id)) }; eklenen.remove(w.word); kel = null } }; Spacer(Modifier.width(8.dp)); Yuvarlak(Icons.Rounded.Close, "Kapat") { kel = null } } } }
    if (liste) AlertDialog({ liste = false }, containerColor = C.Surface, title = { Baslik("Metinler", boy = 26) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { Okumalar.l.forEach { x -> Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable { secili = x.ad; liste = false }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { Yazi(x.ad, kalin = x.ad == m.ad, modifier = Modifier.weight(1f)); if (x.ad in Store.data.okunan) Icon(Icons.Rounded.Check, "Okundu", tint = C.Green); Spacer(Modifier.width(8.dp)); Yazi(x.seviye, 15, C.Muted) } } } }, confirmButton = { TextButton({ liste = false }) { Text("Kapat") } })
}

// ============================ Telefonu açınca kelime ============================
object KilitKelime {
    data class Soru(val w: Word, val sik: List<String>, val dogru: Int)
    /** Önce günü gelen, sonra en az bilinen kelime; yanlış şıklar defterden ve teknik sözlükten. */
    fun soru(l: List<Word>, sozluk: List<Madde>, t: Long = now(), r: kotlin.random.Random = kotlin.random.Random.Default): Soru? {
        val en = l.filter { it.lang == "en" && it.meaning.isNotBlank() }; val w = en.filter { it.due <= t }.let { b -> if (b.isNotEmpty()) b.shuffled(r).first() else en.sortedBy { it.stability }.take(12).shuffled(r).firstOrNull() } ?: sozluk.shuffled(r).firstOrNull()?.let { Word(0, it.en, it.tr, "en", it.ornek, it.paket, ipa = it.okunus) } ?: return null
        val y = (en.map { it.meaning } + sozluk.map { it.tr }).filter { it != w.meaning && it.length < 32 }.distinct().shuffled(r).take(2); if (y.size < 2) return null; val s = (y + w.meaning).shuffled(r); return Soru(w, s, s.indexOf(w.meaning)) }
    /** Yanlış her zaman, doğru yalnızca günü gelmişse tekrar planına işlenir. */
    fun isle(w: Word, dogru: Boolean, t: Long = now()): Word = if (!dogru) Fsrs.review(w, 1, t) else if (w.due <= t) Fsrs.review(w, 3, t) else w
    fun zamani(son: Long, dk: Int, t: Long = now(), saat: Int = LocalTime.now().hour) = saat in 8..22 && t - son >= dk * 60_000L
    fun basla(c: Context) { runCatching { c.startForegroundService(Intent(c, KilitServisi::class.java)) } }
    fun dur(c: Context) { c.stopService(Intent(c, KilitServisi::class.java)) }
}
class KilitServisi : Service() {
    private var g: android.view.View? = null
    private val al = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF) kapat() else { val p = getSharedPreferences("kilit", 0); if (KilitKelime.zamani(p.getLong("son", 0), Store.s.kilitDk) && getSystemService(android.media.AudioManager::class.java).mode == android.media.AudioManager.MODE_NORMAL) { if (goster()) p.edit().putLong("son", now()).apply() } } } }
    override fun onBind(i: Intent?) = null
    override fun onCreate() { super.onCreate(); Store.init(this); Dersler.init(this); registerReceiver(al, IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_OFF) }) }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { val nm = getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("kilit", "Telefonu açınca kelime", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val n = Notification.Builder(this, "kilit").setSmallIcon(R.drawable.ic_notif).setContentTitle("Telefonu açınca kelime sorulur").setContentText("Kapatmak için Dilmaç ayarlarına dokun").setContentIntent(PendingIntent.getActivity(this, 41, Intent(this, MainActivity::class.java).setAction("AYAR").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(41, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(41, n) }.onFailure { stopSelf(); return START_NOT_STICKY }; return START_STICKY }
    override fun onDestroy() { runCatching { unregisterReceiver(al) }; kapat(); super.onDestroy() }
    private fun kapat() { g?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }; g = null }
    fun goster(): Boolean { if (g != null || !android.provider.Settings.canDrawOverlays(this)) return false; val s = KilitKelime.soru(Store.data.words, Dersler.maddeler) ?: return false; val v = KilitKarti(this, s, { d -> if (s.w.id != 0L) Store.update { x -> x.copy(words = x.words.map { if (it.id == s.w.id) KilitKelime.isle(it, d) else it }) } }) { kapat() }
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM; windowAnimations = android.R.style.Animation_InputMethod }
        return runCatching { getSystemService(WindowManager::class.java).addView(v, p); g = v }.isSuccess }
}
/** Pencere kartı: büyük kelime, üç şık. Doğruda kendiliğinden kapanır. */
@android.annotation.SuppressLint("ViewConstructor")
class KilitKarti(c: Context, s: KilitKelime.Soru, cevap: (Boolean) -> Unit, kapat: () -> Unit) : LinearLayout(c) {
    init { val k = resources.displayMetrics.density; fun d(x: Int) = (x * k).toInt()
 val f = runCatching { ResourcesCompat.getFont(c, R.font.albert_medium) }.getOrNull(); val kalin = android.graphics.Typeface.create(f, android.graphics.Typeface.BOLD)
        fun zemin(r: Int, y: Int) = GradientDrawable().apply { setColor(r); cornerRadius = y * k }
        fun yazi(t: String, b: Float, r: Int, kl: Boolean = true) = TextView(c).apply { text = t; textSize = b; setTextColor(r); typeface = if (kl) kalin else f; gravity = Gravity.CENTER }
        val ink = 0xFFF4FAF9.toInt(); val koyu = 0xFF04211D.toInt(); orientation = VERTICAL; setPadding(d(12), d(8), d(12), d(28)); val ic = LinearLayout(c).apply { orientation = VERTICAL; background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF1B4746.toInt(), 0xFF0D2526.toInt())).apply { cornerRadius = 34 * k }; setPadding(d(22), d(16), d(22), d(22)); elevation = 12 * k }; addView(ic, LayoutParams(-1, -2))
        val ust = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }; ust.addView(yazi("Bu ne demek?", 16f, ink, false), LayoutParams(0, -2, 1f)); (ust.getChildAt(0) as TextView).gravity = Gravity.START; ust.addView(yazi("Geç", 17f, ink).apply { minHeight = d(48); setPadding(d(16), 0, d(4), 0); setOnClickListener { kapat() } }); ic.addView(ust)
        ic.addView(yazi(s.w.word, if (s.w.word.length > 13) 32f else 44f, ink), LayoutParams(-1, -2).apply { bottomMargin = d(14) })
        val l = s.sik.map { yazi(it, 19f, ink).apply { background = zemin(0xFF24504E.toInt(), 27); minHeight = d(54); setPadding(d(14), d(6), d(14), d(6)) } }; var bitti = false
        l.forEachIndexed { i, t -> t.setOnClickListener { if (bitti) return@setOnClickListener; bitti = true; val dg = i == s.dogru; t.background = zemin(if (dg) 0xFF6FE0D0.toInt() else 0xFF6B3D38.toInt(), 27); if (dg) t.setTextColor(koyu) else { l[s.dogru].background = zemin(0xFF6FE0D0.toInt(), 27); l[s.dogru].setTextColor(koyu) }; cevap(dg); postDelayed({ kapat() }, if (dg) 700 else 2200) }; ic.addView(t, LayoutParams(-1, -2).apply { topMargin = d(8) }) } }
}
