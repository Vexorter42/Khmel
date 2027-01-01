package ru.khmel;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmokingRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class KhmelPlugin extends JavaPlugin implements Listener {
    private Drinks drinks;
    private Items items;
    private BarrelManager barrels;
    private CauldronManager cauldrons;
    private Crops crops;
    private final List<NamespacedKey> recipeKeys = new ArrayList<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        drinks = new Drinks();
        items = new Items(drinks);
        barrels = new BarrelManager(this);
        cauldrons = new CauldronManager(this);
        crops = new Crops(this);

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(barrels, this);
        getServer().getPluginManager().registerEvents(cauldrons, this);
        getServer().getPluginManager().registerEvents(crops, this);
        getServer().getPluginManager().registerEvents(new ForageListener(this), this);
        getServer().getPluginManager().registerEvents(new ConsumeListener(this), this);
        getServer().getPluginManager().registerEvents(new SmokingListener(this), this);

        KhmelCommand command = new KhmelCommand(this);
        PluginCommand pluginCommand = getCommand("khmel");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }

        registerRecipes();
        getServer().getPluginManager().registerEvents(new RecipeUnlocker(this), this);
        ItemMigrationTask.start(this);
        barrels.start();
        cauldrons.start();
        crops.start();
        Thermometer.start(this);
        DrunkManager.start(this);
        DrunkStumble.start(this);
        DrunkStandStumble.start(this);
        SaunaSteam.start(this);
        HookahManager.start(this);
        AdminPanel.start(this);
        GuideGui.start(this);
        HologramManager.start(this);
        StatsManager.start(this);
        SmokeAmbience.start(this);
        Brooms.start(this);
        Extras.install(this);
        Cellar.install(this);
        BanyaPairing.install(this);
        SpawnerKiller.install(this);
        UpdateNotifier.start(this);
        getLogger().info("Хмель включён. Напитков: " + drinks.all().size() + ", рецептов: " + recipeKeys.size());
    }

    @Override
    public void onDisable() {
        UpdateNotifier.stop();
        SpawnerKiller.uninstall();
        BanyaPairing.uninstall();
        Cellar.uninstall();
        Extras.uninstall();
        GuideGui.stop();
        ItemMigrationTask.stop();
        Brooms.stop();
        SmokeAmbience.stop();
        StatsManager.stop();
        HologramManager.stop();
        Thermometer.stop();
        DrunkManager.stop();
        DrunkStumble.stop();
        DrunkStandStumble.stop();
        SaunaSteam.stop();
        HookahManager.stop();
        AdminPanel.stop();
        if (barrels != null) barrels.stop();
        if (cauldrons != null) cauldrons.stop();
        if (crops != null) crops.stop();
        for (NamespacedKey key : recipeKeys) {
            Bukkit.removeRecipe(key);
        }
        recipeKeys.clear();
    }

    public void reloadAll() {
        reloadConfig();
    }

    public Drinks drinks() {
        return drinks;
    }

    public Items items() {
        return items;
    }

    public BarrelManager barrels() {
        return barrels;
    }

    public CauldronManager cauldrons() {
        return cauldrons;
    }

    public int agingYearMinutes() {
        return Math.max(1, getConfig().getInt("aging-year-minutes", 20));
    }

    public int agingYearSeconds() {
        return agingYearMinutes() * 60;
    }

    public int distillSeconds() {
        return Math.max(1, getConfig().getInt("distill-seconds", 45));
    }

    public int boilPortions() {
        return Math.max(1, Math.min(9, getConfig().getInt("boil-portions", 2)));
    }

    public int barrelCapacity() {
        return Math.max(1, Math.min(27, getConfig().getInt("barrel-capacity", 27)));
    }

    public double fermentSpeed() {
        return Math.max(0.1, getConfig().getDouble("ferment-speed", 1.0));
    }

    public double agingSpeed() {
        return Math.max(0.1, getConfig().getDouble("aging-speed", 1.0));
    }

    public boolean giveGuideOnFirstJoin() {
        return getConfig().getBoolean("give-guide-on-first-join", true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        // Старые книги хранят прежние страницы в предмете — обновляем их при входе.
        ItemStack fresh = GuideBook.create(drinks, agingYearMinutes());
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            if (GuideBook.isGuideBook(inventory.getItem(i))) {
                inventory.setItem(i, fresh.clone());
            }
        }
        ItemMigration.fix(player, items);
        if (!giveGuideOnFirstJoin()) return;
        if (player.getPersistentDataContainer().has(items.keyGuideOwned, PersistentDataType.BYTE)) return;
        player.getPersistentDataContainer().set(items.keyGuideOwned, PersistentDataType.BYTE, (byte) 1);
        items.give(player, player.getLocation(), fresh);
        Text.send(player, "&6Хмель: &7вы получили &fКнигу хмелевара&7 — ПКМ по ней открывает справочник, или &f/khmel guide");
    }

    // ------------------------------------------------------------------ рецепты

    private NamespacedKey key(String name) {
        return new NamespacedKey(this, name);
    }

    private void put(Recipe recipe) {
        if (!(recipe instanceof org.bukkit.Keyed keyed)) {
            throw new IllegalArgumentException("Рецепт без ключа: " + recipe);
        }
        NamespacedKey recipeKey = keyed.getKey();
        Bukkit.removeRecipe(recipeKey);
        Bukkit.addRecipe(recipe);
        recipeKeys.add(recipeKey);
    }

    private void addCooking(String base, ItemStack result, RecipeChoice input) {
        FurnaceRecipe furnace = new FurnaceRecipe(key(base + "_furnace"), result, input, 0.1f, 200);
        furnace.setCategory(org.bukkit.inventory.recipe.CookingBookCategory.MISC);
        put(furnace);
        SmokingRecipe smoker = new SmokingRecipe(key(base + "_smoker"), result, input, 0.1f, 100);
        smoker.setCategory(org.bukkit.inventory.recipe.CookingBookCategory.MISC);
        put(smoker);
    }

    private ShapelessRecipe shapeless(String name, ItemStack result) {
        ShapelessRecipe recipe = new ShapelessRecipe(key(name), result);
        recipe.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        return recipe;
    }

    private ShapedRecipe shaped(String name, ItemStack result) {
        ShapedRecipe recipe = new ShapedRecipe(key(name), result);
        recipe.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        return recipe;
    }

    private void registerRecipes() {
        addCooking("malt", items.raw("malt", 1), new RecipeChoice.MaterialChoice(org.bukkit.Material.WHEAT));
        addCooking("dark_malt", items.raw("dark_malt", 1), new RecipeChoice.ExactChoice(items.raw("malt", 1)));
        addCooking("dried_tobacco", items.raw("dried_tobacco", 1), new RecipeChoice.ExactChoice(items.raw("tobacco_leaf", 1)));
        addCooking("dried_herb", items.raw("dried_herb", 1), new RecipeChoice.ExactChoice(items.raw("hemp", 1)));

        put(shapeless("yeast", items.raw("yeast", 2))
                .addIngredient(org.bukkit.Material.SUGAR)
                .addIngredient(org.bukkit.Material.WHEAT));

        put(shapeless("cigarette", items.cigaretteWithAmount(4))
                .addIngredient(org.bukkit.Material.PAPER)
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1))));

        put(shapeless("cigar", items.cigarWithAmount(1))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("dried_tobacco", 1)))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("dried_tobacco", 1))));

        put(shapeless("joint", items.jointWithAmount(2))
                .addIngredient(org.bukkit.Material.PAPER)
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("dried_herb", 1))));

        put(shapeless("hookah_empty", items.hookahEmpty())
                .addIngredient(org.bukkit.Material.COPPER_INGOT)
                .addIngredient(org.bukkit.Material.COPPER_INGOT)
                .addIngredient(org.bukkit.Material.COPPER_INGOT)
                .addIngredient(org.bukkit.Material.GLASS_BOTTLE));

        put(shapeless("hookah_tobacco", items.hookah("tobacco", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1))));

        put(shapeless("hookah_mint", items.hookah("mint", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("mint", 1))));

        put(shapeless("hookah_berry", items.hookah("berry", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(org.bukkit.Material.SWEET_BERRIES));

        put(shapeless("hookah_honey", items.hookah("honey", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(org.bukkit.Material.HONEY_BOTTLE));

        put(shapeless("hookah_apple", items.hookah("apple", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(org.bukkit.Material.APPLE));

        put(shapeless("hookah_choco", items.hookah("choco", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(org.bukkit.Material.COCOA_BEANS));

        put(shapeless("hookah_glow", items.hookah("glow", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(org.bukkit.Material.GLOW_BERRIES));

        put(shapeless("hookah_juniper", items.hookah("juniper", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("juniper", 1))));

        put(shapeless("hookah_grape", items.hookah("grape", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("grapes", 1))));

        put(shapeless("hookah_melon", items.hookah("melon", 24))
                .addIngredient(new RecipeChoice.ExactChoice(items.hookahEmpty()))
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("tobacco_crumbs", 1)))
                .addIngredient(org.bukkit.Material.MELON_SLICE));

        put(shapeless("mouthpiece", items.fromId("mouthpiece", 4))
                .addIngredient(org.bukkit.Material.GLASS)
                .addIngredient(org.bukkit.Material.COPPER_INGOT));

        put(shaped("broom_birch", Brooms.item("broom_birch"))
                .shape("L  ", " L ", "  S")
                .setIngredient('L', org.bukkit.Material.BIRCH_LEAVES)
                .setIngredient('S', org.bukkit.Material.STRING));
        put(shaped("broom_birch_alt", Brooms.item("broom_birch"))
                .shape("  L", " L ", "S  ")
                .setIngredient('L', org.bukkit.Material.BIRCH_LEAVES)
                .setIngredient('S', org.bukkit.Material.STRING));
        put(shaped("broom_oak", Brooms.item("broom_oak"))
                .shape("L  ", " L ", "  S")
                .setIngredient('L', org.bukkit.Material.OAK_LEAVES)
                .setIngredient('S', org.bukkit.Material.STRING));
        put(shaped("broom_oak_alt", Brooms.item("broom_oak"))
                .shape("  L", " L ", "S  ")
                .setIngredient('L', org.bukkit.Material.OAK_LEAVES)
                .setIngredient('S', org.bukkit.Material.STRING));
        put(shaped("broom_juniper", Brooms.item("broom_juniper"))
                .shape("L  ", " L ", "  S")
                .setIngredient('L', org.bukkit.Material.SPRUCE_LEAVES)
                .setIngredient('S', org.bukkit.Material.STRING));
        put(shaped("broom_juniper_alt", Brooms.item("broom_juniper"))
                .shape("  L", " L ", "S  ")
                .setIngredient('L', org.bukkit.Material.SPRUCE_LEAVES)
                .setIngredient('S', org.bukkit.Material.STRING));

        put(shapeless("guide_book", GuideBook.create(drinks, agingYearMinutes()))
                .addIngredient(org.bukkit.Material.BOOK)
                .addIngredient(new RecipeChoice.ExactChoice(items.raw("hops", 1)))
                .addIngredient(org.bukkit.Material.PAPER));
    }
}
