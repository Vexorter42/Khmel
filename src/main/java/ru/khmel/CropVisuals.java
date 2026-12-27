package ru.khmel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Показывает культуры Хмеля своими моделями по стадиям: на месте посева стоит невидимый
 * STRUCTURE_VOID, а над ним — ItemDisplay с моделью khmel:crop_&lt;культура&gt;_&lt;стадия&gt;.
 * Ванильные грядки и растения не затрагиваются.
 */
public final class CropVisuals implements Listener {
    private static final String TAG = "khmel_crop";
    private static final NamespacedKey KEY_KEY = new NamespacedKey("khmel", "crop_key");
    private static final Vector3f OFFSET = new Vector3f(0f, 0.5f, 0f);

    private static KhmelPlugin plugin;
    private static CropVisuals instance;
    private static Crops cropsManager;
    private static Map<String, Crops.State> states;
    private static Method harvestClick;
    private static Method matureMethod;
    private static Method saveMethod;
    private static final Map<String, UUID> displays = new HashMap<>();
    private static final Map<UUID, Long> lastClick = new HashMap<>();

    private CropVisuals() {
    }

    // ------------------------------------------------------------------ запуск/остановка

    @SuppressWarnings("unchecked")
    public static synchronized void install(KhmelPlugin owner, Crops crops) {
        plugin = owner;
        cropsManager = crops;
        try {
            Field field = Crops.class.getDeclaredField("crops");
            field.setAccessible(true);
            states = (Map<String, Crops.State>) field.get(crops);
            harvestClick = Crops.class.getDeclaredMethod("harvestClick", Player.class, Crops.State.class, Block.class);
            harvestClick.setAccessible(true);
            matureMethod = Crops.class.getDeclaredMethod("mature", Crops.State.class);
            matureMethod.setAccessible(true);
            saveMethod = Crops.class.getDeclaredMethod("save");
            saveMethod.setAccessible(true);
        } catch (Throwable t) {
            owner.getLogger().warning("Культуры: не удалось подготовить визуал: " + t);
            states = null;
            return;
        }
        if (instance != null) {
            // переподключение после плагина/патча: просто пересобрать дисплеи
            restoreLoaded();
            return;
        }
        instance = new CropVisuals();
        Bukkit.getPluginManager().registerEvents(instance, owner);
        restoreLoaded();
    }

    public static synchronized void uninstall() {
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        removeAllLoadedDisplays();
        displays.clear();
        lastClick.clear();
        states = null;
        cropsManager = null;
        plugin = null;
    }

    private static void restoreLoaded() {
        removeAllLoadedDisplays();
        displays.clear();
        if (states == null) return;
        for (Crops.State st : new ArrayList<>(states.values())) {
            if (st == null || st.loc == null || st.loc.getWorld() == null) continue;
            if (!st.loc.getWorld().isChunkLoaded(st.loc.getBlockX() >> 4, st.loc.getBlockZ() >> 4)) continue;
            convert(st);
        }
    }

    private static void removeAllLoadedDisplays() {
        for (World world : Bukkit.getWorlds()) {
            for (ItemDisplay display : world.getEntitiesByClass(ItemDisplay.class)) {
                if (display.getScoreboardTags().contains(TAG)) display.remove();
            }
        }
    }

    private static void convert(Crops.State st) {
        Block block = st.loc.getBlock();
        if (block.getType() != Material.STRUCTURE_VOID) {
            block.setType(Material.STRUCTURE_VOID, false);
        }
        stage(st.loc, st.crop, st.stage);
    }

    // ------------------------------------------------------------------ модели

    /** Имя модели для логической стадии роста (0..maxAge). */
    public static String modelName(String crop, int stage) {
        if (crop == null) return "crop_hops_0";
        return switch (crop) {
            case "hops" -> "crop_hops_" + clamp(stage, 0, 6);
            case "grapes" -> "crop_grapes_" + clamp(stage, 0, 3);
            case "tobacco_leaf", "tobacco" -> "crop_tobacco_" + visual(stage, 7, 4);
            case "hemp" -> "crop_hemp_" + clamp(stage, 0, 3);
            case "mint" -> "crop_mint_" + visual(stage, 7, 4);
            case "wormwood" -> "crop_wormwood_" + visual(stage, 7, 4);
            case "juniper" -> "crop_juniper_" + clamp(stage, 0, 2);
            default -> "crop_hops_0";
        };
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int visual(int stage, int maxStage, int maxVisual) {
        return clamp((int) Math.round(stage * (double) maxVisual / maxStage), 0, maxVisual);
    }

    private static ItemStack modelItem(String model) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("khmel", model));
        stack.setItemMeta(meta);
        return stack;
    }

    private static String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    /** Создаёт или обновляет дисплей культуры. */
    public static void stage(Location loc, String crop, int stage) {
        if (instance == null || loc == null || loc.getWorld() == null) return;
        String model = modelName(crop, stage);
        String key = key(loc);
        ItemDisplay display = find(key, loc);
        if (display == null) {
            World world = loc.getWorld();
            if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;
            Location at = new Location(world, loc.getBlockX() + 0.5, loc.getBlockY(), loc.getBlockZ() + 0.5);
            display = world.spawn(at, ItemDisplay.class);
            display.setItemStack(modelItem(model));
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setTransformation(new Transformation(OFFSET, new AxisAngle4f(), new Vector3f(1f, 1f, 1f), new AxisAngle4f()));
            display.setShadowRadius(0f);
            display.setShadowStrength(0f);
            display.setBillboard(Display.Billboard.FIXED);
            display.setRotation(0f, 0f);
            display.setPersistent(true);
            display.addScoreboardTag(TAG);
            display.getPersistentDataContainer().set(KEY_KEY, PersistentDataType.STRING, key);
            displays.put(key, display.getUniqueId());
        } else {
            display.setItemStack(modelItem(model));
        }
    }

    /** Убирает дисплей культуры. */
    public static void remove(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        String key = key(loc);
        UUID id = displays.remove(key);
        if (id != null) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        World world = loc.getWorld();
        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;
        Location center = new Location(world, loc.getBlockX() + 0.5, loc.getBlockY() + 0.5, loc.getBlockZ() + 0.5);
        for (Entity entity : world.getNearbyEntities(center, 1.3, 1.6, 1.3)) {
            if (entity instanceof ItemDisplay display && display.getScoreboardTags().contains(TAG)
                    && key.equals(display.getPersistentDataContainer().get(KEY_KEY, PersistentDataType.STRING))) {
                display.remove();
            }
        }
    }

    private static ItemDisplay find(String key, Location loc) {
        UUID id = displays.get(key);
        if (id != null) {
            Entity entity = Bukkit.getEntity(id);
            if (entity instanceof ItemDisplay display && display.isValid()) return display;
            displays.remove(key);
        }
        World world = loc.getWorld();
        if (world == null || !world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return null;
        Location center = new Location(world, loc.getBlockX() + 0.5, loc.getBlockY() + 0.5, loc.getBlockZ() + 0.5);
        for (Entity entity : world.getNearbyEntities(center, 1.3, 1.6, 1.3)) {
            if (entity instanceof ItemDisplay display && display.isValid()
                    && display.getScoreboardTags().contains(TAG)
                    && key.equals(display.getPersistentDataContainer().get(KEY_KEY, PersistentDataType.STRING))) {
                displays.put(key, display.getUniqueId());
                return display;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ события мира

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (plugin == null || states == null) return;
        World world = event.getWorld();
        int cx = event.getChunk().getX();
        int cz = event.getChunk().getZ();
        Bukkit.getScheduler().runTask(plugin, () -> reconcile(world, cx, cz));
    }

    private static void reconcile(World world, int cx, int cz) {
        if (instance == null || states == null || !world.isChunkLoaded(cx, cz)) return;
        Chunk chunk = world.getChunkAt(cx, cz);
        for (Entity entity : chunk.getEntities()) {
            if (entity instanceof ItemDisplay display && display.getScoreboardTags().contains(TAG)) {
                String key = display.getPersistentDataContainer().get(KEY_KEY, PersistentDataType.STRING);
                if (key != null) displays.remove(key);
                display.remove();
            }
        }
        for (Crops.State st : new ArrayList<>(states.values())) {
            if (st == null || st.loc == null || st.loc.getWorld() != world) continue;
            if ((st.loc.getBlockX() >> 4) != cx || (st.loc.getBlockZ() >> 4) != cz) continue;
            convert(st);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (states == null) return;
        Location loc = event.getBlock().getLocation();
        if (states.containsKey(key(loc))) event.setCancelled(true);
    }

    // ------------------------------------------------------------------ ПКМ и ЛКМ по культуре

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        Crops.State st = cropAlongRay(player, 4.5);
        if (st == null) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        lastClick.put(player.getUniqueId(), System.currentTimeMillis());
        if (harvestClick != null && cropsManager != null) {
            try {
                harvestClick.invoke(cropsManager, player, st, st.loc.getBlock());
            } catch (Throwable ignored) {
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onAnimation(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        Long last = lastClick.get(player.getUniqueId());
        if (last != null && System.currentTimeMillis() - last < 150L) return;
        Crops.State st = cropAlongRay(player, 4.5);
        if (st == null) return;
        Block target = player.getTargetBlockExact(5);
        if (target != null && target.getLocation().distanceSquared(player.getEyeLocation())
                < st.loc.clone().add(0.5, 0.5, 0.5).distanceSquared(player.getEyeLocation())) {
            return;
        }
        breakCrop(st);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastClick.remove(event.getPlayer().getUniqueId());
    }

    private static Crops.State cropAlongRay(Player player, double maxDist) {
        if (states == null || states.isEmpty()) return null;
        Location eye = player.getEyeLocation();
        World world = eye.getWorld();
        if (world == null) return null;
        Vector dir = eye.getDirection().normalize();
        int steps = (int) Math.ceil(maxDist / 0.05);
        for (int i = 6; i <= steps; i++) {
            double t = i * 0.05;
            double x = eye.getX() + dir.getX() * t;
            double y = eye.getY() + dir.getY() * t;
            double z = eye.getZ() + dir.getZ() * t;
            int bx = (int) Math.floor(x);
            int by = (int) Math.floor(y);
            int bz = (int) Math.floor(z);
            Crops.State st = states.get(world.getName() + ":" + bx + ":" + by + ":" + bz);
            if (st != null) return st;
            if (world.getBlockAt(bx, by, bz).getType().isSolid()) return null;
        }
        return null;
    }

    private static void breakCrop(Crops.State st) {
        if (states == null || plugin == null || st == null || st.loc == null) return;
        String key = key(st.loc);
        if (states.get(key) != st) return;
        boolean ripe = false;
        if (matureMethod != null) {
            try {
                ripe = (Boolean) matureMethod.invoke(null, st);
            } catch (Throwable ignored) {
            }
        }
        int amount = ripe ? CropYield.roll() + 1 : 1;
        World world = st.loc.getWorld();
        if (world != null) {
            Location dropAt = st.loc.clone().add(0.5, 0.25, 0.5);
            world.dropItemNaturally(dropAt, plugin.items().raw(st.crop, amount));
            world.playSound(dropAt, Sound.BLOCK_GRASS_BREAK, 1f, 1f);
        }
        states.remove(key);
        st.loc.getBlock().setType(Material.AIR, false);
        remove(st.loc);
        if (saveMethod != null && cropsManager != null) {
            try {
                saveMethod.invoke(cropsManager);
            } catch (Throwable ignored) {
            }
        }
    }
}
