package sk.uberhelper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Texty prepisane z realnych screenshotov ponuk (december 2026). */
class OfferParserTest {

    private fun p(vararg l: String) = OfferParser.parse(l.toList())
    private val all = Config(payment = Payment.ALL, pickupMinKm = 0f, pickupMaxKm = 0f)

    @Test
    fun priorityKartaS8km() {
        val o = p(
            "EVAAUSDT", "0.4585", "235.63M", "Radar ciest",
            "UberX Priority", "Ešte 13 min.", "★ 4,90", "Vzdialenosť: 8.6 km",
            "3,05 € navyše (odhad pred SF)",
            "\$0,80 € navyše je súčasťou prioritného vyzdvihnutia", "Zhoda"
        )
        assertTrue(o.isOffer)
        assertEquals(8.6, o.pickupKm!!, 0.01)
        assertEquals(13, o.etaMin)
        assertFalse(o.cash)
        assertEquals(4.90, o.rating!!, 0.001)
        assertEquals(3.05, o.surchargeEur!!, 0.001)
        assertEquals("UberX Priority", o.product)
    }

    @Test
    fun hotovost6km() {
        val o = p("UberX", "Ešte 11 min.", "Platba v hotovosti", "5,00", "Vzdialenosť: 6.0 km", "Zhoda")
        assertTrue(o.isOffer)
        assertTrue(o.cash)
        assertEquals(6.0, o.pickupKm!!, 0.01)
    }

    @Test
    fun exkluzivnePrijat() {
        val o = p("UberX", "Exkluzívne", "Ešte 3 min.", "4,96", "Vzdialenosť: 0.3 km", "Prijať")
        assertTrue(o.isOffer)
        assertEquals(0.3, o.pickupKm!!, 0.01)
        assertEquals("Prijať", o.button)
    }

    @Test
    fun ocrBezDiakritikyARozdelenyRiadok() {
        val o = p("UberX", "Este 8 min.", "Platba v hotovosti", "4,88", "Vzdialenost:", "4.8 km", "Zhoda")
        assertEquals(4.8, o.pickupKm!!, 0.01)
        assertTrue(o.cash)
    }

    @Test
    fun obrazovkaBezPonukyNieJePonuka() {
        val o = p("Príjem", "Platba", "14,40 €", "Kredity a promo akcie pre cestujúcich", "Vzdialenosť 3 km")
        assertFalse(o.isOffer)
        assertEquals(OfferParser.Verdict.NONE, OfferParser.decide(o, all).verdict)
    }

    @Test
    fun filterPlatby() {
        val karta = p("Ešte 13 min.", "Vzdialenosť: 2.5 km", "Zhoda")
        val cash = p("Ešte 13 min.", "Platba v hotovosti", "Vzdialenosť: 2.5 km", "Zhoda")
        val lenCash = all.copy(payment = Payment.CASH_ONLY)
        val lenKarta = all.copy(payment = Payment.CARD_ONLY)
        assertEquals(OfferParser.Verdict.SKIP, OfferParser.decide(karta, lenCash).verdict)
        assertEquals(OfferParser.Verdict.TAKE, OfferParser.decide(cash, lenCash).verdict)
        assertEquals(OfferParser.Verdict.SKIP, OfferParser.decide(cash, lenKarta).verdict)
        assertEquals(OfferParser.Verdict.TAKE, OfferParser.decide(karta, lenKarta).verdict)
    }

    @Test
    fun filterVzdialenostiOdDo() {
        val c = all.copy(pickupMinKm = 1.0f, pickupMaxKm = 5.0f)
        fun v(km: String) = OfferParser.decide(p("Ešte 5 min.", "Vzdialenosť: $km km", "Zhoda"), c).verdict
        assertEquals(OfferParser.Verdict.SKIP, v("0.3"))
        assertEquals(OfferParser.Verdict.TAKE, v("1.0"))
        assertEquals(OfferParser.Verdict.TAKE, v("5.0"))
        assertEquals(OfferParser.Verdict.SKIP, v("5.3"))
    }

    @Test
    fun filterPriplatkuOdDo() {
        val c = all.copy(surchargeMinEur = 1.0f, surchargeMaxEur = 3.5f)
        fun v(vararg extra: String) = OfferParser.decide(
            p("Ešte 5 min.", "Vzdialenosť: 2.0 km", *extra, "Zhoda"), c).verdict
        assertEquals(OfferParser.Verdict.TAKE, v("3,05 € navyše (odhad pred SF)",
            "\$0,80 € navyše je súčasťou prioritného vyzdvihnutia"))
        assertEquals(OfferParser.Verdict.SKIP, v("3,96 € navyše (odhad pred SF)"))
        assertEquals(OfferParser.Verdict.SKIP, v("0,50 € navyše (odhad pred SF)"))
        assertEquals(OfferParser.Verdict.SKIP, v())            // bez priplatku = 0 €
        assertEquals(OfferParser.Verdict.WAIT, v("€ navyše (odhad pred SF)"))  // suma neprecitana
    }

    @Test
    fun bezFiltraPriplatkuNeprecitanaSumaNevadi() {
        val o = p("Ešte 5 min.", "Vzdialenosť: 2.0 km", "€ navyše", "Zhoda")
        assertEquals(OfferParser.Verdict.TAKE, OfferParser.decide(o, all).verdict)
    }

    @Test
    fun hlasSPriplatkom() {
        val o = p("Ešte 13 min.", "Vzdialenosť: 2.5 km", "3,05 € navyše (odhad pred SF)", "Zhoda")
        assertEquals("Ber. 2 celá 5 kilometra. karta. príplatok 3,05 eura.",
            OfferParser.speech(o, OfferParser.decide(o, all), true))
    }

    @Test
    fun hlas() {
        val o = p("Ešte 11 min.", "Platba v hotovosti", "Vzdialenosť: 6.0 km", "Zhoda")
        val c = all.copy(pickupMaxKm = 5f)
        val s = OfferParser.speech(o, OfferParser.decide(o, c), true)
        assertEquals("Nechaj. 6 kilometrov. hotovosť. ďalej ako 5,0 km.", s)
        val k = p("Ešte 3 min.", "Vzdialenosť: 2.5 km", "Zhoda")
        assertEquals("Ber. 2 celá 5 kilometra. karta.", OfferParser.speech(k, OfferParser.decide(k, c), true))
    }
}
