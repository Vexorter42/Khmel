package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ThermometerTest {
    @Test
    void paintCoversWholeMapWithValidPaletteBytes() {
        byte[] pixels = Thermometer.paint(12.4, 62.0);
        assertEquals(128 * 128, pixels.length);
        for (byte b : pixels) {
            assertTrue(b >= 0 || b <= -9, "недопустимый байт палитры карты: " + b);
        }
        byte corner = pixels[0];
        assertEquals(corner, pixels[127], "рамка должна быть ровной");
        assertEquals(corner, pixels[127 * 128], "рамка должна быть ровной");
        assertEquals(corner, pixels[127 * 128 + 127], "рамка должна быть ровной");
        assertFalse(corner == pixels[64 * 128 + 64], "внутри должен быть пергамент, а не рамка");
    }

    @Test
    void paintIsDeterministicAndDependsOnReadings() {
        assertArrayEquals(Thermometer.paint(-3.5, 71.0), Thermometer.paint(-3.5, 71.0));
        byte[] cold = Thermometer.paint(-15.0, 50.0);
        byte[] hot = Thermometer.paint(40.0, 50.0);
        assertTrue(differ(cold, hot) > 50, "столбик ртути должен меняться с температурой");
        byte[] dry = Thermometer.paint(10.0, 20.0);
        byte[] wet = Thermometer.paint(10.0, 95.0);
        assertTrue(differ(dry, wet) > 20, "цифры влажности должны меняться");
    }

    private static int differ(byte[] a, byte[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) n++;
        }
        return n;
    }
}
