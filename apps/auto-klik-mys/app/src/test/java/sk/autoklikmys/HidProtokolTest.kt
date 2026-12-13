package sk.autoklikmys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidProtokolTest {
    @Test
    fun zaporneHodnotyAkoBajt() {
        assertEquals(129, HidProtokol.bajt(-127))
        assertEquals(129, HidProtokol.bajt(-500))
        assertEquals(127, HidProtokol.bajt(500))
        assertEquals(254, HidProtokol.bajt(-2))
    }

    @Test
    fun reportJson() {
        assertEquals(
            "{\"id\":1,\"command\":\"report\",\"report\":[1,0,254,0]}",
            HidProtokol.report(1, 0, -2)
        )
    }

    @Test
    fun registracia() {
        val r = HidProtokol.registracia()
        assertTrue(r.contains("\"command\":\"register\""))
        assertTrue(r.contains("\"bus\":\"usb\""))
        assertTrue(r.endsWith("192,192]}"))
    }
}
