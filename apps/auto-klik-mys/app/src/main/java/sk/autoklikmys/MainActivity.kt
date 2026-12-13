package sk.autoklikmys

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {

    private lateinit var n: Nastavenia
    private lateinit var tvShizuku: TextView
    private lateinit var tvStav: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnShizuku: Button
    private lateinit var btnStart: Button
    private lateinit var etOx: EditText
    private lateinit var etOy: EditText
    private lateinit var etInt: EditText
    private lateinit var etSkala: EditText
    private lateinit var etZnova: EditText
    private lateinit var rg: RadioGroup

    private val h = Handler(Looper.getMainLooper())
    private val obnovovac = object : Runnable {
        override fun run() { obnov(); h.postDelayed(this, 500) }
    }

    private val povolenieListener = Shizuku.OnRequestPermissionResultListener { _, _ -> obnov() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        n = Nastavenia(this)
        Shizuku.addRequestPermissionResultListener(povolenieListener)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(20))
        }
        root.addView(TextView(this).apply {
            text = "Auto Klik Myš v1.3"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
        })

        tvShizuku = TextView(this).apply { textSize = 15f; setPadding(0, dp(8), 0, 0) }
        root.addView(tvShizuku)
        btnShizuku = Button(this).apply { setOnClickListener { riesShizuku() } }
        root.addView(btnShizuku)

        root.addView(TextView(this).apply {
            text = "Roh, od ktorého sa meria odstup"; textSize = 15f; setPadding(0, dp(12), 0, 0)
        })
        rg = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("PD" to "Pravý dolný", "PH" to "Pravý horný", "LD" to "Ľavý dolný", "LH" to "Ľavý horný")
            .forEachIndexed { i, (kod, popis) ->
                rg.addView(RadioButton(this).apply {
                    id = 100 + i; text = popis; tag = kod; textSize = 12f
                })
            }
        root.addView(rg)

        fun pole(typ: Int) = EditText(this).apply { inputType = typ }
        val cislo = InputType.TYPE_CLASS_NUMBER
        val des = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        etOx = pole(cislo); etOy = pole(cislo); etInt = pole(des); etSkala = pole(des); etZnova = pole(cislo)

        fun riadok(popis: String, et: EditText) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply { text = popis; textSize = 15f; minWidth = dp(170) })
            addView(et, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(riadok("Odstup X od okraja (px)", etOx))
        root.addView(riadok("Odstup Y od okraja (px)", etOy))
        root.addView(riadok("Interval (s)", etInt))
        root.addView(riadok("Škála (korekcia)", etSkala))
        root.addView(riadok("Znova do rohu každých N klikov", etZnova))

        root.addView(Button(this).apply {
            text = "Uložiť"
            setOnClickListener { uloz(); Toast.makeText(context, "Uložené", Toast.LENGTH_SHORT).show() }
        })

        btnStart = Button(this).apply {
            setOnClickListener {
                uloz()
                if (KlikService.bezi) KlikService.stop(context)
                else if (pripraveny()) { KlikService.start(context); moveTaskToBack(true) }
            }
        }
        root.addView(btnStart)

        root.addView(Button(this).apply {
            text = "Testovací klik o 3 s"
            setOnClickListener {
                uloz()
                if (!KlikService.bezi && pripraveny()) {
                    KlikService.start(context, test = true)
                    moveTaskToBack(true)
                }
            }
        })

        tvStav = TextView(this).apply { textSize = 16f; setPadding(0, dp(12), 0, dp(4)); setTypeface(null, Typeface.BOLD) }
        root.addView(tvStav)
        tvLog = TextView(this).apply { textSize = 12f; setTextColor(Color.DKGRAY); typeface = Typeface.MONOSPACE }
        root.addView(tvLog)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        etOx.setText(n.odstupX.toString())
        etOy.setText(n.odstupY.toString())
        etInt.setText(fmt(n.intervalSek))
        etSkala.setText(fmt(n.skala))
        etZnova.setText(n.znovaRohKazdych.toString())
        for (i in 0 until rg.childCount) {
            val rb = rg.getChildAt(i) as RadioButton
            if (rb.tag == n.roh) rb.isChecked = true
        }
        h.post(obnovovac)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(obnovovac)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(povolenieListener)
        super.onDestroy()
    }

    private fun fmt(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

    private fun uloz() {
        etOx.text.toString().toIntOrNull()?.let { n.odstupX = it }
        etOy.text.toString().toIntOrNull()?.let { n.odstupY = it }
        etInt.text.toString().replace(',', '.').toFloatOrNull()?.let { n.intervalSek = it }
        etSkala.text.toString().replace(',', '.').toFloatOrNull()?.let { n.skala = it }
        etZnova.text.toString().toIntOrNull()?.let { n.znovaRohKazdych = it }
        val rb = rg.findViewById<RadioButton>(rg.checkedRadioButtonId)
        (rb?.tag as? String)?.let { n.roh = it }
    }

    // ---------------- Shizuku ----------------

    private fun shizukuBezi() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }

    private fun shizukuPovolene() = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    private fun pripraveny(): Boolean {
        if (!shizukuBezi()) {
            Toast.makeText(this, "Shizuku nebeží – spusti ho", Toast.LENGTH_LONG).show(); return false
        }
        if (!shizukuPovolene()) {
            Shizuku.requestPermission(1); return false
        }
        return true
    }

    private fun riesShizuku() {
        when {
            !shizukuBezi() -> {
                val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                if (i != null) startActivity(i)
                else startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api")))
            }
            !shizukuPovolene() -> Shizuku.requestPermission(1)
        }
    }

    private fun obnov() {
        val bezi = shizukuBezi()
        val pov = bezi && shizukuPovolene()
        tvShizuku.text = when {
            !bezi -> "Shizuku: NEBEŽÍ"
            !pov -> "Shizuku: beží, chýba povolenie"
            else -> "Shizuku: OK"
        }
        tvShizuku.setTextColor(if (pov) Color.parseColor("#2E7D32") else Color.parseColor("#C62828"))
        btnShizuku.visibility = if (pov) Button.GONE else Button.VISIBLE
        btnShizuku.text = if (!bezi) "Otvoriť / nainštalovať Shizuku" else "Povoliť Shizuku"
        btnStart.text = if (KlikService.bezi) "STOP" else "ŠTART"
        tvStav.text = KlikService.stav
        tvLog.text = KlikService.logText()
    }
}
