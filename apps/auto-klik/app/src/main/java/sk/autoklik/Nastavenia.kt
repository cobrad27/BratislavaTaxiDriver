package sk.autoklik

import android.content.Context

class Nastavenia(ctx: Context) {
    private val sp = ctx.getSharedPreferences("autoklik", Context.MODE_PRIVATE)

    var x: Int
        get() = sp.getInt("x", -1)
        set(v) = sp.edit().putInt("x", v).apply()

    var y: Int
        get() = sp.getInt("y", -1)
        set(v) = sp.edit().putInt("y", v).apply()

    var intervalSek: Float
        get() = sp.getFloat("interval", 7f)
        set(v) = sp.edit().putFloat("interval", Pravidla.interval(v)).apply()

    val maBod: Boolean get() = x >= 0 && y >= 0
}

object Pravidla {
    /** Interval obmedzený na 0,5 s až 3600 s. */
    fun interval(v: Float): Float = v.coerceIn(0.5f, 3600f)

    fun intervalMs(v: Float): Long = (interval(v) * 1000f).toLong()
}
