package ru.khmel;

/** Расчёт количества бочек для порций: «примерно» округляется вверх до половины бочки. */
public final class BarrelMath {
    private BarrelMath() {
    }

    public static double approxBarrels(int portions, int capacity) {
        double need = Math.max(0, portions) / (double) Math.max(1, capacity);
        return Math.ceil(need * 2.0) / 2.0;
    }

    public static int wholeBarrels(int portions, int capacity) {
        return (int) Math.ceil(Math.max(0, portions) / (double) Math.max(1, capacity));
    }

    public static String format(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) return String.valueOf((int) Math.rint(value));
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
