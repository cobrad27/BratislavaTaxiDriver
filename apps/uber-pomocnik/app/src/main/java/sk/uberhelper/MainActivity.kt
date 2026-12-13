package sk.uberhelper

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.slider.Slider

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var odLabel: TextView
    private lateinit var doLabel: TextView
    private lateinit var sOdLabel: TextView
    private lateinit var sDoLabel: TextView
    private lateinit var testIn: EditText
    private lateinit var testOut: TextView
    private var cfg = Config()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Prefs.load(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        fun add(v: View) = col.addView(v)
        fun title(t: String) = add(TextView(this).apply {
            text = t; textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(18), 0, dp(4))
        })
        fun btn(t: String, f: () -> Unit) = add(Button(this).apply { text = t; setOnClickListener { f() } })

        add(TextView(this).apply {
            text = "Uber pomocník ${BuildConfig.VERSION_NAME}"
            textSize = 22f; setTypeface(typeface, Typeface.BOLD)
        })
        add(TextView(this).apply {
            text = "Pri ponuke prečíta kartu a povie BER alebo NECHAJ. X ťukneš sám."
            setPadding(0, dp(4), 0, 0)
        })
        status = TextView(this).apply { setPadding(0, dp(8), 0, 0); textSize = 15f }
        add(status)
        btn("Otvoriť nastavenia prístupnosti") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        add(SwitchCompat(this).apply {
            text = "Zapnuté"; isChecked = cfg.enabled
            setOnCheckedChangeListener { _, b -> save(cfg.copy(enabled = b)) }
        })

        title("PLATBA")
        val rg = RadioGroup(this)
        Payment.values().forEachIndexed { i, p ->
            rg.addView(RadioButton(this).apply {
                id = 1000 + i; text = p.label; isChecked = cfg.payment == p
            })
        }
        rg.setOnCheckedChangeListener { _, id -> save(cfg.copy(payment = Payment.values()[id - 1000])) }
        add(rg)

        title("DOJAZD K ZÁKAZNÍKOVI")
        odLabel = TextView(this); add(odLabel)
        add(Slider(this).apply {
            valueFrom = 0f; valueTo = 20f; stepSize = 0.5f
            value = cfg.pickupMinKm.coerceIn(0f, 20f)
            addOnChangeListener { _, v, _ -> save(cfg.copy(pickupMinKm = Prefs.half(v))) }
        })
        doLabel = TextView(this); add(doLabel)
        add(Slider(this).apply {
            valueFrom = 0f; valueTo = 30f; stepSize = 0.5f
            value = cfg.pickupMaxKm.coerceIn(0f, 30f)
            addOnChangeListener { _, v, _ -> save(cfg.copy(pickupMaxKm = Prefs.half(v))) }
        })

        title("PRÍPLATOK (€ NAVYŠE)")
        sOdLabel = TextView(this); add(sOdLabel)
        add(Slider(this).apply {
            valueFrom = 0f; valueTo = 20f; stepSize = 0.5f
            value = cfg.surchargeMinEur.coerceIn(0f, 20f)
            addOnChangeListener { _, v, _ -> save(cfg.copy(surchargeMinEur = Prefs.half(v))) }
        })
        sDoLabel = TextView(this); add(sDoLabel)
        add(Slider(this).apply {
            valueFrom = 0f; valueTo = 20f; stepSize = 0.5f
            value = cfg.surchargeMaxEur.coerceIn(0f, 20f)
            addOnChangeListener { _, v, _ -> save(cfg.copy(surchargeMaxEur = Prefs.half(v))) }
        })
        add(TextView(this).apply {
            text = "Ponuka bez riadku „€ navyše“ má príplatok 0 €."; textSize = 12f
        })

        title("HLAS A PREKRYTIE")
        add(SwitchCompat(this).apply {
            text = "Hovoriť BER / NECHAJ"; isChecked = cfg.speak
            setOnCheckedChangeListener { _, b -> save(cfg.copy(speak = b)) }
        })
        add(SwitchCompat(this).apply {
            text = "Hovoriť aj km, platbu a dôvod"; isChecked = cfg.speakDetails
            setOnCheckedChangeListener { _, b -> save(cfg.copy(speakDetails = b)) }
        })
        add(SwitchCompat(this).apply {
            text = "Farebný pruh na obrazovke"; isChecked = cfg.showOverlay
            setOnCheckedChangeListener { _, b -> save(cfg.copy(showOverlay = b)) }
        })
        btn("Vyskúšať hlas") {
            UberWatchService.instance?.say("Ber. 2 celá 5 kilometra. karta.") ?: toast("Služba nie je zapnutá")
        }

        title("TEST")
        btn("Skenovať obrazovku o 5 s (otvor screenshot ponuky)") {
            UberWatchService.instance?.manualScan(5000L) ?: toast("Služba nie je zapnutá")
        }
        testIn = EditText(this).apply {
            hint = "Riadky textu z ponuky, každý na nový riadok"; minLines = 4
        }
        add(testIn)
        btn("Vyhodnotiť text") { evaluate() }
        testOut = TextView(this).apply { typeface = Typeface.MONOSPACE }
        add(testOut)

        title("LOG")
        btn("Kopírovať log") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("log", LogBus.dump()))
            toast("Skopírované")
        }
        btn("Vymazať log") { LogBus.clear(); logView.text = "" }
        logView = TextView(this).apply { typeface = Typeface.MONOSPACE; textSize = 11f }
        add(logView)

        setContentView(ScrollView(this).apply { addView(col) })
        labels()
    }

    override fun onResume() {
        super.onResume()
        status.text = if (UberWatchService.running) "● Služba beží" else
            "○ Služba nebeží – zapni „Uber pomocník“ v nastaveniach prístupnosti"
        logView.text = LogBus.dump()
        LogBus.listener = { line -> logView.append(line + "\n") }
    }

    override fun onPause() {
        LogBus.listener = null
        super.onPause()
    }

    private fun save(c: Config) {
        cfg = c
        Prefs.save(this, c)
        labels()
        UberWatchService.instance?.reloadConfig()
    }

    private fun labels() {
        odLabel.text = "Od: " + if (cfg.pickupMinKm > 0f) OfferParser.kmTxt(cfg.pickupMinKm.toDouble()) else "bez limitu"
        doLabel.text = "Do: " + if (cfg.pickupMaxKm > 0f) OfferParser.kmTxt(cfg.pickupMaxKm.toDouble()) else "bez limitu"
        sOdLabel.text = "Od: " + if (cfg.surchargeMinEur > 0f) OfferParser.eurTxt(cfg.surchargeMinEur.toDouble()) else "bez limitu"
        sDoLabel.text = "Do: " + if (cfg.surchargeMaxEur > 0f) OfferParser.eurTxt(cfg.surchargeMaxEur.toDouble()) else "bez limitu"
    }

    private fun evaluate() {
        val o = OfferParser.parse(testIn.text.lines())
        val d = OfferParser.decide(o, cfg)
        testOut.text = buildString {
            append("ponuka   : ").append(if (o.isOffer) "áno" else "nie").append('\n')
            append("dojazd   : ").append(o.pickupKm?.let { OfferParser.kmTxt(it) } ?: "?").append('\n')
            append("platba   : ").append(if (o.cash) "hotovosť" else "karta").append('\n')
            append("príplatok: ").append(o.surcharge?.let { OfferParser.eurTxt(it) } ?: "?").append('\n')
            append("tlačidlo : ").append(o.button ?: "?").append('\n')
            append("-----\n").append(d.verdict.name).append(" – ").append(d.reason).append('\n')
            if (d.verdict == OfferParser.Verdict.TAKE || d.verdict == OfferParser.Verdict.SKIP)
                append("hlas: ").append(OfferParser.speech(o, d, cfg.speakDetails))
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
