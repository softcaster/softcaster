package org.softcaster.engine.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

class TenorTest {

    @Test
    void monthsComeFromTheCode() {
        assertEquals(1, Tenor.M1.months());
        assertEquals(3, Tenor.M3.months());
        assertEquals(6, Tenor.M6.months());
        assertEquals(12, Tenor.M12.months());
    }

    @Test
    void tenorsShorterThanAMonthAreRejected() {
        assertThrows(IllegalArgumentException.class, Tenor.ON::months);
        assertThrows(IllegalArgumentException.class, Tenor.W1::months);
    }
}