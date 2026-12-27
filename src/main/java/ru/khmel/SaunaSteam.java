package ru.khmel;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;

/** Баня: ПКМ водой по печке — шипение и клубы пара, расходящиеся от печки по помещению. */
public final class SaunaSteam implements Listener {
    private static final int STEAM_TICKS = 800;

    private static KhmelPlugin plugin;
    private static SaunaSteam instance;
    private static BukkitTask task;

    private final Map<Location, Integer> active = new HashMap<>();
    private final Map<String, Long> cooldown = new HashMap<>();

    private SaunaSteam() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new SaunaSteam();
        Bukkit.getPluginManager().registerEvents(instance, owner);
        task = Bukkit.getScheduler().runTaskTimer(owner, instance::tick, 5L, 2L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        plugin = null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean bucket = hand.getType() == Material.WATER_BUCKET;
        boolean bottle = false;
        if (!bucket && hand.getType() == Material.POTION && hand.getItemMeta() instanceof PotionMeta pm) {
            bottle = pm.getBasePotionType() == PotionType.WATER;
        }
        if (!bucket && !bottle) return;
        Block heat = findHeat(clicked);
        if (heat == null) return;

        Location center = heat.getLocation().add(0.5, 0.9, 0.5);
        String key = player.getUniqueId() + ":" + heat.getWorld().getName() + ":" + heat.getX() + ":" + heat.getY() + ":" + heat.getZ();
        long now = System.currentTimeMillis();
        if (now < cooldown.getOrDefault(key, 0L)) return;

        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        cooldown.put(key, now + 1200L);

        if (bucket) {
            player.getInventory().setItemInMainHand(new ItemStack(Material.BUCKET));
        } else {
            player.getInventory().setItemInMainHand(new ItemStack(Material.GLASS_BOTTLE));
        }
        active.put(center.clone(), 0);
        World world = center.getWorld();
        if (world != null) {
            world.playSound(center, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 0.7f);
            world.playSound(center, Sound.BLOCK_LAVA_EXTINGUISH, 0.6f, 1.3f);
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, center, 18, 0.35, 0.25, 0.35, 0.04);
            world.spawnParticle(Particle.CLOUD, center, 6, 0.3, 0.2, 0.3, 0.03);
        }
        Text.send(player, "&7Ш-ш-ш... Пар поднялся от печки.");
    }

    private static boolean isHot(Block block) {
        Material m = block.getType();
        if (m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE) {
            return !(block.getBlockData() instanceof Lightable lightable) || lightable.isLit();
        }
        return m == Material.FURNACE || m == Material.BLAST_FURNACE || m == Material.SMOKER
                || m == Material.MAGMA_BLOCK || m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE;
    }

    /** Ищет печку/огонь в кликнутом блоке или рядом (чтобы можно было кликнуть по камню/решётке печки). */
    private static Block findHeat(Block clicked) {
        if (isHot(clicked)) return clicked;
        Block best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    double d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 > 6 || d2 == 0) continue;
                    Block b = clicked.getRelative(dx, dy, dz);
                    if (isHot(b) && d2 < bestDist) {
                        bestDist = d2;
                        best = b;
                    }
                }
            }
        }
        return best;
    }

    private void tick() {
        if (active.isEmpty() || plugin == null) return;
        Iterator<Map.Entry<Location, Integer>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Location, Integer> entry = it.next();
            Location base = entry.getKey();
            int elapsed = entry.getValue() + 2;
            entry.setValue(elapsed);
            World world = base.getWorld();
            if (world == null || !world.isChunkLoaded(base.getBlockX() >> 4, base.getBlockZ() >> 4)) {
                it.remove();
                continue;
            }
            double progress = Math.min(1.0, elapsed / (double) STEAM_TICKS);
            SaunaMist.emit(world, base, progress);
            Extras.steamTick(world, base, progress);
            if (elapsed >= STEAM_TICKS) it.remove();
        }
    }
}
