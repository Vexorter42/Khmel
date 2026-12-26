package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DrinksTest {
    private final Drinks drinks = new Drinks();

    @Test
    void registryHasEnoughUniqueDrinks() {
        assertTrue(drinks.all().size() >= 33, "напитков должно быть много");
        Set<String> ids = new HashSet<>();
        for (Drink d : drinks.all()) {
            assertTrue(ids.add(d.id()), "дубликат id: " + d.id());
            assertFalse(d.ingredients().isEmpty(), "нет ингредиентов: " + d.id());
            assertTrue(d.fermentSeconds() >= 0 && d.ageYears() >= 0, "время не может быть отрицательным");
            assertTrue(d.boilMinutes() > 0, "варка должна длиться: " + d.id());
            if (d.isHot()) {
                assertFalse(d.distill(), "горячий напиток не перегоняется");
            } else {
                assertTrue(d.fermentSeconds() > 0, "брожение должно длиться: " + d.id());
            }
        }
    }

    @Test
    void everyDrinkMatchesItsOwnRecipe() {
        for (Drink d : drinks.all()) {
            assertTrue(Drinks.multisetContains(d.ingredients(), d.ingredients()));
            assertEquals(d, drinks.findExact(d.ingredients()), "рецепт не находится: " + d.id());
            assertTrue(drinks.canStillMatch(List.of(d.ingredients().get(0))));
            // Любая перестановка ингредиентов тоже должна подходить.
            List<String> reversed = new ArrayList<>(d.ingredients());
            java.util.Collections.reverse(reversed);
            assertEquals(d, drinks.findExact(reversed));
        }
    }

    @Test
    void partialAndInvalidIngredientsAreRejected() {
        assertTrue(Drinks.multisetContains(List.of("malt", "hops", "wheat", "apple"), List.of("malt", "hops")));
        assertFalse(Drinks.multisetContains(List.of("malt", "malt"), List.of("malt", "hops")));
        assertFalse(Drinks.multisetContains(List.of("malt"), List.of("malt", "malt")));
        assertNull(drinks.findExact(List.of("malt", "hops")));
        assertTrue(drinks.canStillMatch(List.of("malt", "hops", "wheat")));
        assertFalse(drinks.canStillMatch(List.of("malt", "hops", "wheat", "apple", "apple")));
    }

    @Test
    void hotDrinksRequireFinishedBaseDrink() {
        Drink glintwein = drinks.get("glintwein");
        assertNotNull(glintwein);
        assertTrue(glintwein.ingredients().contains("drink_wine_red"));
        assertTrue(drinks.get("wine_red").ageYears() > 0);
    }

    @Test
    void spiritsAreDistilledAndMostHaveAging() {
        int distilled = 0;
        int agedSpirits = 0;
        for (Drink d : drinks.byCategory(Category.SPIRIT)) {
            assertTrue(d.distill(), "крепкое нужно перегонять: " + d.id());
            distilled++;
            if (d.ageYears() > 0) agedSpirits++;
        }
        assertEquals(9, distilled);
        assertTrue(agedSpirits >= 5);
    }

    @Test
    void recipesHaveIndividualBoilMinutesAndAgingYears() {
        Set<Integer> boilTimes = new HashSet<>();
        for (Drink d : drinks.all()) {
            assertTrue(d.boilMinutes() >= 2 && d.boilMinutes() <= 20, "варка в минутах: " + d.id());
            assertEquals(d.boilMinutes() * 60, d.boilSeconds());
            boilTimes.add(d.boilMinutes());
        }
        assertTrue(boilTimes.size() >= 6, "время варки должно различаться: " + boilTimes);
        assertEquals(8, drinks.get("lager").boilMinutes());
        assertEquals(20, drinks.get("wine_red").ageYears());
        assertEquals(0, drinks.get("kvass").ageYears());
        assertEquals(0, drinks.get("vodka").ageYears());
        assertEquals(20 * 1200, drinks.get("wine_red").ageSeconds(1200));
    }

    @Test
    void timingAccuracyMapsToQuality() {
        Drink lager = drinks.get("lager");
        assertEquals(Quality.EXCELLENT, CauldronManager.boilQuality(lager.boilSeconds(), lager));
        double tol = CauldronManager.boilToleranceSeconds(lager);
        assertEquals(Quality.NORMAL, CauldronManager.boilQuality(lager.boilSeconds() + tol / 2, lager));
        assertEquals(Quality.POOR, CauldronManager.boilQuality(lager.boilSeconds() + tol, lager));

        int yearSeconds = 1200;
        Drink wine = drinks.get("wine_red");
        double required = wine.ageSeconds(yearSeconds);
        assertEquals(Quality.EXCELLENT, BarrelManager.agingAccuracy(required, required, wine.ageYears(), yearSeconds));
        double ageTol = BarrelManager.agingToleranceSeconds(wine.ageYears(), yearSeconds);
        assertEquals(Quality.POOR, BarrelManager.agingAccuracy(required + ageTol, required, wine.ageYears(), yearSeconds));
        assertEquals(wine.ageYears() / 4 * (double) yearSeconds, ageTol);

        assertEquals(Quality.NORMAL, Quality.combine(Quality.POOR, Quality.EXCELLENT));
        assertEquals(Quality.EXCELLENT, Quality.combine(Quality.EXCELLENT, Quality.EXCELLENT));
        assertEquals("6 ч 40 мин", Text.time(24000));
        assertEquals("4 мин", Text.time(240));
    }
}
