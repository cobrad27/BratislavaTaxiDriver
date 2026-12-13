package sk.uberhelper

import java.util.Locale

/**
 * Cista logika bez Android zavislosti – testuje sa na JVM.
 * Vstup: riadky textu z OCR obrazovky.
 *
 * Karta ponuky Uber Driver (SK), podla realnych screenshotov:
 *   UberX / UberX Priority / Exkluzívne
 *   Ešte 13 min.
 *   Platba v hotovosti        <- len ked je jazda za hotovost
 *   ★ 4,90
 *   Vzdialenosť: 8.6 km       <- dojazd k zakaznikovi
 *   3,05 € navyše (odhad pred SF)   <- priplatok; ked riadok chyba, priplatok = 0
 *   Zhoda / Prijať
 * Ked chip "Platba v hotovosti" chyba, platba je kartou/v appke.
 */
object OfferParser {

    private const val EPS = 0.001

    private val ETA_RE = Regex("""\beste\s*(\d{1,3})\s*min""")
    private val DIST_RE = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*(km|m)\b""")
    private val EUR_RE = Regex("""(\d{1,3}[.,]\d{2})\s*€""")
    private val RATING_RE = Regex("""^[★*☆\s]*([1-5][.,]\d{2})$""")
    private val PRODUCT_RE = Regex("""^(uber\s*\w+(\s+\w+)?)$""", RegexOption.IGNORE_CASE)

    private val BUTTONS = setOf("zhoda", "prijat", "accept", "prijmout")

    data class Offer(
        val isOffer: Boolean,
        val product: String?,
        val etaMin: Int?,
        val pickupKm: Double?,
        val cash: Boolean,
        val rating: Double?,
        val surchargeEur: Double?,
        val button: String?,
        /** Riadok "navyše" je na karte, ale sumu sa nepodarilo precitat. */
        val surchargeUnread: Boolean = false
    ) {
        /** Priplatok na filter: bez riadku "navyše" = 0 €. */
        val surcharge: Double? get() = if (surchargeUnread) null else (surchargeEur ?: 0.0)

        /** Na porovnanie dvoch citani tej istej karty. */
        fun signature(): String =
            "${pickupKm?.let { String.format(Locale.US, "%.1f", it) } ?: "?"}|$cash|" +
                (surcharge?.let { String.format(Locale.US, "%.2f", it) } ?: "?")
    }

    enum class Verdict { NONE, WAIT, TAKE, SKIP }

    data class Decision(val verdict: Verdict, val reason: String)

    fun norm(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s.lowercase(Locale.ROOT)) {
            sb.append(
                when (c) {
                    'á', 'ä', 'à', 'â' -> 'a'
                    'č', 'ć' -> 'c'
                    'ď' -> 'd'
                    'é', 'ě', 'è', 'ê' -> 'e'
                    'í', 'ì', 'î' -> 'i'
                    'ĺ', 'ľ' -> 'l'
                    'ň', 'ń' -> 'n'
                    'ó', 'ô', 'ö', 'ò' -> 'o'
                    'ŕ', 'ř' -> 'r'
                    'š', 'ś' -> 's'
                    'ť' -> 't'
                    'ú', 'ů', 'ü', 'ù', 'û' -> 'u'
                    'ý', 'ÿ' -> 'y'
                    'ž', 'ź', 'ż' -> 'z'
                    else -> c
                }
            )
        }
        return sb.toString()
    }

    private fun num(s: String) = s.replace(',', '.').toDoubleOrNull()

    private fun km(value: String, unit: String): Double? {
        val v = num(value) ?: return null
        return if (unit == "m") v / 1000.0 else v
    }

    fun parse(lines: List<String>): Offer {
        var product: String? = null
        var eta: Int? = null
        var dist: Double? = null
        var cash = false
        var rating: Double? = null
        var surcharge: Double? = null
        var button: String? = null
        var surchargeLine = false

        val clean = lines.map { it.trim() }.filter { it.isNotEmpty() }
        for ((i, line) in clean.withIndex()) {
            val n = norm(line)
            val bare = n.trim(' ', '.', ':', '!').replace(" ", "")

            if (bare in BUTTONS) button = line.trim()

            if (eta == null) ETA_RE.find(n)?.let { eta = it.groupValues[1].toIntOrNull() }

            if (n.contains("hotovost")) cash = true

            if (dist == null && n.contains("vzdialenos")) {
                val m = DIST_RE.find(n) ?: clean.getOrNull(i + 1)?.let { DIST_RE.find(norm(it)) }
                if (m != null) dist = km(m.groupValues[1], m.groupValues[2])
            }

            if (n.contains("navyse")) surchargeLine = true
            if (surcharge == null && n.contains("navyse")) {
                EUR_RE.find(line)?.let { surcharge = num(it.groupValues[1]) }
            }

            if (rating == null) RATING_RE.find(n)?.let { rating = num(it.groupValues[1]) }

            if (product == null) PRODUCT_RE.find(line)?.let { product = it.groupValues[1] }
        }

        val isOffer = button != null && (eta != null || dist != null)
        return Offer(isOffer, product, eta, dist, cash, rating, surcharge, button,
            surchargeUnread = surchargeLine && surcharge == null)
    }

    fun decide(o: Offer, c: Config): Decision {
        if (!o.isOffer) return Decision(Verdict.NONE, "žiadna ponuka")
        val p = o.pickupKm ?: return Decision(Verdict.WAIT, "vzdialenosť neprečítaná")

        when (c.payment) {
            Payment.CASH_ONLY -> if (!o.cash) return Decision(Verdict.SKIP, "nie je hotovosť")
            Payment.CARD_ONLY -> if (o.cash) return Decision(Verdict.SKIP, "hotovosť")
            Payment.ALL -> {}
        }
        if (c.pickupMinKm > 0f && p < c.pickupMinKm - EPS)
            return Decision(Verdict.SKIP, "bližšie ako ${kmTxt(c.pickupMinKm.toDouble())}")
        if (c.pickupMaxKm > 0f && p > c.pickupMaxKm + EPS)
            return Decision(Verdict.SKIP, "ďalej ako ${kmTxt(c.pickupMaxKm.toDouble())}")
        if (c.surchargeMinEur > 0f || c.surchargeMaxEur > 0f) {
            val s = o.surcharge ?: return Decision(Verdict.WAIT, "príplatok neprečítaný")
            if (c.surchargeMinEur > 0f && s < c.surchargeMinEur - EPS)
                return Decision(Verdict.SKIP, "príplatok pod ${eurTxt(c.surchargeMinEur.toDouble())}")
            if (c.surchargeMaxEur > 0f && s > c.surchargeMaxEur + EPS)
                return Decision(Verdict.SKIP, "príplatok nad ${eurTxt(c.surchargeMaxEur.toDouble())}")
        }
        return Decision(Verdict.TAKE, "vyhovuje")
    }

    /** "8,6 km" – slovensky s ciarkou. */
    fun kmTxt(d: Double): String = String.format(Locale.US, "%.1f", d).replace('.', ',') + " km"

    fun eurTxt(d: Double): String = String.format(Locale.US, "%.2f", d).replace('.', ',') + " €"

    /** Riadok na prekrytie / do logu. */
    fun summary(o: Offer): String = buildList {
        o.pickupKm?.let { add(kmTxt(it)) }
        add(if (o.cash) "hotovosť" else "karta")
        o.rating?.let { add("★" + String.format(Locale.US, "%.2f", it).replace('.', ',')) }
        o.surchargeEur?.let { add("+" + eurTxt(it)) }
        o.product?.let { add(it) }
    }.joinToString(" • ")

    /** Veta pre hlas. */
    fun speech(o: Offer, d: Decision, details: Boolean): String {
        val head = if (d.verdict == Verdict.TAKE) "Ber." else "Nechaj."
        if (!details) return head
        val dist = o.pickupKm?.let { kmSpoken(it) } ?: ""
        val pay = if (o.cash) "hotovosť." else "karta."
        val sur = o.surchargeEur?.takeIf { it > 0.0 }?.let { " príplatok ${eurSpoken(it)}." } ?: ""
        val why = if (d.verdict == Verdict.SKIP) " ${d.reason}." else ""
        return "$head $dist $pay$sur$why".replace("  ", " ").trim()
    }

    private fun eurSpoken(d: Double): String =
        String.format(Locale.US, "%.2f", d).replace('.', ',').removeSuffix(",00") + " eura"

    private fun kmSpoken(d: Double): String {
        val t = String.format(Locale.US, "%.1f", d)
        val whole = t.substringBefore('.')
        val dec = t.substringAfter('.')
        return if (dec == "0") "$whole kilometrov." else "$whole celá $dec kilometra."
    }
}
