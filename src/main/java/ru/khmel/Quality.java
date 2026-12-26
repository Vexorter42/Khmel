package ru.khmel;

public enum Quality {
    POOR("Низкое", "&8", 0.6),
    NORMAL("Обычное", "&f", 1.0),
    GOOD("Хорошее", "&a", 1.3),
    EXCELLENT("Отличное", "&6", 1.6);

    private final String display;
    private final String color;
    private final double effectScale;

    Quality(String display, String color, double effectScale) {
        this.display = display;
        this.color = color;
        this.effectScale = effectScale;
    }

    public String display() {
        return display;
    }

    public String color() {
        return color;
    }

    public double effectScale() {
        return effectScale;
    }

    public Quality upgrade() {
        return values()[Math.min(ordinal() + 1, values().length - 1)];
    }

    /** Средняя оценка условий 0..1 превращается в сорт. */
    public static Quality fromScore(double score) {
        if (score >= 0.85) return EXCELLENT;
        if (score >= 0.65) return GOOD;
        if (score >= 0.40) return NORMAL;
        return POOR;
    }

    /** Два фактора (например, качество сырья и условия процесса): среднее с округлением вниз. */
    public static Quality combine(Quality a, Quality b) {
        return values()[(a.ordinal() + b.ordinal()) / 2];
    }

    public static Quality parse(String raw) {
        if (raw == null) return NORMAL;
        for (Quality q : values()) {
            if (q.name().equalsIgnoreCase(raw)) return q;
        }
        return NORMAL;
    }
}
