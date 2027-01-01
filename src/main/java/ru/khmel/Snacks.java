package ru.khmel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmokingRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

/** Закуски, рассол, змеевик и банный скраб: предметы, рецепты и эффекты. */
public final class Snacks implements Listener {
    private static final NamespacedKey KEY_ID = new NamespacedKey("khmel", "item");
    private static final List<NamespacedKey> RECIPES = new ArrayList<>();
    private static KhmelPlugin plugin;
    private static Snacks listener;

    private Snacks() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        if (listener != null) return;
        listener = new Snacks();
        Bukkit.getPluginManager().registerEvents(listener, owner);
        registerRecipes();
        registerAchievements(owner);
    }

    public static synchronized void uninstall() {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        for (NamespacedKey key : RECIPES) Bukkit.removeRecipe(key);
        RECIPES.clear();
        plugin = null;
    }

    // ------------------------------------------------------------------ предметы

    private static ItemStack make(String id, String model, String name, Material base, int maxStack, int amount, String... lore) {
        ItemStack stack = new ItemStack(base, Math.max(1, Math.min(amount, Math.max(1, maxStack))));
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof PotionMeta pm) {
            pm.setBasePotionType(PotionType.WATER);
            pm.clearCustomEffects();
            if ("pickle_juice".equals(id)) pm.setColor(Color.fromRGB(0xB8D46A));
        }
        meta.displayName(Text.c(name));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(Text.c(line));
        meta.lore(lines);
        meta.setItemModel(new NamespacedKey("khmel", model));
        if (maxStack > 1) meta.setMaxStackSize(maxStack);
        meta.getPersistentDataContainer().set(KEY_ID, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack pickles(int amount) {
        return make("pickles", "pickles", "&aСолёные огурцы", Material.DRIED_KELP, 64, amount,
                "&7Хрустящая закуска под всё крепкое", "&7Снимает &f8% &7опьянения и похмелья");
    }

    public static ItemStack pickleJuice(int amount) {
        return make("pickle_juice", "pickle_juice", "&aОгуречный рассол", Material.POTION, 8, amount,
                "&7Народное средство от похмелья", "&7Снимает &f45% &7опьянения и похмелья,",
                "&7прогоняет белочку и тошноту");
    }

    public static ItemStack salo(int amount) {
        return make("salo", "salo", "&fСало с чесноком", Material.COOKED_PORKCHOP, 64, amount,
                "&7Нарезано тонко, как положено", "&7Снимает &f6% &7опьянения, даёт поглощение");
    }

    public static ItemStack croutons(int amount) {
        return make("croutons", "croutons", "&6Сухарики", Material.BREAD, 64, amount,
                "&7С чесноком и солью", "&7Снимает &f5% &7опьянения, бодрит на 10 с");
    }

    public static ItemStack smokedMeat(int amount) {
        return make("smoked_meat", "smoked_meat", "&cКопчёное мясо", Material.COOKED_BEEF, 64, amount,
                "&7Пахнет костром и коптильней", "&7Снимает &f10% &7опьянения, регенерация");
    }

    public static ItemStack shashlik(int amount) {
        return make("shashlik", "shashlik", "&6Шашлык", Material.COOKED_MUTTON, 64, amount,
                "&7С дымком, прямо с шампура", "&7Снимает &f8% &7опьянения, регенерация 8 с");
    }

    public static ItemStack fishSoup(int amount) {
        return make("fish_soup", "fish_soup", "&bУха", Material.MUSHROOM_STEW, 1, amount,
                "&7Наваристая, с дымком", "&7Снимает &f12% &7опьянения и похмелья, регенерация");
    }

    public static ItemStack stillCoil(int amount) {
        return make("still_coil", "still_coil", "&6Медный змеевик", Material.COPPER_INGOT, 16, amount,
                "&7ПКМ по котлу — поставить самогонный аппарат",
                "&7Варка и перегонка идут на &f50% &7быстрее");
    }

    public static ItemStack bathScrub(int amount) {
        return make("bath_scrub", "bath_scrub", "&6Медовый банный скраб", Material.PAPER, 16, amount,
                "&7ПКМ — натереться в бане",
                "&7Снимает тошноту и слабость, регенерация");
    }

    public static ItemStack fromId(Items items, String token, int amount) {
        if (token == null) return null;
        ItemStack extra = Cellar.fromId(items, token, amount);
        if (extra != null) return extra;
        if ("pickles".equals(token)) return pickles(amount);
        if ("pickle_juice".equals(token)) return pickleJuice(amount);
        if ("salo".equals(token)) return salo(amount);
        if ("croutons".equals(token)) return croutons(amount);
        if ("smoked_meat".equals(token)) return smokedMeat(amount);
        if ("shashlik".equals(token)) return shashlik(amount);
        if ("fish_soup".equals(token)) return fishSoup(amount);
        if ("still_coil".equals(token)) return stillCoil(amount);
        if ("bath_scrub".equals(token)) return bathScrub(amount);
        if ("kill_totem".equals(token)) return SpawnerKiller.totem(amount);
        return null;
    }

    // ------------------------------------------------------------------ рецепты

    private static void put(NamespacedKey key, Recipe recipe) {
        Bukkit.removeRecipe(key);
        Bukkit.addRecipe(recipe);
        RECIPES.add(key);
    }

    private static ShapelessRecipe shapeless(String name, ItemStack result) {
        ShapelessRecipe recipe = new ShapelessRecipe(new NamespacedKey("khmel", name), result);
        recipe.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        return recipe;
    }

    private static void registerRecipes() {
        put(new NamespacedKey("khmel", "pickles"), shapeless("pickles", pickles(2))
                .addIngredient(2, Material.SEA_PICKLE).addIngredient(Material.SUGAR));
        put(new NamespacedKey("khmel", "salo"), shapeless("salo", salo(2))
                .addIngredient(Material.COOKED_PORKCHOP).addIngredient(Material.WHEAT));
        put(new NamespacedKey("khmel", "croutons"), shapeless("croutons", croutons(3))
                .addIngredient(Material.BREAD));
        put(new NamespacedKey("khmel", "shashlik"), shapeless("shashlik", shashlik(2))
                .addIngredient(Material.COOKED_BEEF).addIngredient(Material.STICK).addIngredient(Material.WHEAT));
        put(new NamespacedKey("khmel", "fish_soup"), shapeless("fish_soup", fishSoup(1))
                .addIngredient(Material.COOKED_COD).addIngredient(Material.BOWL)
                .addIngredient(Material.DRIED_KELP).addIngredient(Material.CARROT));
        put(new NamespacedKey("khmel", "pickle_juice"), shapeless("pickle_juice", pickleJuice(1))
                .addIngredient(new RecipeChoice.ExactChoice(pickles(1))).addIngredient(Material.GLASS_BOTTLE));
        put(new NamespacedKey("khmel", "still_coil"), shapeless("still_coil", stillCoil(1))
                .addIngredient(3, Material.COPPER_INGOT).addIngredient(Material.IRON_INGOT));
        put(new NamespacedKey("khmel", "bath_scrub"), shapeless("bath_scrub", bathScrub(2))
                .addIngredient(Material.HONEY_BOTTLE).addIngredient(Material.SUGAR).addIngredient(Material.WHEAT));
        SmokingRecipe smoked = new SmokingRecipe(new NamespacedKey("khmel", "smoked_meat"), smokedMeat(1),
                new RecipeChoice.MaterialChoice(Material.BEEF), 0.1f, 100);
        smoked.setCategory(org.bukkit.inventory.recipe.CookingBookCategory.MISC);
        put(new NamespacedKey("khmel", "smoked_meat"), smoked);
    }

    private static void registerAchievements(KhmelPlugin owner) {
        try {
            Field field = StatsManager.class.getDeclaredField("ACHIEVEMENTS");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, String[]> map = (Map<String, String[]>) field.get(null);
            map.put("snack", new String[]{"Закусь", "попробовать закуску"});
            map.put("pickle_juice", new String[]{"Рассол-спаситель", "снять похмелье рассолом"});
            map.put("still", new String[]{"Самогонщик", "установить медный змеевик на котёл"});
            map.put("cold_plunge", new String[]{"Морж", "окунуться в воду после пара"});
            map.put("belochka", new String[]{"Белочка пришла", "поймать белую горячку"});
        } catch (Throwable t) {
            owner.getLogger().warning("Не удалось добавить достижения закусок: " + t);
        }
    }

    // ------------------------------------------------------------------ поедание

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (plugin == null || item == null) return;
        String id = plugin.items().idOf(item);
        if (id == null) return;
        Player player = event.getPlayer();
        if ("pickles".equals(id)) {
            sober(player, 8, "Солёные огурцы");
            StatsManager.grant(player, "snack");
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.5f, 1.3f);
        } else if ("salo".equals(id)) {
            sober(player, 6, "Сало");
            effect(player, PotionEffectType.ABSORPTION, 15);
            StatsManager.grant(player, "snack");
        } else if ("croutons".equals(id)) {
            sober(player, 5, "Сухарики");
            effect(player, PotionEffectType.SPEED, 10);
            StatsManager.grant(player, "snack");
        } else if ("smoked_meat".equals(id)) {
            sober(player, 10, "Копчёное мясо");
            effect(player, PotionEffectType.REGENERATION, 6);
            StatsManager.grant(player, "snack");
        } else if ("shashlik".equals(id)) {
            sober(player, 8, "Шашлык");
            effect(player, PotionEffectType.REGENERATION, 8);
            StatsManager.grant(player, "snack");
        } else if ("fish_soup".equals(id)) {
            sober(player, 12, "Уха");
            effect(player, PotionEffectType.REGENERATION, 10);
            StatsManager.grant(player, "snack");
        } else if ("pickle_juice".equals(id)) {
            sober(player, 45, "Рассол");
            Belochka.stop(player);
            player.removePotionEffect(PotionEffectType.NAUSEA);
            StatsManager.grant(player, "pickle_juice");
            Text.send(player, "&aРассол! &7Отпустило, даже белочка убежала.");
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.7f, 0.8f);
        }
    }

    private static void effect(Player player, PotionEffectType type, int seconds) {
        player.addPotionEffect(new PotionEffect(type, seconds * 20, 0, true, true, true));
    }

    private static void sober(Player player, int amount, String cause) {
        try {
            Field instField = DrunkManager.class.getDeclaredField("instance");
            instField.setAccessible(true);
            Object manager = instField.get(null);
            if (manager == null) return;
            Method method = DrunkManager.class.getDeclaredMethod("sober", Player.class, int.class, String.class);
            method.setAccessible(true);
            method.invoke(manager, player, amount, cause);
        } catch (Throwable ignored) {
        }
    }
}
