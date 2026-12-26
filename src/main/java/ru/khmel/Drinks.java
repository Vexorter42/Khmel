package ru.khmel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Drinks {
    private final Map<String, Drink> byId = new LinkedHashMap<>();

    public Drinks() {
        // Пиво: варка boilMinutes, брожение fermentSeconds, выдержка ageYears
        add("lager", "Светлый лагер", Category.BEER, 0xE8B84B, 4.5, 8, 600, 3, false, null, 0,
                "Прохладный подвал 6–16 °C", "malt", "hops", "wheat");
        add("weissbier", "Пшеничное пиво", Category.BEER, 0xF0D27A, 5.0, 8, 600, 2, false, null, 0,
                "Много пшеницы и мягкая вода", "wheat", "wheat", "hops");
        add("ipa", "ИПА", Category.BEER, 0xD98A2B, 6.5, 10, 720, 4, false, null, 0,
                "Хмельной характер, не жалейте хмеля", "malt", "hops", "hops", "sugar");
        add("porter", "Портер", Category.BEER, 0x4A2A1A, 5.5, 8, 720, 4, false, null, 0,
                "Тёмный солод даёт цвет и горечь", "dark_malt", "malt", "hops");
        add("stout", "Стаут", Category.BEER, 0x1F1410, 6.0, 8, 900, 6, false, "absorption", 20,
                "Плотный, почти чёрный, с пеной", "dark_malt", "dark_malt", "hops");
        add("medovukha", "Медовуха", Category.BEER, 0xE0A030, 4.0, 3, 480, 4, false, null, 0,
                "Питьё из мёда, почти без горечи", "honey_bottle", "honey_bottle", "hops");
        add("kvass", "Квас", Category.BEER, 0x8B5A2B, 1.5, 3, 360, 0, false, null, 0,
                "Слабоалкогольный, можно пить сразу", "malt", "dark_malt", "sugar");
        add("barleywine", "Ячменное вино", Category.BEER, 0x7B3F00, 9.0, 12, 1080, 12, false, null, 0,
                "Крепкое пиво для долгой выдержки", "malt", "malt", "malt", "hops");

        // Сидр
        add("cider_apple", "Яблочный сидр", Category.CIDER, 0xE0A020, 5.0, 7, 600, 3, false, null, 0,
                "Классика из спелых яблок", "apple", "apple", "sugar");
        add("cider_berry", "Ягодный сидр", Category.CIDER, 0xB03050, 5.0, 7, 600, 3, false, null, 0,
                "Румяный и кисло-сладкий", "sweet_berries", "sweet_berries", "sugar");
        add("cider_honey", "Медовый сидр", Category.CIDER, 0xE6B422, 6.0, 7, 600, 4, false, null, 0,
                "Яблоки и мёд — мягкий вкус", "apple", "honey_bottle", "sugar");
        add("cider_glow", "Светящийся сидр", Category.CIDER, 0x9BE36B, 5.5, 7, 600, 3, false, "night_vision", 20,
                "Светящиеся ягоды светятся в бутылке", "glow_berries", "glow_berries", "apple");

        // Вино
        add("wine_red", "Виноградное вино", Category.WINE, 0x7B1E2B, 12.5, 5, 720, 20, false, null, 0,
                "Красное вино из отборного винограда", "grapes", "grapes", "grapes");
        add("wine_berry", "Ягодное вино", Category.WINE, 0xA02040, 11.5, 5, 720, 12, false, null, 0,
                "Ягодный букет и рубиновый цвет", "sweet_berries", "sweet_berries", "grapes");
        add("wine_honey", "Медовое вино", Category.WINE, 0xD9A441, 12.0, 5, 720, 16, false, null, 0,
                "Золотистое, с медовой сладостью", "honey_bottle", "honey_bottle", "grapes");
        add("wine_dandelion", "Одуванчиковое вино", Category.WINE, 0xE8C547, 11.0, 5, 600, 10, false, null, 0,
                "Солнечное вино из одуванчиков", "dandelion", "dandelion", "dandelion", "sugar");
        add("wine_pumpkin", "Тыквенное вино", Category.WINE, 0xD9822B, 11.5, 5, 720, 10, false, null, 0,
                "Осенний напиток с тыквой и мёдом", "pumpkin", "honey_bottle", "sugar");

        // Крепкое (брожение -> перегонка -> выдержка)
        add("vodka", "Водка", Category.SPIRIT, 0xE8F0F5, 40.0, 15, 480, 0, true, null, 0,
                "После перегонки готова сразу", "potato", "potato", "wheat");
        add("moonshine", "Самогон", Category.SPIRIT, 0xF0E8C8, 45.0, 8, 480, 0, true, null, 0,
                "Сахарная брага и двойная перегонка", "sugar", "sugar", "sugar", "wheat");
        add("whisky", "Виски", Category.SPIRIT, 0xB5651D, 43.0, 10, 600, 18, true, null, 0,
                "Солодовый дистиллят, дубовая выдержка", "malt", "malt", "malt");
        add("cognac", "Коньяк", Category.SPIRIT, 0x8B4513, 40.0, 6, 720, 20, true, null, 0,
                "Виноградный спирт и долгая выдержка", "grapes", "grapes", "grapes", "grapes");
        add("rum", "Ром", Category.SPIRIT, 0x5C2E0E, 40.0, 6, 600, 14, true, null, 0,
                "Из сахарного тростника, с выдержкой", "sugar_cane", "sugar_cane", "sugar_cane");
        add("gin", "Джин", Category.SPIRIT, 0xDDE8E0, 40.0, 6, 480, 0, true, null, 0,
                "Зерновой спирт и можжевельник", "wheat", "wheat", "juniper", "juniper");
        add("brandy", "Бренди", Category.SPIRIT, 0x9C5A2A, 40.0, 10, 600, 6, true, null, 0,
                "Фруктовый дистиллят, мягкая выдержка", "apple", "apple", "sweet_berries", "sweet_berries");
        add("absinthe", "Абсент", Category.SPIRIT, 0x7FBF3F, 68.0, 3, 600, 2, true, "night_vision", 30,
                "Полынь и зелёный цвет, крепкий", "wormwood", "wormwood", "mint", "grapes");
        add("tequila", "Текила", Category.SPIRIT, 0xD9C25A, 38.0, 8, 600, 2, true, null, 0,
                "Кактус, сок и перегонка", "cactus", "cactus", "cactus", "cactus");

        // Ликёры и настойки
        add("liqueur_berry", "Ягодный ликёр", Category.LIQUEUR, 0xC2185B, 20.0, 4, 480, 3, true, null, 0,
                "Сладкий ликёр из лесных ягод", "sweet_berries", "sweet_berries", "sweet_berries", "sugar");
        add("liqueur_mint", "Мятный ликёр", Category.LIQUEUR, 0x6FBF9A, 18.0, 4, 480, 2, true, null, 0,
                "Свежий, ледяной вкус мяты", "mint", "mint", "mint", "sugar");
        add("liqueur_choco", "Шоколадный ликёр", Category.LIQUEUR, 0x5A2E1E, 20.0, 5, 480, 3, true, null, 0,
                "Какао, сахар и капля спирта", "cocoa_beans", "cocoa_beans", "cocoa_beans", "sugar");
        add("liqueur_honey", "Медовый ликёр", Category.LIQUEUR, 0xD9A020, 22.0, 4, 480, 4, true, null, 0,
                "Мёд, одуванчик и мягкая сладость", "honey_bottle", "honey_bottle", "sugar", "dandelion");
        add("herbal", "Травяная настойка", Category.LIQUEUR, 0x6B8E23, 35.0, 5, 600, 4, true, null, 0,
                "Полынь, мята и можжевельник", "wormwood", "mint", "juniper", "sugar");

        // Безалкогольные: только котёл, готово сразу; отрезвляют
        add("mors", "Морс", Category.SOFT, 0x9A1B3A, 0.0, 3, 0, 0, false, null, 0,
                "Ягоды, свет и сахар", "sweet_berries", "glow_berries", "sugar");
        add("sbiten", "Сбитень", Category.SOFT, 0xB5651D, 0.0, 4, 0, 0, false, null, 0,
                "Мёд, сахар и мята", "honey_bottle", "sugar", "mint");
        add("kompot", "Компот", Category.SOFT, 0xD98A2B, 0.0, 4, 0, 0, false, null, 0,
                "Яблоки, ягоды и сахар", "apple", "sweet_berries", "sugar");

        // Горячие напитки (только котёл, без брожения)
        addHot("glintwein", "Глинтвейн", 0xB22222, 10.0, 2,
                "Согревает в холодную погоду", "drink_wine_red", "apple", "sweet_berries", "sugar");
        addHot("punch", "Пунш", 0xE07030, 15.0, 2,
                "Ром, фрукты и мёд", "drink_rum", "apple", "sweet_berries", "honey_bottle");
        addHot("grog", "Грог", 0xC26A2A, 20.0, 2,
                "Ром, мёд и яблоко в кипятке", "drink_rum", "honey_bottle", "apple");
    }

    private void add(String id, String name, Category category, int color, double abv,
                     int boilMinutes, int fermentSeconds, int ageYears, boolean distill,
                     String extra, int extraSeconds, String tip, String... ingredients) {
        put(new Drink(id, name, category, color, abv, List.of(ingredients),
                fermentSeconds, ageYears, boilMinutes, distill, extra, extraSeconds, tip));
    }

    private void addHot(String id, String name, int color, double abv, int boilMinutes,
                        String tip, String... ingredients) {
        put(new Drink(id, name, Category.HOT, color, abv, List.of(ingredients),
                0, 0, boilMinutes, false, null, 0, tip));
    }

    private void put(Drink drink) {
        if (byId.put(drink.id(), drink) != null) {
            throw new IllegalStateException("Дубликат напитка: " + drink.id());
        }
    }

    public Drink get(String id) {
        return id == null ? null : byId.get(id);
    }

    public Collection<Drink> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public List<Drink> byCategory(Category category) {
        List<Drink> result = new ArrayList<>();
        for (Drink d : byId.values()) {
            if (d.category() == category) result.add(d);
        }
        return result;
    }

    /** Напиток, чей набор ингредиентов совпадает с добавленным в котёл. */
    public Drink findExact(List<String> added) {
        for (Drink d : byId.values()) {
            if (multisetEquals(d.ingredients(), added)) return d;
        }
        return null;
    }

    /** Есть ли напиток, для которого добавленные ингредиенты — корректное начало рецепта. */
    public boolean canStillMatch(List<String> added) {
        for (Drink d : byId.values()) {
            if (multisetContains(d.ingredients(), added)) return true;
        }
        return false;
    }

    public static boolean multisetEquals(List<String> a, List<String> b) {
        return a.size() == b.size() && multisetContains(a, b);
    }

    /** true, если в списке available каждый элемент required встречается не реже, чем в required. */
    public static boolean multisetContains(List<String> available, List<String> required) {
        Map<String, Integer> counts = new HashMap<>();
        for (String a : available) counts.merge(a, 1, Integer::sum);
        for (String r : required) {
            int left = counts.getOrDefault(r, 0);
            if (left == 0) return false;
            counts.put(r, left - 1);
        }
        return true;
    }
}
