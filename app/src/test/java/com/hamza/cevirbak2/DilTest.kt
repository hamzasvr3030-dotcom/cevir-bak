package com.hamza.cevirbak2
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
class DilTest {
    @Before fun yukle() = Dersler.yukle { File("src/main/assets/$it").readText() }
    @Test fun icerik() { assertEquals(142, Dersler.maddeler.size); assertEquals(142, Dersler.maddeler.map { it.en }.toSet().size); assertEquals(6, Dersler.paketler.size)
        Dersler.maddeler.forEach { m -> assertTrue(m.en, listOf(m.tr, m.okunus, m.ornek, m.ornekTr).all { it.isNotBlank() }); assertTrue(m.en + ": örnekte kelime yok", m.ornek.lowercase().contains(m.en.take(minOf(4, m.en.length)))) }
        assertTrue(Dersler.sahneler.all { it.r.size == 4 }); assertTrue(Dersler.metinler.all { it.cumle.size >= 3 }); assertEquals(listOf("A2", "B1", "B2"), Dersler.sorular.map { it.seviye }.distinct()); assertTrue(Dersler.sorular.all { it.sik.toSet().size == 3 }); assertEquals(12, Dersler.sorular.size) }
    @Test fun gununKelimesi() { val a = LocalDate.of(2026, 12, 28); val l = (0L until 142).map { Dersler.gunun(a.plusDays(it)).en }; assertEquals(142, l.toSet().size) }
    @Test fun ekler() { assertEquals("bearing", Dersler.bul("bearings")?.en); assertEquals("gear", Dersler.bul("Gears")?.en); assertEquals("measure", Dersler.bul("measured")?.en); assertNull(Dersler.bul("banana")) }
    @Test fun aday() { val l = Dersler.adaylar(Dersler.metinler[0].cumle.joinToString(" ") { it.first }); assertTrue(l.toString(), l.containsAll(listOf("bearing", "shaft", "friction", "load"))); assertFalse("between" in l) }
    @Test fun cumle() = assertEquals(listOf("One two.", "Three four?", "Five"), Dersler.cumlele("One two.  Three\nfour? Five"))
    @Test fun puan() { val h = "The bearing is too hot."; assertEquals(100, Telaffuz.olc(h, "the bearing is too hot").puan); val b = Telaffuz.olc(h, "the bering is too hot"); assertTrue("${b.puan}", b.puan in 90..99); assertEquals("bearing", b.zayif); assertTrue(Telaffuz.ipucu(b).contains("beh-ring")); assertEquals(0, Telaffuz.olc(h, "").puan); assertTrue(Telaffuz.olc(h, "my cat likes fish").puan < 30); assertTrue(Telaffuz.olc("I can start next Monday.", "I can start").puan in 50..70) }
    @Test fun seviye() { assertEquals("A1", seviyeBul(emptyMap())); assertEquals("A2", seviyeBul(mapOf("A2" to 4, "B1" to 2, "B2" to 4))); assertEquals("B2", seviyeBul(mapOf("A2" to 3, "B1" to 3, "B2" to 3))) }
    @Test fun eskiKayit() { val d = J.decodeFromString<Data>("""{"settings":{"dailyGoal":20},"words":[{"id":1,"word":"gear","meaning":"dişli","lang":"en"}]}"""); assertEquals(20, d.settings.dailyGoal); assertEquals(1, d.words.size); assertTrue(d.cop.isEmpty()) }
    @Test fun yapayYanit() { val o = Yapay.coz("""{"candidates":[{"content":{"parts":[{"text":"dusunuyorum","thought":true},{"text":"```json\n{\"cevap\":\"Hi\"}\n```"}]}}]}"""); assertEquals("Hi", o.getString("cevap")) }
}
