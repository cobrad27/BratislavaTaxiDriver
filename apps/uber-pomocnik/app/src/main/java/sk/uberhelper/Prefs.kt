package sk.uberhelper

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.roundToInt

object Prefs {
    private const val FILE = "uberpomocnik3"

    fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Zaokruhli na 0,5 km, aby Slider nespadol na nepovolenej hodnote. */
    fun half(v: Float): Float = (v * 2f).roundToInt() / 2f

    fun load(ctx: Context): Config {
        val p = sp(ctx)
        val d = Config()
        return Config(
            enabled = p.getBoolean("enabled", d.enabled),
            payment = runCatching { Payment.valueOf(p.getString("payment", d.payment.name)!!) }
                .getOrDefault(d.payment),
            pickupMinKm = half(p.getFloat("pickupMinKm", d.pickupMinKm)),
            pickupMaxKm = half(p.getFloat("pickupMaxKm", d.pickupMaxKm)),
            surchargeMinEur = half(p.getFloat("surchargeMinEur", d.surchargeMinEur)),
            surchargeMaxEur = half(p.getFloat("surchargeMaxEur", d.surchargeMaxEur)),
            speak = p.getBoolean("speak", d.speak),
            speakDetails = p.getBoolean("speakDetails", d.speakDetails),
            showOverlay = p.getBoolean("showOverlay", d.showOverlay),
            targetPackages = p.getString("targetPackages", d.targetPackages) ?: d.targetPackages
        )
    }

    fun save(ctx: Context, c: Config) {
        sp(ctx).edit().apply {
            putBoolean("enabled", c.enabled)
            putString("payment", c.payment.name)
            putFloat("pickupMinKm", c.pickupMinKm)
            putFloat("pickupMaxKm", c.pickupMaxKm)
            putFloat("surchargeMinEur", c.surchargeMinEur)
            putFloat("surchargeMaxEur", c.surchargeMaxEur)
            putBoolean("speak", c.speak)
            putBoolean("speakDetails", c.speakDetails)
            putBoolean("showOverlay", c.showOverlay)
            putString("targetPackages", c.targetPackages)
        }.apply()
    }
}
