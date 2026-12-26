package ru.khmel;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/** Выращивание сырья: сажаем хмель, виноград, табак, коноплю, мяту, полынь и можжевельник. */
public final class Crops implements Listener {
    private static final String[] IDS = {"hops", "grapes", "tobacco_leaf", "hemp", "mint", "wormwood", "juniper"};
    private static final String[] NAMES = {"Хмель", "Виноград", "Табак", "Конопля", "Мята", "Полынь", "Можжевельник"};
    private static final int[] MAX_AGE = {6, 3, 7, 3, 7, 7, 2};
    private static final double[] GROW_SECONDS = {120, 150, 180, 120, 90, 110, 240};
    private static final Material[] BASE = {
            Material.MELON_STEM, Material.SWEET_BERRY_BUSH, Material.WHEAT,
            Material.BEETROOTS, Material.POTATOES, Material.CARROTS, Material.FERN
    };

    public static final class State {
        public Location loc;
        public String crop;
        public double progress;
        public int stage;
    }

    private final KhmelPlugin plugin;
    private final Map<String, State> crops = new LinkedHashMap<>();
    private final File file;
    private BukkitTask task;
    private long lastNanos = System.nanoTime();
    private int saveTicks;

    public Crops(KhmelPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "crops.yml");
    }

    public void start() {
        load();
        lastNanos = System.nanoTime();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        save();
    }

    private static int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return -1;
    }

    private static int maxAge(String id) {
        int i = index(id);
        return i < 0 ? 0 : MAX_AGE[i];
    }

    private static double growSeconds(String id) {
        int i = index(id);
        return i < 0 ? 120 : GROW_SECONDS[i];
    }

    private static String name(String id) {
        int i = index(id);
        return i < 0 ? id : NAMES[i];
    }

    private static boolean mature(State st) {
        return st.stage >= maxAge(st.crop);
    }

    private static String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    private static boolean validSoil(String crop, Material soil) {
        if (crop.equals("juniper")) {
            return soil == Material.DIRT || soil == Material.GRASS_BLOCK || soil == Material.COARSE_DIRT
                    || soil == Material.PODZOL || soil == Material.ROOTED_DIRT || soil == Material.MOSS_BLOCK
                    || soil == Material.MUD || soil == Material.MUDDY_MANGROVE_ROOTS;
        }
        return soil == Material.FARMLAND;
    }

    private static Material stageMaterial(String crop, int stage) {
        if (crop.equals("juniper")) {
            if (stage <= 0) return Material.FERN;
            return stage == 1 ? Material.SPRUCE_SAPLING : Material.SPRUCE_LEAVES;
        }
        int i = index(crop);
        return i < 0 ? Material.AIR : BASE[i];
    }

    private static void applyStage(Block block, String crop, int stage) {
        if (crop.equals("juniper")) {
            block.setType(stageMaterial(crop, stage), false);
            return;
        }
        block.setType(stageMaterial(crop, stage), false);
        BlockData data = block.getBlockData();
        if (data instanceof Ageable age) {
            age.setAge(Math.min(age.getMaximumAge(), stage));
            block.setBlockData(data, false);
        }
    }

    // ------------------------------------------------------------------ взаимодействие

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        Player player = event.getPlayer();

        State st = crops.get(key(clicked.getLocation()));
        if (st != null) {
            event.setCancelled(true);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            harvestClick(player, st, clicked);
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        String id = plugin.items().idOf(hand);
        if (id == null || index(id) < 0) return;
        Block above = clicked.getRelative(BlockFace.UP);
        if (!above.getType().isAir()) return;
        if (!validSoil(id, clicked.getType())) {
            if (clicked.getType() == Material.FARMLAND || id.equals("juniper")) {
                event.setCancelled(true);
                Text.send(player, id.equals("juniper")
                        ? "&eМожжевельник сажают на землю, траву, подзол или мох (не на грядку)."
                        : "&eСажайте сырьё на вспаханную грядку (землю).");
            }
            return;
        }
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        plant(player, above, id, hand);
    }

    private void plant(Player player, Block above, String id, ItemStack hand) {
        applyStage(above, id, 0);
        State st = new State();
        st.loc = above.getLocation();
        st.crop = id;
        st.progress = 0;
        st.stage = 0;
        crops.put(key(st.loc), st);
        hand.setAmount(hand.getAmount() - 1);
        if (hand.getAmount() <= 0) player.getInventory().setItemInMainHand(null);
        above.getWorld().playSound(above.getLocation(), Sound.ITEM_CROP_PLANT, 1f, 1f);
        Text.send(player, "&aПосажено: &f" + name(id) + "&7. Растёт при свете, на влажной грядке быстрее.");
        save();
    }

    private void harvestClick(Player player, State st, Block block) {
        if (!mature(st)) {
            int pct = (int) Math.min(99, st.progress / growSeconds(st.crop) * 100.0);
            Text.send(player, "&e" + name(st.crop) + " ещё не созрел(а): &f" + pct + "%");
            return;
        }
        int yield = CropYield.roll();
        drop(st.crop, block.getLocation(), yield);
        st.progress = 0;
        st.stage = 0;
        applyStage(block, st.crop, 0);
        block.getWorld().playSound(block.getLocation(), Sound.ITEM_CROP_PLANT, 1f, 1.2f);
        Text.send(player, "&aСобрано: &f" + name(st.crop) + " &7(" + yield + " шт.), растение оставлено на грядке.");
        save();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Location loc = event.getBlock().getLocation();
        State st = crops.get(key(loc));
        if (st != null) {
            event.setDropItems(false);
            event.setExpToDrop(0);
            drop(st.crop, loc, mature(st) ? CropYield.roll() + 1 : 1);
            crops.remove(key(loc));
            save();
            return;
        }
        Location aboveLoc = loc.clone().add(0, 1, 0);
        State above = crops.get(key(aboveLoc));
        if (above != null) {
            drop(above.crop, aboveLoc, mature(above) ? CropYield.roll() + 1 : 1);
            crops.remove(key(aboveLoc));
            aboveLoc.getBlock().setType(Material.AIR, false);
            save();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGrow(BlockGrowEvent event) {
        if (crops.containsKey(key(event.getBlock().getLocation()))) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent event) {
        if (crops.containsKey(key(event.getBlock().getLocation()))) event.setCancelled(true);
    }

    private void drop(String cropId, Location at, int amount) {
        Location dropAt = at.clone().add(0.5, 0.3, 0.5);
        if (dropAt.getWorld() != null) {
            dropAt.getWorld().dropItemNaturally(dropAt, plugin.items().raw(cropId, amount));
        }
    }

    // ------------------------------------------------------------------ рост

    private void tick() {
        long now = System.nanoTime();
        double dt = Math.min(5.0, Math.max(0.0, (now - lastNanos) / 1_000_000_000.0));
        lastNanos = now;
        List<String> remove = new ArrayList<>();
        boolean changed = false;
        for (Map.Entry<String, State> e : crops.entrySet()) {
            State st = e.getValue();
            if (st.loc.getWorld() == null) {
                remove.add(e.getKey());
                continue;
            }
            if (!st.loc.getWorld().isChunkLoaded(st.loc.getBlockX() >> 4, st.loc.getBlockZ() >> 4)) continue;
            Block block = st.loc.getBlock();
            if (block.getType() != stageMaterial(st.crop, st.stage)) {
                remove.add(e.getKey());
                continue;
            }
            if (block.getLightLevel() < 8) continue;
            Block below = block.getRelative(BlockFace.DOWN);
            double factor;
            if (below.getBlockData() instanceof Farmland farmland) {
                factor = farmland.getMoisture() > 0 ? 1.0 : 0.6;
            } else {
                factor = 0.8;
            }
            st.progress += dt * factor;
            int next = Math.min(maxAge(st.crop), (int) (st.progress / growSeconds(st.crop) * maxAge(st.crop)));
            if (next != st.stage) {
                st.stage = next;
                applyStage(block, st.crop, next);
                changed = true;
            }
        }
        if (!remove.isEmpty()) {
            for (String k : remove) crops.remove(k);
            changed = true;
        }
        if (changed || ++saveTicks >= 60) {
            saveTicks = 0;
            save();
        }
    }

    // ------------------------------------------------------------------ сохранение

    private void load() {
        crops.clear();
        if (!file.exists()) return;
        try {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            for (Map<?, ?> m : y.getMapList("crops")) {
                String world = String.valueOf(m.get("world"));
                if (Bukkit.getWorld(world) == null) continue;
                String crop = String.valueOf(m.get("crop"));
                if (index(crop) < 0) continue;
                State st = new State();
                st.loc = new Location(Bukkit.getWorld(world), num(m.get("x")), num(m.get("y")), num(m.get("z")));
                st.crop = crop;
                st.progress = ((Number) m.get("progress")).doubleValue();
                st.stage = (int) num(m.get("stage"));
                crops.put(key(st.loc), st);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось загрузить crops.yml: " + e.getMessage());
        }
    }

    private static int num(Object value) {
        return ((Number) value).intValue();
    }

    private void save() {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            YamlConfiguration y = new YamlConfiguration();
            List<Map<String, Object>> list = new ArrayList<>();
            for (State st : crops.values()) {
                if (st.loc.getWorld() == null) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("world", st.loc.getWorld().getName());
                m.put("x", st.loc.getBlockX());
                m.put("y", st.loc.getBlockY());
                m.put("z", st.loc.getBlockZ());
                m.put("crop", st.crop);
                m.put("progress", st.progress);
                m.put("stage", st.stage);
                list.add(m);
            }
            y.set("crops", list);
            y.save(file);
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось сохранить crops.yml: " + e.getMessage());
        }
    }
}
