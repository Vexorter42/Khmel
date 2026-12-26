package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DrunkHudTest {
    private static long bars(String s) {
        return s.chars().filter(c -> c == '|').count();
    }

    @Test
    void shows25BarsWithGoldEarlyAndRedEnding() {
        String zero = DrunkHud.line(0, false);
        assertEquals(25, bars(zero), zero);
        assertTrue(zero.contains("&eОпьянение"));
        String one = DrunkHud.line(1, false);
        assertEquals(25, bars(one));
        String low = DrunkHud.line(4, false);
        assertTrue(low.contains("&6|"));
        String mid = DrunkHud.line(50, false);
        assertEquals(25, bars(mid));
        assertTrue(mid.contains("&f50%"));
        String high = DrunkHud.line(96, false);
        assertTrue(high.contains("&6"));
        assertTrue(high.contains("&c"));
        assertEquals(25, bars(high));
        assertTrue(high.contains("&f96%"));
        String full = DrunkHud.line(100, false);
        assertEquals(25, bars(full));
        assertTrue(full.contains("&c"));
    }

    @Test
    void hangoverUsesRedBars() {
        String hang = DrunkHud.hangover(40);
        assertTrue(hang.contains("&cПохмелье"));
        assertEquals(25, bars(hang));
        assertTrue(hang.contains("40 с"));
    }
}
