package ru.khmel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.Test;

class GuideBookTest {
    private static final Key GUIDE_FONT = Key.key("khmel", "guide");
    /** Страниц справки: книга, бочка, слои, люк, котёл, климат, качество, сырьё, фермерство, курение, сигареты, веники, кальян, вкусы, опьянение, команды. */
    private static final int INFO_PAGES = 17;
    private final Drinks drinks = new Drinks();

    @Test
    void guideHasMenuInfoSectionsAndEveryDrinkWithinPageLimit() {
        List<Component> pages = GuideBook.pages(drinks, 20);
        assertEquals(1 + INFO_PAGES + Category.values().length + drinks.all().size(), pages.size());
        assertTrue(pages.size() <= 100, "в книге слишком много страниц");
        List<String> tooLong = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            String plain = Text.plain(pages.get(i));
            assertFalse(plain.isBlank(), "пустая страница " + (i + 1));
            if (plain.length() > 250) tooLong.add("стр." + (i + 1) + " = " + plain.length());
            assertFalse(plain.contains("null"), "в книге null: " + plain);
            int explicitLines = plain.split("\n", -1).length;
            if (explicitLines > 14) tooLong.add("стр." + (i + 1) + " строк=" + explicitLines);
        }
        assertTrue(tooLong.isEmpty(), "страницы длиннее 250 символов: " + tooLong);
        List<String> plainPages = GuideBook.plainPages(drinks, 20);
        for (Drink d : drinks.all()) {
            assertTrue(plainPages.stream().anyMatch(p -> p.contains(d.name())),
                    "в книге нет напитка: " + d.name());
        }
    }

    @Test
    void drinkPageListsAllStages() {
        List<String> pages = GuideBook.plainPages(drinks, 20);
        String cognac = pages.stream().filter(p -> p.contains("Коньяк") && p.contains("Брожение")).findFirst().orElseThrow();
        assertTrue(cognac.contains("Котёл"));
        assertTrue(cognac.contains("Варка: 6 мин"));
        assertTrue(cognac.contains("Брожение"));
        assertTrue(cognac.contains("Перегонка"));
        assertTrue(cognac.contains("Выдержка: 20 лет"));
        String glintwein = pages.stream().filter(p -> p.contains("Глинтвейн") && p.contains("Без брожения, сразу.")).findFirst().orElseThrow();
        assertTrue(glintwein.contains("Без брожения, сразу."));
        assertTrue(glintwein.contains("Варка: 2 мин"));
        String smoking = pages.stream().filter(p -> p.contains("Курение")).findFirst().orElseThrow();
        assertTrue(smoking.contains("Табак"), "нет табака на странице курения:\n" + smoking);
        assertTrue(smoking.contains("крошк"), "нет крошки на странице курения:\n" + smoking);
        String rolled = pages.stream().filter(p -> p.contains("Сигареты")).findFirst().orElseThrow();
        assertTrue(rolled.contains("Сигара"), "нет сигары на странице сигарет:\n" + rolled);
        assertTrue(rolled.contains("Косяк"), "нет косяка на странице сигарет:\n" + rolled);
        String brooms = pages.stream().filter(p -> p.contains("Веники")).findFirst().orElseThrow();
        for (String kind : List.of("Берёзовый", "Дубовый", "Хвойный", "нить", "диагонали")) {
            assertTrue(brooms.contains(kind), "нет веника/крафта " + kind + ":\n" + brooms);
        }
        assertTrue(brooms.contains("лист, лист,") && brooms.contains("нить"), "крафт веника не по диагонали:\n" + brooms);
        String farm = pages.stream().filter(p -> p.contains("Фермерство")).findFirst().orElseThrow();
        for (String kind : List.of("хмель", "виноград", "табак", "конопля", "мята", "полынь", "можжевельник", "грядку")) {
            assertTrue(farm.contains(kind), "нет фермерства " + kind + ":\n" + farm);
        }
        String hookah = pages.stream().filter(p -> p.contains("Кальян") && p.contains("Мундштук")).findFirst().orElseThrow();
        assertTrue(hookah.contains("стекло"), "нет рецепта мундштука:\n" + hookah);
        assertTrue(hookah.contains("ПКМ"), "нет установки кальяна:\n" + hookah);
        String flavors = pages.stream().filter(p -> p.contains("Вкусы кальяна")).findFirst().orElseThrow();
        for (String flavor : List.of("яблоко", "шоколад", "светящ", "можжев", "24 затяжки")) {
            assertTrue(flavors.contains(flavor), "нет вкуса " + flavor + ":\n" + flavors);
        }
        String drunk = pages.stream().filter(p -> p.contains("Опьянение")).findFirst().orElseThrow();
        assertTrue(drunk.contains("90%"), "нет порога опьянения:\n" + drunk);
        assertTrue(drunk.contains("рвота"), "нет рвоты:\n" + drunk);

        String quality = pages.stream().filter(p -> p.contains("Качество")).findFirst().orElseThrow();
        assertTrue(quality.contains("1 год выдержки ="));
        assertTrue(quality.contains("20 мин."));
    }

    @Test
    void menuSectionsAndRecipesAreClickable() {
        List<Component> pages = GuideBook.pages(drinks, 20);
        List<Integer> menuTargets = clickPages(pages.get(0));
        assertTrue(menuTargets.contains(2), "в меню нет ссылки на справку: " + menuTargets);
        // 1 меню + справка + раздел пива (1 + 8 рецептов) => следующий раздел на INFO_PAGES + 12.
        int beerSection = 2 + INFO_PAGES;
        assertTrue(menuTargets.contains(beerSection), "в меню нет ссылки на пиво: " + menuTargets);
        assertTrue(menuTargets.contains(beerSection + 9), "в меню нет ссылки на сидр: " + menuTargets);
        assertEquals(8, menuTargets.size(), "в меню должно быть 7 разделов и справка: " + menuTargets);

        List<Integer> beerTargets = clickPages(pages.get(beerSection - 1));
        assertEquals(9, beerTargets.size(), "в разделе пива должны быть меню и 8 рецептов: " + beerTargets);
        assertTrue(beerTargets.contains(1));
        assertTrue(beerTargets.contains(beerSection + 1), "ссылка на первый рецепт пива: " + beerTargets);

        List<Integer> lagerTargets = clickPages(pages.get(beerSection));
        assertEquals(List.of(1), lagerTargets, "на странице рецепта должна быть ссылка в меню");
        assertEquals(List.of(1), clickPages(pages.get(1)), "орнамент справки ведёт в меню");
    }

    @Test
    void pagesUseCustomGuideFontGlyphs() {
        List<Component> pages = GuideBook.pages(drinks, 20);
        assertTrue(hasFont(pages.get(0), GUIDE_FONT), "на обложке нет картинки-заголовка");
        assertTrue(Text.plain(pages.get(0)).indexOf('\uE000') >= 0);
        assertTrue(hasFont(pages.get(2 + INFO_PAGES - 1), GUIDE_FONT), "в разделе пива нет картинки");
        assertTrue(hasFont(pages.get(1), GUIDE_FONT), "в справке нет орнамента");
        assertTrue(hasWhiteGlyph(pages.get(0)), "глифы должны быть белыми, иначе книга красит их в чёрный");
    }

    @Test
    void barrelLayersPageShowsEveryLayerOnTheDiagram() {
        String page = GuideBook.plainPages(drinks, 20).get(3);
        assertTrue(page.contains("Слои бочки"));
        for (String part : List.of("1 дно", "2 стены", "3 стены", "4 крыша",
                "ДДД", "БДБ", "Д·Д", "ДБД", "Д/Б — доски/брёвна", "· — пусто", "люк Я", "в любой стене, крыша цела")) {
            assertTrue(page.contains(part), "на странице слоёв нет: " + part + "\n" + page);
        }
    }

    @Test
    void recognizesGuideBookModelAndOldTitle() {
        assertTrue(GuideBook.matchesGuide("khmel", "guide_book", null));
        assertTrue(GuideBook.matchesGuide(null, "guide_book", "Книга хмелевара"));
        assertTrue(GuideBook.matchesGuide("minecraft", "written_book", "Книга хмелевара"));
        assertFalse(GuideBook.matchesGuide("minecraft", "written_book", "Другая книга"));
        assertFalse(GuideBook.matchesGuide("khmel", "guide_book_old", "Книга хмелевара"));
    }

    @Test
    void pageTextUsesDarkInkReadableOnParchment() {
        Component sample = Text.c("&#8A4300x");
        assertEquals("x", Text.plain(sample), "hex-цвет не должен попадать в текст");
        assertEquals(net.kyori.adventure.text.format.TextColor.color(0x8A4300), sample.style().color());
        List<String> light = new ArrayList<>();
        List<Component> pages = GuideBook.pages(drinks, 20);
        for (int i = 0; i < pages.size(); i++) collectLightText(pages.get(i), i + 1, light);
        assertTrue(light.isEmpty(), "светлый текст на пергаменте: " + light);
    }

    private static void collectLightText(Component component, int page, List<String> light) {
        if (GUIDE_FONT.equals(component.style().font())) return;
        if (component.style().color() instanceof net.kyori.adventure.text.format.TextColor color
                && contrast(color.value(), 0xFDF8EA) < 4.5) {
            light.add("стр." + page + " " + String.format("#%06X", color.value()));
        }
        for (Component child : component.children()) collectLightText(child, page, light);
    }

    private static double contrast(int rgb, int background) {
        double a = luminance(rgb);
        double b = luminance(background);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int rgb) {
        double[] c = {((rgb >> 16) & 0xFF) / 255.0, ((rgb >> 8) & 0xFF) / 255.0, (rgb & 0xFF) / 255.0};
        for (int i = 0; i < 3; i++) {
            c[i] = c[i] <= 0.03928 ? c[i] / 12.92 : Math.pow((c[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    private static List<Integer> clickPages(Component page) {
        List<Integer> out = new ArrayList<>();
        collectClicks(page, out);
        return out;
    }

    private static void collectClicks(Component component, List<Integer> out) {
        ClickEvent<?> click = component.clickEvent();
        if (click != null && ClickEvent.Action.CHANGE_PAGE.equals(click.action())
                && click.payload() instanceof ClickEvent.Payload.Int i) {
            out.add(i.integer());
        }
        for (Component child : component.children()) {
            collectClicks(child, out);
        }
    }

    private static boolean hasWhiteGlyph(Component component) {
        if (GUIDE_FONT.equals(component.style().font())
                && net.kyori.adventure.text.format.NamedTextColor.WHITE.equals(component.style().color())) {
            return true;
        }
        for (Component child : component.children()) {
            if (hasWhiteGlyph(child)) return true;
        }
        return false;
    }

    private static boolean hasFont(Component component, Key font) {
        if (font.equals(component.style().font())) return true;
        for (Component child : component.children()) {
            if (hasFont(child, font)) return true;
        }
        return false;
    }
}
