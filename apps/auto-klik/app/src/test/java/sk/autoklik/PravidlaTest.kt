package sk.autoklik

import org.junit.Assert.assertEquals
import org.junit.Test

class PravidlaTest {
    @Test
    fun intervalSaObmedzi() {
        assertEquals(0.5f, Pravidla.interval(0f))
        assertEquals(7f, Pravidla.interval(7f))
        assertEquals(3600f, Pravidla.interval(99999f))
    }

    @Test
    fun intervalMs() {
        assertEquals(7000L, Pravidla.intervalMs(7f))
    }
}
