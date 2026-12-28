package com.hamza.cevirbak2

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.PI
import kotlin.math.sin

/** Kelime çizimlerinin renkleri: ana gövde, ince ayrıntı, vurgu. */
data class R3(val ana: Color, val ince: Color, val vurgu: Color)

private fun DrawScope.yol(d: String, c: Color, w: Float = 0f, etki: PathEffect? = null) { val p = PathParser().parsePathString(d).toPath(); if (w > 0) drawPath(p, c, style = Stroke(w, cap = StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = etki)) else drawPath(p, c) }
private fun DrawScope.kutu(x: Float, y: Float, w: Float, h: Float, c: Color, r: Float = 4f) = drawRoundRect(c, Offset(x, y), Size(w, h), CornerRadius(r))
private fun DrawScope.ak(d: String, c: Color, w: Float, t: Float) = yol(d, c, w, PathEffect.dashPathEffect(floatArrayOf(9f, 8f), -t * 68))
private fun DrawScope.disli(x: Float, y: Float, r: Float, n: Int, c: Color, aci: Float, delik: Color) { val m = Offset(x, y); rotate(aci, m) { repeat(n) { rotate(it * 360f / n, m) { drawRect(c, Offset(x - r * .16f, y - r * 1.32f), Size(r * .32f, r * .5f)) } }; drawCircle(c, r, m); drawCircle(delik, r * .42f, m) } }

/** 130×80 kutuya çizer; [t] 0..1 sürekli döngü, [s] 0..1 git-gel. Çizimi olmayan kelimede false döner. */
fun cizimVar(k: String) = k in CIZIMLER
fun DrawScope.kelimeCiz(k: String, r: R3, t: Float, s: Float) { CIZIMLER[k]?.invoke(this, r, t, s) }

private val CIZIMLER: Map<String, DrawScope.(R3, Float, Float) -> Unit> = mapOf(
    "shaft" to { r, t, _ -> kutu(6f, 30f, 118f, 20f, r.ince, 5f); ak("M10 40H120", r.vurgu, 4f, t); kutu(32f, 14f, 18f, 52f, r.ana); kutu(80f, 14f, 18f, 52f, r.ana) },
    "bearing" to { r, t, _ -> val m = Offset(65f, 40f); drawCircle(r.ana, 34f, m, style = Stroke(8f)); drawCircle(r.ince, 13f, m, style = Stroke(7f)); rotate(t * 360, m) { repeat(7) { rotate(it * 360f / 7, m) { drawCircle(r.vurgu, 5.5f, Offset(65f, 17f)) } } } },
    "gear" to { r, t, _ -> disli(48f, 44f, 23f, 10, r.ana, t * 360, r.vurgu); disli(92f, 26f, 13f, 6, r.ince, -t * 600 + 12, r.vurgu) },
    "spring" to { r, _, s -> scale(1f - .12f * s, 1f, Offset(10f, 40f)) { yol("M10 40h14l8 -22l14 44l14 -44l14 44l14 -44l8 22h8", r.ana, 6f) } },
    "weld" to { r, _, s -> yol("M8 62h50M72 62h50", r.ana, 14f); val g = .75f + .35f * s; scale(g, g, Offset(65f, 58f)) { yol("M65 58V28M65 58l-20 -22M65 58l20 -22", r.vurgu, 6f) } },
    "pump" to { r, t, _ -> val m = Offset(60f, 44f); drawCircle(r.ince, 28f, m); rotate(t * 360, m) { yol("M60 20v48M36 44h48", r.ana, 8f) }; ak("M84 22h40", r.vurgu, 8f, t * 2 % 1) },
    "valve" to { r, _, s -> yol("M30 28l70 34V28L30 62z", r.ana); translate(top = 4f * s) { yol("M65 45V12M46 12h38", r.vurgu, 7f) } },
    "bolt" to { r, _, s -> translate(left = 6f * s) { kutu(14f, 20f, 26f, 40f, r.ana); kutu(40f, 30f, 72f, 20f, r.ince, 2f); for (i in 0 until 6) yol("M${60 + i * 9} 30l-6 20", r.vurgu, 3f) } },
    "nut" to { r, t, _ -> rotate(t * 360, Offset(65f, 40f)) { yol("M65 6l29 17v34l-29 17l-29 -17v-34z", r.ana) }; drawCircle(r.vurgu, 14f, Offset(65f, 40f)) },
    "screw" to { r, _, s -> translate(top = 5f * s) { yol("M44 8h42l-8 12h-26z", r.ana); yol("M57 20h16v40l-8 14l-8 -14z", r.ince); for (i in 0 until 4) yol("M55 ${32 + i * 9}l20 -6", r.vurgu, 3f) } },
    "washer" to { r, _, _ -> drawCircle(r.ana, 26f, Offset(65f, 40f), style = Stroke(16f)); drawCircle(r.vurgu, 34f, Offset(65f, 40f), style = Stroke(2f)) },
    "belt" to { r, t, _ -> ak("M34 14H96A14 14 0 0 1 96 66H34A26 26 0 0 1 34 14", r.ana, 6f, t); drawCircle(r.ince, 18f, Offset(34f, 40f)); drawCircle(r.ince, 15f, Offset(97f, 40f)); drawCircle(r.vurgu, 5f, Offset(34f, 40f)); drawCircle(r.vurgu, 5f, Offset(97f, 40f)) },
    "pulley" to { r, _, s -> drawCircle(r.ana, 24f, Offset(65f, 30f)); drawCircle(r.vurgu, 7f, Offset(65f, 30f)); val a = 8 * s; yol("M41 30V${52 + a}M89 30V${66 - a}", r.ince, 5f); kutu(32f, 52f + a, 18f, 14f, r.vurgu) },
    "chain" to { r, _, s -> translate(left = 8f * s - 4) { repeat(4) { i -> drawRoundRect(if (i % 2 == 0) r.ana else r.ince, Offset(10f + i * 27, 28f), Size(34f, 24f), CornerRadius(12f), style = Stroke(6f)) } } },
    "piston" to { r, _, s -> yol("M40 6V60M90 6V60", r.ince, 8f); translate(top = 16f * s) { kutu(46f, 12f, 38f, 24f, r.ana); yol("M65 36V72", r.vurgu, 7f) } },
    "cylinder" to { r, _, s -> kutu(22f, 18f, 76f, 44f, r.ince, 8f); translate(left = 18f * s) { kutu(48f, 22f, 12f, 36f, r.ana, 2f); yol("M60 40H112", r.vurgu, 8f) } },
    "crankshaft" to { r, _, s -> val y = 14 * (s - .5f); yol("M4 40h22v${-20 + y}h22v${40 - 2 * y}h34v${-40 + 2 * y}h22v${20 - y}h22", r.ana, 9f) },
    "flywheel" to { r, t, _ -> val m = Offset(65f, 40f); drawCircle(r.ana, 30f, m, style = Stroke(10f)); rotate(t * 360, m) { yol("M65 14v52M39 40h52", r.ince, 6f) }; drawCircle(r.vurgu, 8f, m) },
    "brake" to { r, t, s -> val m = Offset(60f, 40f); drawCircle(r.ince, 32f, m); rotate(t * 360, m) { repeat(6) { rotate(it * 60f, m) { drawCircle(r.ana, 3.5f, Offset(60f, 20f)) } } }; drawCircle(r.ana, 9f, m); kutu(84f + 4 * s, 18f, 22f, 44f, r.vurgu, 6f) },
    "wheel" to { r, t, _ -> val m = Offset(65f, 40f); drawCircle(r.ana, 31f, m, style = Stroke(11f)); rotate(t * 360, m) { repeat(5) { rotate(it * 72f, m) { drawLine(r.ince, m, Offset(65f, 16f), 4f) } } }; drawCircle(r.vurgu, 7f, m) },
    "gearbox" to { r, t, _ -> drawRoundRect(r.ana, Offset(16f, 8f), Size(98f, 64f), CornerRadius(8f), style = Stroke(6f)); disli(46f, 42f, 15f, 8, r.ince, t * 360, r.vurgu); disli(83f, 38f, 15f, 8, r.vurgu, -t * 360 + 22, r.ana) },
    "lever" to { r, _, s -> rotate(-10 + 20 * s, Offset(50f, 50f)) { yol("M8 48H122", r.ana, 8f); kutu(12f, 28f, 20f, 18f, r.vurgu) }; yol("M50 52l-14 22h28z", r.ince) },
    "lathe" to { r, t, _ -> kutu(6f, 14f, 24f, 52f, r.ana); kutu(30f, 28f, 66f, 24f, r.ince, 2f); ak("M32 40H94", r.vurgu, 4f, t); yol("M78 74l-8 -20h16z", r.ana) },
    "drill" to { r, _, s -> translate(top = 10f * s - 6) { kutu(48f, 2f, 34f, 22f, r.ana); yol("M58 24h14v24l-7 10l-7 -10z", r.vurgu) }; kutu(12f, 60f, 106f, 14f, r.ince) },
    "beam" to { r, _, s -> yol("M8 34Q65 ${36 + 22 * s} 122 34", r.ana, 10f); yol("M20 40l-10 20h20zM110 40l-10 20h20z", r.ince); translate(top = 8f * s) { yol("M65 2v24M56 18l9 10l9 -10", r.vurgu, 5f) } },
    "load" to { r, _, s -> kutu(10f, 54f, 110f, 10f, r.ana); yol("M22 64l-10 14h20zM108 64l-10 14h20z", r.ince); translate(top = 6f * s - 4) { yol("M65 4v38M52 32l13 15l13 -15", r.vurgu, 7f) } },
    "force" to { r, _, s -> kutu(70f + 8 * s, 18f, 44f, 44f, r.ana); translate(left = 8f * s) { yol("M8 40h48M44 28l14 12l-14 12", r.vurgu, 8f) } },
    "torque" to { r, t, _ -> val m = Offset(65f, 40f); drawCircle(r.ana, 14f, m); rotate(t * 360, m) { drawArc(r.vurgu, 0f, 270f, false, Offset(37f, 12f), Size(56f, 56f), style = Stroke(7f)); yol("M58 2l14 10l-14 10z", r.vurgu) } },
    "bending" to { r, _, s -> yol("M10 ${50 - 20 * s}Q65 ${44 + 30 * s} 120 ${50 - 20 * s}", r.ana, 14f) },
    "tension" to { r, _, s -> kutu(42f - 4 * s, 26f, 46f + 8 * s, 28f, r.ana); yol("M34 40H10M20 30l-12 10l12 10M96 40h24M110 30l12 10l-12 10", r.vurgu, 6f) },
    "compression" to { r, _, s -> kutu(42f + 4 * s, 22f, 46f - 8 * s, 36f, r.ana); yol("M8 40h26M24 30l12 10l-12 10M122 40h-26M106 30l-12 10l12 10", r.vurgu, 6f) },
    "crack" to { r, _, _ -> kutu(14f, 12f, 102f, 56f, r.ana, 6f); yol("M66 12l-8 16l12 8l-10 14l8 8", r.vurgu, 5f) },
    "friction" to { r, _, s -> yol("M4 66l8 -6l8 6l8 -6l8 6l8 -6l8 6l8 -6l8 6l8 -6l8 6l8 -6l8 6l8 -6l8 6l8 -6", r.ana, 5f); translate(left = 14f * s) { kutu(40f, 24f, 48f, 32f, r.ince); yol("M4 40h26M22 32l10 8l-10 8", r.vurgu, 5f) } },
    "heat" to { r, _, s -> for (i in 0 until 3) { val x = 40 + i * 24; val y = 4 * s; yol("M$x ${56 - y}q-10 -10 0 -20t0 -20", r.vurgu, 6f) }; kutu(20f, 60f, 90f, 12f, r.ana) },
    "temperature" to { r, _, s -> yol("M57 10h16v38h-16z", r.ince); drawCircle(r.ana, 15f, Offset(65f, 60f)); drawRect(r.ana, Offset(61f, 40f - 22 * s), Size(8f, 20f + 22 * s)); for (i in 0 until 4) yol("M80 ${14 + i * 9}h10", r.vurgu, 3f) },
    "pressure" to { r, _, s -> val m = Offset(65f, 42f); drawCircle(r.ince, 32f, m); drawCircle(r.ana, 32f, m, style = Stroke(6f)); rotate(-60 + 120 * s, m) { drawLine(r.vurgu, m, Offset(65f, 18f), 5f) }; drawCircle(r.ana, 5f, m) },
    "flow" to { r, t, _ -> for (i in 0 until 3) ak("M6 ${20 + i * 20}q20 -12 40 0t40 0t40 0", if (i == 1) r.vurgu else r.ana, 6f, t) },
    "pipe" to { r, t, _ -> yol("M6 26H78V74", r.ana, 24f); ak("M6 26H78V74", r.vurgu, 6f, t) },
    "fan" to { r, t, _ -> val m = Offset(65f, 40f); rotate(t * 720, m) { repeat(4) { rotate(it * 90f, m) { drawOval(r.ana, Offset(57f, 6f), Size(18f, 30f)) } } }; drawCircle(r.vurgu, 7f, m); drawCircle(r.ince, 37f, m, style = Stroke(3f)) },
    "turbine" to { r, t, _ -> val m = Offset(65f, 40f); drawCircle(r.ince, 34f, m); rotate(t * 360, m) { repeat(8) { rotate(it * 45f, m) { yol("M65 40L58 12L70 10z", r.ana) } } }; drawCircle(r.vurgu, 8f, m) },
    "robot arm" to { r, _, s -> kutu(20f, 62f, 40f, 12f, r.ana); val a = -16f * s; rotate(a, Offset(40f, 62f)) { yol("M40 62L58 28", r.ince, 11f); rotate(-a * 1.6f, Offset(58f, 28f)) { yol("M58 28L98 24", r.ince, 9f); yol("M98 24l14 -9M98 24l14 9", r.vurgu, 5f) }; drawCircle(r.ana, 8f, Offset(58f, 28f)) }; drawCircle(r.ana, 9f, Offset(40f, 60f)) },
    "gripper" to { r, _, s -> kutu(8f, 28f, 26f, 24f, r.ana); val y = 7 * s; yol("M34 40h12M46 ${20 + y}v${40 - 2 * y}M46 ${20 + y}h44M46 ${60 - y}h44", r.ince, 7f); kutu(72f, 30f, 20f, 20f, r.vurgu) },
    "motor" to { r, t, _ -> kutu(16f, 18f, 66f, 44f, r.ana, 6f); for (i in 0 until 4) yol("M${28 + i * 12} 18v44", r.ince, 3f); kutu(82f, 34f, 30f, 12f, r.ince, 2f); ak("M84 40h28", r.vurgu, 4f, t) },
    "sensor" to { r, t, _ -> kutu(10f, 24f, 28f, 32f, r.ana); for (i in 0 until 3) { val a = (t * 3 - i).let { (it % 3 + 3) % 3 / 3 }; drawArc(r.vurgu.copy(alpha = 1 - a * .7f), -45f, 90f, false, Offset(38f - 12f - i * 14, 26f - i * 14), Size(28f + i * 28, 28f + i * 28), style = Stroke(5f)) } },
    "circuit" to { r, t, _ -> ak("M16 14H114V66H16z", r.ana, 5f, t); kutu(50f, 4f, 30f, 20f, r.vurgu); kutu(8f, 28f, 16f, 24f, r.ince); drawCircle(r.vurgu, 9f, Offset(114f, 40f)) },
    "battery" to { r, _, s -> drawRoundRect(r.ana, Offset(14f, 18f), Size(92f, 44f), CornerRadius(8f), style = Stroke(6f)); kutu(108f, 30f, 10f, 20f, r.ana, 2f); drawRect(r.vurgu, Offset(22f, 26f), Size(20f + 56f * s, 28f)) },
    "measure" to { r, _, s -> kutu(8f, 26f, 114f, 16f, r.ana, 2f); for (i in 0 until 9) yol("M${16 + i * 12} 42v8", r.ince, 3f); yol("M18 42v26M${48 + 40 * s} 42v26", r.vurgu, 6f) },
    "caliper" to { r, _, s -> kutu(8f, 18f, 114f, 12f, r.ana, 2f); yol("M18 26v44", r.ana, 9f); kutu(40f + 40 * s, 12f, 26f, 24f, r.ince); yol("M${46 + 40 * s} 34v36", r.vurgu, 8f) },
    "radiator" to { r, _, s -> for (i in 0 until 6) kutu(14f + i * 18, 26f, 12f, 48f, r.ana); yol("M14 34h102M14 66h102", r.ince, 5f); for (i in 0 until 3) yol("M${36 + i * 28} ${18 - 3 * s}q-6 -5 0 -9t0 -8", r.vurgu, 4f) },
    "angle" to { r, _, s -> yol("M14 68H118", r.ana, 7f); rotate(-20 - 40 * s, Offset(18f, 68f)) { yol("M18 68H112", r.vurgu, 7f) }; drawArc(r.ince, -20 - 40 * s, 20 + 40 * s, false, Offset(-14f, 36f), Size(64f, 64f), style = Stroke(5f)) },
    "wave" to { r, t, _ -> val p = Path(); for (x in 0..130 step 4) { val y = 40 + 20 * sin(x / 130f * 4 * PI + t * 2 * PI).toFloat(); if (x == 0) p.moveTo(0f, y) else p.lineTo(x.toFloat(), y) }; drawPath(p, r.ana, style = Stroke(6f)) },
)
