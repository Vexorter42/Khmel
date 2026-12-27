package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExtrasTest {
    @Test
    void distortKeepsSoberText() {
        String raw = "Привет, мужики! Как баня?";
        assertEquals(raw, Extras.distort(raw, 0));
        assertEquals(raw, Extras.distort(raw, 24));
        assertNull(Extras.distort(null, 90));
    }

    @Test
    void distortManglesDrunkText() {
        String raw = "Здравствуйте товарищи дорогие, как ваша баня сегодня?";
        int changed = 0;
        for (int i = 0; i < 20; i++) {
            if (!raw.equals(Extras.distort(raw, 95))) changed++;
        }
        assertTrue(changed >= 15, "пьяный чат почти не меняется: " + changed);
        String out = Extras.distort(raw, 80);
        assertFalse(out.isBlank());
        assertFalse(out.contains("&"));
    }
}
