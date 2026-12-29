package ru.khmel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

/**
 * Книга хмелевара: генерируется из реестра напитков, поэтому всегда совпадает с рецептами.
 * Внутри — картинки из шрифта khmel:guide и кликабельное содержание по категориям.
 */
public final class GuideBook {
    public static final String TITLE = "&6Книга хмелевара";
    public static final String AUTHOR = "&eХмель";

    private static final Key GUIDE_FONT = Key.key(Items.NAMESPACE, "guide");
    private static final char GLYPH_COVER = '\uE000';
    private static final char GLYPH_BEER = '\uE001';
    private static final char GLYPH_CIDER = '\uE002';
    private static final char GLYPH_WINE = '\uE003';
    private static final char GLYPH_SPIRIT = '\uE004';
    private static final char GLYPH_LIQUEUR = '\uE005';
    private static final char GLYPH_HOT = '\uE006';
    private static final char GLYPH_BOOK = '\uE007';
    private static final char GLYPH_BARREL = '\uE008';
    private static final char GLYPH_TAP = '\uE009';
    private static final char GLYPH_CAULDRON = '\uE00A';
    private static final char GLYPH_CLIMATE = '\uE00B';
    private static final char GLYPH_QUALITY = '\uE00C';
    private static final char GLYPH_HOPS = '\uE00D';
    private static final char GLYPH_TOBACCO = '\uE00E';
    private static final char GLYPH_SCROLL = '\uE00F';
    private static final char GLYPH_ORNAMENT = '\uE010';

    private static final List<Category> SECTIONS = List.of(
            Category.BEER, Category.CIDER, Category.WINE, Category.SPIRIT, Category.LIQUEUR, Category.SOFT, Category.HOT);
    private static final Set<String> NON_BOLD_TITLES = Set.of("wine_dandelion", "herbal");
    private static final int INFO_PAGES = 16;

    private record InfoPage(char icon, String title, List<String> lines) {
    }

    private GuideBook() {
    }

    public static ItemStack create(Drinks drinks, int agingYearMinutes) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        meta.title(Text.c(TITLE));
        meta.author(Text.c(AUTHOR));
        meta.setItemModel(new NamespacedKey(Items.NAMESPACE, "guide_book"));
        meta.pages(pages(drinks, agingYearMinutes));
        book.setItemMeta(meta);
        return book;
    }

    /** Старая или новая книга хмелевара (узнаём по модели или заголовку). */
    public static boolean isGuideBook(ItemStack stack) {
        if (stack == null || !(stack.getItemMeta() instanceof BookMeta meta)) return false;
        NamespacedKey model = meta.getItemModel();
        String title = meta.hasTitle() ? PlainTextComponentSerializer.plainText().serialize(meta.title()) : null;
        return matchesGuide(model == null ? null : model.getNamespace(), model == null ? null : model.getKey(), title);
    }

    static boolean matchesGuide(String modelNamespace, String modelKey, String title) {
        if (Items.NAMESPACE.equals(modelNamespace) && "guide_book".equals(modelKey)) return true;
        return "Книга хмелевара".equals(title) && (modelNamespace == null || "minecraft".equals(modelNamespace));
    }

    /** Готовые страницы книги: первая — меню, затем справка, разделы и рецепты. */
    public static List<Component> pages(Drinks drinks, int agingYearMinutes) {
        int menuPage = 1;
        int infoStart = 2;
        List<InfoPage> info = infoPages(agingYearMinutes);

        Map<Category, Integer> sectionPage = new LinkedHashMap<>();
        Map<String, Integer> drinkPage = new LinkedHashMap<>();
        int nextPage = infoStart + info.size();
        for (Category c : SECTIONS) {
            sectionPage.put(c, nextPage++);
            for (Drink d : drinks.byCategory(c)) {
                drinkPage.put(d.id(), nextPage++);
            }
        }

        List<Component> pages = new ArrayList<>();
        pages.add(menuPage(drinks, sectionPage, infoStart));
        for (InfoPage p : info) {
            pages.add(infoPage(p, menuPage));
        }
        for (Category c : SECTIONS) {
            pages.add(sectionPage(drinks, c, drinkPage, menuPage));
            for (Drink d : drinks.byCategory(c)) {
                pages.add(drinkPage(drinks, d, menuPage));
            }
        }
        return pages;
    }

    /** Только текст страниц (без оформления) — для проверок. */
    public static List<String> plainPages(Drinks drinks, int agingYearMinutes) {
        return pages(drinks, agingYearMinutes).stream().map(Text::plain).toList();
    }

    // ------------------------------------------------------------------ оформление

    private static Component glyph(char ch) {
        // Текст книги по умолчанию чёрный, а bitmap-глифы красятся цветом текста — белый сохраняет цвета картинок.
        return Component.text(String.valueOf(ch)).font(GUIDE_FONT).color(NamedTextColor.WHITE);
    }

    /** Светлые цвета на пергаменте сливаются — переводим их в тёмные чернила. */
    private static Component ink(String legacy) {
        return Text.c(printColors(legacy));
    }

    static String printColors(String legacy) {
        return legacy
                .replace("&f", "&#2B1A12")
                .replace("&7", "&#4D3A2C")
                .replace("&8", "&#6B5140")
                .replace("&2", "&#14512A")
                .replace("&3", "&#0B4A52")
                .replace("&e", "&#7A5200")
                .replace("&6", "&#8A4300")
                .replace("&9", "&#1F4E8C")
                .replace("&b", "&#0E5A63")
                .replace("&a", "&#1E6B34")
                .replace("&c", "&#8E1B1B")
                .replace("&d", "&#7A2A7A");
    }

    private static Component link(String legacy, int page, String hover) {
        return ink(legacy)
                .decoration(TextDecoration.BOLD, false)
                .decorate(TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.changePage(page))
                .hoverEvent(HoverEvent.showText(Text.c(hover)));
    }

    private static Component menuLink(int menuPage) {
        return link("&e[меню]", menuPage, "&7Вернуться в меню");
    }

    private static Component joinLines(List<Component> lines) {
        Component page = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) page = page.append(Component.newline());
            page = page.append(lines.get(i));
        }
        return page;
    }

    private static char sectionGlyph(Category c) {
        return switch (c) {
            case BEER -> GLYPH_BEER;
            case CIDER -> GLYPH_CIDER;
            case WINE -> GLYPH_WINE;
            case SPIRIT -> GLYPH_SPIRIT;
            case LIQUEUR -> GLYPH_LIQUEUR;
            case SOFT -> GLYPH_HOPS;
            case HOT -> GLYPH_HOT;
        };
    }

    private static String sectionMotto(Category c) {
        return switch (c) {
            case BEER -> "&7Солод, хмель, холод";
            case CIDER -> "&7Яблоки, ягоды, мёд";
            case WINE -> "&7Виноград и выдержка";
            case SPIRIT -> "&7Перегонка и бочка";
            case LIQUEUR -> "&7Сладкие настойки";
            case SOFT -> "&7Без алкоголя и для трезвости";
            case HOT -> "&7Согревают в стужу";
        };
    }

    private static String range(double min, double max) {
        return fmt(min) + "–" + fmt(max);
    }

    // ------------------------------------------------------------------ страницы

    private static Component menuPage(Drinks drinks, Map<Category, Integer> sectionPage, int infoStart) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());
        lines.add(Component.empty());
        lines.add(Component.empty());
        lines.add(glyph(GLYPH_COVER));
        lines.add(ink("&6&lКнига хмелевара"));
        lines.add(ink("&7Выберите раздел:"));
        for (Category c : SECTIONS) {
            int count = drinks.byCategory(c).size();
            lines.add(link("&e» " + c.color() + "&l" + c.display() + " &8(" + count + ")",
                    sectionPage.get(c), "&7Открыть раздел: " + c.color() + c.display()));
        }
        lines.add(link("&e» &6&lСправка", infoStart, "&7Правила: котёл, бочка, климат"));
        return joinLines(lines);
    }

    private static Component sectionPage(Drinks drinks, Category c, Map<String, Integer> drinkPage, int menuPage) {
        List<Component> lines = new ArrayList<>();
        List<Drink> list = drinks.byCategory(c);
        lines.add(glyph(sectionGlyph(c)));
        lines.add(ink(c.color() + "&l" + c.display() + " &8(" + list.size() + ") ").append(menuLink(menuPage)));
        if (list.size() <= 8) lines.add(glyph(GLYPH_ORNAMENT));
        lines.add(ink(sectionMotto(c)));
        if (c == Category.HOT || c == Category.SOFT) {
            lines.add(ink("&7Котёл, без брожения."));
            lines.add(ink("&7Готово после варки."));
        } else {
            lines.add(ink("&eИдеал: &f" + range(c.tempMin(), c.tempMax()) + " °C"));
            lines.add(ink("&bВлажность: &f" + range(c.humMin(), c.humMax()) + "%"));
        }
        for (Drink d : list) {
            lines.add(link("&e• &f" + d.name(), drinkPage.get(d.id()),
                    "&7Открыть рецепт: " + c.color() + d.name()));
        }
        return joinLines(lines);
    }

    private static Component drinkPage(Drinks drinks, Drink d, int menuPage) {
        List<Component> lines = new ArrayList<>();
        Category c = d.category();
        lines.add(glyph(sectionGlyph(c)));
        boolean bold = !NON_BOLD_TITLES.contains(d.id());
        lines.add(ink(c.color() + (bold ? "&l" : "") + d.name()));
        String abv = d.abv() > 0 ? " &8• &f" + d.abvText() : "";
        lines.add(ink("&7" + c.display() + abv + " ").append(menuLink(menuPage)));
        lines.add(ink("&eКотёл:"));
        for (String line : ingredientLines(drinks, d)) {
            lines.add(ink(line));
        }
        lines.add(ink("&eВарка: &f" + d.boilMinutes() + " мин"));
        if (d.isHot()) {
            lines.add(ink("&7Без брожения, сразу."));
        } else {
            lines.add(ink("&eБрожение: &f" + Text.time(d.fermentSeconds())));
            if (d.distill()) {
                lines.add(ink("&eПерегонка: &fв котле"));
            }
            if (d.ageYears() > 0) {
                lines.add(ink("&eВыдержка: &f" + d.ageYears() + " лет"));
            } else {
                lines.add(ink("&eВыдержка: &fне нужна"));
            }
        }
        lines.add(ink("&8" + d.tip()));
        if (lines.size() <= 12) {
            lines.add(glyph(GLYPH_ORNAMENT));
        }
        return joinLines(lines);
    }

    private static Component infoPage(InfoPage info, int menuPage) {
        List<Component> lines = new ArrayList<>();
        lines.add(glyph(info.icon()));
        lines.add(ink("&6&l" + info.title() + " ").append(menuLink(menuPage)));
        for (String line : info.lines()) {
            lines.add(ink(line));
        }
        if (info.lines().size() <= 11) {
            lines.add(glyph(GLYPH_ORNAMENT));
        }
        return joinLines(lines);
    }

    private static List<InfoPage> infoPages(int agingYearMinutes) {
        List<InfoPage> pages = new ArrayList<>();
        pages.add(new InfoPage(GLYPH_BOOK, "О книге", List.of(
                "&7Здесь все напитки",
                "&7и правила варки.",
                "&eКак читать рецепт:",
                "&7• Котёл — варка",
                "&7• Бочка — брожение",
                "&7• Котёл с брагой —",
                "&7  перегонка",
                "&7• Бочка — выдержка",
                "&7Готовое пьют ПКМ.",
                "&8Ссылки нажимаются.")));
        pages.add(new InfoPage(GLYPH_BARREL, "Бочка 3×3×4", List.of(
                "&7Дно 3×3 — доски.",
                "&7Стены: 3 яруса.",
                "&7Углы и стороны —",
                "&7доски или брёвна,",
                "&7можно вперемешку —",
                "&7так фактурнее.",
                "&eЛюк (бочка) — по",
                "&7центру любой стены",
                "&7(нижний или средний",
                "&7ярус). Крыша закрыта,",
                "&7внутри пусто.")));
        pages.add(new InfoPage(GLYPH_BARREL, "Слои бочки", List.of(
                "&7Слои снизу вверх:",
                "&e1 дно     &e2 стены",
                "&fДДД       &fБДБ",
                "&fДДД       &fД·Д",
                "&fДДД       &fДБД",
                "&e3 стены  &e4 крыша",
                "&fБДБ       &fДДД",
                "&fД·Д       &fДДД",
                "&fДБД       &fДДД",
                "&7Д/Б — доски/брёвна;",
                "&7· — пусто; люк Я —",
                "&7в любой стене, крыша цела.")));
        pages.add(new InfoPage(GLYPH_TAP, "Люк бочки", List.of(
                "&eСусло&7: залить (ПКМ).",
                "&eДрожжи&7: старт (ПКМ).",
                "&eМолодое&7 — выдержка.",
                "&7Пустой рукой (ПКМ):",
                "&7статус и климат.",
                "&aСобрать готовое: ПКМ.",
                "&cЛюк с напитком",
                "&cне ломать: пропадёт.")));
        pages.add(new InfoPage(GLYPH_CAULDRON, "Котёл", List.of(
                "&7Котёл с водой, огонь.",
                "&eПКМ: сырьё по рецепту.",
                "&7До &f27 порций&7: лишние",
                "&7наборы — из инвентаря.",
                "&eПерегонка: брага ПКМ,",
                "&7до 27 порций.",
                "&7Варка — время на котёл,",
                "&7перегонка — на порцию.",
                "&6Точно в срок — лучше.",
                "&7Позже — хуже. Без огня",
                "&7процесс стоит.")));
        pages.add(new InfoPage(GLYPH_CLIMATE, "Климат", List.of(
                "&7Климат: биом, погода,",
                "&7высота, блоки вокруг.",
                "&bВода&7 — влажнее.",
                "&bЛёд&7 — холоднее.",
                "&cОгонь&7 — теплее.",
                "&7Подвал: климат мягче.",
                "&6Идеал для брожения:",
                "&6Пиво: &f" + range(Category.BEER.tempMin(), Category.BEER.tempMax()) + " °C, "
                        + range(Category.BEER.humMin(), Category.BEER.humMax()) + "%",
                "&eСидр, вино, ликёр:",
                "&f" + range(Category.CIDER.tempMin(), Category.CIDER.tempMax()) + " °C, "
                        + range(Category.CIDER.humMin(), Category.CIDER.humMax()) + "%",
                "&fКрепкое: " + range(Category.SPIRIT.tempMin(), Category.SPIRIT.tempMax()) + " °C",
                "&f" + range(Category.SPIRIT.humMin(), Category.SPIRIT.humMax()) + "% влажности")));
        pages.add(new InfoPage(GLYPH_QUALITY, "Качество", List.of(
                "&7Чем ближе к идеалу,",
                "&7тем быстрее процесс",
                "&7и выше сорт:",
                "&8Низкое → &fОбычное →",
                "&aХорошее → &6Отличное",
                "&7Сорт меняет эффект.",
                "&7Точность варки,",
                "&7срок выдержки важны.",
                "&71 год выдержки =",
                "&f" + agingYearMinutes + "&7 мин.",
                "&cЖарче на 8 °C дольше",
                "&cминуты — уксус.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Сырьё", List.of(
                "&aХмель&7 — лианы.",
                "&dВиноград&7 — ягоды.",
                "&6Табак&7 — папоротник,",
                "&7сушат в печи или",
                "&7коптильне.",
                "&aТрава: конопля, мята.",
                "&2Полынь&7 — сухой куст.",
                "&3Можжевельник&7 — ель.",
                "&eСолод&7 — из пшеницы;",
                "&6тёмный&7 — коптильня.",
                "&fДрожжи&7 — сахар и",
                "&7пшеница, 2 шт.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Фермерство", List.of(
                "&7Сажай сырьё на грядку:",
                "&aхмель, виноград, табак,",
                "&aконопля, мята, полынь,",
                "&3можжевельник&7 (земля,",
                "&7трава, подзол, мох).",
                "&7Свет от 8, влажная грядка",
                "&7ускоряет. Сбор ПКМ: 1–3",
                "&7шт. (1 чаще, 3 реже);",
                "&7сломать — плюс 1 на посадку.")));
        pages.add(new InfoPage(GLYPH_TOBACCO, "Курение", List.of(
                "&7Табак — папоротник.",
                "&7Сначала сушите его",
                "&7в печи, коптильне.",
                "&eКрошку точат камнем:",
                "&fсушёный лист →",
                "&fтабачная крошка.",
                "&7Крошка — в сигареты,",
                "&7косяки и кальян.",
                "&7Сырой лист на камне",
                "&8сначала сохнет.")));
        pages.add(new InfoPage(GLYPH_TOBACCO, "Сигареты", List.of(
                "&fСигарета:&7 бумага +",
                "&7крошка → 4 шт.",
                "&715 с, пауза 1 с.",
                "&6Сигара:&7 2 сух. листа",
                "&7→ 1 шт. Бодрость и",
                "&aрегенерация&7 30 с,",
                "&7пауза 3 с.",
                "&aКосяк:&7 сухая трава",
                "&7+ бумага → 2 шт.",
                "&aПокой&7 8 с, пауза 2 с.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Веники", List.of(
                "&aБерёзовый:&7 2 листа",
                "&7+ нить → скорость.",
                "&6Дубовый:&7 2 листа",
                "&7+ нить → поглощение.",
                "&2Хвойный:&7 2 листа",
                "&7+ нить → стойкость.",
                "&7Листья берёзы, дуба",
                "&7или ели. Крафт по",
                "&7диагонали: лист, лист,",
                "&7нить. Бьёт только",
                "&7игроков: пар, листья",
                "&7и бодрость.")));
        pages.add(new InfoPage(GLYPH_TOBACCO, "Кальян", List.of(
                "&6Пустой: 3 меди +",
                "&7бутылка.",
                "&eМундштук: стекло",
                "&7+ медь → 4 шт.",
                "&eЗаправка: пустой",
                "&7+ крошка + вкус.",
                "&7ПКМ по блоку —",
                "&7поставить в мир.",
                "&7С мундштуком ПКМ",
                "&7рядом (6 блоков).",
                "&7Крась; угли: ПКМ.",
                "&7Снять: Shift+ПКМ.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Вкусы кальяна", List.of(
                "&7Крошка + вкус:",
                "&6табак&7 — регенерация",
                "&bмята&7 — скорость",
                "&dягоды&7 — регенерация",
                "&6мёд&7 — поглощение",
                "&cяблоко&7 — сытость",
                "&6шоколад&7 — сила",
                "&aсветящ. ягоды&7: ночь",
                "&2можжев.&7 — стойкость",
                "&dвиноград&7 — скорость",
                "&aдыня&7 — сытость",
                "&724 затяжки на кальян.")));
        pages.add(new InfoPage(GLYPH_QUALITY, "Опьянение", List.of(
                "&7Напитки пьянят,",
                "&7шкала 0–100%.",
                "&e20%&7 — лёгкий хмель.",
                "&650%&7 — развезло.",
                "&c80%&7 — сильно мутит.",
                "&c90%&7 — тошнит всегда,",
                "&cрвота каждые 4 с.",
                "&7Сама выветривается.",
                "&7Вода, еда, морс",
                "&7отрезвляют; после",
                "&7сильного — похмелье.",
                "&7Сброс — /khmel admin.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Баня и душ", List.of(
                "&eЧерпак:&7 медь + палка,",
                "&7ПКМ по котлу — 1/3 воды,",
                "&7по печке — пар.",
                "&eШапка:&7 5 шерсти + 1 нить,",
                "&7в пару без неё мутит.",
                "&7Пар лечит; облейся",
                "&7водой: скорость.",
                "&bДуш:&7 водяной люк над",
                "&7головой, ПКМ.",
                "&7Чоканье ПКМ; кольцо Shift+ПКМ.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Закуски", List.of(
                "&eОгурцы:&7 2 мор. огурца +",
                "&7сахар → 2 шт.",
                "&eРассол:&7 огурцы + стекл.",
                "&7бутылка (снимает 45% хмеля).",
                "&eСало:&7 жареная свинина +",
                "&7пшеница → 2 шт.",
                "&eСухарики:&7 хлеб → 3 шт.",
                "&eКопчёное мясо:&7 говядина",
                "&7в коптильне.")));
        pages.add(new InfoPage(GLYPH_HOPS, "Закуски и баня", List.of(
                "&eШашлык:&7 стейк + палка +",
                "&7пшеница → 2 шт.",
                "&eУха:&7 треска + миска +",
                "&7суш. ламинария + морковь.",
                "&eСкраб:&7 мёд + сахар +",
                "&7пшеница → 2 шт.",
                "&eЗмеевик:&7 3 меди + железо,",
                "&7ПКМ по котлу — быстрее",
                "&7варка/перегонка на 50%.",
                "&7Белочку гонит рассол.")));
        pages.add(new InfoPage(GLYPH_SCROLL, "Команды", List.of(
                "&e/khmel guide&7 — книга.",
                "&e/khmel list&7 — напитки.",
                "&e/khmel status&7: климат.",
                "&e/khmel reload&7: конфиг.",
                "&e/khmel help&7: справка.",
                "&e/khmel admin&7: панель.",
                "&e/khmel give&7: выдать",
                "&7предмет (админ).",
                "&7id: lager, yeast, hops,",
                "&7must:lager,",
                "&7braga:whisky.")));
        // INFO_PAGES оставлен 16 ради горячего патча: 16 старых + 3 новые страницы (баня, закуски).
        if (pages.size() != INFO_PAGES + 3) throw new IllegalStateException("Ожидалось " + (INFO_PAGES + 3) + " страниц справки");
        return pages;
    }

    private static List<String> ingredientLines(Drinks drinks, Drink d) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String token : d.ingredients()) counts.merge(token, 1, Integer::sum);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            out.add("&f" + e.getValue() + "× " + ingredientName(drinks, e.getKey()));
        }
        return out;
    }

    private static String ingredientName(Drinks drinks, String token) {
        return switch (token) {
            case "sugar_cane" -> "Тростник";
            case "drink_wine_red" -> "Готовое вино";
            case "drink_rum" -> "Готовый ром";
            default -> Items.tokenName(drinks, token);
        };
    }

    private static String fmt(double value) {
        if (value == Math.rint(value)) return String.valueOf((int) value);
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
