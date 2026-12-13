package sk.uberhelper

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

/**
 * Pri ponuke jazdy spravi snimku obrazovky, OCR precita kartu
 * a pomocnik povie BER / NECHAJ. Nic nestlaca – X tukne vodic sam.
 */
class UberWatchService : AccessibilityService() {

    companion object {
        @Volatile var running = false; private set
        @Volatile var instance: UberWatchService? = null; private set

        private const val SCAN_INTERVAL_MS = 700L
        private const val BURST_MS = 8000L
        private const val READS_TO_CONFIRM = 2
        private const val MISSES_TO_RESET = 2

        private val GREEN = Color.parseColor("#4ADE80")
        private val RED = Color.parseColor("#F87171")
        private val AMBER = Color.parseColor("#FBBF24")
        private val GREY = Color.parseColor("#94A3B8")
    }

    private val main = Handler(Looper.getMainLooper())
    private var overlay: OverlayManager? = null
    private var recognizer: TextRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile private var cfg = Config()

    private var burstUntil = 0L
    private var manual = false
    private var scanning = false
    private var offerVisible = false
    private var announced = false
    private var lastSig = ""
    private var sameReads = 0
    private var misses = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        instance = this
        cfg = Prefs.load(this)
        overlay = OverlayManager(this)
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        initTts()
        applyOverlay()
        LogBus.add("Služba pripojená ${BuildConfig.VERSION_NAME}. Sledujem: ${cfg.packageList().joinToString()}")
        if (Build.VERSION.SDK_INT < 30) LogBus.add("Android < 11 – snímka obrazovky nie je dostupná")
        idle()
    }

    private fun initTts() {
        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("sk", "SK")) ?: TextToSpeech.ERROR
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                ttsReady = true
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                    LogBus.add("Hlas: slovenčina nie je nainštalovaná, použije sa predvolený jazyk")
                else LogBus.add("Hlas pripravený")
            } else LogBus.add("Hlas sa nepodarilo spustiť ($st)")
        }
    }

    override fun onDestroy() {
        running = false
        instance = null
        main.removeCallbacksAndMessages(null)
        overlay?.detach()
        tts?.shutdown()
        recognizer?.close()
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        running = false
        instance = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    fun reloadConfig() {
        cfg = Prefs.load(this)
        applyOverlay()
        LogBus.add("Nastavenia: ${cfg.payment.label}, dojazd ${range()}, " +
            if (cfg.enabled) "zapnuté" else "vypnuté")
        idle()
    }

    private fun range(): String {
        val od = if (cfg.pickupMinKm > 0f) OfferParser.kmTxt(cfg.pickupMinKm.toDouble()) else "0"
        val doo = if (cfg.pickupMaxKm > 0f) OfferParser.kmTxt(cfg.pickupMaxKm.toDouble()) else "∞"
        return "$od – $doo"
    }

    private fun applyOverlay() {
        if (cfg.showOverlay) overlay?.attach() else overlay?.detach()
    }

    private fun idle() {
        overlay?.update("Uber pomocník", if (cfg.enabled) "čakám na ponuku" else "vypnuté", GREY)
    }

    fun say(text: String) {
        if (!ttsReady) { LogBus.add("Hlas ešte nie je pripravený"); return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "up-${SystemClock.uptimeMillis()}")
    }

    /** Tlacidlo v appke: skenuje 15 s bez ohladu na to, ktora appka je hore (test so screenshotom v galerii). */
    fun manualScan(delayMs: Long) {
        LogBus.add("Ručné skenovanie o ${delayMs / 1000} s")
        main.postDelayed({
            manual = true
            resetCard()
            startBurst(15000L)
        }, delayMs)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || !cfg.enabled) return
        val pkg = e.packageName?.toString()
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                if (pkg != null && pkg in cfg.packageList()) startBurst(BURST_MS)
            AccessibilityEvent.TYPE_WINDOWS_CHANGED ->
                if (uberWindowPresent()) startBurst(BURST_MS)
        }
    }

    private fun uberWindowPresent(): Boolean = try {
        windows.any { w ->
            val r = w.root
            val p = r?.packageName?.toString()
            p != null && p in cfg.packageList()
        }
    } catch (_: Throwable) { false }

    private fun startBurst(ms: Long) {
        burstUntil = maxOf(burstUntil, SystemClock.uptimeMillis() + ms)
        if (!scanning) {
            scanning = true
            main.post { scan() }
        }
    }

    private fun scheduleNext() {
        val now = SystemClock.uptimeMillis()
        if (now < burstUntil || offerVisible) {
            main.postDelayed({ scan() }, SCAN_INTERVAL_MS)
        } else {
            scanning = false
            manual = false
        }
    }

    private fun scan() {
        if (!cfg.enabled && !manual) { scanning = false; return }
        if (Build.VERSION.SDK_INT < 30) { scanning = false; return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(res: ScreenshotResult) {
                        val hw = res.hardwareBuffer
                        val bmp = try {
                            Bitmap.wrapHardwareBuffer(hw, res.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                        } finally { hw.close() }
                        if (bmp == null) { LogBus.add("Snímka prázdna"); scheduleNext(); return }
                        ocr(bmp)
                    }

                    override fun onFailure(code: Int) {
                        LogBus.add("Snímka zlyhala (kód $code)")
                        scheduleNext()
                    }
                })
        } catch (t: Throwable) {
            LogBus.add("Snímka chyba: ${t.message}")
            scheduleNext()
        }
    }

    private fun ocr(bmp: Bitmap) {
        val rec = recognizer ?: run { scheduleNext(); return }
        rec.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { text ->
                val lines = text.textBlocks.flatMap { b -> b.lines.map { it.text } }
                handle(lines)
            }
            .addOnFailureListener { LogBus.add("OCR chyba: ${it.message}") }
            .addOnCompleteListener {
                bmp.recycle()
                scheduleNext()
            }
    }

    private fun resetCard() {
        offerVisible = false
        announced = false
        lastSig = ""
        sameReads = 0
        misses = 0
    }

    private fun handle(lines: List<String>) {
        val o = OfferParser.parse(lines)
        if (!o.isOffer) {
            if (offerVisible && ++misses >= MISSES_TO_RESET) {
                LogBus.add("Ponuka zmizla")
                resetCard()
                idle()
            }
            return
        }
        misses = 0
        offerVisible = true
        if (announced) return

        val d = OfferParser.decide(o, cfg)
        if (d.verdict == OfferParser.Verdict.WAIT) {
            overlay?.update("ČÍTAM…", d.reason, AMBER)
            return
        }

        val sig = o.signature()
        sameReads = if (sig == lastSig) sameReads + 1 else 1
        lastSig = sig
        if (sameReads < READS_TO_CONFIRM) return

        announced = true
        val take = d.verdict == OfferParser.Verdict.TAKE
        val sum = OfferParser.summary(o)
        overlay?.update(if (take) "BER" else "NECHAJ", if (take) sum else "$sum • ${d.reason}",
            if (take) GREEN else RED)
        LogBus.add("${if (take) "BER" else "NECHAJ"}: $sum (${d.reason})")
        if (cfg.speak) say(OfferParser.speech(o, d, cfg.speakDetails))
    }
}
