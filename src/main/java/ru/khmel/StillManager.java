package ru.khmel;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Самогонный аппарат: медный змеевик на котле (3D-модель + голограмма прогресса над ним). */
public final class StillManager implements Listener {
    private static final Set<String> BOOSTED = new HashSet<>();
    private static final Map<String, UUID> COILS = new HashMap<>();
    private static final Map<String, UUID> HOLOS = new HashMap<>();
    private static KhmelPlugin plugin;
    private static StillManager listener;
    private static BukkitTask task;
    private static File file;

    private StillManager() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        file = new File(owner.getDataFolder(), "still.yml");
        BOOSTED.clear();
        load();
        if (listener != null) return;
        listener = new StillManager();
        Bukkit.getPluginManager().registerEvents(listener, owner);
        for (World world : Bukkit.getWorlds()) {
            for (Entity e : world.getEntities()) {
                if (e.getScoreboardTags().contains("khmel_still")) e.remove();
            }
        }
        task = Bukkit.getScheduler().runTaskTimer(owner, StillManager::tick, 5L, 10L);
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
        for (UUID id : new ArrayList<>(COILS.values())) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        for (UUID id : new ArrayList<>(HOLOS.values())) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        COILS.clear();
        HOLOS.clear();
        save();
        BOOSTED.clear();
        plugin = null;
    }

    public static boolean isBoosted(Location loc) {
        return loc != null && loc.getWorld() != null && BOOSTED.contains(key(loc));
    }

    private static String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (plugin == null || !"still_coil".equals(plugin.items().idOf(hand))) return;
        Material type = clicked.getType();
        if (type != Material.CAULDRON && type != Material.WATER_CAULDRON) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        String key = key(clicked.getLocation());
        if (BOOSTED.contains(key)) {
            Text.send(player, "&eНа этом котле змеевик уже стоит.");
            return;
        }
        BOOSTED.add(key);
        save();
        if (hand.getAmount() <= 1) player.getInventory().setItemInMainHand(null);
        else hand.setAmount(hand.getAmount() - 1);
        Location c = clicked.getLocation().add(0.5, 0.2, 0.5);
        clicked.getWorld().playSound(c, Sound.BLOCK_COPPER_PLACE, 0.9f, 1.1f);
        clicked.getWorld().spawnParticle(org.bukkit.Particle.WAX_ON, c, 8, 0.25, 0.15, 0.25);
        Text.send(player, "&6Змеевик установлен! &7Самогонный аппарат ускоряет варку и перегонку на 50%.");
        StatsManager.grant(player, "still");
        update(key);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (event.getBlock() == null || event.getBlock().getWorld() == null) return;
        String key = key(event.getBlock().getLocation());
        if (!BOOSTED.remove(key)) return;
        save();
        removeDisplay(COILS, key);
        removeDisplay(HOLOS, key);
        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.3, 0.5), Snacks.stillCoil(1));
    }

    private static void tick() {
        if (plugin == null || BOOSTED.isEmpty()) return;
        for (String key : new ArrayList<>(BOOSTED)) update(key);
    }

    private static void update(String key) {
        if (plugin == null) return;
        String[] parts = key.split(":");
        if (parts.length != 4) return;
        World world = Bukkit.getWorld(parts[0]);
        if (world == null) return;
        int x, y, z;
        try {
            x = Integer.parseInt(parts[1]);
            y = Integer.parseInt(parts[2]);
            z = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            return;
        }
        if (!world.isChunkLoaded(x >> 4, z >> 4)) return;
        Block block = world.getBlockAt(x, y, z);
        if (block.getType() != Material.CAULDRON && block.getType() != Material.WATER_CAULDRON) {
            removeDisplay(COILS, key);
            removeDisplay(HOLOS, key);
            return;
        }
        ensureCoil(key, world, x, y, z);
        ensureHolo(key, world, x, y, z, statusText(world, x, y, z));
    }

    private static String statusText(World world, int x, int y, int z) {
        CauldronState state = null;
        if (plugin.cauldrons() != null) {
            for (CauldronState st : plugin.cauldrons().states()) {
                if (st.loc == null || st.loc.getWorld() == null) continue;
                if (st.loc.getWorld().equals(world) && st.loc.getBlockX() == x && st.loc.getBlockY() == y && st.loc.getBlockZ() == z) {
                    state = st;
                    break;
                }
            }
        }
        if (state == null || state.drinkId == null) {
            return "&6Самогонный аппарат\n&7Котёл ждёт сусло или брагу";
        }
        Drink d = plugin.drinks().get(state.drinkId);
        String name = d == null ? state.drinkId : d.name();
        if (state.collecting()) {
            return "&6Самогонный аппарат\n&7Собираются ингредиенты: &f" + name;
        }
        if (state.required <= 0.0) return "&6Самогонный аппарат\n&7Ожидание...";
        if (state.progress >= state.required) {
            return "&aГотово: &f" + name + "\n&7ПКМ по котлу — забрать";
        }
        double remain = Math.max(0.0, state.required - state.progress);
        int pct = (int) Math.max(0, Math.min(100, Math.round(state.progress / state.required * 100.0)));
        String head = state.mode == CauldronState.Mode.DISTILL ? "&6Перегонка: &f" : "&eВарится: &f";
        return head + name + "\n&7Осталось: &f" + Text.time((int) Math.ceil(remain)) + " &8(" + pct + "%)";
    }

    private static ItemStack coilItem() {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("khmel", "still_coil_3d"));
        stack.setItemMeta(meta);
        return stack;
    }

    private static void ensureCoil(String key, World world, int x, int y, int z) {
        UUID id = COILS.get(key);
        Entity existing = id == null ? null : Bukkit.getEntity(id);
        if (existing instanceof ItemDisplay display && display.isValid() && display.getWorld() == world) return;
        if (existing != null) existing.remove();
        ItemDisplay display = world.spawn(new Location(world, x + 0.5, y, z + 0.5), ItemDisplay.class);
        display.setItemStack(coilItem());
        display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        display.setBillboard(Display.Billboard.FIXED);
        display.setShadowRadius(0f);
        display.setShadowStrength(0f);
        display.setTransformation(new Transformation(new Vector3f(0f, 1.5f, 0f), new AxisAngle4f(),
                new Vector3f(1f, 1f, 1f), new AxisAngle4f()));
        display.setPersistent(false);
        display.addScoreboardTag("khmel_still");
        COILS.put(key, display.getUniqueId());
    }

    private static void ensureHolo(String key, World world, int x, int y, int z, String text) {
        UUID id = HOLOS.get(key);
        Entity existing = id == null ? null : Bukkit.getEntity(id);
        if (existing instanceof TextDisplay display && display.isValid() && display.getWorld() == world) {
            display.text(Text.c(text));
            return;
        }
        if (existing != null) existing.remove();
        TextDisplay display = world.spawn(new Location(world, x + 0.5, y + 2.05, z + 0.5), TextDisplay.class);
        display.setPersistent(false);
        display.setBillboard(Display.Billboard.CENTER);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setLineWidth(220);
        display.setShadowed(true);
        display.setSeeThrough(false);
        display.setDefaultBackground(false);
        display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        display.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
        display.text(Text.c(text));
        display.addScoreboardTag("khmel_still");
        HOLOS.put(key, display.getUniqueId());
    }

    private static void removeDisplay(Map<String, UUID> map, String key) {
        UUID id = map.remove(key);
        if (id == null) return;
        Entity e = Bukkit.getEntity(id);
        if (e != null) e.remove();
    }

    private static void load() {
        if (file == null || !file.exists()) return;
        try {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            BOOSTED.addAll(y.getStringList("stills"));
        } catch (Throwable ignored) {
        }
    }

    private static void save() {
        if (file == null) return;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            YamlConfiguration y = new YamlConfiguration();
            y.set("stills", new ArrayList<>(BOOSTED));
            y.save(file);
        } catch (Throwable ignored) {
        }
    }
}
