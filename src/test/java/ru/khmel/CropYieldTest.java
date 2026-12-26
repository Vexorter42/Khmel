package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CropYieldTest {
    @Test
    void yieldsOneToThreeWithThreeRarestAndOneMostCommon() {
        int[] counts = new int[4];
        for (int i = 0; i < 20000; i++) {
            int y = CropYield.roll();
            assertTrue(y >= 1 && y <= 3, "урожай вне 1..3: " + y);
            counts[y]++;
        }
        assertTrue(counts[1] > counts[2], "1 должно выпадать чаще 2: " + counts[1] + " vs " + counts[2]);
        assertTrue(counts[2] > counts[3], "2 должно выпадать чаще 3: " + counts[2] + " vs " + counts[3]);
        assertEquals(3, counts[3] > 0 ? 3 : 0);
    }
}
