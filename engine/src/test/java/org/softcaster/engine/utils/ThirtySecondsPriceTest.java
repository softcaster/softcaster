package org.softcaster.engine.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ThirtySecondsPriceTest {

    private static final double EPS = 1e-12;

    @Test
    void wholeThirtySeconds() {
        assertEquals(104 + 23 / 32., ThirtySecondsPrice.parse("104'23"), EPS);
        assertEquals(104., ThirtySecondsPrice.parse("104'00"), EPS);
    }

    @Test
    void quarterThirtySecondsZf() {
        // ZFH7 su CME l'11/12/2026: 104'232 = 104 + 23,25/32
        assertEquals(104.7265625, ThirtySecondsPrice.parse("104'232"), EPS);
        assertEquals(104 + 23.5 / 32, ThirtySecondsPrice.parse("104'235"), EPS);
        assertEquals(104 + 23.75 / 32, ThirtySecondsPrice.parse("104'237"), EPS);
        assertEquals(104 + 23 / 32., ThirtySecondsPrice.parse("104'230"), EPS);
    }

    @Test
    void eighthThirtySecondsZt() {
        assertEquals(103 + 16.125 / 32, ThirtySecondsPrice.parse("103'161"), EPS);
        assertEquals(103 + 16.375 / 32, ThirtySecondsPrice.parse("103'163"), EPS);
        assertEquals(103 + 16.625 / 32, ThirtySecondsPrice.parse("103'166"), EPS);
        assertEquals(103 + 16.875 / 32, ThirtySecondsPrice.parse("103'168"), EPS);
    }

    @Test
    void plusMeansHalf() {
        assertEquals(108 + 16.5 / 32, ThirtySecondsPrice.parse("108'16+"), EPS);
    }

    @Test
    void signedChange() {
        // variazione giornaliera: +0'045 = 4,5/32
        assertEquals(4.5 / 32, ThirtySecondsPrice.parse("+0'045"), EPS);
        assertEquals(-4.5 / 32, ThirtySecondsPrice.parse("-0'045"), EPS);
    }

    @Test
    void decimalWithoutApostrophe() {
        assertEquals(1.0897, ThirtySecondsPrice.parse("1.0897"), EPS);
    }

    @Test
    void invalidFormats() {
        assertThrows(IllegalArgumentException.class, () -> ThirtySecondsPrice.parse("104'234"));
        assertThrows(IllegalArgumentException.class, () -> ThirtySecondsPrice.parse("104'32"));
        assertThrows(IllegalArgumentException.class, () -> ThirtySecondsPrice.parse("104'2325"));
    }
}
