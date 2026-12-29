package com.hamza.cevirbak2
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
class OgrenTest {
    @Before fun kur() { Dersler.yukle { File("src/main/assets/$it").readText() }; Okumalar.yukle(File("src/main/assets/okuma.txt").readText()) }
    @Test fun metinlerTam() { assertEquals(20, Okumalar.l.size); assertEquals(20, Okumalar.l.map { it.ad }.toSet().size); Okumalar.l.forEach { m -> assertEquals(m.ad, 5, m.cumle.size); assertEquals(m.ad, 3, m.sik.toSet().size); assertTrue(m.soru.endsWith("?")); assertTrue(m.seviye in listOf("A2", "B1", "B2")); m.cumle.forEach { (a, b) -> assertTrue(a, a.isNotBlank() && b.isNotBlank() && a.none { it in "çğışÇĞİŞ" }) } } }
    @Test fun gunun() { val a = Okumalar.gunun("B2", emptyMap(), "g1")!!; assertEquals("B2", a.seviye); assertEquals(a, Okumalar.gunun("B2", mapOf(a.ad to "g1"), "g1")); val b = Okumalar.gunun("B2", mapOf(a.ad to "g1"), "g2")!!; assertNotEquals(a, b); assertEquals("B2", b.seviye); assertNotNull(Okumalar.gunun("A2", Okumalar.l.associate { it.ad to "g1" }, "g2")) }
    @Test fun kilitSorusu() { val w = Dersler.maddeler.take(6).mapIndexed { i, m -> Dersler.kelime(m, i).copy(reps = 2, stability = 5.0, last = now() - 86_400_000, due = if (i == 3) now() - 1 else now() + 90_000_000) }
        repeat(60) { val s = KilitKelime.soru(w, Dersler.maddeler, r = kotlin.random.Random(it))!!; assertEquals(w[3].word, s.w.word); assertEquals(3, s.sik.toSet().size); assertEquals(s.w.meaning, s.sik[s.dogru]) }; assertEquals(0L, KilitKelime.soru(emptyList(), Dersler.maddeler)!!.w.id)
        assertEquals(w[0], KilitKelime.isle(w[0], true)); assertTrue(KilitKelime.isle(w[3], true).due > now()); assertEquals(w[0].lapses + 1, KilitKelime.isle(w[0], false).lapses)
        assertTrue(KilitKelime.zamani(0, 10, saat = 12)); assertFalse(KilitKelime.zamani(now() - 60_000, 10, saat = 12)); assertTrue(KilitKelime.zamani(now(), 0, saat = 12)); assertFalse(KilitKelime.zamani(0, 0, saat = 3)) }
}
