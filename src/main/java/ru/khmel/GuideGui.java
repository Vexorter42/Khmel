package ru.khmel;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogRegistryEntry;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.ItemDialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Современный справочник хмелевара на диалогах Minecraft (1.21.6+): меню, категории, рецепты с иконками
 * ингредиентов, правила, курение/кальян, опьянение и термометр. Открывается /khmel guide или ПКМ по книге.
 */
public final class GuideGui implements Listener {
    private static final int BODY_WIDTH = 340;
    private static KhmelPlugin plugin;
    private static GuideGui instance;

    private GuideGui() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new GuideGui();
        Bukkit.getPluginManager().registerEvents(instance, owner);
        try {
            warmup();
        } catch (Throwable t) {
            owner.getLogger().warning("Справочник-диалог не прошёл проверку: " + t);
        }
    }

    public static synchronized void stop() {
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        plugin = null;
    }

    private static ActionButton button(String label, String tooltip, String command, int width) {
        ActionButton.Builder builder = ActionButton.builder(GuideStyle.c(label))
                .width(width)
                .action(DialogAction.staticAction(ClickEvent.runCommand(command)));
        if (tooltip != null) builder.tooltip(GuideStyle.c(tooltip));
        return builder.build();
    }

    private static ActionButton closeButton() {
        return button("&8Закрыть", "&7Закрыть справочник", "/khmel guide close", 100);
    }

    private static ActionButton customButton(String label, String tooltip, int width, String inputKey, String kind) {
        ActionButton.Builder builder = ActionButton.builder(GuideStyle.c(label))
                .width(width)
                .action(DialogAction.customClick((response, audience) -> {
                    if (audience instanceof Player player) {
                        String value = response.getText(inputKey);
                        Bukkit.getScheduler().runTask(plugin, () -> callback(player, kind, value));
                    }
                }, ClickCallback.Options.builder().uses(10000).lifetime(Duration.ofHours(2)).build()));
        if (tooltip != null) builder.tooltip(GuideStyle.c(tooltip));
        return builder.build();
    }

    private static void callback(Player player, String kind, String value) {
        if ("search".equals(kind)) {
            search(player, value);
        } else if (kind.startsWith("calc:")) {
            calculate(player, kind.substring(5), value);
        }
    }

    private static ActionButton menuButton() {
        return button("&8« В меню", "&7Вернуться в главное меню", "/khmel guide menu", 120);
    }

    private static ItemDialogBody item(ItemStack stack, String description, int size) {
        ItemDialogBody.Builder builder = DialogBody.item(stack)
                .showDecorations(true)
                .showTooltip(true)
                .width(size)
                .height(size);
        if (description != null) builder.description(DialogBody.plainMessage(GuideStyle.c(description), 200));
        return builder.build();
    }

    private static Dialog dialog(String title, String text, List<DialogBody> extraBody,
                                 List<ActionButton> actions, ActionButton exit, int columns) {
        return dialog(title, text, extraBody, actions, exit, columns, List.of());
    }

    private static Dialog dialog(String title, String text, List<DialogBody> extraBody,
                                 List<ActionButton> actions, ActionButton exit, int columns, List<DialogInput> inputs) {
        List<DialogBody> body = new ArrayList<>();
        if (text != null && !text.isBlank()) {
            body.add(DialogBody.plainMessage(GuideStyle.c(text), BODY_WIDTH));
        }
        if (extraBody != null) body.addAll(extraBody);
        return Dialog.create(factory -> {
            DialogRegistryEntry.Builder b = factory.empty();
            b.base(DialogBase.builder(GuideStyle.c(title))
                    .externalTitle(GuideStyle.c("&6Книга хмелевара"))
                    .canCloseWithEscape(true)
                    .pause(false)
                    .afterAction(DialogBase.DialogAfterAction.CLOSE)
                    .body(body)
                    .inputs(inputs)
                    .build());
            b.type(DialogType.multiAction(actions, exit, columns));
        });
    }

    // ------------------------------------------------------------------ построение страниц

    private static Dialog menuDialog() {
        List<ActionButton> actions = new ArrayList<>();
        actions.add(button("&6&lПитьё", "&7Пиво, сидр, вино, крепкое, ликёры, безалкогольное и горячее", "/khmel guide info drinks", 150));
        actions.add(button("&e&lСоветы и справка", "&7Курение, кальян, опьянение, термометр, сырьё, фермерство, бочка, команды", "/khmel guide info tips", 150));
        actions.add(customButton("&eПоиск напитка", "&7Введите название или ингредиент в поле выше и нажмите", 150, "search", "search"));
        String text = "&7Интерактивный справочник хмелевара: напитки, советы и правила.\n"
                + "&8Выберите раздел кнопкой ниже или нажмите Esc, чтобы закрыть.";
        return dialog("&6&lКнига хмелевара", text, null, actions, closeButton(), 3,
                List.of(DialogInput.text("search", GuideStyle.c("&eПоиск напитка или ингредиента"))
                        .width(220).maxLength(40).build()));
    }

    private static Dialog categoryDialog(Category c) {
        List<Drink> list = plugin.drinks().byCategory(c);
        List<ActionButton> actions = new ArrayList<>();
        for (Drink d : list) {
            String tip = "&7Варка: &f" + d.boilMinutes() + " мин"
                    + (d.isHot() ? "" : "&7, брожение: &f" + Text.time(d.fermentSeconds()))
                    + (d.distill() ? "&7, перегонка" : "")
                    + (d.ageYears() > 0 ? "&7, выдержка: &f" + d.ageYears() + " лет" : "")
                    + "\n&8Открыть рецепт";
            actions.add(button("&f" + d.name() + " &8(" + (d.abv() > 0 ? d.abvText() : "—") + ")", tip,
                    "/khmel guide drink " + d.id(), 170));
        }
        String text = "&6&l" + c.display() + " &8— " + list.size() + " рецептов\n"
                + "&7" + motto(c) + "\n"
                + (c == Category.HOT || c == Category.SOFT
                ? "&eКотёл: &fварка без брожения" + (c == Category.SOFT ? ", готово сразу и отрезвляет." : ", напиток готов сразу.")
                : "&eИдеал брожения: &f" + range(c.tempMin(), c.tempMax()) + " °C, "
                + range(c.humMin(), c.humMax()) + "% влажности.")
                + "\n\n&8Выберите напиток:";
        return dialog("&6&lКнига хмелевара &8— " + c.display(), text, null, actions, menuButton(), 2);
    }

    private static Dialog drinkDialog(Drink d) {
        Category c = d.category();
        List<Drink> siblings = plugin.drinks().byCategory(c);
        int index = siblings.indexOf(d);

        StringBuilder text = new StringBuilder();
        text.append("&7Категория: ").append(c.color()).append(c.display())
                .append("  &8•  &7Крепость: &f").append(d.abv() > 0 ? d.abvText() : "—").append("\n");
        if (d.isHot()) {
            text.append("&eКотёл: &fварка ").append(d.boilMinutes()).append(" мин, без брожения — готово сразу. За раз до ")
                    .append(Math.max(plugin.boilPortions(), Math.min(27, plugin.getConfig().getInt("cauldron-capacity", 27))))
                    .append(" порций (лишние наборы из инвентаря).\n");
        } else {
            text.append("&eКотёл: &fварка ").append(d.boilMinutes()).append(" мин, до ")
                    .append(Math.max(plugin.boilPortions(), Math.min(27, plugin.getConfig().getInt("cauldron-capacity", 27))))
                    .append(" порций за раз\n");
            text.append("&eБрожение: &f").append(Text.time(d.fermentSeconds()));
            if (d.distill()) text.append("  &8•  &eПерегонка: &fв котле");
            text.append('\n');
            text.append("&eВыдержка: &f").append(d.ageYears() > 0
                    ? d.ageYears() + " лет (1 год = " + plugin.agingYearMinutes() + " мин)" : "не нужна").append('\n');
            text.append("&7Идеал: &f").append(range(c.tempMin(), c.tempMax())).append(" °C, ")
                    .append(range(c.humMin(), c.humMax())).append("% влажности\n");
        }
        text.append("&7Совет: &8").append(d.tip()).append('\n');
        text.append("&7Сорт меняет силу эффекта: &8низкое ×0.6, обычное ×1.0, хорошее ×1.3, отличное ×1.6.");

        List<DialogBody> extra = new ArrayList<>();
        extra.add(item(plugin.items().drink(d, Quality.NORMAL, false, 1),
                "&f" + d.name() + "\n&b" + c.display() + (d.abv() > 0 ? " &b• &f" + d.abvText() : ""), 16));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String token : d.ingredients()) counts.merge(token, 1, Integer::sum);
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            extra.add(item(ingredientIcon(e.getKey(), e.getValue()),
                    "&f" + e.getValue() + "× " + plugin.items().tokenName(e.getKey()), 16));
        }

        List<ActionButton> actions = new ArrayList<>();
        actions.add(button("&8« " + c.display(), "&7Все рецепты раздела " + c.display(),
                "/khmel guide cat " + c.name().toLowerCase(Locale.ROOT), 150));
        actions.add(menuButton());
        if (!siblings.isEmpty()) {
            Drink prev = siblings.get((index - 1 + siblings.size()) % siblings.size());
            Drink next = siblings.get((index + 1) % siblings.size());
            actions.add(button("&7← " + prev.name(), "&7Предыдущий рецепт", "/khmel guide drink " + prev.id(), 150));
            actions.add(button("&7" + next.name() + " →", "&7Следующий рецепт", "/khmel guide drink " + next.id(), 150));
        }
        actions.add(customButton("&eРассчитать порции", "&7Введите число порций в поле слева и нажмите", 170, "portions", "calc:" + d.id()));
        return dialog("&6&lКнига хмелевара &8— " + d.name(), text.toString(), extra, actions, closeButton(), 2,
                List.of(DialogInput.text("portions", GuideStyle.c("&eСколько порций нужно?"))
                        .width(140).maxLength(4).initial(String.valueOf(Math.max(plugin.boilPortions(), 6))).build()));
    }

    private static void search(Player player, String raw) {
        String query = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            GuideMemory.clear(player);
            openMenu(player);
            return;
        }
        List<Drink> matches = new ArrayList<>();
        for (Drink d : plugin.drinks().all()) {
            if (d.name().toLowerCase(Locale.ROOT).contains(query) || d.id().contains(query)) {
                matches.add(d);
                continue;
            }
            for (String token : d.ingredients()) {
                if (token.toLowerCase(Locale.ROOT).contains(query)
                        || plugin.items().tokenName(token).toLowerCase(Locale.ROOT).contains(query)) {
                    matches.add(d);
                    break;
                }
            }
        }
        if (matches.isEmpty()) {
            GuideMemory.remember(player, "search:" + query);
            player.showDialog(infoDialog("&6&lПоиск", "&7Ничего не найдено по запросу: &f" + raw.trim(), List.of()));
            return;
        }
        if (matches.size() == 1) {
            GuideMemory.remember(player, "drink:" + matches.get(0).id());
            player.showDialog(drinkDialog(matches.get(0)));
            return;
        }
        GuideMemory.remember(player, "search:" + query);
        List<ActionButton> buttons = new ArrayList<>();
        StringBuilder found = new StringBuilder("&7Найдено напитков: &f" + matches.size() + "\n&8Выберите рецепт:");
        for (Drink d : matches) {
            found.append("\n&8• &f").append(d.name());
            buttons.add(button(d.category().color() + d.name(), "&7Открыть рецепт", "/khmel guide drink " + d.id(), 170));
        }
        player.showDialog(dialog("&6&lПоиск: " + raw.trim(), found.toString(), null, buttons, menuButton(), 2));
    }

    private static void calculate(Player player, String drinkId, String raw) {
        Drink d = plugin.drinks().get(drinkId);
        if (d == null) {
            openMenu(player);
            return;
        }
        int portions;
        try {
            portions = Integer.parseInt(raw == null ? "" : raw.trim());
        } catch (NumberFormatException e) {
            player.showDialog(infoDialog("&6&lРасчёт порций", "&cВведите целое число порций (1–999).", List.of()));
            return;
        }
        if (portions < 1 || portions > 999) {
            player.showDialog(infoDialog("&6&lРасчёт порций", "&cВведите целое число порций (1–999).", List.of()));
            return;
        }
        GuideMemory.remember(player, "calc:" + d.id() + ":" + portions);
        int perSet = plugin.boilPortions();
        int capPortions = Math.max(perSet, Math.min(27, plugin.getConfig().getInt("cauldron-capacity", 27)));
        int setsPerBoil = Math.max(1, capPortions / perSet);
        int portionsPerBoil = setsPerBoil * perSet;
        int setsTotal = (portions + perSet - 1) / perSet;
        int yield = setsTotal * perSet;
        int brews = (setsTotal + setsPerBoil - 1) / setsPerBoil;
        int lastSets = setsTotal - (brews - 1) * setsPerBoil;
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String token : d.ingredients()) counts.merge(token, 1, Integer::sum);
        StringBuilder text = new StringBuilder();
        text.append("&7Напиток: &f").append(d.name()).append("\n");
        text.append("&7Нужно порций: &f").append(portions).append(" &8• &7набор из &f").append(perSet)
                .append(" &7порц. • котёл берёт &f").append(setsPerBoil).append(" &7наборов = &f")
                .append(portionsPerBoil).append(" &7порц. за варку\n");
        StringBuilder dist = new StringBuilder();
        for (int i = 0; i < brews; i++) {
            if (i > 0) dist.append(" + ");
            int setsHere = i == brews - 1 ? lastSets : setsPerBoil;
            dist.append(setsHere * perSet);
        }
        text.append("&eВарить раз: &f").append(brews).append(" &8(порции по котлам: ").append(dist)
                .append("; всего ").append(yield).append(")\n");
        text.append("&7Суммарное время варки: &f").append(brews * d.boilMinutes()).append(" мин")
                .append(" &8(по ").append(d.boilMinutes()).append(" мин на котёл, последовательно)\n");
        text.append("&eСырьё на всё &8(наборов: ").append(setsTotal).append(")&e:\n");
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            text.append(" &f").append(e.getValue() * setsTotal).append("× ").append(plugin.items().tokenName(e.getKey())).append("\n");
        }
        if (!d.isHot()) {
            int cap = plugin.barrelCapacity();
            int whole = BarrelMath.wholeBarrels(portions, cap);
            text.append("&eБочек нужно: &f≈").append(BarrelMath.format(BarrelMath.approxBarrels(portions, cap)))
                    .append(" &8(по ").append(cap).append(" порций; целых бочек: ").append(whole).append(")\n");
            text.append("&7За один заход в бочку влезает до &f").append(cap)
                    .append(" &7порций — заливайте стак целиком, остаток перейдёт в следующую.\n");
            text.append("&7Брожение: &f").append(Text.time(d.fermentSeconds())).append(" &7на бочку\n");
            if (d.distill()) text.append("&7Перегонка: &fв котле\n");
            if (d.ageYears() > 0) text.append("&7Выдержка: &f").append(d.ageYears()).append(" лет (столько же бочек)\n");
            text.append("&8Дрожжи: ").append(whole).append(" шт. (по 1 на каждую бочку).");
        } else {
            text.append("&7Готово сразу после варки (бочки не нужны).");
        }
        List<ActionButton> actions = new ArrayList<>();
        actions.add(button("&8« К рецепту", "&7Вернуться к рецепту", "/khmel guide drink " + d.id(), 150));
        actions.add(menuButton());
        player.showDialog(dialog("&6&lРасчёт: " + d.name(), text.toString(), null, actions, closeButton(), 2));
    }

    private static Dialog infoDialog(String title, String text, List<ActionButton> extraButtons) {
        List<ActionButton> actions = new ArrayList<>(extraButtons);
        actions.add(menuButton());
        return dialog(title, text, null, actions, closeButton(), 2);
    }

    private static Dialog infoDialog(String topic) {
        return switch (topic) {
            case "drinks" -> {
                List<ActionButton> buttons = new ArrayList<>();
                for (Category c : Category.values()) {
                    int count = plugin.drinks().byCategory(c).size();
                    if (count == 0) continue;
                    List<String> names = new ArrayList<>();
                    for (Drink d : plugin.drinks().byCategory(c)) names.add(d.name());
                    buttons.add(button(c.color() + "&l" + c.display() + " &8(" + count + ")",
                            "&7Раздел: " + c.color() + c.display() + "\n&8" + String.join(", ", names),
                            "/khmel guide cat " + c.name().toLowerCase(Locale.ROOT), 150));
                }
                yield infoDialog("&6&lПитьё", "&7Выберите категорию напитков:", buttons);
            }
            case "tips" -> {
                List<ActionButton> buttons = new ArrayList<>();
                buttons.add(button("&eКурение, сигареты и веники", "&7Табак, сигареты, сигара, косяк и веники", "/khmel guide info smoking", 150));
                buttons.add(button("&6Кальян и вкусы", "&7Как собрать, поставить и курить кальян", "/khmel guide info hookah", 150));
                buttons.add(button("&cОпьянение", "&7Шкала опьянения, тошнота и рвота", "/khmel guide info drunk", 150));
                buttons.add(button("&bБаня, душ и черпак", "&7Черпак, душ из люка, шапка, чоканье и кольца", "/khmel guide info banya", 150));
                buttons.add(button("&6Закуски и рассол", "&7Рецепты закусок, рассола, скраба и змеевика", "/khmel guide info snacks", 150));
                buttons.add(button("&bТермометр", "&7Как сделать и повесить термометр-карту", "/khmel guide info thermo", 150));
                buttons.add(button("&aСырьё и заготовки", "&7Где искать сырьё и как его готовить", "/khmel guide info raw", 150));
                buttons.add(button("&2Фермерство", "&7Как сажать и выращивать сырьё", "/khmel guide info farm", 150));
                buttons.add(button("&6Бочка 3×3×4", "&7Как построить бочку, люк сбоку и залив", "/khmel guide info barrel", 150));
                buttons.add(button("&7Команды", "&7Все команды плагина и права", "/khmel guide info commands", 150));
                yield infoDialog("&e&lСоветы и справка", "&7Правила, механики и подсказки:", buttons);
            }
            case "smoking" -> infoDialog("&e&lКурение и сигареты", SMOKING_TEXT,
                    List.of(button("&6Кальян и вкусы", "&7Перейти к кальяну", "/khmel guide info hookah", 150)));
            case "hookah" -> infoDialog("&6&lКальян и вкусы", HOOKAH_TEXT,
                    List.of(button("&eКурение и сигареты", "&7Перейти к сигаретам", "/khmel guide info smoking", 150)));
            case "drunk" -> infoDialog("&c&lОпьянение", DRUNK_TEXT + Extras.DRUNK_ADDON, List.of());
            case "banya" -> infoDialog("&b&lБаня, душ и черпак", Extras.GUIDE_BANYA, List.of());
            case "snacks" -> infoDialog("&6&lЗакуски и рассол",
                    "&eСолёные огурцы (×2):&7 2 морских огурца + сахар.\n"
                            + "&eРассол:&7 огурцы + стеклянная бутылка. Снимает 45% опьянения и похмелья, прогоняет белочку.\n"
                            + "&eСало (×2):&7 жареная свинина + пшеница. −6% опьянения, поглощение.\n"
                            + "&eСухарики (×3):&7 хлеб. −5%, скорость 10 с.\n"
                            + "&eКопчёное мясо:&7 говядина в коптильне. −10%, регенерация.\n"
                            + "&eШашлык (×2):&7 стейк + палка + пшеница. −8%, регенерация.\n"
                            + "&eУха:&7 треска + миска + сушёная ламинария + морковь. −12%, регенерация.\n"
                            + "&eМедовый скраб (×2):&7 мёд + сахар + пшеница. ПКМ — снимает тошноту и слабость.\n"
                            + "&eМедный змеевик:&7 3 медных слитка + железный. ПКМ по котлу — 3D-аппарат и голограмма прогресса, варка и перегонка на 50% быстрее.\n"
                            + "&eЖареные грибы:&7 2 коричневых гриба + красный + миска. −6%, регенерация.\n"
                            + "&eДубовый бочонок:&7 8 дубовых досок кольцом + железный слиток. Одна бутылка на выдержку, сорт +1.\n"
                            + "&eВинный стеллаж:&7 6 досок + 2 стекла по бокам. 9 бутылок на выдержку; ПКМ пустой рукой — забрать готовые.\n"
                            + "&eПравильная парка:&7 3 удара веником по игроку в пару — регенерация II и поглощение.\n"
                            + "&eПолок:&7 стоять в пару на деревянной плите или ступеньке — регенерация II.", List.of());
            case "thermo" -> infoDialog("&b&lТермометр", THERMO_TEXT, List.of());
            case "raw" -> infoDialog("&a&lСырьё и заготовки", RAW_TEXT, List.of());
            case "farm" -> {
                String text = "&7Растения сажают &fПКМ сырьём по грядке&7 (вспаханной земле): хмель, виноград, табак, конопля, мята, полынь. "
                        + "Можжевельник сажают на землю, траву, подзол, мох (не на грядку).\n\n"
                        + "&eРост:&7 нужен свет от 8; на влажной грядке растёт быстрее (1.0), на сухой медленнее (0.6), "
                        + "можжевельник на обычной земле — 0.8. Ночью и в темноте рост замирает.\n\n"
                        + "&eСбор:&7 созревшее растение — ПКМ: собрать 1–3 шт. (чаще 1, реже 2, совсем редко 3), куст остаётся и растёт заново; "
                        + "сломать — столько же плюс 1 сырьё на новую посадку. Незрелое при поломке даёт 1 сырьё обратно.\n\n"
                        + "&7Прогресс хранится в crops.yml и переживает перезапуск сервера.";
                yield infoDialog("&2&lФермерство", text, List.of());
            }
            case "barrel" -> {
                String text = "&7Дно — доски, стены — любые доски и брёвна вперемешку (так фактурнее), внутри пусто.\n\n"
                        + "&eЛюк:&7 обычная бочка по центру любой боковой стены (нижний или средний ярус). "
                        + "Старый вариант с люком в центре крыши тоже работает.\n\n"
                        + "&eЗалив:&7 ПКМ по люку суслом — сразу до 27 порций, остаток в руке; дрожжи — старт брожения. "
                        + "Молодой напиток — ПКМ по люку для выдержки.\n\n"
                        + "&eСбор:&7 ПКМ по люку, когда готово. Люк с напитком не ломать — напиток пропадёт.\n\n"
                        + "&7Пустая рука — статус, климат и готовность. Ёмкость: &fbarrel-capacity&7 (27); "
                        + "расчёт «сколько бочек» — в рецепте напитка.";
                List<DialogBody> layers = new ArrayList<>();
                layers.add(item(new ItemStack(Material.OAK_PLANKS),
                        "&6Слой 1 — дно\n&7Д Д Д\nД Д Д\nД Д Д\n&8только доски", 16));
                layers.add(item(new ItemStack(Material.OAK_LOG),
                        "&6Слой 2 — стены\n&7Б Д Б\nД · Д\nБ Д Б\n&8доски/брёвна вперемешку", 16));
                layers.add(item(new ItemStack(Material.BARREL),
                        "&6Слой 3 — стены с люком\n&7Б Д Б\nД · Д\nБ Y Б\n&8Y — бочка-люк на любой стороне", 16));
                layers.add(item(new ItemStack(Material.SPRUCE_PLANKS),
                        "&6Слой 4 — крыша\n&7Д Д Д\nД Д Д\nД Д Д\n&8крыша закрыта", 16));
                yield dialog("&6&lБочка 3×3×4", text, layers, List.of(menuButton()), closeButton(), 2);
            }
            case "commands" -> infoDialog("&7&lКоманды", COMMANDS_TEXT, List.of());
            default -> null;
        };
    }

    private static ItemStack ingredientIcon(String token, int count) {
        if (Items.RAW.containsKey(token)) return plugin.items().raw(token, count);
        if (token.startsWith("drink_")) {
            Drink d = plugin.drinks().get(token.substring("drink_".length()));
            if (d != null) return plugin.items().drink(d, Quality.NORMAL, false, count);
        }
        Material material;
        try {
            material = Material.valueOf(token.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            material = Material.PAPER;
        }
        ItemStack stack = new ItemStack(material, Math.max(1, Math.min(count, 64)));
        var meta = stack.getItemMeta();
        meta.displayName(GuideStyle.c("&f" + plugin.items().tokenName(token)));
        stack.setItemMeta(meta);
        return stack;
    }

    // ------------------------------------------------------------------ открытие

    public static void openMenu(Player player) {
        if (plugin == null) return;
        String last = GuideMemory.last(player);
        if (last != null) {
            try {
                if (last.startsWith("cat:")) {
                    Category c = Category.valueOf(last.substring(4));
                    if (!plugin.drinks().byCategory(c).isEmpty()) {
                        GuideMemory.remember(player, last);
                        player.showDialog(categoryDialog(c));
                        return;
                    }
                } else if (last.startsWith("drink:")) {
                    Drink d = plugin.drinks().get(last.substring(6));
                    if (d != null) {
                        GuideMemory.remember(player, last);
                        player.showDialog(drinkDialog(d));
                        return;
                    }
                } else if (last.startsWith("info:")) {
                    Dialog dialog = infoDialog(last.substring(5));
                    if (dialog != null) {
                        GuideMemory.remember(player, last);
                        player.showDialog(dialog);
                        return;
                    }
                } else if (last.startsWith("search:")) {
                    String q = last.substring(7);
                    if (!q.isBlank()) {
                        search(player, q);
                        return;
                    }
                } else if (last.startsWith("calc:")) {
                    String[] parts = last.split(":", 3);
                    if (parts.length == 3 && plugin.drinks().get(parts[1]) != null) {
                        int value = Integer.parseInt(parts[2]);
                        if (value >= 1 && value <= 999) {
                            calculate(player, parts[1], parts[2]);
                            return;
                        }
                    }
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        GuideMemory.clear(player);
        player.showDialog(menuDialog());
    }

    public static void openCategory(Player player, String categoryName) {
        if (plugin == null) return;
        Category c;
        try {
            c = Category.valueOf(categoryName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            GuideMemory.clear(player);
            openMenu(player);
            return;
        }
        GuideMemory.remember(player, "cat:" + c.name());
        player.showDialog(categoryDialog(c));
    }

    public static void openDrink(Player player, String drinkId) {
        if (plugin == null) return;
        Drink d = plugin.drinks().get(drinkId);
        if (d == null) {
            GuideMemory.clear(player);
            openMenu(player);
            return;
        }
        GuideMemory.remember(player, "drink:" + d.id());
        player.showDialog(drinkDialog(d));
    }

    public static void openInfo(Player player, String topic) {
        if (plugin == null) return;
        String key = topic == null ? "" : topic.toLowerCase(Locale.ROOT);
        Dialog dialog = infoDialog(key);
        if (dialog == null) {
            GuideMemory.clear(player);
            openMenu(player);
        } else {
            GuideMemory.remember(player, "info:" + key);
            player.showDialog(dialog);
        }
    }

    static void warmup() {
        int count = 0;
        menuDialog();
        count++;
        for (Category c : Category.values()) {
            if (!plugin.drinks().byCategory(c).isEmpty()) {
                categoryDialog(c);
                count++;
            }
        }
        for (Drink d : plugin.drinks().all()) {
            drinkDialog(d);
            count++;
        }
        for (String t : List.of("drinks", "tips", "smoking", "hookah", "drunk", "thermo", "raw", "farm", "barrel", "commands")) {
            infoDialog(t);
            count++;
        }
        plugin.getLogger().info("Справочник-диалог: проверено страниц " + count);
    }

    // ------------------------------------------------------------------ события

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!GuideBook.isGuideBook(event.getItem())) return;
        event.setCancelled(true);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        openMenu(event.getPlayer());
    }

    private static String motto(Category c) {
        return switch (c) {
            case BEER -> "Солод, хмель, холод.";
            case CIDER -> "Яблоки, ягоды, мёд.";
            case WINE -> "Виноград и выдержка.";
            case SPIRIT -> "Перегонка и бочка.";
            case LIQUEUR -> "Сладкие настойки.";
            case SOFT -> "Без алкоголя и для трезвости.";
            case HOT -> "Согревают в стужу.";
        };
    }

    private static String range(double min, double max) {
        return fmt(min) + "–" + fmt(max);
    }

    private static String fmt(double value) {
        if (value == Math.rint(value)) return String.valueOf((int) value);
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static final String SMOKING_TEXT =
            "&7Цепочка табака: папоротник → лист табака → печь или коптильня → сушёный лист → "
                    + "точильный камень (ПКМ) → табачная крошка.\n\n"
                    + "&6Сигарета: &fбумага + табачная крошка → 4 шт.\n"
                    + "&7ПКМ — бодрость (скорость) на 15 с. Пауза 1.2 с.\n\n"
                    + "&6Сигара: &f2 сушёных листа табака → 1 шт.\n"
                    + "&7ПКМ — скорость 30 с и регенерация 10 с. Пауза 3 с.\n\n"
                    + "&aКосяк: &fбумага + сушёная трава → 2 шт.\n"
                    + "&7ПКМ — замедление и регенерация 8 с. Пауза 2 с.\n\n"
                    + "&6Веники: &fберёзовый (листья берёзы), дубовый (дуба), хвойный (ели) — 2 листа + нить по диагонали (в любую сторону): лист, лист, нить.\n"
                    + "&7Бьют только по игрокам: пар, листья, бодрость и толчок.";

    private static final String HOOKAH_TEXT =
            "&6Пустой кальян: &f3 медных слитка + стеклянная бутылка.\n"
                    + "&6Мундштук: &fстекло + медный слиток → 4 шт.\n"
                    + "&eЗаправка: &fпустой кальян + табачная крошка + вкус → 24 затяжки.\n\n"
                    + "&eКак курить: &fдержите мундштук в руке и нажмите ПКМ рядом с кальяном (до 6 блоков) — прицеливаться в пол не нужно. "
                    + "Из рук — мундштук во второй руке.\n\n"
                    + "&eИзнос: &fпри затяжке мундштук может треснуть и сломаться (15%). Делайте запас.\n\n"
                    + "&eКраска воды: &fПКМ красителем рядом с кальяном — вода и модель станут цветом красителя (16 цветов).\n\n"
                    + "&eУгли: &fпрогорают со временем и от затяжек (тлеют слабее, потом гаснут). ПКМ углём или древесным углём — разжечь заново (+50%).\n\n"
                    + "&eТабак: &fПКМ готовым кальяном по кальяну — сменить вкус и засыпать его затяжки; ПКМ табачной крошкой — досыпать +8 затяжек (до 24).\n\n"
                    + "&eСнять или разбить: &fShift+ПКМ или инструмент с Шёлковым касанием снимают кальян целиком; обычный удар разбивает колбу.\n\n"
                    + "&7Вкусы: &6табак&7 — регенерация; &bмята&7 — скорость; &dягоды&7 — регенерация и щит; "
                    + "&6мёд&7 — поглощение и регенерация; &cяблоко&7 — регенерация и сытость; "
                    + "&6шоколад&7 — сила и сытость; &aсветящиеся ягоды&7 — ночное зрение; &2можжевельник&7 — стойкость; "
                    + "&dвиноград&7 — скорость и регенерация; &aдыня&7 — сытость и поглощение.\n\n"
                    + "&8Бесконечный кальян включается в /khmel admin.";

    private static final String DRUNK_TEXT =
            "&7У всех алкогольных напитков общая шкала опьянения 0–100%. Она растёт от крепости и качества напитка "
                    + "и постепенно выветривается (около 9% в минуту). Значение видно в action bar и в /khmel status.\n\n"
                    + "&e20% &7— лёгкий хмель.\n"
                    + "&650% &7— заметно развезло, подташнивает.\n"
                    + "&c80% &7— сильно мутит.\n"
                    + "&c&l90% &7— постоянная тошнота, замедление и рвота каждые 4 секунды.\n"
                    + "&4&l95%+ &7— рвота чаще (каждые 3 с) и сильнее.\n\n"
                    + "&eОтрезвление: &7вода (−10%), молоко (−20%), мёд (−6%), еда (−2%), безалкогольные напитки (−15%).\n"
                    + "&7После сильного опьянения бывает похмелье (тошнота и слабость).\n\n"
                    + "&8Сбросить опьянение всем игрокам можно в /khmel admin.";

    private static final String THERMO_TEXT =
            "&7Предмет &fthermometer&7 выдаётся командой &f/khmel give <игрок> thermometer.\n\n"
                    + "&7Повесьте его в рамку — термометр показывает температуру и влажность там, где висит. "
                    + "В руке он измеряет климат вокруг вас.\n\n"
                    + "&7Вода и лёд охлаждают, огонь и печи греют, вода повышает влажность. "
                    + "Закрытый подвал без неба смягчает климат.";

    private static final String RAW_TEXT =
            "&aХмель &7— лианы и листва джунглей.\n"
                    + "&dВиноград &7— кусты сладких ягод.\n"
                    + "&6Лист табака &7— папоротник.\n"
                    + "&aДикая конопля / мята &7— трава.\n"
                    + "&2Полынь &7— сухой куст.\n"
                    + "&3Можжевельник &7— еловая листва.\n\n"
                    + "&eСолод &7← пшеница в печи или коптильне; тёмный солод ← солод.\n"
                    + "&6Сушёный лист табака &7← лист табака; табачная крошка ← точильный камень.\n"
                    + "&aСушёная трава &7← дикая конопля. &fДрожжи &7← сахар + пшеница (2 шт.).";

    private static final String COMMANDS_TEXT =
            "&e/khmel guide &7— открыть этот справочник (книга-предмет тоже открывает его по ПКМ).\n"
                    + "&e/khmel list [категория] &7— список напитков.\n"
                    + "&e/khmel status &7— климат и опьянение в текущем месте.\n"
                    + "&e/khmel stats [игрок] &7— статистика и достижения.\n"
                    + "&e/khmel top &7— топ дегустаторов.\n"
                    + "&e/khmel admin &7— админ-панель: бесконечный кальян, опьянение, выдача предметов, тайминги.\n"
                    + "&e/khmel give <игрок> <id> [кол-во] &7— выдать предмет (право khmel.admin).\n"
                    + "&e/khmel reload &7— перечитать config.yml.\n"
                    + "&e/khmel help &7— краткая справка в чат.\n\n"
                    + "&7Примеры id: &flager, drink_lager, must:lager, braga:whisky, young:whisky, hops, yeast, "
                    + "cigarette, cigar, joint, broom_birch, broom_oak, broom_juniper, hookah_mint, hookah_juniper, mouthpiece, thermometer, guide_book.";
}
