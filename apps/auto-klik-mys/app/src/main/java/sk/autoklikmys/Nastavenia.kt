package sk.autoklikmys

import android.content.Context

class Nastavenia(ctx: Context) {
    private val sp = ctx.getSharedPreferences("autoklikmys", Context.MODE_PRIVATE)

    /** PD, PH, LD, LH */
    var roh: String
        get() = sp.getString("roh", "PD") ?: "PD"
        set(v) = sp.edit().putString("roh", v).apply()

    var odstupX: Int
        get() = sp.getInt("ox", 40)
        set(v) = sp.edit().putInt("ox", v.coerceAtLeast(0)).apply()

    var odstupY: Int
        get() = sp.getInt("oy", 40)
        set(v) = sp.edit().putInt("oy", v.coerceAtLeast(0)).apply()

    var intervalSek: Float
        get() = sp.getFloat("interval", 7f)
        set(v) = sp.edit().putFloat("interval", v.coerceIn(0.5f, 3600f)).apply()

    var skala: Float
        get() = sp.getFloat("skala", 1f)
        set(v) = sp.edit().putFloat("skala", v.coerceIn(0.1f, 10f)).apply()

    var znovaRohKazdych: Int
        get() = sp.getInt("znova", 10)
        set(v) = sp.edit().putInt("znova", v.coerceAtLeast(0)).apply()
}
