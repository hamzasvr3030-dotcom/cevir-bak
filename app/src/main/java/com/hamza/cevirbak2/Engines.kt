package com.hamza.cevirbak2

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.speech.tts.TextToSpeech
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }; addOnFailureListener { c.resumeWithException(it) }
}

// ============================ Bildirim kanalları ============================
object Notif {
    const val RUN = "run"; const val CLIP = "clip"
    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(RUN, "Çeviri baloncuğu", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CLIP, "Mini test hatırlatıcısı", NotificationManager.IMPORTANCE_DEFAULT))
    }
}

// ============================ OCR ============================
/** Bir metin kutusu: OCR'ın verdiği konum, orijinal metin ve (sonra) çeviri. */
data class Block(val text: String, val box: Rect, val lines: Int, val vertical: Boolean, val lang: String = "", var tr: String = "")

object Ocr {
    enum class Script { LATIN, JAPANESE, CHINESE, KOREAN, DEVANAGARI }
    private val cache = HashMap<Script, TextRecognizer>()
    private fun client(s: Script) = cache.getOrPut(s) {
        TextRecognition.getClient(when (s) {
            Script.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
            Script.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
            Script.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
            Script.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
            Script.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
        })
    }
    fun scriptFor(lang: String) = when (lang) { "ja" -> Script.JAPANESE; "zh" -> Script.CHINESE; "ko" -> Script.KOREAN; "hi", "mr", "ne" -> Script.DEVANAGARI; else -> Script.LATIN }

    /**
     * Görseldeki metin bloklarını bulur. Kaynak dil "otomatik" ise önce Latin, sonuç zayıfsa CJK tanıyıcıları denenir.
     * [manga] = konuşma balonu odaklı birleştirme (yakın satırlar tek balon).
     */
    suspend fun read(bmp: Bitmap, from: String, manga: Boolean = false, offset: Rect? = null): List<Block> {
        val img = InputImage.fromBitmap(bmp, 0)
        val scripts = if (from != "auto") listOf(scriptFor(from)) else if (manga) listOf(Script.JAPANESE) else listOf(Script.LATIN, Script.JAPANESE, Script.CHINESE, Script.KOREAN)
        var best: List<Block> = emptyList(); var bestScore = -1
        for (s in scripts) {
            val res = runCatching { client(s).process(img).await() }.getOrNull() ?: continue
            val blocks = res.textBlocks.mapNotNull { b ->
                val r = b.boundingBox ?: return@mapNotNull null
                val vertical = r.height() > r.width() * 1.6 && b.lines.size > 1 && b.lines.all { (it.boundingBox?.let { lb -> lb.height() > lb.width() } ?: false) }
                val sep = if (s == Script.LATIN || s == Script.DEVANAGARI) " " else ""
                val txt = (if (vertical) b.lines.sortedByDescending { it.boundingBox?.left ?: 0 } else b.lines).joinToString(sep) { it.text }.let { t -> if (sep == " ") t.replace("- ", "") else t }
                Block(txt.trim(), offset?.let { Rect(r.left + it.left, r.top + it.top, r.right + it.left, r.bottom + it.top) } ?: r, b.lines.size, vertical)
            }.filter { it.text.isNotBlank() }
            val score = blocks.sumOf { b -> b.text.count { c -> c.isLetter() } }
            // CJK tanıyıcı Latin metni de okur; ancak gerçekten CJK karakter bulduysa tercih et
            val cjk = blocks.sumOf { b -> b.text.count { c -> Character.UnicodeScript.of(c.code) in CJK } }
            val eff = if (s == Script.LATIN) score else if (cjk > 2) score + cjk * 3 else -1
            if (eff > bestScore) { bestScore = eff; best = blocks }
            if (s == Script.LATIN && from == "auto" && blocks.isNotEmpty() && blocks.none { b -> b.text.any { c -> c == '?' || c == '□' } } && score > 20) {
                // Latin sonuç güçlüyse CJK denemelerini atla (pil dostu)
                val wordsOk = blocks.sumOf { it.text.split(' ').count { w -> w.length > 1 } } >= 3
                if (wordsOk) break
            }
        }
        return if (manga) mergeBalloons(best) else best
    }
    private val CJK = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL)

    /** Manga: birbirine çok yakın blokları aynı konuşma balonu say. */
    private fun mergeBalloons(src: List<Block>): List<Block> {
        val out = src.toMutableList()
        var merged = true
        while (merged) {
            merged = false
            loop@ for (i in out.indices) for (j in i + 1 until out.size) {
                val a = out[i].box; val b = out[j].box
                val gap = (minOf(a.width(), a.height(), b.width(), b.height()) * 0.6).toInt().coerceAtLeast(12)
                val ra = Rect(a).apply { inset(-gap, -gap) }
                if (Rect.intersects(ra, b)) {
                    val u = Rect(a).apply { union(b) }
                    val first = if (out[i].vertical) (if (a.left > b.left) out[i] to out[j] else out[j] to out[i]) else (if (a.top <= b.top) out[i] to out[j] else out[j] to out[i])
                    out[i] = Block(first.first.text + first.second.text, u, out[i].lines + out[j].lines, out[i].vertical || out[j].vertical)
                    out.removeAt(j); merged = true; break@loop
                }
            }
        }
        return out
    }
}

// ============================ Dil algılama ============================
object LangId {
    private val client by lazy { LanguageIdentification.getClient() }
    suspend fun detect(text: String): String = runCatching {
        val t = client.identifyLanguage(text.take(400)).await()
        if (t == "und") guess(text) else t.substringBefore('-')
    }.getOrDefault(guess(text))
    fun guess(t: String): String {
        var ja = 0; var zh = 0; var ko = 0; var lat = 0
        t.forEach { c -> when (Character.UnicodeScript.of(c.code)) {
            Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> ja++; Character.UnicodeScript.HAN -> zh++; Character.UnicodeScript.HANGUL -> ko++
            Character.UnicodeScript.LATIN -> lat++; else -> {} } }
        return when { ja > 0 -> "ja"; ko > zh && ko > 0 -> "ko"; zh > 0 -> "zh"; t.any { it in "çğıöşüÇĞİÖŞÜ" } -> "tr"; else -> "en" }
    }
}

// ============================ Çeviri motorları ============================
object Translate {
    private val translators = HashMap<String, Translator>()
    var lastError: String? = null

    private fun ml(from: String, to: String): Translator? {
        val a = TranslateLanguage.fromLanguageTag(from) ?: return null; val b = TranslateLanguage.fromLanguageTag(to) ?: return null
        return translators.getOrPut("$a>$b") { Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(a).setTargetLanguage(b).build()) }
    }

    suspend fun mlkit(text: String, from: String, to: String): String {
        val t = ml(from, to) ?: throw IllegalArgumentException("${langName(from)} → ${langName(to)} çevrimdışı desteklenmiyor")
        t.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        return t.translate(text).await()
    }

    /** Google Çeviri (yalnızca seçilen metin gönderilir). */
    suspend fun google(text: String, from: String, to: String): String = withContext(Dispatchers.IO) {
        val u = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=${if (from == "auto") "auto" else from}&tl=$to&dt=t&q=" + URLEncoder.encode(text, "UTF-8")
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 12000
        val body = c.inputStream.bufferedReader().readText(); c.disconnect()
        val arr = JSONArray(body).getJSONArray(0)
        (0 until arr.length()).joinToString("") { arr.getJSONArray(it).optString(0) }
    }

    /** DeepL (kullanıcının kendi anahtarı). */
    suspend fun deepl(text: String, from: String, to: String, key: String): String = withContext(Dispatchers.IO) {
        if (key.isBlank()) throw IllegalStateException("DeepL anahtarı girilmedi")
        val host = if (key.endsWith(":fx")) "api-free.deepl.com" else "api.deepl.com"
        val c = URL("https://$host/v2/translate").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("Authorization", "DeepL-Auth-Key $key"); c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val form = "text=" + URLEncoder.encode(text, "UTF-8") + "&target_lang=" + to.uppercase() + if (from != "auto") "&source_lang=" + from.uppercase() else ""
        c.outputStream.use { it.write(form.toByteArray()) }
        val code = c.responseCode
        val body = (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText(); c.disconnect()
        if (code >= 400) throw IllegalStateException("DeepL hatası $code")
        JSONObject(body).getJSONArray("translations").getJSONObject(0).getString("text")
    }

    /** Seçili motorla çevirir; çevrimiçi motor başarısızsa ML Kit'e düşer. */
    suspend fun run(text: String, from: String, to: String, engine: Engine = Store.s.engine): Pair<String, Engine> {
        val src = if (from == "auto") LangId.detect(text) else from
        if (src == to) return text to engine
        return runCatching {
            when (engine) { Engine.MLKIT -> mlkit(text, src, to); Engine.GOOGLE -> google(text, src, to); Engine.DEEPL -> deepl(text, src, to, Store.s.deeplKey) } to engine
        }.recoverCatching { e -> lastError = e.message; if (engine != Engine.MLKIT) mlkit(text, src, to) to Engine.MLKIT else throw e }.getOrThrow()
    }

    /** Bloklar tek istekte çevrilir (ayraçla), sonra yerine dağıtılır. */
    suspend fun blocks(list: List<Block>, from: String, to: String, engine: Engine = Store.s.engine): Engine {
        if (list.isEmpty()) return engine
        val src = if (from == "auto") LangId.detect(list.joinToString(" ") { it.text }) else from
        var used = engine
        if (engine == Engine.MLKIT) {
            list.forEach { b -> b.tr = runCatching { mlkit(b.text, src, to) }.getOrElse { b.text } }
        } else {
            val joined = list.joinToString("\n") { it.text.replace('\n', ' ') }
            val out = runCatching { run(joined, src, to, engine) }.getOrNull()
            val parts = out?.first?.split('\n')
            if (out != null && parts != null && parts.size == list.size) { used = out.second; list.forEachIndexed { i, b -> b.tr = parts[i].trim() } }
            else { used = Engine.MLKIT; list.forEach { b -> b.tr = runCatching { mlkit(b.text, src, to) }.getOrElse { b.text } } }
        }
        return used
    }

    /** Kelime kartı: anlam, tür ve okunuş (Google erişilebilirse sözlük bilgisi; değilse yalnızca anlam). */
    data class Entry(val word: String, val meaning: String, val pos: String = "", val reading: String = "", val alts: List<String> = emptyList())
    suspend fun word(w: String, from: String, to: String): Entry {
        val src = if (from == "auto") LangId.detect(w) else from
        if (Store.s.engine != Engine.MLKIT) runCatching {
            return withContext(Dispatchers.IO) {
                val u = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$src&tl=$to&dt=t&dt=bd&dt=rm&q=" + URLEncoder.encode(w, "UTF-8")
                val c = URL(u).openConnection() as HttpURLConnection; c.connectTimeout = 6000; c.readTimeout = 8000
                val a = JSONArray(c.inputStream.bufferedReader().readText()); c.disconnect()
                val t0 = a.getJSONArray(0)
                var meaning = ""; var reading = ""
                for (i in 0 until t0.length()) { val x = t0.getJSONArray(i); if (!x.isNull(0)) meaning += x.optString(0); if (x.length() > 3 && !x.isNull(3)) reading = x.optString(3) }
                var pos = ""; val alts = mutableListOf<String>()
                if (a.length() > 1 && !a.isNull(1)) { val d = a.getJSONArray(1).getJSONArray(0); pos = posTr(d.optString(0)); val l = d.getJSONArray(1); for (i in 0 until minOf(4, l.length())) alts += l.getString(i) }
                Entry(w, meaning, pos, reading, alts.filter { !it.equals(meaning, true) })
            }
        }
        return Entry(w, runCatching { mlkit(w, src, to) }.getOrDefault("—"))
    }
    private fun posTr(p: String) = when (p) { "noun" -> "isim"; "verb" -> "fiil"; "adjective" -> "sıfat"; "adverb" -> "zarf"; "pronoun" -> "zamir"; "preposition" -> "edat"; "conjunction" -> "bağlaç"; "interjection" -> "ünlem"; else -> p }

    fun close() { translators.values.forEach { runCatching { it.close() } }; translators.clear() }
}

// ============================ Seslendirme ============================
object Speak {
    private var tts: TextToSpeech? = null
    private var ready = false
    fun init(ctx: Context) { if (tts == null) tts = TextToSpeech(ctx.applicationContext) { ready = it == TextToSpeech.SUCCESS } }
    fun say(ctx: Context, text: String, lang: String) {
        init(ctx)
        val t = tts ?: return
        val go = {
            val l = Locale.forLanguageTag(if (lang == "auto") LangId.guess(text) else lang)
            t.language = l
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cb${now()}")
        }
        if (ready) go() else android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (ready) go() }, 700)
    }
    fun stop() { tts?.stop() }
}

// ============================ Ortak kelime listesi (Nüsha sağlayıcısı) ============================
/** Nüsha, Kadraj ve Çevir Bak aynı kelime listesini paylaşır: content://com.nusha.okuyucu.words (cihaz içi). */
object SharedWords {
    private val URI = Uri.parse("content://com.nusha.okuyucu.words")
    data class W(val word: String, val meaning: String, val source: String, val at: Long)
    fun available(ctx: Context) = ctx.packageManager.resolveContentProvider("com.nusha.okuyucu.words", 0) != null
    fun insert(ctx: Context, w: Word) { runCatching {
        if (!available(ctx)) return
        ctx.contentResolver.insert(URI, ContentValues().apply { put("word", w.word); put("meaning", w.meaning); put("source", "cevirbak") })
    } }
    fun list(ctx: Context): List<W> = runCatching {
        if (!available(ctx)) return emptyList()
        ctx.contentResolver.query(URI, null, null, null, null)?.use { c ->
            val out = mutableListOf<W>()
            while (c.moveToNext()) out += W(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3))
            out
        } ?: emptyList()
    }.getOrDefault(emptyList())
    fun delete(ctx: Context, word: String) { runCatching { ctx.contentResolver.delete(URI, word, null) } }
    fun sourceName(s: String) = when (s) { "nusha" -> "Nüsha"; "kadraj", "com.perde.oynatici" -> "Kadraj"; "cevirbak", "com.hamza.cevirbak2" -> "Çevir Bak"; else -> s }
}

/** Kısa zaman ifadesi: "bugün", "dün", "3 gün". */
fun ago(t: Long): String {
    val d = ((now() - t) / 86_400_000L).toInt()
    return when { d <= 0 -> "bugün"; d == 1 -> "dün"; d < 30 -> "$d gün"; else -> "${d / 30} ay" }
}
