package app.resonance

import org.junit.Test
import org.junit.Assert.*

class EqTest {
    @Test fun apo() {
        val eq=Eq.parse("Preamp: -6.4 dB\nFilter 1: ON PK Fc 130 Hz Gain -2.4 dB Q 1.23\nFilter 2: OFF PK Fc 50 Hz Gain 9 dB Q 5")
        assertEquals(Band(130f,-2.4f,1.23f),eq.bands.single())
        assertEquals(eq,Eq.decode(eq.encode()))
        assertEquals(-6.4f,eq.pre)
    }
    @Test fun graphic() {
        val eq=Eq.parse("GraphicEQ: 20 -3; 1000 6; 20000 -6")
        assertEquals(31,eq.bands.size);assertEquals(6f,eq.bands[17].db)
        assertEquals(-6f,eq.bands.last().db)
    }
}
