package ru.khmel;

import java.util.concurrent.ThreadLocalRandom;

/** Урожай с созревшего растения: 1 (55%), 2 (30%) или 3 (15%). */
public final class CropYield {
    private CropYield() {
    }

    public static int roll() {
        int r = ThreadLocalRandom.current().nextInt(100);
        if (r < 55) return 1;
        if (r < 85) return 2;
        return 3;
    }
}
