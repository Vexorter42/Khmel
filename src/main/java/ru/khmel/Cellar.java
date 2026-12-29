package ru.khmel;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Дубовый бочонок и винный стеллаж: выдержка бутылок вне большой бочки, плюс жареные грибы. */
public final class Cellar implements Listener {
    private static final NamespacedKey KEY_ID = new NamespacedKey("khmel", "item");
    private static final List<NamespacedKey> RECIPES = new ArrayList<>();
    private static KhmelPlugin plugin;
    private static Cellar listener;
    private static File file;
    private static YamlConfiguration data = new YamlConfiguration();

    private Cellar() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        if (listener != null) return;
        file = new File(owner.getDataFolder(), "wine.yml");
        try {
            data = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        } catch (Throwable t) {
            data = new YamlConfiguration();
        }
        listener = new Cellar();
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
        save();
        plugin = null;
    }

    // ------------------------------------------------------------------ предметы

    private static ItemStack make(String id, String name, Material base, String... lore) {
        ItemStack stack = new ItemStack(base, 1);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.c(name));
        List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(Text.c(line));
        meta.lore(lines);
        meta.getPersistentDataContainer().set(KEY_ID, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack mushrooms(int amount) {
        ItemStack stack = make("mushrooms", "&6Жареные грибы", Material.MUSHROOM_STEW,
                "&7С картошкой и луком, со сковороды", "&7Снимает 6% опьянения, регенерация");
        stack.setAmount(Math.max(1, Math.min(1, amount)));
        return stack;
    }

    public static ItemStack oakKeg(int amount) {
        ItemStack stack = make("oak_keg", "&6Дубовый бочонок", Material.BARREL,
                "&7Поставь и ПКМ бутылкой на выдержке —",
                "&7бочонок выдержит её и поднимет сорт на ступень",
                "&7Готовая бутылка: ПКМ пустой рукой");
        stack.setAmount(Math.max(1, Math.min(64, amount)));
        return stack;
    }

    public static ItemStack wineRack(int amount) {
        ItemStack stack = make("wine_rack", "&6Винный стеллаж", Material.CHISELED_BOOKSHELF,
                "&7Стеллаж на 9 бутылок: ставит на выдержку",
                "&7и поднимает сорт. ПКМ пустой рукой —",
                "&7забрать готовые бутылки");
        stack.setAmount(Math.max(1, Math.min(64, amount)));
        return stack;
    }

    public static ItemStack fromId(Items items, String token, int amount) {
        if (token == null) return null;
        if ("mushrooms".equals(token)) return mushrooms(amount);
        if ("oak_keg".equals(token)) return oakKeg(amount);
        if ("wine_rack".equals(token)) return wineRack(amount);
        return null;
    }

    // ------------------------------------------------------------------ рецепты

    private static void put(NamespacedKey key, Recipe recipe) {
        Bukkit.removeRecipe(key);
        Bukkit.addRecipe(recipe);
        RECIPES.add(key);
    }

    private static void registerRecipes() {
        NamespacedKey mk = new NamespacedKey("khmel", "mushrooms");
        ShapelessRecipe mush = new ShapelessRecipe(mk, mushrooms(1));
        mush.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        mush.addIngredient(2, Material.BROWN_MUSHROOM);
        mush.addIngredient(Material.RED_MUSHROOM);
        mush.addIngredient(Material.BOWL);
        put(mk, mush);

        NamespacedKey kk = new NamespacedKey("khmel", "oak_keg");
        ShapedRecipe keg = new ShapedRecipe(kk, oakKeg(1));
        keg.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        keg.shape("PPP", "PIP", "PPP");
        keg.setIngredient('P', Material.OAK_PLANKS);
        keg.setIngredient('I', Material.IRON_INGOT);
        put(kk, keg);

        NamespacedKey rk = new NamespacedKey("khmel", "wine_rack");
        ShapedRecipe rack = new ShapedRecipe(rk, wineRack(1));
        rack.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        rack.shape("PPP", "G G", "PPP");
        rack.setIngredient('P', Material.OAK_PLANKS);
        rack.setIngredient('G', Material.GLASS);
        put(rk, rack);
    }

    private static void registerAchievements(KhmelPlugin owner) {
        try {
            Field field = StatsManager.class.getDeclaredField("ACHIEVEMENTS");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, String[]> map = (Map<String, String[]>) field.get(null);
            map.put("cellar", new String[]{"Винный погребок", "поставить бутылку на выдержку в бочонок или стеллаж"});
        } catch (Throwable t) {
            owner.getLogger().warning("Не удалось добавить достижение погребка: " + t);
        }
    }

    // ------------------------------------------------------------------ хранение

    private static String safe(Location loc) {
        String w = loc.getWorld() == null ? "world" : loc.getWorld().getName();
        return w.replace(':', '_').replace('.', '_') + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }

    private static void save() {
        if (file == null) return;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            data.save(file);
        } catch (Throwable ignored) {
        }
    }

    private static void consumeOne(Player player, ItemStack hand) {
        if (hand.getAmount() <= 1) player.getInventory().setItemInMainHand(null);
        else hand.setAmount(hand.getAmount() - 1);
    }

    private static boolean isDrinkBottle(Player player, ItemStack hand) {
        if (plugin == null || hand == null) return false;
        String id = plugin.items().idOf(hand);
        if (id == null || !id.startsWith("drink_")) return false;
        return true;
    }

    private static Drink drinkOf(ItemStack stack) {
        if (plugin == null || stack == null) return null;
        String id = plugin.items().drinkIdOf(stack);
        return id == null ? null : plugin.drinks().get(id);
    }

    private static String encode(Drink d, Quality q, long start, long duration, boolean young) {
        return d.id() + "|" + q.name() + "|" + start + "|" + duration + "|" + (young ? "young" : "final");
    }

    private static ItemStack bottleFrom(String drinkId, Quality q, boolean young) {
        Drink d = plugin.drinks().get(drinkId);
        if (d == null) return null;
        return plugin.items().drink(d, q, young, 1);
    }

    // ------------------------------------------------------------------ события

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (plugin == null || event.getItem() == null) return;
        String id = plugin.items().idOf(event.getItem());
        if (!"mushrooms".equals(id)) return;
        Player player = event.getPlayer();
        sober(player, 6, "Жареные грибы");
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 0, true, true, true));
        StatsManager.grant(player, "snack");
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.5f, 1.2f);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (plugin == null) return;
        String id = plugin.items().idOf(event.getItemInHand());
        if (!"oak_keg".equals(id) && !"wine_rack".equals(id)) return;
        String key = safe(event.getBlock().getLocation());
        if ("oak_keg".equals(id)) data.createSection("kegs." + key);
        else data.set("racks." + key, new ArrayList<String>());
        save();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || plugin == null) return;
        Material type = clicked.getType();
        if (type != Material.BARREL && type != Material.CHISELED_BOOKSHELF) return;
        String key = safe(clicked.getLocation());
        boolean keg = type == Material.BARREL && data.isConfigurationSection("kegs." + key);
        boolean rack = type == Material.CHISELED_BOOKSHELF && data.contains("racks." + key);
        if (!keg && !rack) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        Player player = event.getPlayer();
        Location center = clicked.getLocation().add(0.5, 0.8, 0.5);
        if (keg) handleKeg(player, key, center);
        else handleRack(player, key, center);
    }

    private static void handleKeg(Player player, String key, Location center) {
        String path = "kegs." + key;
        ConfigurationSection sec = data.getConfigurationSection(path);
        if (sec == null) sec = data.createSection(path);
        ItemStack hand = player.getInventory().getItemInMainHand();
        String storedId = sec.getString("drink");
        if (storedId == null) {
            if (!isDrinkBottle(player, hand)) {
                Text.send(player, "&7Бочонок пуст. ПКМ бутылкой на выдержке.");
                return;
            }
            Drink d = drinkOf(hand);
            if (d == null) return;
            if (d.ageYears() <= 0) {
                Text.send(player, "&7Этот напиток не выдерживают.");
                return;
            }
            Quality q = plugin.items().qualityOf(hand, Quality.NORMAL);
            boolean young = !"final".equals(plugin.items().stageOf(hand));
            long duration = d.ageSeconds(plugin.agingYearSeconds());
            data.set(path + ".drink", d.id());
            data.set(path + ".quality", q.name());
            data.set(path + ".start", System.currentTimeMillis());
            data.set(path + ".duration", duration);
            data.set(path + ".young", young);
            save();
            consumeOne(player, hand);
            player.getWorld().playSound(center, Sound.BLOCK_BARREL_CLOSE, 0.8f, 1.1f);
            Text.send(player, "&6Бутылка в бочонке. &7Выдержка: " + Text.time((int) duration) + ". Сорт станет выше.");
            StatsManager.grant(player, "cellar");
            return;
        }
        if (hand == null || hand.getType().isAir()) {
            long start = sec.getLong("start");
            long duration = Math.max(1L, sec.getLong("duration"));
            long now = System.currentTimeMillis();
            if (now - start < duration * 1000L) {
                int pct = (int) Math.min(99, Math.max(0, (now - start) * 100 / (duration * 1000L)));
                Text.send(player, "&7Выдерживается: &f" + pct + "% &7(осталось " + Text.time((int) Math.ceil((duration * 1000L - (now - start)) / 1000.0)) + ").");
                return;
            }
            Drink d = plugin.drinks().get(storedId);
            if (d == null) {
                data.set(path, null);
                save();
                return;
            }
            Quality q = Quality.parse(sec.getString("quality")).upgrade();
            ItemStack bottle = bottleFrom(storedId, q, false);
            if (bottle != null) {
                Extras.stampBottles(List.of(bottle), player, d);
                plugin.items().give(player, center, bottle);
            }
            data.set("kegs." + key, null);
            save();
            player.getWorld().playSound(center, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            Text.send(player, "&aГотово: &f" + d.name() + " &7(" + q.color() + q.display() + "&7).");
            return;
        }
        Text.send(player, "&eВ бочонке уже стоит бутылка. ПКМ пустой рукой, когда настоится.");
    }

    private static void handleRack(Player player, String key, Location center) {
        String path = "racks." + key;
        List<String> list = new ArrayList<>(data.getStringList(path));
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand != null && !hand.getType().isAir()) {
            if (!isDrinkBottle(player, hand)) return;
            Drink d = drinkOf(hand);
            if (d == null) return;
            if (d.ageYears() <= 0) {
                Text.send(player, "&7Этот напиток не выдерживают.");
                return;
            }
            if (list.size() >= 9) {
                Text.send(player, "&eСтеллаж заполнен (9/9).");
                return;
            }
            Quality q = plugin.items().qualityOf(hand, Quality.NORMAL);
            boolean young = !"final".equals(plugin.items().stageOf(hand));
            list.add(encode(d, q, System.currentTimeMillis(), d.ageSeconds(plugin.agingYearSeconds()), young));
            data.set(path, list);
            save();
            consumeOne(player, hand);
            player.getWorld().playSound(center, Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 1.2f);
            Text.send(player, "&6Бутылка на стеллаже &7(" + list.size() + "/9&7). Ждём выдержки.");
            StatsManager.grant(player, "cellar");
            return;
        }
        if (list.isEmpty()) {
            Text.send(player, "&7Стеллаж пуст. ПКМ бутылкой на выдержке.");
            return;
        }
        long now = System.currentTimeMillis();
        int taken = 0;
        long soonest = Long.MAX_VALUE;
        Iterator<String> it = list.iterator();
        while (it.hasNext()) {
            String[] p = it.next().split("\\|");
            if (p.length < 5) {
                it.remove();
                continue;
            }
            String drinkId = p[0];
            Quality q = Quality.parse(p[1]);
            long start, duration;
            try {
                start = Long.parseLong(p[2]);
                duration = Math.max(1L, Long.parseLong(p[3]));
            } catch (NumberFormatException e) {
                it.remove();
                continue;
            }
            boolean young = "young".equals(p[4]);
            long left = duration * 1000L - (now - start);
            if (left <= 0) {
                Drink d = plugin.drinks().get(drinkId);
                if (d != null) {
                    ItemStack bottle = bottleFrom(drinkId, q.upgrade(), false);
                    if (bottle != null) {
                        Extras.stampBottles(List.of(bottle), player, d);
                        plugin.items().give(player, center, bottle);
                        taken++;
                    }
                }
                it.remove();
            } else {
                soonest = Math.min(soonest, left);
            }
        }
        data.set(path, list);
        save();
        if (taken > 0) {
            player.getWorld().playSound(center, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            Text.send(player, "&aСо стеллажа забрано бутылок: &f" + taken + "&7.");
        } else {
            Text.send(player, "&7Пока не готово: осталось " + Text.time((int) Math.ceil(soonest / 1000.0)) + ".");
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (plugin == null || event.getBlock() == null || event.getBlock().getWorld() == null) return;
        Block block = event.getBlock();
        String key = safe(block.getLocation());
        Location center = block.getLocation().add(0.5, 0.4, 0.5);
        if (data.isConfigurationSection("kegs." + key)) {
            ConfigurationSection sec = data.getConfigurationSection("kegs." + key);
            String stored = sec == null ? null : sec.getString("drink");
            if (stored != null) {
                Quality q = Quality.parse(sec.getString("quality"));
                boolean young = sec.getBoolean("young", false);
                ItemStack bottle = bottleFrom(stored, q, young);
                if (bottle != null) block.getWorld().dropItemNaturally(center, bottle);
            }
            data.set("kegs." + key, null);
            save();
            event.setDropItems(false);
            block.getWorld().dropItemNaturally(center, oakKeg(1));
            return;
        }
        if (data.contains("racks." + key)) {
            for (String line : data.getStringList("racks." + key)) {
                String[] p = line.split("\\|");
                if (p.length < 5) continue;
                ItemStack bottle = bottleFrom(p[0], Quality.parse(p[1]), "young".equals(p[4]));
                if (bottle != null) block.getWorld().dropItemNaturally(center, bottle);
            }
            data.set("racks." + key, null);
            save();
            event.setDropItems(false);
            block.getWorld().dropItemNaturally(center, wineRack(1));
        }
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
