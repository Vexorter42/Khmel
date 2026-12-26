package ru.khmel;

import java.util.List;

/**
 * Описание напитка. Производство: варка в котле (boilMinutes минут) -> брожение в бочке (fermentSeconds)
 * -> при distill=true перегонка в котле -> выдержка в бочке (ageYears лет, 0 = не нужна).
 * Для категории HOT (fermentSeconds == 0) напиток готов сразу после варки.
 */
public record Drink(
        String id,
        String name,
        Category category,
        int color,
        double abv,
        List<String> ingredients,
        int fermentSeconds,
        int ageYears,
        int boilMinutes,
        boolean distill,
        String extra,
        int extraSeconds,
        String tip
) {
    public boolean isHot() {
        return fermentSeconds <= 0;
    }

    public String itemId() {
        return "drink_" + id;
    }

    public String token() {
        return itemId();
    }

    /** Время варки в секундах: 1 минута рецепта = 60 реальных секунд, как cookingtime в BreweryX. */
    public int boilSeconds() {
        return boilMinutes * 60;
    }

    /** Время выдержки в секундах: 1 год = yearSeconds (настраивается в конфиге). */
    public int ageSeconds(int yearSeconds) {
        return ageYears * yearSeconds;
    }

    public String abvText() {
        if (abv <= 0) return "";
        String value = abv == Math.rint(abv) ? String.valueOf((int) abv) : String.valueOf(abv);
        return value + "%";
    }
}
