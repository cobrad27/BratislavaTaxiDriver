package sk.autoklikmys

import rikka.shizuku.Shizuku
import java.io.Writer
import kotlin.concurrent.thread

/**
 * Virtuálna HID myš cez systémový príkaz `hid` (uhid), spustený ako shell cez Shizuku.
 * Android ju vidí ako pripojenú USB myš – s kurzorom, nie ako ťuknutie.
 */
class HidMys(private val log: (String) -> Unit) {

    private var proc: Process? = null
    private var out: Writer? = null

    fun otvor() {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("hid", "-"), null, null) as Process
        proc = p
        out = p.outputStream.bufferedWriter()
        thread(isDaemon = true) {
            try { p.errorStream.bufferedReader().forEachLine { log("hid: $it") } } catch (_: Exception) {}
        }
        thread(isDaemon = true) {
            try { p.inputStream.bufferedReader().forEachLine { } } catch (_: Exception) {}
        }
        posli(HidProtokol.registracia())
    }

    fun report(tlacidla: Int, dx: Int, dy: Int) = posli(HidProtokol.report(tlacidla, dx, dy))

    private fun posli(json: String) {
        val w = out ?: throw IllegalStateException("myš nie je otvorená")
        w.write(json)
        w.write("\n")
        w.flush()
    }

    fun zatvor() {
        try { out?.close() } catch (_: Exception) {}
        try { proc?.destroy() } catch (_: Exception) {}
        out = null
        proc = null
    }
}

object HidProtokol {
    /** Štandardná myš: 3 tlačidlá, relatívne X, Y, koliesko. Bez report ID. */
    val DESKRIPTOR = intArrayOf(
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
        0x95, 0x03, 0x75, 0x01, 0x81, 0x02, 0x95, 0x01, 0x75, 0x05,
        0x81, 0x03, 0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38,
        0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        0xC0, 0xC0
    )

    fun registracia(): String =
        "{\"id\":1,\"command\":\"register\",\"name\":\"USB Optical Mouse\"," +
            "\"vid\":4660,\"pid\":1,\"bus\":\"usb\",\"descriptor\":[" +
            DESKRIPTOR.joinToString(",") + "]}"

    fun bajt(v: Int): Int = v.coerceIn(-127, 127) and 0xFF

    fun report(tlacidla: Int, dx: Int, dy: Int): String =
        "{\"id\":1,\"command\":\"report\",\"report\":[" +
            "${tlacidla and 0x07},${bajt(dx)},${bajt(dy)},0]}"
}
