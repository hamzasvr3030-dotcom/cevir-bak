@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.hamza.cevirbak2

import android.app.AppOpsManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    private val kimlik = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == RESULT_OK) locked = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        Store.init(this)
        locked = Store.s.lock
        setContent {
            CbTheme {
                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    if (locked) LockScreen { authenticate() } else Shell()
                    var upd by remember { mutableStateOf<Updater.Rel?>(null) }
                    LaunchedEffect(Unit) {
                        val p = getSharedPreferences("upd", MODE_PRIVATE)
                        if (System.currentTimeMillis() - p.getLong("last", 0) > 6 * 3600_000L) {
                            Updater.check()?.let { r -> p.edit().putLong("last", System.currentTimeMillis()).apply(); if (Updater.newer(r.version, Updater.current(this@MainActivity)) && p.getString("skip", null) != r.version) upd = r }
                        }
                    }
                    upd?.let { UpdateDialog(it) { upd = null } }
                }
            }
        }
        if (locked) authenticate()
    }

    override fun onResume() { super.onResume(); Ui.msg = (Ui.msg ?: "") ; perms++ }

    fun authenticate() {
        if (kasa.sdk.KasaSdk.sharedLock(this)) { runCatching { kimlik.launch(kasa.sdk.KasaSdk.kimlikIntent()) }.onSuccess { return } }
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { locked = false; return }
        runCatching { BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { locked = false }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Çevir Bak kilitli").setSubtitle("Geçmiş ve kelime defteri için kimliğini doğrula").setAllowedAuthenticators(auth).build()) }
    }
}

var perms by mutableIntStateOf(0)

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Lock, null, tint = C.Green, modifier = Modifier.size(48.dp))
        Text("Çevir Bak kilitli", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = onUnlock, Modifier.padding(top = 16.dp)) { Text("Kilidi aç") }
    }
}

@Composable
fun Shell() {
    Scaffold(containerColor = C.Bg, bottomBar = {
        NavigationBar(containerColor = C.Surface) {
            listOf(Icons.Rounded.Home to "Ana", Icons.Rounded.History to "Geçmiş", Icons.Rounded.MenuBook to "Kelimeler", Icons.Rounded.Settings to "Ayarlar").forEachIndexed { i, (ic, l) ->
                NavigationBarItem(Ui.tab == i, { Ui.tab = i }, { Icon(ic, l) }, label = { Text(l) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = C.OnAccent, indicatorColor = C.Green, selectedTextColor = C.Green, unselectedIconColor = C.Muted, unselectedTextColor = C.Muted))
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).statusBarsPadding()) {
            when (Ui.tab) { 0 -> HomeScreen(); 1 -> HistoryScreen(); 2 -> WordsScreen(); else -> SettingsScreen() }
        }
    }
}

// ============================ Ana ekran ============================
@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val s = Store.s
    var result by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Cap("👋 Çevir Bak 2", C.Green, Modifier.padding(top = 18.dp))
        val who = kasa.sdk.rememberUserName()
        Text(who?.let { "Merhaba, $it" } ?: "Merhaba", fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 32.sp)
        Spacer(Modifier.height(14.dp))
        // dil çifti: tek dokunuşla yer değiştirir
        var langPick by remember { mutableStateOf<String?>(null) }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(C.Surface).border(1.dp, C.Line, RoundedCornerShape(22.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { langPick = "from" }.padding(12.dp)) { Cap("Kaynak"); Text(if (s.from == "auto") "Otomatik algıla" else langName(s.from), fontWeight = FontWeight.SemiBold, fontSize = 17.sp) }
            Box(Modifier.size(42.dp).clip(CircleShape).background(C.Surface2).clickable { if (s.from != "auto") Store.settings { it.copy(from = it.to, to = it.from) } else Toast.makeText(ctx, "Kaynak otomatikken yer değiştirilemez", Toast.LENGTH_SHORT).show() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SwapHoriz, "Yer değiştir", tint = C.Green)
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { langPick = "to" }.padding(12.dp), horizontalAlignment = Alignment.End) { Cap("Hedef"); Text(langName(s.to), fontWeight = FontWeight.SemiBold, fontSize = 17.sp) }
        }
        // parlayan Başlat küresi
        Box(Modifier.fillMaxWidth().padding(vertical = 26.dp), contentAlignment = Alignment.Center) { Orb(OverlayService.running) { if (OverlayService.running) OverlayService.stop(ctx) else startBubble(ctx) } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            Mode.entries.forEach { m -> Pill(m.label, s.mode == m) { Store.settings { it.copy(mode = m) } } }
        }
        Text(when (s.mode) { Mode.AREA -> "Baloncuğa dokun, çevrilecek alanı çiz."; Mode.FULL -> "Baloncuğa dokununca bütün ekran yerinde çevrilir."; Mode.AUTO -> "Seçtiğin alan değiştikçe yeniden çevrilir (oyun, altyazı)."; Mode.MANGA -> "Dikey Japonca ve konuşma balonları; çeviri balonun içine." },
            color = C.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Source(Icons.Rounded.PhotoCamera, "Kamera", Modifier.weight(1f)) { ctx.startActivity(Intent(ctx, CameraActivity::class.java)) }
            Source(Icons.Rounded.Image, "Görsel", Modifier.weight(1f)) { ctx.startActivity(Intent(ctx, ImageActivity::class.java)) }
            Source(Icons.Rounded.RecordVoiceOver, "Konuşma", Modifier.weight(1f)) { ctx.startActivity(Intent(ctx, ConversationActivity::class.java)) }
            Source(Icons.Rounded.ContentPaste, "Pano", Modifier.weight(1f)) {
                val t = ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (t.isNullOrBlank()) Toast.makeText(ctx, "Panoda metin yok", Toast.LENGTH_SHORT).show() else result = t
            }
        }
        val recent = Store.data.history.take(6)
        if (recent.isNotEmpty()) {
            Cap("Son çeviriler", modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            recent.forEach { HistoryRow(it) { result = it.src } }
        }
        Permissions()
        langPick?.let { k -> LangDialog(if (k == "from") s.from else s.to, allowAuto = k == "from", { langPick = null }) { v -> Store.settings { if (k == "from") it.copy(from = v) else it.copy(to = v) } } }
    }
    result?.let { ResultSheet(it, "Pano") { result = null } }
}

@Composable
fun Orb(on: Boolean, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "orb")
    val pulse by t.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(200.dp).scale(if (Store.s.reduceMotion) 1f else pulse).clip(CircleShape).background(Brush.radialGradient(listOf((if (on) C.Teal else C.Green).copy(alpha = 0.35f), Color.Transparent))))
        Box(Modifier.size(140.dp).clip(CircleShape).background(Brush.linearGradient(if (on) listOf(C.Teal, C.Green.copy(alpha = 0.7f)) else listOf(C.Green, C.Teal))).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (on) "Durdur" else "Başlat", color = C.OnAccent, fontWeight = FontWeight.Bold, fontSize = 22.sp, fontFamily = InterDisplay)
                Text(if (on) "baloncuk açık" else "baloncuğu aç", color = C.OnAccent.copy(alpha = 0.75f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun Source(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(C.Surface).border(1.dp, C.Line, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = C.Teal); Text(label, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun HistoryRow(t: Tr, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(C.Surface).combinedClickable(onLongClick = onLong, onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t.from.uppercase().take(2), color = C.Green, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Text(t.src.replace('\n', ' '), color = C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.dst.replace('\n', ' '), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${t.from.uppercase()} → ${t.to.uppercase()} · ${t.mode.replaceFirstChar { it.titlecase() }}" + (if (t.blocks > 1) " · ${t.blocks} blok" else "") + (if (t.appLabel.isNotBlank()) " · ${t.appLabel}" else "") + " · ${ago(t.at)}", color = C.Muted, fontSize = 11.sp)
        }
        IconButton(onClick = { Store.toggleFav(t.id) }) { Icon(if (t.fav) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favori", tint = if (t.fav) C.Amber else C.Muted) }
    }
}

@Composable
fun LangDialog(cur: String, allowAuto: Boolean, dismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text("Dil seç") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) { LANGS.filter { allowAuto || it.key != "auto" }.forEach { (k, v) ->
            Text(v, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(k); dismiss() }.padding(12.dp), fontWeight = if (k == cur) FontWeight.Bold else FontWeight.Normal, color = if (k == cur) C.Green else C.Ink)
        } }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Kapat") } })
}

fun usageAccess(ctx: android.content.Context): Boolean {
    val ao = ctx.getSystemService(AppOpsManager::class.java)
    val m = if (Build.VERSION.SDK_INT >= 29) ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) else @Suppress("DEPRECATION") ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    return m == AppOpsManager.MODE_ALLOWED
}

@Composable
fun Permissions() {
    val ctx = LocalContext.current
    val p = perms
    val overlay = remember(p) { Settings.canDrawOverlays(ctx) }
    val usage = remember(p) { usageAccess(ctx) }
    if (overlay && usage) return
    Cap("Kurulum", modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
    Panel(pad = 0.dp) {
        if (!overlay) Row2(Icons.Rounded.Layers, "Üstte gösterme izni", "Baloncuk ve çeviri katmanı için gerekli", C.Amber) { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) }
        if (!usage) Row2(Icons.Rounded.QueryStats, "Kullanım erişimi (isteğe bağlı)", "Uygulama profilleri ve hassas uygulama koruması için hangi uygulamada olduğunu bilir", C.Teal) { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    }
}

// ============================ Geçmiş ============================
@Composable
fun HistoryScreen() {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var favs by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Tr?>(null) }
    var act by remember { mutableStateOf<Tr?>(null) }
    var clearAsk by remember { mutableStateOf(false) }
    val modes = remember(Store.data.history.size) { Store.data.history.map { it.mode }.distinct().take(8) }
    val list = Store.data.history.filter { (!favs || it.fav) && (mode == null || it.mode == mode) && (q.isBlank() || it.src.contains(q, true) || it.dst.contains(q, true) || it.appLabel.contains(q, true)) }
    fun share(text: String) = ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Paylaş"))
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item {
            Text("Geçmiş", fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 28.sp)
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 10.dp), placeholder = { Text("Çevirilerde ara") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true, shape = RoundedCornerShape(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Pill("Tümü", !favs && mode == null) { favs = false; mode = null }; Pill("★ Favoriler", favs) { favs = !favs }
                if (modes.size > 1) modes.forEach { m -> Pill(m.replaceFirstChar { it.titlecase() }, mode == m) { mode = if (mode == m) null else m } }
            }
            if (list.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { share(list.take(300).joinToString("\n\n") { "${it.src}\n→ ${it.dst}" }) }) { Icon(Icons.Rounded.IosShare, null); Text(" Listeyi paylaş") }
                TextButton(onClick = { clearAsk = true }) { Icon(Icons.Rounded.DeleteSweep, null, tint = C.Muted); Text(" Temizle", color = C.Muted) }
            }
            Text("Uzun bas: kopyala, paylaş, seslendir, sil", color = C.Muted, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            if (list.isEmpty()) Text(if (Store.data.history.isEmpty()) "Henüz çeviri yok. Baloncuğu aç ve ekranda bir yere dokun." else "Eşleşen çeviri yok.", color = C.Muted, modifier = Modifier.padding(vertical = 30.dp))
        }
        items(list, key = { it.id }) { t -> HistoryRow(t, onLong = { act = t }) { open = t } }
    }
    open?.let { t -> ResultSheet(t.src, t.appLabel) { open = null } }
    act?.let { t ->
        AlertDialog(onDismissRequest = { act = null }, title = { Text(t.dst.take(80), maxLines = 3) }, text = {
            Column {
                listOf(
                    Triple(Icons.Rounded.ContentCopy, "Çeviriyi kopyala") { ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("çeviri", t.dst)); Toast.makeText(ctx, "Kopyalandı", Toast.LENGTH_SHORT).show() },
                    Triple(Icons.Rounded.IosShare, "Paylaş") { share("${t.src}\n→ ${t.dst}") },
                    Triple(Icons.AutoMirrored.Rounded.VolumeUp, "Seslendir") { Speak.say(ctx, t.dst, t.to) },
                    Triple(if (t.fav) Icons.Rounded.StarBorder else Icons.Rounded.Star, if (t.fav) "Favoriden çıkar" else "Favorilere ekle") { Store.toggleFav(t.id) },
                    Triple(Icons.Rounded.Delete, "Sil") { Store.deleteTr(t.id) },
                ).forEach { (ic, l, f) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { f(); act = null }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(ic, null, tint = C.Green); Text("  $l") }
                }
            }
        }, confirmButton = { TextButton(onClick = { act = null }) { Text("Kapat") } })
    }
    if (clearAsk) AlertDialog(onDismissRequest = { clearAsk = false }, title = { Text("Geçmişi temizle") }, text = { Text("Favoriler dışındaki bütün çeviriler silinir.") },
        confirmButton = { TextButton(onClick = { Store.clearHistory(); clearAsk = false }) { Text("Temizle", color = C.Red) } }, dismissButton = { TextButton(onClick = { clearAsk = false }) { Text("Vazgeç") } })
}

// ============================ Kelime defteri ============================
@Composable
fun WordsScreen() {
    val ctx = LocalContext.current
    var filter by remember { mutableStateOf("all") }
    var quiz by remember { mutableStateOf(false) }
    var shared by remember { mutableStateOf<List<SharedWords.W>>(emptyList()) }
    LaunchedEffect(Unit) { shared = SharedWords.list(ctx) }
    val words = Store.data.words
    val langs = words.map { it.lang }.distinct().take(4)
    if (quiz) { QuizScreen { quiz = false }; return }
    val list = when (filter) { "all" -> words; "fav" -> words.filter { it.level >= 4 }; "new" -> words.filter { it.reps == 0 }; else -> words.filter { it.lang == filter } }
    val due = dueWords().size
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item {
            Cap("Kelime defteri", C.Green)
            Text("${words.size} kelime", fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 30.sp)
            Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Tümü", filter == "all") { filter = "all" }; Pill("Yeni", filter == "new") { filter = "new" }; Pill("Öğrenilen", filter == "fav") { filter = "fav" }
                langs.forEach { l -> Pill(l.uppercase(), filter == l, C.Teal) { filter = l } }
            }
            Panel(Modifier.fillMaxWidth(), accent = C.Green) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Cap("Günlük mini test", C.Green)
                        Text("${minOf(due, Store.s.dailyGoal)} kelime · ${maxOf(1, minOf(due, Store.s.dailyGoal) / 4)} dk", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text("🔥 ${Store.streak()} günlük seri", color = C.Muted, fontSize = 13.sp)
                    }
                    Button(onClick = { if (due == 0) Toast.makeText(ctx, "Bugünlük tekrar yok 🎉", Toast.LENGTH_SHORT).show() else quiz = true }) { Text("Başla") }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (words.isEmpty()) Text("Çeviri katmanında bir kelimeye dokunup \"Kelime defterine ekle\" de; burada nereden geldiğiyle birlikte birikir.", color = C.Muted, modifier = Modifier.padding(vertical = 20.dp))
        }
        items(list, key = { it.id }) { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(C.Surface).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w.word + if (w.ipa.isNotBlank()) " (${w.ipa})" else "", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(w.meaning, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(w.source, ago(w.at)).filter { it.isNotBlank() }.joinToString(" · "), color = C.Muted, fontSize = 12.sp)
                    if (w.context.isNotBlank()) Text("“${w.context}”", color = C.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Levels(w.level)
                    Row {
                        IconButton(onClick = { Speak.say(ctx, w.word, w.lang) }, Modifier.size(34.dp)) { Icon(Icons.Rounded.VolumeUp, "Telaffuz", tint = C.Muted, modifier = Modifier.size(18.dp)) }
                        IconButton(onClick = { Store.update { d -> d.copy(words = d.words.filter { it.id != w.id }) } }, Modifier.size(34.dp)) { Icon(Icons.Rounded.DeleteOutline, "Sil", tint = C.Muted, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Hub, null, tint = C.Teal)
                    Column(Modifier.padding(start = 12.dp)) { Text("Nüsha ve Kadraj ile ortak", fontWeight = FontWeight.SemiBold); Text("Üç uygulamada kaydedilen kelimeler tek listede", color = C.Muted, fontSize = 13.sp) }
                }
                if (!SharedWords.available(ctx)) Text("Ortak liste Nüsha 2.0 yüklüyken çalışır.", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                val others = shared.filter { s -> words.none { it.word.equals(s.word, true) } }
                others.take(30).forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(s.word, fontWeight = FontWeight.Medium); Text(s.meaning.take(80), color = C.Muted, fontSize = 12.sp) }
                        Text(SharedWords.sourceName(s.source) + " · " + ago(s.at), color = C.Muted, fontSize = 11.sp)
                        IconButton(onClick = { Store.addWord(Word(now(), s.word, s.meaning, LangId.guess(s.word), "", SharedWords.sourceName(s.source))) }) { Icon(Icons.Rounded.Add, "Deftere al", tint = C.Green) }
                    }
                }
            }
        }
    }
}

fun dueWords(): List<Word> {
    val t = now(); val ws = Store.data.words
    val review = ws.filter { it.reps > 0 && it.due <= t }.sortedBy { it.due }
    val fresh = ws.filter { it.reps == 0 }.sortedBy { it.at }
    return (review + fresh).take(maxOf(Store.s.dailyGoal, 1) * 2)
}

/** Günlük mini test: aralıklı tekrar (Nüsha ile aynı FSRS). */
@Composable
fun QuizScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val deck = remember { dueWords().take(Store.s.dailyGoal).toMutableStateList() }
    var shown by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    val total = remember { deck.size }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.Rounded.Close, "Kapat") }
            LinearProgressIndicator(progress = { if (total == 0) 1f else done / total.toFloat() }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), color = C.Green)
            Text("$done/$total", color = C.Muted)
        }
        val w = deck.firstOrNull()
        if (w == null) {
            LaunchedEffect(Unit) { Store.update { d -> d.copy(quizDays = (d.quizDays + Store.today()).distinct().takeLast(400)) } }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("🎉", fontSize = 56.sp); Text("Bugünkü test bitti", fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("🔥 ${Store.streak()} günlük seri", color = C.Muted, modifier = Modifier.padding(top = 6.dp))
                Button(onClick = onDone, Modifier.padding(top = 20.dp)) { Text("Tamam") }
            }
            return@Column
        }
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(C.Surface).border(1.dp, C.Line, RoundedCornerShape(28.dp)).clickable { shown = true }.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Cap(langName(w.lang) + " · " + w.source.ifBlank { "Çevir Bak" })
            Text(w.word, fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 34.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            if (w.ipa.isNotBlank()) Text("/${w.ipa}/", color = C.Muted)
            IconButton(onClick = { Speak.say(ctx, w.word, w.lang) }) { Icon(Icons.Rounded.VolumeUp, "Telaffuz", tint = C.Green) }
            if (shown) {
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = C.Line)
                Text(w.meaning, fontSize = 20.sp, textAlign = TextAlign.Center)
                if (w.context.isNotBlank()) Text("“${w.context}”", color = C.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            } else Text("Anlamını hatırla, sonra dokun", color = C.Muted, modifier = Modifier.padding(top = 16.dp))
        }
        Spacer(Modifier.weight(1f))
        if (shown) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "Tekrar", 2 to "Zor", 3 to "İyi", 4 to "Kolay").forEach { (g, l) ->
                Button(onClick = {
                    val nw = Fsrs.review(w, g)
                    Store.update { d -> d.copy(words = d.words.map { if (it.id == w.id) nw else it }) }
                    deck.removeAt(0); if (g == 1) deck.add(nw); else done++
                    shown = false
                }, Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = when (g) { 1 -> C.Red; 2 -> C.Amber; 3 -> C.Teal; else -> C.Green }, contentColor = C.OnAccent), shape = RoundedCornerShape(16.dp)) { Text(l, fontWeight = FontWeight.Bold) }
            }
        } else Button(onClick = { shown = true }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("Göster", fontWeight = FontWeight.Bold) }
    }
}

// ============================ Ayarlar ============================
@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val s = Store.s
    val scope = rememberCoroutineScope()
    var profileEdit by remember { mutableStateOf<Profile?>(null) }
    var addProfile by remember { mutableStateOf(false) }
    var keyDlg by remember { mutableStateOf(false) }
    var sensDlg by remember { mutableStateOf(false) }
    var upd by remember { mutableStateOf<String?>(null) }
    var rel by remember { mutableStateOf<Updater.Rel?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 30.dp)) {
        Cap("Ayarlar", C.Green, Modifier.padding(top = 18.dp))
        Text("Profiller", fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        Row(Modifier.padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Cap("Uygulamaya göre", modifier = Modifier.weight(1f)); Text("Ekle", color = C.Green, modifier = Modifier.clickable { addProfile = true })
        }
        Panel(pad = 0.dp) {
            Toggle2(Icons.Rounded.AutoAwesome, "Profiller", "Uygulamaya geçince dil çifti, mod ve motor otomatik seçilir" + if (!usageAccess(ctx)) " (kullanım erişimi gerekli)" else "", s.profilesOn) { v -> Store.settings { it.copy(profilesOn = v) } }
            Store.data.profiles.forEach { p ->
                Row2(Icons.Rounded.Apps, "${p.emoji} ${p.label}", if (p.off) "Çeviri kapalı · ekran alınmaz" else "${if (p.from == "auto") "Otomatik" else p.from.uppercase()} → ${p.to.uppercase()} · ${p.mode.label} · ${p.engine.label.substringBefore(" ·")}", if (p.off) C.Red else C.Teal) { profileEdit = p }
            }
            Row2(Icons.Rounded.AccountBalance, "🏦 Banka ve şifre uygulamaları", "Çeviri kapalı · baloncuk gizlenir, ekran alınmaz (${s.sensitive.size})", C.Red,
                { Switch(s.protect, { v -> Store.settings { it.copy(protect = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = C.Red, checkedThumbColor = Color.White)) }) { sensDlg = true }
        }

        Cap("Çeviri motoru", modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        Panel(pad = 0.dp) {
            Engine.entries.forEach { e ->
                Row(Modifier.fillMaxWidth().clickable { if (e == Engine.DEEPL && s.deeplKey.isBlank()) keyDlg = true; Store.settings { it.copy(engine = e) } }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.engine == e, { if (e == Engine.DEEPL && s.deeplKey.isBlank()) keyDlg = true; Store.settings { it.copy(engine = e) } })
                    Column(Modifier.weight(1f)) { Text(e.label, fontWeight = FontWeight.Medium); Text(e.privacy, color = C.Muted, fontSize = 13.sp) }
                    if (e == Engine.DEEPL) TextButton(onClick = { keyDlg = true }) { Text(if (s.deeplKey.isBlank()) "Anahtar" else "Değiştir") }
                }
            }
        }
        Text("Çevrimiçi motor yanıt vermezse çeviri kendiliğinden ML Kit ile çevrimdışı yapılır. Karşılaştırmalı görünüm sonuç ekranındaki \"Karşılaştır\" ile açılır.", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        Cap("Baloncuk", modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        Panel {
            // canlı önizleme
            Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xFF1C2A40), Color(0xFF3A2A1C))))) {
                val sz = listOf(46, 56, 68)[s.bubbleSize].dp
                Box(Modifier.align(Alignment.CenterEnd).offset(x = if (s.edgeHide) sz * 0.35f else 0.dp).size(sz).alpha(s.bubbleAlpha).clip(CircleShape).background(Brush.radialGradient(listOf(C.Green, C.Teal.copy(alpha = 0.85f), C.Teal.copy(alpha = 0.35f)))), contentAlignment = Alignment.Center) {
                    Text("文", color = C.OnAccent, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text("Saydamlık", Modifier.weight(1f)); Text("%${(s.bubbleAlpha * 100).toInt()}", color = C.Muted) }
            Slider(s.bubbleAlpha, { v -> Store.settings { it.copy(bubbleAlpha = (v * 20).toInt() / 20f) } }, valueRange = 0.3f..1f)
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Boyut", Modifier.weight(1f)); listOf("Küçük", "Orta", "Büyük").forEachIndexed { i, l -> Pill(l, s.bubbleSize == i, modifier = Modifier.padding(start = 4.dp)) { Store.settings { it.copy(bubbleSize = i) } } } }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text("Kenara gizlen", Modifier.weight(1f)); Switch(s.edgeHide, { v -> Store.settings { it.copy(edgeHide = v) } }) }
            Text("Çift dokunuş", modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("full" to "Tüm ekran", "last" to "Son alan", "auto" to "Otomatik").forEach { (k, l) -> Pill(l, s.doubleTap == k, C.Teal) { Store.settings { it.copy(doubleTap = k) } } }
            }
            Text("Uzun basış modu değiştirir (Alan → Tüm ekran → Otomatik → Manga). Değişiklikler baloncuk yeniden açılınca uygulanır.", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }

        Cap("Davranış", modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        Panel(pad = 0.dp) {
            Row2(Icons.Rounded.Autorenew, "Otomatik mod aralığı", "${"%.1f".format(s.autoInterval / 1000f)} sn · değişmeyen karede OCR yapılmaz", C.Teal) { Store.settings { it.copy(autoInterval = listOf(800, 1200, 2000, 3000).let { l -> l[(l.indexOf(it.autoInterval) + 1) % l.size] }) } }
            Toggle2(Icons.Rounded.ContentPaste, "Pano baloncuğu", "Yabancı metin kopyalanınca küçük çeviri balonu (Android bazı durumlarda arka planda panoyu gizler)", s.clipBubble) { v -> Store.settings { it.copy(clipBubble = v) } }
            Toggle2(Icons.Rounded.Hub, "Ortak kelime listesi", "Kaydettiğin kelimeler Nüsha ve Kadraj'la paylaşılır (cihaz içi)", s.shareWords) { v -> Store.settings { it.copy(shareWords = v) } }
            Row2(Icons.Rounded.Flag, "Günlük test hedefi", "${s.dailyGoal} kelime", C.Amber) { Store.settings { it.copy(dailyGoal = listOf(6, 12, 20, 30).let { l -> l[(l.indexOf(it.dailyGoal) + 1) % l.size] }) } }
            Toggle2(Icons.Rounded.Lock, "Uygulama kilidi", if (kasa.sdk.KasaSdk.sharedLock(ctx)) "Kasa Kimlik ortak kilidi kullanılır" else "Geçmiş ve kelime defteri için parmak izi", s.lock) { v -> Store.settings { it.copy(lock = v) } }
            Toggle2(Icons.Rounded.Animation, "Hareketi azalt", "Küre nabzı ve parıltı animasyonları kapanır", s.reduceMotion) { v -> Store.settings { it.copy(reduceMotion = v) } }
        }
        Permissions()

        Cap("Uygulama", modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        Panel(pad = 0.dp) {
            Row2(Icons.Rounded.SystemUpdate, "Sürüm ${Updater.current(ctx)}", upd ?: "Güncellemeleri denetle") {
                upd = "Denetleniyor…"
                scope.launch { val r = Updater.check(); upd = when { r == null -> Updater.lastError ?: "Denetlenemedi"; Updater.newer(r.version, Updater.current(ctx)) -> { rel = r; "Yeni sürüm: ${r.version}" }; else -> "En güncel sürümü kullanıyorsun" } }
            }
            Row2(Icons.Rounded.Shield, "Kasa", if (kasa.sdk.KasaSdk.kasaInstalled(ctx)) "Şifreli yedek ve çökme raporu Kasa üzerinden" else "Kasa yüklü değil", C.Teal)
            Row2(Icons.Rounded.Info, "Çevir Bak 2", "Yeni paket (com.hamza.cevirbak2). Eski 1.5 Kasa'da yedekli kalır.", C.Muted)
        }
    }
    rel?.let { UpdateDialog(it) { rel = null } }
    if (keyDlg) {
        var k by remember { mutableStateOf(s.deeplKey) }
        AlertDialog(onDismissRequest = { keyDlg = false }, title = { Text("DeepL API anahtarı") },
            text = { Column { Text("deepl.com hesabından aldığın anahtar. Yalnızca bu telefonda saklanır.", color = C.Muted, fontSize = 13.sp); OutlinedTextField(k, { k = it.trim() }, Modifier.padding(top = 10.dp), singleLine = true) } },
            confirmButton = { TextButton(onClick = { Store.settings { it.copy(deeplKey = k, engine = if (k.isBlank() && it.engine == Engine.DEEPL) Engine.MLKIT else it.engine) }; keyDlg = false }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { keyDlg = false }) { Text("Vazgeç") } })
    }
    if (sensDlg) {
        var t by remember { mutableStateOf(s.sensitive.joinToString("\n")) }
        AlertDialog(onDismissRequest = { sensDlg = false }, title = { Text("Hassas uygulamalar") },
            text = { Column { Text("Paket adının başı ya da bir parçası; her satıra bir tane. Bu uygulamalarda baloncuk gizlenir ve ekran alınmaz.", color = C.Muted, fontSize = 13.sp)
                OutlinedTextField(t, { t = it }, Modifier.padding(top = 10.dp).heightIn(max = 300.dp)) } },
            confirmButton = { TextButton(onClick = { Store.settings { it.copy(sensitive = t.lines().map { l -> l.trim() }.filter { l -> l.isNotEmpty() }) }; sensDlg = false }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { sensDlg = false }) { Text("Vazgeç") } })
    }
    if (addProfile) AppPickDialog({ addProfile = false }) { pkg, label -> addProfile = false; profileEdit = Profile(pkg, label, emoji = guessEmoji(pkg)) }
    profileEdit?.let { p -> ProfileDialog(p) { profileEdit = null } }
}

fun guessEmoji(p: String) = when { listOf("game", "games", "unity", "supercell", "mihoyo", "hoyoverse", "netease").any { it in p } -> "🎮"; listOf("manga", "comic", "tachiyomi", "mihon", "webtoon").any { it in p } -> "📖"; listOf("youtube", "netflix", "video", "perde").any { it in p } -> "🎬"; listOf("chrome", "browser", "firefox", "opera").any { it in p } -> "🌐"; else -> "📱" }

@Composable
fun AppPickDialog(dismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val apps by produceState<List<Pair<String, String>>?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.distinct()
                .filter { it != ctx.packageName }.map { it to appName(ctx, it) }.sortedBy { it.second.lowercase() }
        }
    }
    var q by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Uygulama seç") }, text = {
        Column {
            OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Ara") })
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                apps?.filter { q.isBlank() || it.second.contains(q, true) }?.forEach { (p, l) -> Text(l, Modifier.fillMaxWidth().clickable { onPick(p, l) }.padding(10.dp)) } ?: CircularProgressIndicator()
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Kapat") } })
}

@Composable
fun ProfileDialog(p0: Profile, dismiss: () -> Unit) {
    var p by remember { mutableStateOf(p0) }
    var pick by remember { mutableStateOf<String?>(null) }
    val exists = Store.data.profiles.any { it.pkg == p0.pkg }
    AlertDialog(onDismissRequest = dismiss, title = { Text("${p.emoji} ${p.label}") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Dil çifti", Modifier.weight(1f))
                TextButton(onClick = { pick = "from" }) { Text(if (p.from == "auto") "Otomatik" else langName(p.from)) }; Text("→"); TextButton(onClick = { pick = "to" }) { Text(langName(p.to)) }
            }
            Text("Mod", modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Mode.entries.forEach { m -> Pill(m.label, p.mode == m) { p = p.copy(mode = m) } } }
            Text("Motor", modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Engine.entries.forEach { e -> Pill(e.label.substringBefore(" ·").substringBefore(" ("), p.engine == e, C.Teal) { p = p.copy(engine = e) } } }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text("Bu uygulamada çeviriyi kapat (ekran alınmaz)", Modifier.weight(1f), fontSize = 14.sp); Switch(p.off, { p = p.copy(off = it) }) }
        }
    }, confirmButton = { TextButton(onClick = { Store.update { d -> d.copy(profiles = d.profiles.filter { it.pkg != p.pkg } + p) }; dismiss() }) { Text("Kaydet") } },
        dismissButton = { Row { if (exists) TextButton(onClick = { Store.update { d -> d.copy(profiles = d.profiles.filter { it.pkg != p.pkg }) }; dismiss() }) { Text("Sil", color = C.Red) }; TextButton(onClick = dismiss) { Text("Vazgeç") } } })
    pick?.let { k -> LangDialog(if (k == "from") p.from else p.to, k == "from", { pick = null }) { v -> p = if (k == "from") p.copy(from = v) else p.copy(to = v) } }
}
