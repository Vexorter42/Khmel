package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DrinkTooltipTest {
    private final Drinks drinks = new Drinks();

    @Test
    void absintheListsNightVisionAndSpiritEffects() {
        String line = DrinkTooltip.effectsLine(drinks.get("absinthe"));
        assertTrue(line.contains("ночное зрение"), line);
        assertTrue(line.contains("сила"), line);
        assertTrue(line.contains("скорость"), line);
        assertTrue(line.contains("тошнота"), line);
        assertFalse(line.contains("null"), line);
    }

    @Test
    void drinksWithExtrasAndSoftDrinksGetOwnEffects() {
        assertTrue(DrinkTooltip.effectsLine(drinks.get("stout")).contains("поглощение"));
        assertTrue(DrinkTooltip.effectsLine(drinks.get("cider_glow")).contains("ночное зрение"));
        String kvass = DrinkTooltip.effectsLine(drinks.get("kvass"));
        assertTrue(kvass.contains("скорость"), kvass);
        assertTrue(drinks.get("kvass").abv() > 0);
        Drink soft = drinks.byCategory(Category.SOFT).get(0);
        String softLine = DrinkTooltip.effectsLine(soft);
        assertTrue(softLine.contains("регенерация"), softLine);
        assertTrue(softLine.contains("насыщение"), softLine);
        assertFalse(softLine.contains("тошнота"), softLine);
    }
}
