package com.hamza.cevirbak2

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import java.time.LocalDateTime
import java.time.ZoneId

/** Ana ekran widget'ları. */
object Bilgi {
    private fun ac(c: Context, no: Int, e: String?) = PendingIntent.getActivity(c, no, Intent(c, MainActivity::class.java).setAction(e).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun kelime(c: Context) = RemoteViews(c.packageName, R.layout.w_kelime).apply { val m = Dersler.gunun(); setTextViewText(R.id.wk_en, m.en); setTextViewText(R.id.wk_tr, m.tr); setOnClickPendingIntent(R.id.wk_btn, ac(c, 21, "DINLE")); setOnClickPendingIntent(R.id.wk, ac(c, 22, null)) }
    fun seri(c: Context) = RemoteViews(c.packageName, R.layout.w_seri).apply { val b = Store.today() in Store.data.quizDays; val sr = Store.streak(); setTextViewText(R.id.ws_gun, "$sr"); setImageViewBitmap(R.id.ws_halka, halka(if (b) 1f else if (sr == 0) 0f else .75f)); setTextViewText(R.id.ws_alt, if (b) "gün, bugün tamam" else dueWords().size.let { if (it == 0) "gün" else "gün, $it kelime var" }); setOnClickPendingIntent(R.id.ws, ac(c, 23, "KELIME")) }
    /** Halka gün tamamlanınca kapanır. */
    private fun halka(o: Float) = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 20f; strokeCap = android.graphics.Paint.Cap.ROUND; color = 0xFF2F5F5C.toInt() }; val r = android.graphics.RectF(16f, 16f, 284f, 284f); c.drawArc(r, 0f, 360f, false, p); if (o > 0) { p.color = 0xFF6FE0D0.toInt(); c.drawArc(r, -90f, 360 * o, false, p) } }
    fun mercek(c: Context) = RemoteViews(c.packageName, R.layout.w_mercek).apply { setOnClickPendingIntent(R.id.wm, ac(c, 24, "MERCEK")) }
    fun yenile(c: Context) { val m = AppWidgetManager.getInstance(c) ?: return; runCatching { m.updateAppWidget(ComponentName(c, KelimeWidget::class.java), kelime(c)); m.updateAppWidget(ComponentName(c, SeriWidget::class.java), seri(c)); m.updateAppWidget(ComponentName(c, MercekWidget::class.java), mercek(c)) } }
}
abstract class Parca : AppWidgetProvider() { override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { Store.init(c); Dersler.init(c); Bilgi.yenile(c) } }
class KelimeWidget : Parca()
class SeriWidget : Parca()
class MercekWidget : Parca()

/** Günlük hatırlatma: o gün çalışıldıysa susar. */
object Hatirlat {
    private fun pi(c: Context) = PendingIntent.getBroadcast(c, 31, Intent(c, Alici::class.java).setAction("GUN"), PendingIntent.FLAG_IMMUTABLE)
    fun kur(c: Context) { val a = c.getSystemService(AlarmManager::class.java) ?: return; a.cancel(pi(c)); if (!Store.s.hatirlat) return
        var t = LocalDateTime.now().withHour(Store.s.hatirlatSaat).withMinute(0).withSecond(0); if (!t.isAfter(LocalDateTime.now())) t = t.plusDays(1)
        a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi(c)) }
    class Alici : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { Store.init(c); Dersler.init(c)
        if (i.action == "GUN" && Store.s.hatirlat && Store.today() !in Store.data.quizDays) { val n = dueWords().size; val m = Dersler.gunun()
            val p = PendingIntent.getActivity(c, 32, Intent(c, MainActivity::class.java).setAction("KELIME").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            runCatching { c.getSystemService(NotificationManager::class.java).notify(33, NotificationCompat.Builder(c, Notif.CLIP).setSmallIcon(R.drawable.ic_notif).setContentTitle(if (n > 0) "$n kelime bekliyor" else "Bugünün kelimesi: ${m.en}").setContentText(if (n > 0) "Birkaç dakikada biter." else m.tr).setColor(0xFF2FA193.toInt()).setContentIntent(p).setAutoCancel(true).build()) } }
        if (i.action != "GUN" && Store.s.kilit) KilitKelime.basla(c)
        kur(c) } }
}
