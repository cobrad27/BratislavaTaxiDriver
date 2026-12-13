package sk.autoklik

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var nast: Nastavenia
    private lateinit var stav: TextView
    private lateinit var etX: EditText
    private lateinit var etY: EditText
    private lateinit var etInt: EditText
    private lateinit var btnSluzba: Button
    private lateinit var btnStart: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nast = Nastavenia(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(20))
        }

        root.addView(TextView(this).apply {
            text = "Auto Klik v1.0"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
        })

        stav = TextView(this).apply { textSize = 16f; setPadding(0, dp(8), 0, dp(12)) }
        root.addView(stav)

        btnSluzba = Button(this).apply {
            text = "Zapnúť službu prístupnosti"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        root.addView(btnSluzba)

        fun riadok(popis: String, et: EditText): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = popis; textSize = 16f; minWidth = dp(120)
                })
                addView(et, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }

        etX = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        etY = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        etInt = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        root.addView(riadok("X (px)", etX))
        root.addView(riadok("Y (px)", etY))
        root.addView(riadok("Interval (s)", etInt))

        root.addView(Button(this).apply {
            text = "Uložiť"
            setOnClickListener { uloz(); Toast.makeText(context, "Uložené", Toast.LENGTH_SHORT).show() }
        })

        root.addView(Button(this).apply {
            text = "Vybrať bod ťuknutím"
            setOnClickListener {
                val s = AutoKlikService.instance
                if (s == null) chybaSluzba() else { moveTaskToBack(true); s.vyberBod() }
            }
        })

        btnStart = Button(this).apply {
            setOnClickListener {
                uloz()
                val s = AutoKlikService.instance
                if (s == null) chybaSluzba()
                else if (s.bezi) s.stop()
                else if (s.start()) moveTaskToBack(true)
            }
        }
        root.addView(btnStart)

        root.addView(Button(this).apply {
            text = "Skúšobný klik o 3 s"
            setOnClickListener {
                uloz()
                val s = AutoKlikService.instance
                if (s == null) chybaSluzba()
                else {
                    moveTaskToBack(true)
                    window.decorView.postDelayed({ s.skusobnyKlik() }, 3000)
                }
            }
        })

        root.addView(TextView(this).apply {
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(16), 0, 0)
            text = "Plávajúce tlačidlo:\n" +
                "• ťuknutie = štart / stop\n" +
                "• podržanie = vybrať nový bod\n" +
                "• potiahnutie = presunúť tlačidlo\n\n" +
                "Červený krúžok ukazuje, kam bude klikať (počas behu je skrytý).\n" +
                "Počas behu obrazovka nezhasne."
        })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        etX.setText(if (nast.x >= 0) nast.x.toString() else "")
        etY.setText(if (nast.y >= 0) nast.y.toString() else "")
        etInt.setText(formatInt(nast.intervalSek))
        AutoKlikService.instance?.priZmene = { runOnUiThread { obnov() } }
        obnov()
    }

    override fun onPause() {
        super.onPause()
        AutoKlikService.instance?.priZmene = null
    }

    private fun formatInt(v: Float) =
        if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

    private fun uloz() {
        etX.text.toString().toIntOrNull()?.let { nast.x = it }
        etY.text.toString().toIntOrNull()?.let { nast.y = it }
        etInt.text.toString().replace(',', '.').toFloatOrNull()?.let { nast.intervalSek = it }
        etInt.setText(formatInt(nast.intervalSek))
        AutoKlikService.instance?.obnovZnacku()
        obnov()
    }

    private fun chybaSluzba() {
        Toast.makeText(this, "Najprv zapni službu Auto Klik v Prístupnosti", Toast.LENGTH_LONG).show()
    }

    private fun obnov() {
        val s = AutoKlikService.instance
        btnSluzba.visibility = if (s == null) Button.VISIBLE else Button.GONE
        btnStart.text = if (s?.bezi == true) "STOP" else "ŠTART"
        stav.text = when {
            s == null -> "Služba prístupnosti je vypnutá."
            s.bezi -> "Beží – kliknutí: ${s.pocet}"
            else -> "Pripravené. Bod: " +
                (if (nast.maBod) "${nast.x}, ${nast.y}" else "nenastavený")
        }
        stav.setTextColor(
            when {
                s == null -> Color.parseColor("#C62828")
                s.bezi -> Color.parseColor("#2E7D32")
                else -> Color.BLACK
            }
        )
    }
}
