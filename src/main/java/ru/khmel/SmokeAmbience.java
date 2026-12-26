package ru.khmel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/** Тлеющая сигарета/сигара/косяк: 3D-модель во рту, дымок и искра, в конце — окурок в инвентарь. */
public final class SmokeAmbience {
    private static KhmelPlugin plugin;
    private static SmokeAmbience instance;
    private static BukkitTask task;

    private final Map<UUID, Long> until = new HashMap<>();
    private final Map<UUID, String> kinds = new HashMap<>();
    private final Map<UUID, UUID> displays = new HashMap<>();
    private int ticks;

    private SmokeAmbience() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new SmokeAmbience();
        task = Bukkit.getScheduler().runTaskTimer(owner, instance::tick, 20L, 2L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (instance != null) {
            for (UUID id : instance.displays.values()) {
                Entity e = Bukkit.getEntity(id);
                if (e != null) e.remove();
            }
            instance.displays.clear();
            instance = null;
        }
        plugin = null;
    }

    public static void lit(Player player, String kind) {
        if (instance == null) return;
        long duration = switch (kind) {
            case "cigar" -> 15000L;
            case "joint" -> 10000L;
            default -> 8000L;
        };
        instance.until.put(player.getUniqueId(), System.currentTimeMillis() + duration);
        instance.kinds.put(player.getUniqueId(), kind);
        instance.updateDisplay(player, kind);
    }

    private static ItemStack itemFor(String kind) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("khmel", kind + "_mouth"));
        meta.displayName(Text.c("&8" + kind));
        stack.setItemMeta(meta);
        return stack;
    }

    private static Location mouthLocation(Player player) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Vector right = dir.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() > 1e-6) right.normalize(); else right = new Vector();
        return eye.clone().add(dir.multiply(0.22)).add(0, -0.17, 0).add(right.multiply(0.05));
    }

    private void updateDisplay(Player player, String kind) {
        UUID owner = player.getUniqueId();
        UUID existingId = displays.get(owner);
        Entity existing = existingId == null ? null : Bukkit.getEntity(existingId);
        ItemDisplay display;
        if (existing instanceof ItemDisplay d && d.isValid()) {
            display = d;
        } else {
            if (existing != null) existing.remove();
            Location loc = mouthLocation(player);
            if (loc.getWorld() == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;
            display = loc.getWorld().spawn(loc, ItemDisplay.class);
            display.setItemStack(itemFor(kind));
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setPersistent(false);
            display.setShadowRadius(0f);
            display.setShadowStrength(0f);
            display.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
            if (player.isOnline()) player.hideEntity(plugin, display);
            displays.put(owner, display.getUniqueId());
        }
        display.teleport(mouthLocation(player));
        display.setRotation(player.getLocation().getYaw(), player.getLocation().getPitch());
    }

    private void removeDisplay(UUID owner) {
        UUID id = displays.remove(owner);
        if (id == null) return;
        Entity e = Bukkit.getEntity(id);
        if (e != null) e.remove();
    }

    private void tick() {
        ticks++;
        long now = System.currentTimeMillis();
        // убираем дисплеи вышедших игроков
        for (UUID owner : new ArrayList<>(displays.keySet())) {
            if (Bukkit.getPlayer(owner) == null) {
                removeDisplay(owner);
                until.remove(owner);
                kinds.remove(owner);
            }
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Long end = until.get(id);
            if (end == null) continue;
            if (now >= end) {
                until.remove(id);
                String kind = kinds.remove(id);
                removeDisplay(id);
                giveOkurok(player);
                Text.send(player, "&8" + ("cigar".equals(kind) ? "Сигара дотлела" : "Сигарета дотлела") + " — окурок в инвентаре.");
                continue;
            }
            String kind = kinds.getOrDefault(id, "cigarette");
            updateDisplay(player, kind);
            if (ticks % 5 == 0) {
                Location mouth = mouthLocation(player);
                Vector dir = player.getEyeLocation().getDirection().normalize();
                Location smokeAt = mouth.clone().add(dir.multiply(0.08)).add(0, 0.05, 0);
                World world = player.getWorld();
                world.spawnParticle(Particle.SMOKE, smokeAt, 1, 0.02, 0.02, 0.02, 0.004);
                if (ticks % 10 == 0) world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, smokeAt, 1, 0.02, 0.02, 0.02, 0.004);
                if (ticks % 15 == 0) world.spawnParticle(Particle.SMALL_FLAME, smokeAt, 1, 0.01, 0.01, 0.01, 0.0);
            }
        }
    }

    private static void giveOkurok(Player player) {
        if (plugin == null) return;
        ItemStack ok = plugin.items().fromId("okurok", 1);
        if (ok == null) return;
        Map<Integer, ItemStack> left = player.getInventory().addItem(ok);
        if (!left.isEmpty()) {
            player.getWorld().dropItemNaturally(player.getLocation(), ok);
        }
    }
}
