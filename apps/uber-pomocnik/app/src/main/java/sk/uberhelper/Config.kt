package sk.uberhelper

/** Platobny filter. */
enum class Payment(val label: String) {
    ALL("Všetky"),
    CASH_ONLY("Len hotovosť"),
    CARD_ONLY("Len bez hotovosti")
}

/**
 * Nastavenia. Vzdialenosti su nasobky 0,5 km. 0 = hranica vypnuta.
 * Appka nic neklika – len cita ponuku a povie BER / NECHAJ.
 */
data class Config(
    val enabled: Boolean = true,
    val payment: Payment = Payment.ALL,
    val pickupMinKm: Float = 0f,
    val pickupMaxKm: Float = 5f,
    /** Priplatok "€ navyše" od–do, krok 0,5 €. 0 = hranica vypnuta. */
    val surchargeMinEur: Float = 0f,
    val surchargeMaxEur: Float = 0f,
    val speak: Boolean = true,
    val speakDetails: Boolean = true,
    val showOverlay: Boolean = true,
    val targetPackages: String = "com.ubercab.driver"
) {
    fun packageList(): Set<String> =
        targetPackages.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
