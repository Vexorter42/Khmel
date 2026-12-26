package ru.khmel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;

/** Пошатывание пьяного: при опьянении 40%+ идущего игрока периодически ведёт в случайную сторону (как в BreweryX). */
public final class DrunkStumble implements Listener {
    private static KhmelPlugin plugin;
    private static DrunkStumble instance;

    private final Map<UUID, Long> nextPush = new HashMap<>();

    private DrunkStumble() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new DrunkStumble();
        Bukkit.getPluginManager().registerEvents(instance, owner);
    }

    public static synchronized void stop() {
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        plugin = null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (plugin == null || !DrunkManager.enabled()) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || (from.getX() == to.getX() && from.getZ() == to.getZ())) return;
        Player player = event.getPlayer();
        if (!player.isOnGround() || player.isFlying() || player.isInsideVehicle()) return;
        int percent = DrunkManager.percent(player);
        UUID id = player.getUniqueId();
        if (percent < 40) {
            nextPush.remove(id);
            return;
        }
        long now = System.currentTimeMillis();
        Long next = nextPush.get(id);
        if (next == null) {
            nextPush.put(id, now + delay(percent));
            return;
        }
        if (now < next) return;
        nextPush.put(id, now + delay(percent));
        double strength = 0.35 + (Math.min(100, percent) - 40) / 60.0 * 0.40;
        double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2.0);
        Vector v = player.getVelocity();
        player.setVelocity(new Vector(v.getX() + Math.cos(angle) * strength, v.getY(), v.getZ() + Math.sin(angle) * strength));
    }

    private static long delay(int percent) {
        double t = Math.max(0.0, Math.min(1.0, (percent - 40) / 60.0));
        double base = 2400.0 - t * 1600.0;
        return (long) (base * (0.65 + ThreadLocalRandom.current().nextDouble() * 0.8));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        nextPush.remove(event.getPlayer().getUniqueId());
    }
}
