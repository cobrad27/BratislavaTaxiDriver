package sk.autoklikmys

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlin.math.roundToInt

class KlikService : Service() {

    companion object {
        const val AKCIA_STOP = "stop"
        const val AKCIA_TEST = "test"

        @Volatile var bezi = false
            private set
        @Volatile var pocet = 0
            private set
        @Volatile var stav = "Zastavené"
            private set
        private val logBuf = ArrayDeque<String>()

        fun log(s: String) = synchronized(logBuf) {
            logBuf.addLast(s)
            while (logBuf.size > 30) logBuf.removeFirst()
        }

        fun logText(): String = synchronized(logBuf) { logBuf.joinToString("\n") }

        fun start(ctx: Context, test: Boolean = false) {
            val i = Intent(ctx, KlikService::class.java)
            if (test) i.action = AKCIA_TEST
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, KlikService::class.java).setAction(AKCIA_STOP))
        }
    }

    private var vlakno: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == AKCIA_STOP) {
            zastav()
            return START_NOT_STICKY
        }
        zobrazNotifikaciu()
        if (vlakno?.isAlive == true) return START_NOT_STICKY
        val test = intent?.action == AKCIA_TEST
        bezi = true
        pocet = 0
        vlakno = Thread { beh(test) }.also { it.start() }
        return START_NOT_STICKY
    }

    private fun zastav() {
        bezi = false
        vlakno?.interrupt()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        bezi = false
        vlakno?.interrupt()
        super.onDestroy()
    }

    // ---------------- hlavný beh ----------------

    private fun beh(test: Boolean) {
        val n = Nastavenia(this)
        val mys = HidMys { log(it) }
        try {
            if (test) { stav = "Test o 3 s…"; Thread.sleep(3000) }
            stav = "Pripájam virtuálnu myš…"
            mys.otvor()
            log("Myš zaregistrovaná")
            Thread.sleep(1500)

            nastavPoziciu(mys, n)
            if (test) {
                klik(mys)
                stav = "Test hotový"
                Thread.sleep(500)
                return
            }
            while (bezi) {
                val k = n.znovaRohKazdych
                if (k > 0 && pocet > 0 && pocet % k == 0) nastavPoziciu(mys, n)
                klik(mys)
                pocet++
                stav = "Beží – kliknutí: $pocet"
                Thread.sleep((n.intervalSek * 1000).toLong())
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            val msg = (e.cause ?: e).let { "${it.javaClass.simpleName}: ${it.message}" }
            log("CHYBA $msg")
            stav = "Chyba – pozri log"
        } finally {
            mys.zatvor()
            bezi = false
            if (!stav.startsWith("Chyba")) stav = "Zastavené"
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun nastavPoziciu(mys: HidMys, n: Nastavenia) {
        val sx = if (n.roh.startsWith("P")) 1 else -1
        val sy = if (n.roh.endsWith("D")) 1 else -1
        // rýchlo do rohu – kurzor sa zastaví na okrajoch
        repeat(70) {
            mys.report(0, 127 * sx, 127 * sy)
            Thread.sleep(4)
        }
        Thread.sleep(300)
        // pomaly o odstup dnu
        var zx = (n.odstupX * n.skala).roundToInt()
        var zy = (n.odstupY * n.skala).roundToInt()
        while (zx > 0 || zy > 0) {
            val dx = minOf(2, zx)
            val dy = minOf(2, zy)
            mys.report(0, -dx * sx, -dy * sy)
            zx -= dx
            zy -= dy
            Thread.sleep(8)
        }
        Thread.sleep(200)
    }

    private fun klik(mys: HidMys) {
        mys.report(1, 0, 0)
        Thread.sleep(50)
        mys.report(0, 0, 0)
    }

    // ---------------- notifikácia ----------------

    private fun zobrazNotifikaciu() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel("klik", "Auto Klik Myš", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val otvor = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, KlikService::class.java).setAction(AKCIA_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, "klik")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Auto Klik Myš beží")
            .setContentText("Klik myšou v intervale")
            .setContentIntent(otvor)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "STOP", stopPi).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
    }
}
