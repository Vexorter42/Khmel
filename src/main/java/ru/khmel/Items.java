package ru.khmel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;

/** Все кастомные предметы плагина: сырьё, полуфабрикаты, напитки и принадлежности для курения. */
public final class Items {
    public record RawDef(String id, String name, Material base, String lore) {
    }

    public static final Map<String, RawDef> RAW = new LinkedHashMap<>();
    public static final String[] HOOKAH_FLAVORS = {"tobacco", "mint", "berry", "honey", "apple", "choco", "glow", "juniper", "grape", "melon"};

    static {
        raw("hops", "&aХмель", Material.WHEAT, "&7Растёт на лианах; сажайте на грядку");
        raw("grapes", "&dВиноград", Material.SWEET_BERRIES, "&7Созревает на кустах; сажайте на грядку");
        raw("tobacco_leaf", "&6Лист табака", Material.KELP, "&7Растёт на папоротнике; сажайте на грядку");
        raw("hemp", "&aДикая конопля", Material.FERN, "&7Растёт в траве; сажайте на грядку");
        raw("mint", "&bМята", Material.KELP, "&7Растёт в траве; сажайте на грядку");
        raw("wormwood", "&2Полынь", Material.FERN, "&7Растёт на сухих кустах; сажайте на грядку");
        raw("juniper", "&3Можжевельник", Material.SPRUCE_SAPLING, "&7С еловых листьев; сажайте на землю/грядку");
        raw("malt", "&eСолод", Material.WHEAT, "&7Пшеница, прожаренная в печи");
        raw("dark_malt", "&6Тёмный солод", Material.COCOA_BEANS, "&7Солод, прожаренный в коптильне");
        raw("dried_tobacco", "&6Сушёный лист табака", Material.DRIED_KELP, "&7Высушенный лист табака");
        raw("tobacco_crumbs", "&6Табачная крошка", Material.SUGAR, "&7Молотый сушёный лист табака");
        raw("dried_herb", "&aСушёная трава", Material.DRIED_KELP, "&7Высушенная дикая конопля");
        raw("yeast", "&fДрожжи", Material.SUGAR, "&7Добавьте в бочку с суслом");
    }

    private static final Map<String, String> VANILLA_NAMES = Map.ofEntries(
            Map.entry("wheat", "Пшеница"),
            Map.entry("sugar", "Сахар"),
            Map.entry("apple", "Яблоко"),
            Map.entry("sweet_berries", "Сладкие ягоды"),
            Map.entry("glow_berries", "Светящиеся ягоды"),
            Map.entry("honey_bottle", "Бутылочка мёда"),
            Map.entry("potato", "Картофель"),
            Map.entry("sugar_cane", "Сахарный тростник"),
            Map.entry("cocoa_beans", "Какао-бобы"),
            Map.entry("dandelion", "Одуванчик"),
            Map.entry("pumpkin", "Тыква"),
            Map.entry("cactus", "Кактус")
    );

    public static final String NAMESPACE = "khmel";

    private final Drinks drinks;

    public final NamespacedKey keyId;
    public final NamespacedKey keyDrink;
    public final NamespacedKey keyStage;
    public final NamespacedKey keyQuality;
    public final NamespacedKey keyCharges;
    public final NamespacedKey keyFlavor;
    public final NamespacedKey keyGuideOwned;

    public Items(Drinks drinks) {
        this.drinks = drinks;
        this.keyId = new NamespacedKey(NAMESPACE, "item");
        this.keyDrink = new NamespacedKey(NAMESPACE, "drink");
        this.keyStage = new NamespacedKey(NAMESPACE, "stage");
        this.keyQuality = new NamespacedKey(NAMESPACE, "quality");
        this.keyCharges = new NamespacedKey(NAMESPACE, "charges");
        this.keyFlavor = new NamespacedKey(NAMESPACE, "flavor");
        this.keyGuideOwned = new NamespacedKey(NAMESPACE, "guide_owned");
    }

    private static void raw(String id, String name, Material base, String lore) {
        RAW.put(id, new RawDef(id, name, base, lore));
    }

    // ------------------------------------------------------------------ создание предметов

    private ItemStack build(String id, String model, String name, Material base, int amount,
                            List<String> lore, Integer potionColor, Integer maxStack) {
        ItemStack stack = new ItemStack(base, amount);
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof PotionMeta pm) {
            pm.setBasePotionType(PotionType.WATER);
            pm.clearCustomEffects();
            if (potionColor != null) {
                pm.setColor(org.bukkit.Color.fromRGB(potionColor));
            }
        }
        meta.displayName(Text.c(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore.stream().map(Text::c).toList());
        }
        meta.setItemModel(new NamespacedKey(NAMESPACE, model));
        if (maxStack != null) {
            meta.setMaxStackSize(maxStack);
        } else if (base == Material.POTION) {
            // Бутылки плагина должны складываться в стопку, иначе порции из котла/бочки не влезут в один слот.
            meta.setMaxStackSize(64);
        }
        meta.getPersistentDataContainer().set(keyId, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        if (id.equals("cigarette") || id.equals("cigar") || id.equals("joint") || id.equals("mouthpiece")
                || (id.startsWith("hookah_") && !id.equals("hookah_empty"))) {
            SmokingUse.makeUsable(stack);
        }
        return stack;
    }

    public ItemStack raw(String id, int amount) {
        RawDef def = RAW.get(id);
        if (def == null) throw new IllegalArgumentException("Неизвестное сырьё: " + id);
        return build(def.id(), def.id(), def.name(), def.base(), amount, List.of(def.lore()), null, null);
    }

    public ItemStack must(Drink d, Quality q, int amount) {
        ItemStack stack = build("must", "must", "&eСусло &7— " + d.category().color() + d.name(), Material.POTION, amount,
                List.of("&7Перелейте в бочку и добавьте дрожжи", "&7Качество варки: " + q.color() + q.display()),
                0xD9C48A, null);
        stack.editMeta(m -> {
            m.getPersistentDataContainer().set(keyDrink, PersistentDataType.STRING, d.id());
            m.getPersistentDataContainer().set(keyQuality, PersistentDataType.STRING, q.name());
        });
        return stack;
    }

    public ItemStack braga(Drink d, Quality q, int amount) {
        ItemStack stack = build("braga", "braga", "&6Брага &7— " + d.category().color() + d.name(), Material.POTION, amount,
                List.of("&7Перегоните в котле над огнём", "&7Качество браги: " + q.color() + q.display()),
                0x8A7A55, null);
        stack.editMeta(m -> {
            m.getPersistentDataContainer().set(keyDrink, PersistentDataType.STRING, d.id());
            m.getPersistentDataContainer().set(keyQuality, PersistentDataType.STRING, q.name());
        });
        return stack;
    }

    public ItemStack drink(Drink d, Quality q, boolean young, int amount) {
        List<String> lore = new ArrayList<>();
        lore.add("&7Категория: " + d.category().color() + d.category().display());
        if (d.abv() > 0) lore.add("&7Крепость: &f" + d.abvText());
        lore.add("&7Качество: " + q.color() + q.display());
        if (young) {
            lore.add("&eМолодое — нужна выдержка в бочке");
            lore.add("&7Выдержка: &f" + d.ageYears() + " лет");
        } else {
            lore.add("&8ПКМ — выпить");
        }
        String name = young ? "&7Молодое: &f" + d.name() : d.category().color() + d.name();
        ItemStack stack = build(d.itemId(), d.itemId(), name, Material.POTION, amount, lore, d.color(), null);
        stack.editMeta(m -> {
            m.getPersistentDataContainer().set(keyDrink, PersistentDataType.STRING, d.id());
            m.getPersistentDataContainer().set(keyStage, PersistentDataType.STRING, young ? "young" : "final");
            m.getPersistentDataContainer().set(keyQuality, PersistentDataType.STRING, q.name());
        });
        DrinkTooltip.apply(stack, d, young);
        return stack;
    }

    public ItemStack vinegar(int amount) {
        return build("vinegar", "vinegar", "&7Уксус", Material.POTION, amount,
                List.of("&7Так бывает, если брожение перегрелось", "&8ПКМ — выпить (если очень надо)"),
                0xB8C4A0, null);
    }

    public ItemStack cigarette() {
        return build("cigarette", "cigarette", "&fСигарета", Material.PAPER, 1,
                List.of("&7ПКМ — закурить", "&7Даёт бодрость на несколько секунд"), null, 64);
    }

    public ItemStack joint() {
        return build("joint", "joint", "&aКосяк", Material.PAPER, 1,
                List.of("&7ПКМ — закурить", "&7Расслабляет и замедляет"), null, 64);
    }

    public ItemStack cigar() {
        return build("cigar", "cigar", "&6Сигара", Material.PAPER, 1,
                List.of("&7ПКМ — раскурить", "&7Бодрит и греет дольше сигареты"), null, 64);
    }

    public ItemStack cigaretteWithAmount(int amount) {
        return withAmount(cigarette(), amount);
    }

    public ItemStack jointWithAmount(int amount) {
        return withAmount(joint(), amount);
    }

    public ItemStack cigarWithAmount(int amount) {
        return withAmount(cigar(), amount);
    }

    public ItemStack hookahEmpty() {
        return build("hookah_empty", "hookah_empty", "&6Кальян &7(пустой)", Material.PAPER, 1,
                List.of("&7Заправьте табачной крошкой и вкусом:", "&7мята, ягоды или мёд"), null, 1);
    }

    public ItemStack hookah(String flavor, int charges) {
        String id = "hookah_" + flavor;
        ItemStack stack = build(id, id, hookahName(flavor), Material.PAPER, 1, hookahLore(charges), null, 1);
        stack.editMeta(m -> {
            m.getPersistentDataContainer().set(keyCharges, PersistentDataType.INTEGER, charges);
            m.getPersistentDataContainer().set(keyFlavor, PersistentDataType.STRING, flavor);
        });
        return stack;
    }

    public void setHookahCharges(ItemStack hookah, int charges) {
        hookah.editMeta(m -> {
            m.getPersistentDataContainer().set(keyCharges, PersistentDataType.INTEGER, charges);
            m.lore(hookahLore(charges).stream().map(Text::c).toList());
        });
    }

    private static List<String> hookahLore(int charges) {
        return List.of("&7Затяжек осталось: &f" + Math.max(0, charges), "&8ПКМ — сделать затяжку");
    }

    public static String hookahName(String flavor) {
        return switch (flavor) {
            case "mint" -> "&bКальян &7(мятный)";
            case "berry" -> "&dКальян &7(ягодный)";
            case "honey" -> "&6Кальян &7(медовый)";
            case "apple" -> "&cКальян &7(яблочный)";
            case "choco" -> "&6Кальян &7(шоколадный)";
            case "glow" -> "&aКальян &7(светящийся)";
            case "juniper" -> "&2Кальян &7(хвойный)";
            case "grape" -> "&dКальян &7(виноградный)";
            case "melon" -> "&aКальян &7(дынный)";
            default -> "&6Кальян &7(табачный)";
        };
    }

    // ------------------------------------------------------------------ чтение данных

    public String idOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        return stack.getPersistentDataContainer().get(keyId, PersistentDataType.STRING);
    }

    public String drinkIdOf(ItemStack stack) {
        if (stack == null) return null;
        return stack.getPersistentDataContainer().get(keyDrink, PersistentDataType.STRING);
    }

    public Quality qualityOf(ItemStack stack, Quality fallback) {
        if (stack == null) return fallback;
        return Quality.parse(stack.getPersistentDataContainer().get(keyQuality, PersistentDataType.STRING));
    }

    public String stageOf(ItemStack stack) {
        if (stack == null) return null;
        return stack.getPersistentDataContainer().get(keyStage, PersistentDataType.STRING);
    }

    public int chargesOf(ItemStack stack) {
        if (stack == null) return 0;
        Integer value = stack.getPersistentDataContainer().get(keyCharges, PersistentDataType.INTEGER);
        return value == null ? 0 : value;
    }

    public boolean isPluginItem(ItemStack stack) {
        return idOf(stack) != null;
    }

    /** Токен предмета для рецептов котла. */
    public String tokenOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return "";
        String id = idOf(stack);
        if (id == null) return stack.getType().getKey().getKey();
        if (id.startsWith("drink_")) {
            return "final".equals(stageOf(stack)) ? id : "young_" + id;
        }
        return id;
    }

    public String tokenName(String token) {
        return tokenName(drinks, token);
    }

    public static String tokenName(Drinks drinks, String token) {
        RawDef raw = RAW.get(token);
        if (raw != null) return Text.plain(Text.c(raw.name()));
        if (token.startsWith("drink_")) {
            Drink d = drinks.get(token.substring("drink_".length()));
            if (d != null) return d.name() + " (готовый)";
        }
        String vanilla = VANILLA_NAMES.get(token);
        if (vanilla != null) return vanilla;
        return token;
    }

    /** Выдать предметы игроку; лишнее уронить рядом с dropAt. */
    public void give(Player player, Location dropAt, ItemStack... stacks) {
        if (stacks.length == 0) return;
        Map<Integer, ItemStack> left = player.getInventory().addItem(stacks);
        if (left.isEmpty()) return;
        for (ItemStack s : left.values()) {
            dropAt.getWorld().dropItemNaturally(dropAt.clone().add(0, 0.5, 0), s);
        }
    }

    /** Создать предмет по id для команды /khmel give. */
    public ItemStack fromId(String token, int amount) {
        ItemStack extra = Extras.fromId(this, token, amount);
        if (extra != null) return extra;
        if (RAW.containsKey(token)) return raw(token, amount);
        if (token.equals("cigarette")) return withAmount(cigarette(), amount);
        if (token.equals("joint")) return withAmount(joint(), amount);
        if (token.equals("cigar")) return withAmount(cigar(), amount);
        if (token.equals("hookah_empty")) return hookahEmpty();
        if (token.equals("hookah_tobacco")) return hookah("tobacco", 24);
        if (token.equals("hookah_mint")) return hookah("mint", 24);
        if (token.equals("hookah_berry")) return hookah("berry", 24);
        if (token.equals("hookah_honey")) return hookah("honey", 24);
        if (token.equals("hookah_apple")) return hookah("apple", 24);
        if (token.equals("hookah_choco")) return hookah("choco", 24);
        if (token.equals("hookah_glow")) return hookah("glow", 24);
        if (token.equals("hookah_juniper")) return hookah("juniper", 24);
        if (token.equals("hookah_grape")) return hookah("grape", 24);
        if (token.equals("hookah_melon")) return hookah("melon", 24);
        if (token.equals("okurok")) {
            return build("okurok", "okurok", "&8Окурок", Material.PAPER,
                    Math.max(1, Math.min(amount, 64)),
                    List.of("&7Остался после выкуренной сигареты", "&8Просто мусор"), null, null);
        }
        if (token.equals("mouthpiece")) {
            return build("mouthpiece", "mouthpiece", "&eМундштук", Material.PAPER,
                    Math.max(1, Math.min(amount, 64)),
                    List.of("&7Возьмите в руку и ПКМ по кальяну",
                            "&7Или держите во второй руке с кальяном"), null, 64);
        }
        if (token.equals("thermometer")) {
            ItemStack stack = build("thermometer", "thermometer", "&6Термометр", Material.FILLED_MAP, 1,
                    List.of("&7Показывает температуру и влажность",
                            "&7В рамке — замер там, где висит",
                            "&7В руке — замер вокруг игрока"), null, 1);
            if (stack.getItemMeta() instanceof MapMeta mapMeta) {
                mapMeta.setMapView(Thermometer.mapView());
                stack.setItemMeta(mapMeta);
            }
            return stack;
        }
        if (token.startsWith("broom_")) return Brooms.item(token);
        if (token.equals("vinegar")) return vinegar(amount);
        if (token.startsWith("must:")) {
            Drink d = drinks.get(token.substring(5));
            return d == null ? null : must(d, Quality.NORMAL, amount);
        }
        if (token.startsWith("braga:")) {
            Drink d = drinks.get(token.substring(6));
            return d == null ? null : braga(d, Quality.NORMAL, amount);
        }
        if (token.startsWith("young:")) {
            Drink d = drinks.get(token.substring(6));
            return d == null || d.ageYears() <= 0 ? null : drink(d, Quality.NORMAL, true, amount);
        }
        String drinkId = token.startsWith("drink_") ? token.substring(6) : token;
        Drink d = drinks.get(drinkId);
        return d == null ? null : drink(d, Quality.NORMAL, false, amount);
    }

    private static ItemStack withAmount(ItemStack stack, int amount) {
        stack.setAmount(Math.max(1, Math.min(amount, 64)));
        return stack;
    }
}
