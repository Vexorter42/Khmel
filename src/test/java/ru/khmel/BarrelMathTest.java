package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BarrelMathTest {
    @Test
    void barrelsAreRoundedUpToHalf() {
        assertEquals(2.0, BarrelMath.approxBarrels(50, 27));
        assertEquals(1.5, BarrelMath.approxBarrels(32, 27));
        assertEquals(1.0, BarrelMath.approxBarrels(27, 27));
        assertEquals(1.5, BarrelMath.approxBarrels(28, 27));
        assertEquals(0.5, BarrelMath.approxBarrels(1, 27));
        assertEquals(8.5, BarrelMath.approxBarrels(50, 6));
        assertEquals(2, BarrelMath.wholeBarrels(50, 27));
        assertEquals(2, BarrelMath.wholeBarrels(32, 27));
        assertEquals(1, BarrelMath.wholeBarrels(27, 27));
        assertEquals("2", BarrelMath.format(2.0));
        assertEquals("1.5", BarrelMath.format(1.5));
    }
}
