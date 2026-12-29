package com.hamza.cevirbak2

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kasa.sdk.KasaSdk
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.pow

fun now() = System.currentTimeMillis()

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        KasaSdk.init(this, backup = { out -> out.write(Store.export()) }, restore = { inp -> Store.import(inp.readBytes()) })
        Dersler.init(this); Yapay.init(); Notif.channels(this); Hatirlat.kur(this)
    }
}

/** Çeviri modları. */
enum class Mode(val label: String) { AREA("Alan"), FULL("Tüm ekran"), AUTO("Otomatik"), MANGA("Manga") }

/** Çeviri motorları. */
enum class Engine(val label: String, val privacy: String) {
    MLKIT("ML Kit · çevrimdışı", "Hiçbir şey telefondan çıkmaz"),
    GOOGLE("Google Çeviri", "Yalnızca seçilen metin gönderilir"),
    DEEPL("DeepL (kendi anahtarın)", "Daha doğal cümleler"),
}

@Serializable data class Box(val l: Int, val t: Int, val r: Int, val b: Int) {
    val w get() = r - l; val h get() = b - t
}

/** Bir çeviri kaydı (geçmiş). */
@Serializable data class Tr(
    val id: Long, val src: String, val dst: String, val from: String, val to: String,
    val app: String = "", val appLabel: String = "", val at: Long = now(), val mode: String = "text",
    val blocks: Int = 1, val fav: Boolean = false, val engine: String = "MLKIT",
)

/** Kelime defteri girdisi: bağlam + kaynak + FSRS tekrar durumu. */
@Serializable data class Word(
    val id: Long, val word: String, val meaning: String, val lang: String, val context: String = "", val source: String = "",
    val at: Long = now(), val pos: String = "", val ipa: String = "",
    val stability: Double = 0.0, val difficulty: Double = 5.0, val due: Long = 0, val reps: Int = 0, val lapses: Int = 0, val last: Long = 0,
) {
    /** 5 kademeli öğrenme seviyesi (FSRS kararlılığına göre). */
    val level: Int get() = when { reps == 0 -> 0; stability < 1 -> 1; stability < 3 -> 2; stability < 7 -> 3; stability < 21 -> 4; else -> 5 }
}

/** Uygulama profili: o uygulamaya geçince otomatik seçilir. */
@Serializable data class Profile(
    val pkg: String, val label: String, val from: String = "auto", val to: String = "tr", val mode: Mode = Mode.AREA,
    val engine: Engine = Engine.MLKIT, val off: Boolean = false, val emoji: String = "🌐",
)

@Serializable data class Settings(
    val from: String = "auto", val to: String = "tr", val mode: Mode = Mode.AREA, val engine: Engine = Engine.MLKIT,
    val deeplKey: String = "",
    // baloncuk
    val bubbleSize: Int = 1,          // 0 küçük · 1 orta · 2 büyük
    val bubbleAlpha: Float = 0.7f,
    val edgeHide: Boolean = true,
    val doubleTap: String = "full",   // full | last | auto
    // davranış
    val autoInterval: Int = 1200,
    val profilesOn: Boolean = true,
    val protect: Boolean = true,
    val sensitive: List<String> = DEFAULT_SENSITIVE,
    val clipBubble: Boolean = true,
    val lock: Boolean = false,
    val reduceMotion: Boolean = false,
    val shareWords: Boolean = true,
    val dailyGoal: Int = 12,
    // 3.0
    val seviye: String = "B1",
    val otoKelime: Boolean = true,
    val hatirlat: Boolean = false,
    val hatirlatSaat: Int = 19,
    // 3.1
    val kilit: Boolean = false,
    /** iki soru arasında en az kaç dakika; 0 = her açışta */
    val kilitDk: Int = 10,
)

/** Çöp kutusu: 30 gün bekler. */
@Serializable data class Cop(val at: Long, val kelime: Word? = null, val ceviri: Tr? = null) { val id get() = kelime?.id ?: ceviri?.id ?: at }

@Serializable data class Data(
    val settings: Settings = Settings(),
    val history: List<Tr> = emptyList(),
    val words: List<Word> = emptyList(),
    val profiles: List<Profile> = DEFAULT_PROFILES,
    val regions: Map<String, Box> = emptyMap(),
    val quizDays: List<String> = emptyList(),
    val cop: List<Cop> = emptyList(),
    val sahne: Map<String, Int> = emptyMap(),     // sahne → en iyi ortalama telaffuz
    val okunan: Map<String, String> = emptyMap(),  // okuma metni → okunduğu gün
    val otoGun: Map<String, Int> = emptyMap(),    // gün → otomatik eklenen kelime sayısı
    val lastBubbleY: Int = 400, val lastBubbleRight: Boolean = true,
)

val DEFAULT_SENSITIVE = listOf(
    "com.ziraat", "com.garanti", "com.akbank", "com.ykb", "com.isbank", "com.vakifbank", "com.pozitron", "com.finansbank", "com.qnb", "com.denizbank",
    "com.teb", "com.ingbank", "com.kuveytturk", "com.halkbank", "tr.com.halkbank", "com.albarakaturk", "com.magiclick", "com.enpara", "com.papara", "com.paypal",
    "com.x8bit.bitwarden", "com.lastpass", "com.agilebits.onepassword", "com.dashlane", "keepass", "com.google.android.apps.authenticator2", "com.azure.authenticator",
    "com.kasa.merkez",
)

val DEFAULT_PROFILES = listOf(
    Profile("com.android.chrome", "Chrome", "auto", "tr", Mode.AREA, emoji = "🌐"),
)

/** ML Kit çeviri dilleri (gösterilenler). */
val LANGS = linkedMapOf(
    "auto" to "Otomatik", "tr" to "Türkçe", "en" to "İngilizce", "ja" to "Japonca", "ko" to "Korece", "zh" to "Çince", "de" to "Almanca",
    "fr" to "Fransızca", "es" to "İspanyolca", "it" to "İtalyanca", "ru" to "Rusça", "ar" to "Arapça", "pt" to "Portekizce", "hi" to "Hintçe", "nl" to "Felemenkçe",
)
fun langName(c: String) = LANGS[c] ?: c.uppercase()

val J = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

object Store {
    lateinit var ctx: Context
    private lateinit var file: File
    var data by mutableStateOf(Data())
        private set
    val s get() = data.settings

    @Synchronized fun init(c: Context) {
        if (::file.isInitialized) return
        ctx = c.applicationContext; file = File(ctx.filesDir, "cevirbak.json")
        data = runCatching { J.decodeFromString<Data>(file.readText()) }.getOrDefault(Data())
        val sinir = now() - 30 * 86_400_000L; if (data.cop.any { it.at < sinir }) update { d -> d.copy(cop = d.cop.filter { it.at >= sinir }) }
    }

    @Synchronized fun update(f: (Data) -> Data) {
        data = f(data)
        runCatching { val tmp = File(file.path + ".tmp"); tmp.writeText(J.encodeToString(Data.serializer(), data)); tmp.renameTo(file) || run { file.writeText(tmp.readText()); tmp.delete() } }
    }
    fun settings(f: (Settings) -> Settings) = update { it.copy(settings = f(it.settings)) }

    fun export(): ByteArray = J.encodeToString(Data.serializer(), data).toByteArray()
    fun import(b: ByteArray) { val d = J.decodeFromString<Data>(String(b)); update { d } }

    fun addHistory(t: Tr) {
        update { d -> d.copy(history = (listOf(t) + d.history.filter { !(it.src == t.src && it.to == t.to && !it.fav) }).take(1000)) }
        if (s.otoKelime && t.from == "en" && t.to == "tr") otomatik(t)
    }
    /** Çevrilen İngilizce metindeki teknik kelimeler deftere girer; günde en çok 3. */
    private fun otomatik(t: Tr) { val g = today(); var n = data.otoGun[g] ?: 0; val var_ = data.words.map { it.word.lowercase() }.toSet() + data.cop.mapNotNull { it.kelime?.word?.lowercase() }
        Dersler.adaylar(t.src, 40).mapNotNull { Dersler.bul(it) }.filter { it.en !in var_ }.forEach { m -> if (n < 3) { addWord(Dersler.kelime(m, n).copy(context = Dersler.cumlele(t.src).firstOrNull { c -> c.contains(m.en, true) }?.take(160) ?: m.ornek, source = t.appLabel.ifBlank { "Çevirdiğin metin" })); n++ } }
        if (n != (data.otoGun[g] ?: 0)) update { it.copy(otoGun = mapOf(g to n)) } }

    fun silKelime(ids: Set<Long>) { val x = data.words.filter { it.id in ids }; if (x.isEmpty()) return; update { d -> d.copy(words = d.words.filter { it.id !in ids }, cop = x.map { Cop(now(), kelime = it) } + d.cop) }; if (s.shareWords) x.forEach { SharedWords.delete(ctx, it.word) }; Bilgi.yenile(ctx) }
    fun silTr(ids: Set<Long>) = update { d -> d.copy(history = d.history.filter { it.id !in ids }, cop = d.history.filter { it.id in ids }.map { Cop(now(), ceviri = it) } + d.cop) }
    fun geriAl(ids: Set<Long>) { val x = data.cop.filter { it.id in ids }; update { d -> d.copy(cop = d.cop.filter { it.id !in ids }, words = x.mapNotNull { it.kelime }.filter { k -> d.words.none { it.word.equals(k.word, true) && it.lang == k.lang } } + d.words, history = (x.mapNotNull { it.ceviri } + d.history).sortedByDescending { it.at }) }; if (s.shareWords) x.mapNotNull { it.kelime }.forEach { SharedWords.insert(ctx, it) } }
    fun kaliciSil(ids: Set<Long>) = update { d -> d.copy(cop = d.cop.filter { it.id !in ids }) }
    fun gunIsle() { update { d -> d.copy(quizDays = (d.quizDays + today()).distinct().takeLast(400)) }; Bilgi.yenile(ctx) }

    fun deleteTr(id: Long) = silTr(setOf(id))
    fun clearHistory() = silTr(data.history.filter { !it.fav }.map { it.id }.toSet())
    fun toggleFav(id: Long) = update { d -> d.copy(history = d.history.map { if (it.id == id) it.copy(fav = !it.fav) else it }) }

    fun addWord(w: Word): Boolean {
        if (data.words.any { it.word.equals(w.word, true) && it.lang == w.lang }) return false
        update { d -> d.copy(words = listOf(w) + d.words) }
        if (s.shareWords) SharedWords.insert(ctx, w)
        return true
    }

    fun profileFor(pkg: String?): Profile? = if (pkg == null || !s.profilesOn) null else data.profiles.firstOrNull { it.pkg == pkg }
    fun isSensitive(pkg: String?): Boolean = pkg != null && s.protect && (s.sensitive.any { pkg.startsWith(it) || pkg.contains(it) } || data.profiles.any { it.pkg == pkg && it.off })

    fun today(): String = LocalDate.now().toString()
    /** Art arda test yapılan gün sayısı. */
    fun streak(): Int {
        val days = data.quizDays.toSet(); var d = LocalDate.now(); var n = 0
        if (d.toString() !in days) d = d.minusDays(1)
        while (d.toString() in days) { n++; d = d.minusDays(1) }
        return n
    }
}

/**
 * FSRS-4.5 (Nüsha ile aynı tekrar algoritması), sadeleştirilmiş: 4 not (1 Tekrar · 2 Zor · 3 İyi · 4 Kolay).
 * Varsayılan ağırlıklar; hedef hatırlama %90.
 */
object Fsrs {
    private val w = doubleArrayOf(0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031, 1.6474, 0.1367, 1.0461, 2.1072, 0.0793, 0.3246, 1.587, 0.2272, 2.8755)
    private const val DECAY = -0.5
    private val FACTOR = 0.9.pow(1 / DECAY) - 1
    private const val DAY = 86_400_000L

    fun retrievability(elapsedDays: Double, s: Double) = (1 + FACTOR * elapsedDays / s).pow(DECAY)
    fun interval(s: Double) = (s / FACTOR * (0.9.pow(1 / DECAY) - 1)).coerceIn(1.0, 365.0)

    fun review(c: Word, grade: Int, t: Long = now()): Word {
        val g = grade.coerceIn(1, 4)
        val (s, d) = if (c.reps == 0) {
            w[g - 1] to (w[4] - exp(w[5] * (g - 1)) + 1).coerceIn(1.0, 10.0)
        } else {
            val el = ((t - c.last).coerceAtLeast(0) / DAY.toDouble())
            val r = retrievability(el, c.stability.coerceAtLeast(0.1))
            val nd = (c.difficulty - w[6] * (g - 3)).let { w[7] * (w[4] - exp(w[5] * 2) + 1) + (1 - w[7]) * it }.coerceIn(1.0, 10.0)
            val ns = if (g == 1) w[11] * nd.pow(-w[12]) * ((c.stability + 1).pow(w[13]) - 1) * exp(w[14] * (1 - r))
            else c.stability * (1 + exp(w[8]) * (11 - nd) * c.stability.pow(-w[9]) * (exp(w[10] * (1 - r)) - 1) * (if (g == 2) w[15] else 1.0) * (if (g == 4) w[16] else 1.0))
            ns to nd
        }
        val days = if (g == 1) 0.007 else interval(s)
        return c.copy(stability = s, difficulty = d, reps = c.reps + 1, lapses = c.lapses + if (g == 1 && c.reps > 0) 1 else 0, last = t, due = t + (days * DAY).toLong())
    }
}

/** Uygulama içi durum (Compose). */
object Ui {
    var tab by mutableStateOf(0)
    /** Açık alt sayfa: teknik, defter, gecmis, ceviri, ayar, ayrinti, cop, seviye. */
    var alt by mutableStateOf<String?>(null)
    var msg by mutableStateOf<String?>(null)
    var running by mutableStateOf(false)
    var accent by mutableStateOf<Long?>(null)
    var light by mutableStateOf(false)
}
