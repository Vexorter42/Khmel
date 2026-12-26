package ru.khmel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/** Толчки пьяного, даже когда он стоит на месте (шатание в стороны, как stumble в BreweryX). */
public final class DrunkStandStumble implements Runnable {
    private static KhmelPlugin plugin;
    private static DrunkStandStumble instance;
    private static BukkitTask task;

    private final Map<UUID, Location> lastPos = new HashMap<>();
    private final Map<UUID, Long> nextPush = new HashMap<>();

    private DrunkStandStumble() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new DrunkStandStumble();
        task = Bukkit.getScheduler().runTaskTimer(owner, instance, 40L, 20L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        instance = null;
        plugin = null;
    }

    @Override
    public void run() {
        if (plugin == null || !DrunkManager.enabled()) return;
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Location loc = player.getLocation();
            Location prev = lastPos.put(id, loc.clone());
            int percent = DrunkManager.percent(player);
            if (percent < 40 || !player.isOnGround() || player.isFlying() || player.isInsideVehicle()) {
                nextPush.remove(id);
                continue;
            }
            if (prev != null && prev.getWorld() == loc.getWorld()
                    && prev.distanceSquared(loc) > 0.0025) {
                // игрок сам идёт — его толкает DrunkStumble в PlayerMoveEvent, чтобы не было двойных толчков
                nextPush.remove(id);
                continue;
            }
            Long next = nextPush.get(id);
            if (next == null) {
                nextPush.put(id, now + delay(percent));
                continue;
            }
            if (now < next) continue;
            nextPush.put(id, now + delay(percent));
            double t = Math.max(0.0, Math.min(1.0, (percent - 40) / 60.0));
            double strength = 0.35 + t * 0.40;
            double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2.0);
            Vector v = player.getVelocity();
            player.setVelocity(new Vector(v.getX() + Math.cos(angle) * strength, 0.12, v.getZ() + Math.sin(angle) * strength));
        }
        lastPos.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        nextPush.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    private static long delay(int percent) {
        double t = Math.max(0.0, Math.min(1.0, (percent - 40) / 60.0));
        double base = 2400.0 - t * 1600.0;
        return (long) (base * (0.65 + ThreadLocalRandom.current().nextDouble() * 0.8));
    }
}
