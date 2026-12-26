package ru.khmel;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Категория напитка: цвета, идеальные условия брожения/выдержки и эффекты при употреблении. */
public enum Category {
    BEER("Пиво", "&6", 6, 16, 60, 85),
    CIDER("Сидр", "&e", 10, 20, 55, 80),
    WINE("Вино", "&c", 10, 20, 55, 80),
    SPIRIT("Крепкое", "&f", 8, 18, 60, 85),
    LIQUEUR("Ликёр", "&d", 10, 20, 55, 80),
    SOFT("Безалкогольное", "&a", 10, 20, 50, 80),
    HOT("Горячее", "&6", 20, 40, 30, 80);

    private final String display;
    private final String color;
    private final double tempMin;
    private final double tempMax;
    private final double humMin;
    private final double humMax;

    Category(String display, String color, double tempMin, double tempMax, double humMin, double humMax) {
        this.display = display;
        this.color = color;
        this.tempMin = tempMin;
        this.tempMax = tempMax;
        this.humMin = humMin;
        this.humMax = humMax;
    }

    public String display() {
        return display;
    }

    public String color() {
        return color;
    }

    public double tempMin() {
        return tempMin;
    }

    public double tempMax() {
        return tempMax;
    }

    public double humMin() {
        return humMin;
    }

    public double humMax() {
        return humMax;
    }

    public void applyEffects(Player player, Drink drink, Quality quality) {
        double scale = quality.effectScale();
        if (this == SOFT) {
            add(player, PotionEffectType.REGENERATION, 8 * scale);
            add(player, PotionEffectType.SATURATION, 10 * scale);
        } else if (this == HOT) {
            add(player, PotionEffectType.FIRE_RESISTANCE, 30 * scale);
            add(player, PotionEffectType.REGENERATION, 10 * scale);
            add(player, PotionEffectType.SPEED, 20 * scale);
        } else {
            double nausea = Math.max(2.0, Math.min(8.0, drink.abv() * 0.3)) * scale;
            switch (this) {
                case BEER -> {
                    add(player, PotionEffectType.SPEED, 25 * scale);
                    add(player, PotionEffectType.NAUSEA, nausea);
                }
                case CIDER -> {
                    add(player, PotionEffectType.SPEED, 25 * scale);
                    add(player, PotionEffectType.REGENERATION, 4 * scale);
                    add(player, PotionEffectType.NAUSEA, nausea);
                }
                case WINE -> {
                    add(player, PotionEffectType.SPEED, 20 * scale);
                    add(player, PotionEffectType.REGENERATION, 8 * scale);
                    add(player, PotionEffectType.NAUSEA, nausea);
                }
                case SPIRIT -> {
                    add(player, PotionEffectType.STRENGTH, 30 * scale);
                    add(player, PotionEffectType.SPEED, 15 * scale);
                    add(player, PotionEffectType.NAUSEA, nausea);
                }
                case LIQUEUR -> {
                    add(player, PotionEffectType.REGENERATION, 12 * scale);
                    add(player, PotionEffectType.SPEED, 20 * scale);
                    add(player, PotionEffectType.NAUSEA, nausea);
                }
                default -> {
                }
            }
        }
        if (drink.extra() != null) {
            PotionEffectType extra = PotionEffectType.getByName(drink.extra().toUpperCase(java.util.Locale.ROOT));
            if (extra != null) add(player, extra, drink.extraSeconds() * scale);
        }
    }

    private static void add(Player player, PotionEffectType type, double seconds) {
        if (seconds <= 0.2) return;
        int ticks = (int) Math.round(seconds * 20);
        player.addPotionEffect(new PotionEffect(type, ticks, 0, true, true, true));
    }
}
