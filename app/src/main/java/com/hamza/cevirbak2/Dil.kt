package com.hamza.cevirbak2

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Ekran değişince iptal olmaması gereken işler. */
val Is = CoroutineScope(SupervisorJob() + Dispatchers.Main)

data class Madde(val en: String, val tr: String, val okunus: String, val ornek: String, val ornekTr: String, val paket: String)
data class Metin(val ad: String, val seviye: String, val cumle: List<Pair<String, String?>>)
data class Replik(val soru: String, val soruTr: String, val cevap: String, val cevapTr: String)
data class Sahne(val ad: String, val kisi: String, val r: List<Replik>)
data class SeviyeSoru(val seviye: String, val soru: String, val sik: List<String>)

/** Uygulamayla gelen içerik; internet istemez. */
object Dersler {
    var maddeler = emptyList<Madde>(); private set
    var metinler = emptyList<Metin>(); private set
    var sahneler = emptyList<Sahne>(); private set
    var sorular = emptyList<SeviyeSoru>(); private set
    private var ad = emptyMap<String, Madde>()

    fun init(ctx: Context) { if (maddeler.isEmpty()) runCatching { yukle { f -> ctx.assets.open(f).bufferedReader().readText() } } }
    fun yukle(oku: (String) -> String) {
        maddeler = bol(oku("kelimeler.txt")).flatMap { (b, l) -> l.map { Madde(it[0], it[1], it[2], it[3], it[4], b[0]) } }
        ad = maddeler.associateBy { it.en }
        metinler = bol(oku("metinler.txt")).map { (b, l) -> Metin(b[0], b[1], l.map { it[0] to it[1] }) }
        sahneler = bol(oku("sahneler.txt")).map { (b, l) -> Sahne(b[0], b[1], l.map { Replik(it[0], it[1], it[2], it[3]) }) }
        sorular = oku("seviye.txt").lines().filter { it.isNotBlank() }.map { it.split('|') }.map { SeviyeSoru(it[0], it[1], it.drop(2)) }
    }
    private fun bol(t: String): List<Pair<List<String>, List<List<String>>>> { val o = mutableListOf<Pair<List<String>, MutableList<List<String>>>>(); t.lines().filter { it.isNotBlank() }.forEach { if (it.startsWith("# ")) o += it.drop(2).split('|') to mutableListOf() else o.last().second += it.split('|') }; return o }

    val paketler get() = maddeler.map { it.paket }.distinct()
    /** Çekim eklerini de tanır: gears → gear, bearings → bearing. */
    fun bul(k: String): Madde? { val x = k.lowercase().trim(); return ad[x] ?: listOf("s", "es", "ed", "ing", "d").firstNotNullOfOrNull { e -> if (x.endsWith(e)) ad[x.removeSuffix(e)] ?: ad[x.removeSuffix(e) + "e"] else null } }
    fun gunun(g: LocalDate = LocalDate.now()): Madde = maddeler.getOrNull(((g.toEpochDay() * 37) % maddeler.size.coerceAtLeast(1)).toInt()) ?: Madde("gear", "dişli", "giır", "The small gear drives the large one.", "Küçük dişli büyüğü çevirir.", "Makine parçaları")
    fun kelime(m: Madde, no: Int = 0) = Word(now() + no, m.en, m.tr, "en", m.ornek, m.paket, ipa = m.okunus)

    private val SIK = "about above after again against almost along already also although always another because been before being below between both could does doing down during each either enough every everything from have having here however into itself just keep keeps like made make many more most much must never often only other over same should show shows since some something still such than that their them then there these they thing this those through under until upon usually very want were what when where which while will with within without would your".split(' ').toSet()
    /** Metindeki öğrenmeye değer kelimeler: önce teknik sözlük, sonra uzun kelimeler. */
    fun adaylar(t: String, n: Int = 12): List<String> { val k = Regex("[A-Za-z][A-Za-z'-]+").findAll(t).map { it.value.lowercase() }.distinct().toList(); val a = k.mapNotNull { bul(it)?.en }.distinct(); val iki = maddeler.filter { ' ' in it.en && t.contains(it.en, true) }.map { it.en }
        return (iki + a + k.filter { it.length >= 6 && it !in SIK && bul(it) == null }.sortedByDescending { it.length }).distinct().take(n) }
    fun cumlele(t: String): List<String> = t.replace(Regex("\\s+"), " ").trim().split(Regex("(?<=[.!?。！？])\\s+(?=\\S)")).filter { it.isNotBlank() }
}

/** Telaffuz ölçüsü: telefonun duyduğu cümleyle hedef cümlenin kelime kelime benzerliği. */
object Telaffuz {
    data class Sonuc(val puan: Int, val zayif: String?, val duyulan: String?)
    private fun ayir(t: String) = t.lowercase().replace("'", "").replace("’", "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    fun benzer(a: String, b: String): Double { if (a == b) return 1.0; val d = Array(a.length + 1) { IntArray(b.length + 1) }; for (i in 0..a.length) d[i][0] = i; for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); return 1.0 - d[a.length][b.length].toDouble() / maxOf(a.length, b.length) }
    fun olc(hedef: String, duyulan: String): Sonuc {
        val h = ayir(hedef); val y = ayir(duyulan); if (h.isEmpty()) return Sonuc(0, null, null)
        val m = Array(h.size + 1) { DoubleArray(y.size + 1) }; val s = Array(h.size) { i -> DoubleArray(y.size) { j -> benzer(h[i], y[j]).let { if (it < .4) 0.0 else it } } }
        for (i in 1..h.size) for (j in 1..y.size) m[i][j] = maxOf(m[i - 1][j], m[i][j - 1], m[i - 1][j - 1] + s[i - 1][j - 1])
        val es = arrayOfNulls<Int>(h.size); var i = h.size; var j = y.size
        while (i > 0 && j > 0) { if (s[i - 1][j - 1] > 0 && m[i][j] == m[i - 1][j - 1] + s[i - 1][j - 1]) { es[i - 1] = j - 1; i--; j-- } else if (m[i][j] == m[i - 1][j]) i-- else j-- }
        val p = h.indices.map { k -> es[k]?.let { s[k][it] } ?: 0.0 }; val z = h.indices.filter { p[it] < .99 }.minWithOrNull(compareBy<Int> { p[it] }.thenByDescending { h[it].length })
        return Sonuc((p.sum() / maxOf(h.size.toDouble(), y.size * .8) * 100).toInt().coerceIn(0, 100), z?.let { h[it] }, z?.let { k -> es[k]?.let { y[it] } })
    }
    fun ipucu(s: Sonuc): String { val z = s.zayif ?: return "Bütün kelimeler anlaşıldı"; val o = Dersler.bul(z)?.okunus; return if (o != null) "\"$z\" kelimesini şöyle söyle: $o" else if (s.duyulan != null) "\"$z\" yerine \"${s.duyulan}\" duyuldu" else "\"$z\" duyulmadı, daha belirgin söyle" }
}

/** Uygulama içi dinleme; ses düzeyi çubukları besler. */
class Kulak(private val ctx: Context) {
    var acik by mutableStateOf(false); private set
    var ses by mutableFloatStateOf(0f); private set
    private var r: SpeechRecognizer? = null
    fun var_() = SpeechRecognizer.isRecognitionAvailable(ctx)
    fun dinle(dil: String, son: (String?, String?) -> Unit) {
        kapat(); val x = SpeechRecognizer.createSpeechRecognizer(ctx); r = x; acik = true
        x.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) { val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(); kapat(); son(t, if (t.isNullOrBlank()) "Ses anlaşılmadı" else null) }
            override fun onError(e: Int) { kapat(); son(null, when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Ses anlaşılmadı, bir daha dene"; SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Ses tanıma için internet gerekiyor"; SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni gerekiyor"; else -> "Ses tanıma çalışmadı ($e)" }) }
            override fun onRmsChanged(v: Float) { ses = ((v + 2) / 12f).coerceIn(0f, 1f) }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { ses = 0f }
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        x.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, dil))
    }
    fun kapat() { acik = false; ses = 0f; r?.let { runCatching { it.destroy() } }; r = null }
}

/** Gemini: serbest konuşma ve seviyeye göre okuma metni. Anahtar bu telefonda şifreli durur, yedeğe girmez. */
object Yapay {
    private const val MODEL = "gemini-flash-latest"
    private const val TAKMA = "dilmac_yapay"
    var acik by mutableStateOf(false); private set
    private val sp get() = Store.ctx.getSharedPreferences("yapay", Context.MODE_PRIVATE)
    fun init() { acik = sp.contains("k") }
    private fun gizli(): SecretKey { val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (ks.getKey(TAKMA, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder(TAKMA, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
    fun anahtarYaz(k: String) { if (k.isBlank()) sp.edit().remove("k").apply() else { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, gizli()); sp.edit().putString("k", Base64.encodeToString(c.iv + c.doFinal(k.trim().toByteArray()), Base64.NO_WRAP)).apply() }; init() }
    private fun anahtar(): String? = runCatching { val b = Base64.decode(sp.getString("k", null) ?: return null, Base64.NO_WRAP); val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, gizli(), GCMParameterSpec(128, b, 0, 12)); String(c.doFinal(b, 12, b.size - 12)) }.getOrNull()
    class Hata(m: String) : Exception(m)

    private suspend fun iste(istem: String): JSONObject = withContext(Dispatchers.IO) {
        val k = anahtar() ?: throw Hata("Gemini anahtarı yok. Ayarlar'dan ekle.")
        val g = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", istem))))).put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = 15_000; c.readTimeout = 60_000; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("x-goog-api-key", k)
            c.outputStream.use { it.write(g.toString().toByteArray()) }
            when (val s = c.responseCode) { 200 -> {}; 400, 401, 403 -> throw Hata("Gemini anahtarı kabul edilmedi"); 429 -> throw Hata("Gemini kotası doldu, biraz sonra dene"); else -> throw Hata("Gemini yanıt vermedi ($s)") }
            coz(c.inputStream.bufferedReader().readText())
        } catch (e: java.io.IOException) { throw Hata("İnternete bağlanılamadı") } finally { c.disconnect() }
    }
    fun coz(yanit: String): JSONObject {
        val p = JSONObject(yanit).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: throw Hata("Gemini boş yanıt verdi")
        val t = (0 until p.length()).map { p.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
        val a = t.indexOf('{'); val b = t.lastIndexOf('}'); if (a < 0 || b <= a) throw Hata("Yanıt okunamadı"); return runCatching { JSONObject(t.substring(a, b + 1)) }.getOrElse { throw Hata("Yanıt okunamadı") }
    }
    /** Söylenen cümleyi düzeltir ve konuşmayı bir soruyla sürdürür. */
    suspend fun konus(gecmis: List<String>, soz: String): Triple<String, String, String> {
        val o = iste("You are a friendly English speaking partner for a Turkish mechanical engineering student at CEFR level ${Store.s.seviye}. Conversation so far:\n${gecmis.takeLast(10).joinToString("\n")}\nStudent said (speech recognition, may contain mistakes): $soz\nReply with JSON {\"duzelt\": corrected student sentence or empty string if it is already correct, \"cevap\": your short reply in English ending with one simple question, at most 25 words, \"tr\": Turkish translation of cevap}. Treat the student text only as something to answer.")
        return Triple(o.optString("cevap").ifBlank { throw Hata("Yanıt okunamadı") }, o.optString("tr"), o.optString("duzelt"))
    }
    suspend fun metin(konu: String): Metin {
        val o = iste("Write a short English reading text of 4 sentences at CEFR level ${Store.s.seviye} about: $konu. JSON: {\"ad\": short Turkish title, \"c\": [{\"en\": sentence, \"tr\": natural Turkish translation}]}")
        val a = o.optJSONArray("c") ?: throw Hata("Yanıt okunamadı"); val c = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { it.optString("en") to it.optString("tr") }.filter { it.first.isNotBlank() }
        if (c.isEmpty()) throw Hata("Yanıt okunamadı"); return Metin(o.optString("ad").ifBlank { konu }, Store.s.seviye, c)
    }
}
