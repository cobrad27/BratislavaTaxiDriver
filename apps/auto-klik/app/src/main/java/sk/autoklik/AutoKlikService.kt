package sk.autoklik

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class AutoKlikService : AccessibilityService() {

    companion object {
        var instance: AutoKlikService? = null
            private set
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var nast: Nastavenia

    var bezi = false
        private set
    var pocet = 0
        private set

    private var tlacidlo: TextView? = null
    private var tlacidloParams: WindowManager.LayoutParams? = null
    private var vyberView: View? = null
    private var znacka: View? = null

    var priZmene: (() -> Unit)? = null

    private val tik = object : Runnable {
        override fun run() {
            if (!bezi) return
            tukni()
            h.postDelayed(this, Pravidla.intervalMs(nast.intervalSek))
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        nast = Nastavenia(this)
        ukazTlacidlo()
        priZmene?.invoke()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        stop()
        odstran(tlacidlo); tlacidlo = null
        odstran(vyberView); vyberView = null
        odstran(znacka); znacka = null
        instance = null
        priZmene?.invoke()
        super.onDestroy()
    }

    // ---------------- klikanie ----------------

    fun start(): Boolean {
        if (!nast.maBod) {
            Toast.makeText(this, "Najprv nastav bod (X, Y)", Toast.LENGTH_SHORT).show()
            return false
        }
        bezi = true
        pocet = 0
        h.removeCallbacks(tik)
        h.postDelayed(tik, 1000)
        aktualizujTlacidlo()
        priZmene?.invoke()
        return true
    }

    fun stop() {
        bezi = false
        h.removeCallbacks(tik)
        aktualizujTlacidlo()
        priZmene?.invoke()
    }

    fun prepni() { if (bezi) stop() else start() }

    private fun tukni() {
        val x = nast.x.toFloat()
        val y = nast.y.toFloat()
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        dispatchGesture(g, null, null)
        pocet++
        aktualizujTlacidlo()
        priZmene?.invoke()
    }

    fun skusobnyKlik() = tukni()

    // ---------------- plávajúce tlačidlo ----------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun zakladneParams(w: Int, hgt: Int, flags: Int) = WindowManager.LayoutParams(
        w, hgt,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun ukazTlacidlo() {
        if (tlacidlo != null) return
        val tv = TextView(this).apply {
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val p = zakladneParams(
            dp(56), dp(56),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        ).apply { x = dp(8); y = dp(160) }

        var startX = 0; var startY = 0
        var dotykX = 0f; var dotykY = 0f
        var cas = 0L
        var posunute = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = p.x; startY = p.y
                    dotykX = e.rawX; dotykY = e.rawY
                    cas = SystemClock.uptimeMillis()
                    posunute = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - dotykX; val dy = e.rawY - dotykY
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) posunute = true
                    if (posunute) {
                        p.x = startX + dx.toInt(); p.y = startY + dy.toInt()
                        wm.updateViewLayout(tv, p)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!posunute) {
                        if (SystemClock.uptimeMillis() - cas > 600) vyberBod() else prepni()
                    }
                }
            }
            true
        }
        tlacidlo = tv
        tlacidloParams = p
        wm.addView(tv, p)
        aktualizujTlacidlo()
    }

    private fun aktualizujTlacidlo() {
        val tv = tlacidlo ?: return
        val p = tlacidloParams ?: return
        tv.text = if (bezi) "■\n$pocet" else "▶"
        tv.textSize = if (bezi) 13f else 22f
        tv.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (bezi) Color.parseColor("#D32F2F") else Color.parseColor("#2E7D32"))
            alpha = 210
        }
        val keep = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        p.flags = if (bezi) p.flags or keep else p.flags and keep.inv()
        try { wm.updateViewLayout(tv, p) } catch (_: Exception) {}
        aktualizujZnacku()
    }

    // ---------------- značka cieľa ----------------

    private fun aktualizujZnacku() {
        odstran(znacka); znacka = null
        if (!nast.maBod || bezi) return
        val v = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(60, 255, 0, 0))
                setStroke(dp(2), Color.RED)
            }
        }
        val s = dp(24)
        val p = zakladneParams(
            s, s,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        ).apply { x = nast.x - s / 2; y = nast.y - s / 2 }
        znacka = v
        try { wm.addView(v, p) } catch (_: Exception) { znacka = null }
    }

    fun obnovZnacku() = aktualizujZnacku()

    // ---------------- výber bodu ťuknutím ----------------

    fun vyberBod() {
        if (vyberView != null) return
        val bolBeh = bezi
        stop()
        val text = TextView(this).apply {
            text = "Ťukni na miesto, kam má klikať"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
        }
        val v = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(90, 0, 0, 0))
            addView(text, FrameLayout.LayoutParams(-1, -1))
        }
        val p = zakladneParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        )
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                nast.x = e.rawX.toInt()
                nast.y = e.rawY.toInt()
                odstran(v); vyberView = null
                Toast.makeText(this, "Bod uložený: ${nast.x}, ${nast.y}", Toast.LENGTH_SHORT).show()
                if (bolBeh) start() else aktualizujTlacidlo()
                priZmene?.invoke()
            }
            true
        }
        vyberView = v
        wm.addView(v, p)
    }

    private fun odstran(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (_: Exception) {}
    }
}
