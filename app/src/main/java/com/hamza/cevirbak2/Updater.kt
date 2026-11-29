package com.hamza.cevirbak2

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

// ============================ Güncelleme ============================
object Updater {
    const val REPO = "hamzasvr3030-dotcom/cevir-bak"
    data class Rel(val version: String, val notes: String, val apkUrl: String, val size: Long)
    @Volatile var lastError: String? = null

    fun current(ctx: Context): String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0" } catch (_: Exception) { "0" }

    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    suspend fun check(): Rel? = withContext(Dispatchers.IO) {
        lastError = null
        // Kasa kuruluysa GitHub'a gitme: Kasa zaten denetliyor ve güncelleme bildirimi atıyor.
        kasa.sdk.KasaSdk.appContext()?.let { kasa.sdk.KasaSdk.latest(it) }?.let { k ->
            if (!k.known) { lastError = "Kasa henüz denetlemedi — Kasa'yı açınca güncellemeler görünür"; return@withContext null }
            if (k.version.isBlank()) return@withContext null
            if (k.url.isBlank()) { lastError = "Bu sürüm Kasa'dan kurulur"; return@withContext null }
            return@withContext Rel(k.version, k.notes, k.url, k.size)
        }
        try {
            val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "CevirBak-Android")
            c.connectTimeout = 10000; c.readTimeout = 10000
            val code = c.responseCode
            if (code != 200) { lastError = when (code) { 404 -> "Henüz yayımlanmış sürüm yok"; 403, 429 -> "GitHub geçici olarak sınırladı, sonra dene"; else -> "Sunucu yanıtı: HTTP $code" }; return@withContext null }
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            val assets = o.getJSONArray("assets")
            var url = ""; var size = 0L
            for (i in 0 until assets.length()) { val a = assets.getJSONObject(i); if (a.getString("name").endsWith(".apk")) { url = a.getString("browser_download_url"); size = a.optLong("size") } }
            if (url.isEmpty()) { lastError = "Sürümde APK dosyası yok"; null } else Rel(o.getString("tag_name").removePrefix("v"), o.optString("body"), url, size)
        } catch (e: Exception) { lastError = "İnternete bağlanılamadı (${e.javaClass.simpleName})"; null }
    }

    suspend fun download(ctx: Context, r: Rel, progress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
        lastError = null
        val f = File(ctx.cacheDir, "update/CevirBak-${r.version}.apk"); f.parentFile?.mkdirs()
        if (f.exists() && r.size > 0 && f.length() == r.size) { progress(1f); return@withContext f }
        val part = File(f.path + ".part")
        try {
            var url = r.apkUrl; var c: HttpURLConnection; var hops = 0
            while (true) {
                c = URL(url).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false; c.setRequestProperty("User-Agent", "CevirBak-Android")
                c.connectTimeout = 15000; c.readTimeout = 30000
                val code = c.responseCode
                if (code in 300..399 && hops++ < 6) { url = c.getHeaderField("Location") ?: break; c.disconnect(); continue }
                if (code != 200) { lastError = "İndirme hatası: HTTP $code"; return@withContext null }
                break
            }
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.size
            c.inputStream.use { i -> FileOutputStream(part).use { o ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n; if (total > 0) progress(done.toFloat() / total) }
            } }
            if (r.size > 0 && part.length() != r.size) { lastError = "İndirme yarım kaldı, tekrar dene"; part.delete(); return@withContext null }
            f.delete(); part.renameTo(f)
            f.parentFile?.listFiles()?.filter { it.name != f.name }?.forEach { it.delete() }
            f
        } catch (e: Exception) { lastError = "İndirme kesildi (${e.javaClass.simpleName})"; part.delete(); null }
    }

    fun install(ctx: Context, f: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {

            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        lastError = null
        runCatching { Store.update { it } }
        try {
            val pi = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(ctx.packageName) }
            val id = pi.createSession(params)
            pi.openSession(id).use { s ->
                s.openWrite("base.apk", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out, 1 shl 16) }; s.fsync(out) }
                val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                s.commit(PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallReceiver::class.java).setPackage(ctx.packageName), flags or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
            }
        } catch (_: Exception) {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return true
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { try { context.startActivity(it) } catch (_: Exception) { Updater.lastError = "Kurulum ekranı açılamadı" } }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.lastError = null
            else -> Updater.lastError = "Kurulum başarısız: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "bilinmeyen hata")
        }
    }
}

@Composable
fun UpdateDialog(r: Updater.Rel, dismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var prog by remember { mutableStateOf<Float?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    val mb = if (r.size > 0) " · %.1f MB".format(r.size / 1048576.0) else ""
    AlertDialog(onDismissRequest = { if (prog == null) dismiss() }, shape = RoundedCornerShape(28.dp),
        title = { Text("Yeni sürüm: ${r.version}") },
        text = { Column {
            Text("Şu an: ${Updater.current(ctx)}$mb", color = C.Muted)
            if (r.notes.isNotBlank()) { Spacer(Modifier.height(10.dp)); Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { Text(r.notes.trim()) } }
            prog?.let { Spacer(Modifier.height(14.dp)); LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth(), color = C.Green) }
            err?.let { Spacer(Modifier.height(10.dp)); Text(it, color = C.Red) }
        } },
        confirmButton = { TextButton(enabled = prog == null || err != null || prog == 1f, onClick = {
            err = null; prog = 0f
            scope.launch {
                val f = Updater.download(ctx, r) { p -> prog = p }
                if (f == null) { err = Updater.lastError ?: "İndirilemedi"; prog = null }
                else if (!Updater.install(ctx, f)) { err = "Bilinmeyen kaynaklardan yükleme iznini verip tekrar dokun."; prog = 1f }
            }
        }) { Text(if (prog == 1f) "Kur" else "Güncelle") } },
        dismissButton = { if (prog == null || err != null) TextButton(onClick = {
            ctx.getSharedPreferences("upd", Context.MODE_PRIVATE).edit().putString("skip", r.version).apply(); dismiss()
        }) { Text("Bu sürümü atla") } })
}
