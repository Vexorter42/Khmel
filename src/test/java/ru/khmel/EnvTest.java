package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EnvTest {
    @Test
    void cellarIsCoolAndHumidComparedToDesert() {
        // Равнины, подвал под землёй: без неба, чуть воды рядом.
        Env.Climate cellar = Env.compute(new Env.Inputs(0.8, 0.4, 30, false, false, 6000, 0, 0, 2));
        Env.Climate desert = Env.compute(new Env.Inputs(2.0, 0.0, 70, true, false, 6000, 0, 0, 0));
        assertTrue(cellar.tempC() < desert.tempC(), "подвал должен быть холоднее пустыни");
        assertTrue(cellar.tempC() > 0 && cellar.tempC() < 25, "подвал: " + cellar.tempC());
        assertTrue(cellar.humidity() > desert.humidity());
        assertTrue(desert.tempC() > 35, "пустыня днём: " + desert.tempC());
    }

    @Test
    void heatColdAndWaterShiftClimate() {
        Env.Inputs base = new Env.Inputs(0.8, 0.4, 64, false, false, 6000, 0, 0, 0);
        Env.Climate plain = Env.compute(base);
        Env.Climate heated = Env.compute(new Env.Inputs(0.8, 0.4, 64, false, false, 6000, 3, 0, 0));
        Env.Climate cooled = Env.compute(new Env.Inputs(0.8, 0.4, 64, false, false, 6000, 0, 3, 0));
        Env.Climate wet = Env.compute(new Env.Inputs(0.8, 0.4, 64, false, false, 6000, 0, 0, 3));
        assertTrue(heated.tempC() > plain.tempC());
        assertTrue(cooled.tempC() < plain.tempC());
        assertTrue(wet.humidity() > plain.humidity());
        assertTrue(plain.tempC() >= -20 && plain.tempC() <= 55);
    }

    @Test
    void idealClimateGivesPerfectFitAndSpeedBounds() {
        Env.Climate idealBeer = new Env.Climate(11.0, 72.0);
        assertEquals(1.0, Env.fit(idealBeer, Category.BEER), 1e-9);
        Env.Climate bad = new Env.Climate(45.0, 10.0);
        assertTrue(Env.fit(bad, Category.BEER) < 0.6);
        assertTrue(Env.speedFactor(0.0) >= 0.5);
        assertTrue(Env.speedFactor(1.0) <= 1.5);
        for (Category c : Category.values()) {
            if (c == Category.HOT) continue;
            assertTrue(c.tempMin() < c.tempMax());
            assertTrue(c.humMin() < c.humMax());
            double mid = (c.tempMin() + c.tempMax()) / 2.0;
            double humMid = (c.humMin() + c.humMax()) / 2.0;
            assertEquals(1.0, Env.fit(new Env.Climate(mid, humMid), c), 1e-9);
        }
    }

    @Test
    void qualityTiersAndUpgrade() {
        assertEquals(Quality.POOR, Quality.fromScore(0.0));
        assertEquals(Quality.NORMAL, Quality.fromScore(0.5));
        assertEquals(Quality.GOOD, Quality.fromScore(0.7));
        assertEquals(Quality.EXCELLENT, Quality.fromScore(0.9));
        assertEquals(Quality.NORMAL, Quality.POOR.upgrade());
        assertEquals(Quality.GOOD, Quality.NORMAL.upgrade());
        assertEquals(Quality.EXCELLENT, Quality.EXCELLENT.upgrade());
    }
}
