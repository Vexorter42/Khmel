package ru.khmel;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

/** Тотем забоя: ПКМ по спавнеру — мобы в радиусе 8 блоков умирают от имени владельца. */
public final class SpawnerKiller implements Listener {
    private static final NamespacedKey KEY_ID = new NamespacedKey("khmel", "item");
    private static final NamespacedKey KEY_AUTO = new NamespacedKey("khmel", "autokill");
    private static final List<NamespacedKey> RECIPES = new ArrayList<>();
    private static final double RADIUS = 8.0;
    private static KhmelPlugin plugin;
    private static SpawnerKiller listener;
    private static BukkitTask task;
    private static File file;
    private static YamlConfiguration data = new YamlConfiguration();

    private SpawnerKiller() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        if (listener != null) return;
        file = new File(owner.getDataFolder(), "spawnerkiller.yml");
        try {
            data = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        } catch (Throwable t) {
            data = new YamlConfiguration();
        }
        listener = new SpawnerKiller();
        Bukkit.getPluginManager().registerEvents(listener, owner);
        registerRecipe();
        task = Bukkit.getScheduler().runTaskTimer(owner, SpawnerKiller::tick, 20L, 20L);
    }

    public static synchronized void uninstall() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        for (NamespacedKey key : RECIPES) Bukkit.removeRecipe(key);
        RECIPES.clear();
        save();
        plugin = null;
    }

    // ------------------------------------------------------------------ предмет

    public static ItemStack totem(int amount) {
        ItemStack stack = new ItemStack(Material.NETHER_STAR, Math.max(1, Math.min(16, amount)));
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.c("&cТотем забоя"));
        meta.lore(List.of(
                Text.c("&7ПКМ по спавнеру — включить забой мобов"),
                Text.c("&7в радиусе &f8 &7блоков от имени владельца"),
                Text.c("&8Повторный ПКМ — выключить")));
        meta.getPersistentDataContainer().set(KEY_ID, PersistentDataType.STRING, "kill_totem");
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack fromId(Items items, String token, int amount) {
        if ("kill_totem".equals(token)) return totem(amount);
        return null;
    }

    private static void registerRecipe() {
        NamespacedKey key = new NamespacedKey("khmel", "kill_totem");
        ShapelessRecipe recipe = new ShapelessRecipe(key, totem(1));
        recipe.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        recipe.addIngredient(Material.SOUL_LANTERN);
        recipe.addIngredient(Material.IRON_SWORD);
        Bukkit.removeRecipe(key);
        Bukkit.addRecipe(recipe);
        RECIPES.add(key);
    }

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

    private static boolean isSpawner(Material type) {
        return type == Material.SPAWNER || type == Material.TRIAL_SPAWNER;
    }

    // ------------------------------------------------------------------ включение/выключение

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || plugin == null) return;
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (!"kill_totem".equals(plugin.items().idOf(hand))) return;
        if (!isSpawner(block.getType())) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        Player player = event.getPlayer();
        String key = safe(block.getLocation());
        String path = "zones." + key;
        if (data.isConfigurationSection(path)) {
            data.set(path, null);
            save();
            player.playSound(block.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.3f);
            Text.send(player, "&7Тотем забоя выключен.");
            return;
        }
        data.createSection(path);
        data.set(path + ".owner", player.getUniqueId().toString());
        data.set(path + ".name", player.getName());
        save();
        Location c = block.getLocation().add(0.5, 0.8, 0.5);
        block.getWorld().playSound(c, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.4f);
        block.getWorld().spawnParticle(Particle.ENCHANT, c, 16, 0.4, 0.4, 0.4);
        Text.send(player, "&cТотем забоя включён! &7Мобы в радиусе 8 блоков умирают от имени &f" + player.getName() + "&7.");
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (plugin == null || event.getBlock() == null || event.getBlock().getWorld() == null) return;
        String key = safe(event.getBlock().getLocation());
        if (!data.isConfigurationSection("zones." + key)) return;
        data.set("zones." + key, null);
        save();
        event.setDropItems(false);
        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.3, 0.5), totem(1));
    }

    // ------------------------------------------------------------------ автоматический забой

    private static void tick() {
        if (plugin == null) return;
        ConfigurationSection zones = data.getConfigurationSection("zones");
        if (zones == null) return;
        long now = System.currentTimeMillis();
        for (String key : new ArrayList<>(zones.getKeys(false))) {
            ConfigurationSection sec = zones.getConfigurationSection(key);
            if (sec == null) continue;
            Location center = parse(key);
            if (center == null || center.getWorld() == null) continue;
            World world = center.getWorld();
            if (!world.isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)) continue;
            Block block = world.getBlockAt(center);
            if (!isSpawner(block.getType())) {
                data.set("zones." + key, null);
                save();
                continue;
            }
            Player killer = ownerOnline(sec.getString("owner"), world, center);
            if (killer == null) continue;
            Location c = center.clone().add(0.5, 0.5, 0.5);
            if (now % 1000L < 60L) {
                world.spawnParticle(Particle.ENCHANT, c.clone().add(0, 0.6, 0), 3, 0.3, 0.3, 0.3);
            }
            for (Entity entity : world.getNearbyEntities(c, RADIUS, RADIUS, RADIUS)) {
                if (!(entity instanceof LivingEntity living) || entity instanceof Player) continue;
                if (!hostile(entity)) continue;
                if (entity.isDead() || !entity.isValid()) continue;
                if (entity.getScoreboardTags().contains("khmel_nokill")) continue;
                entity.getPersistentDataContainer().set(KEY_AUTO, PersistentDataType.BYTE, (byte) 1);
                living.damage(1000.0, killer);
                if (living.isDead()) {
                    world.spawnParticle(Particle.CRIT, living.getLocation().add(0, 0.5, 0), 6, 0.2, 0.3, 0.2);
                }
            }
        }
    }

    private static Player ownerOnline(String uuidRaw, World world, Location center) {
        if (uuidRaw != null) {
            try {
                Player owned = Bukkit.getPlayer(UUID.fromString(uuidRaw));
                if (owned != null && owned.isOnline()) return owned;
            } catch (Throwable ignored) {
            }
        }
        Player nearest = null;
        double best = 32.0 * 32.0;
        for (Player p : world.getPlayers()) {
            double d = p.getLocation().distanceSquared(center);
            if (d < best) {
                best = d;
                nearest = p;
            }
        }
        return nearest;
    }

    private static boolean hostile(Entity entity) {
        if (entity instanceof Wither || entity instanceof EnderDragon || entity instanceof Warden) return false;
        if (entity instanceof Tameable t && t.isTamed()) return false;
        return entity instanceof Enemy || entity instanceof Slime || entity instanceof MagmaCube
                || entity instanceof Ghast || entity instanceof Phantom;
    }

    private static Location parse(String key) {
        String[] parts = key.split("_");
        if (parts.length < 4) return null;
        try {
            int n = parts.length;
            int z = Integer.parseInt(parts[n - 1]);
            int y = Integer.parseInt(parts[n - 2]);
            int x = Integer.parseInt(parts[n - 3]);
            String worldName = String.join("_", java.util.Arrays.copyOf(parts, n - 3));
            World world = Bukkit.getWorld(worldName);
            return world == null ? null : new Location(world, x, y, z);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.getPersistentDataContainer().get(KEY_AUTO, PersistentDataType.BYTE) == null) return;
        Player killer = entity.getKiller();
        if (killer != null) {
            int exp = event.getDroppedExp();
            if (exp > 0) {
                killer.giveExp(exp);
                event.setDroppedExp(0);
            }
        }
    }
}
