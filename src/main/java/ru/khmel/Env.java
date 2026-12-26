package ru.khmel;

/** Чистая модель климата: температура (°C) и влажность (%) в точке и оценка условий для напитка. */
public final class Env {
    public record Inputs(double biomeTemp, double baseHumidity, int y, boolean skyExposed, boolean raining,
                         long timeOfDay, int heatSources, int coldSources, int waterSources) {
    }

    public record Climate(double tempC, double humidity) {
    }

    private Env() {
    }

    public static Climate compute(Inputs in) {
        double temp = -12.0 + in.biomeTemp() * 27.0;
        if (in.y() > 64) {
            temp -= (in.y() - 64) * 0.08;
        } else {
            temp += Math.min(8.0, (64 - in.y()) * 0.12);
        }
        if (in.skyExposed()) {
            temp += Math.sin((in.timeOfDay() % 24000L) / 24000.0 * Math.PI * 2.0) * 3.0;
            if (in.raining()) temp -= 3.0;
        } else {
            // Закрытое помещение сглаживает крайности к средней температуре подвала.
            temp = temp * 0.55 + 11.0 * 0.45;
        }
        temp += Math.min(5, in.heatSources()) * 2.2;
        temp -= Math.min(5, in.coldSources()) * 1.8;

        double hum = 32.0 + in.baseHumidity() * 43.0;
        if (in.skyExposed() && in.raining()) hum += 25.0;
        if (!in.skyExposed()) hum += 8.0;
        hum += Math.min(4, in.waterSources()) * 4.0;

        return new Climate(clamp(temp, -20.0, 55.0), clamp(hum, 5.0, 100.0));
    }

    /** 1.0 — идеальные условия, 0.0 — максимально неподходящие. */
    public static double fit(Climate climate, Category category) {
        double tempMid = (category.tempMin() + category.tempMax()) / 2.0;
        double tempHalf = (category.tempMax() - category.tempMin()) / 2.0;
        double humMid = (category.humMin() + category.humMax()) / 2.0;
        double humHalf = (category.humMax() - category.humMin()) / 2.0;

        double tScore = cut(1.0 - Math.max(0.0, Math.abs(climate.tempC() - tempMid) - tempHalf) / 10.0);
        double hScore = cut(1.0 - Math.max(0.0, Math.abs(climate.humidity() - humMid) - humHalf) / 25.0);
        return 0.65 * tScore + 0.35 * hScore;
    }

    /** Скорость брожения/выдержки: от 0.5x до 1.5x. */
    public static double speedFactor(double fit) {
        return 0.5 + fit;
    }

    private static double cut(double value) {
        return clamp(value, 0.0, 1.0);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
