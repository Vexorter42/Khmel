package ru.khmel;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Player;

/** Душ из водяного люка: ПКМ включает, пока включён — быстро капает; ПКМ ещё раз — выключает. */
public final class ShowerManager {
    private static final Map<String, ShowerSession> ACTIVE = new HashMap<>();
    private static Method showerMethod;

    static {
        try {
            showerMethod = Extras.class.getDeclaredMethod("shower", Player.class, Block.class);
            showerMethod.setAccessible(true);
        } catch (Throwable ignored) {
        }
    }

    private ShowerManager() {
    }

    public static synchronized void toggle(Player player, Block head, Extras extras) {
        if (player == null || head == null) return;
        World world = head.getWorld();
        if (world == null) return;
        String key = world.getName() + ":" + head.getX() + ":" + head.getY() + ":" + head.getZ();
        long now = System.currentTimeMillis();
        ShowerSession existing = ACTIVE.get(key);
        if (existing != null) {
            if (now - existing.lastToggle < 250L) return;
            stop(key, true);
            world.playSound(head.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_WATER_AMBIENT, 0.45f, 0.85f);
            Text.send(player, "&7Душ выключен.");
            return;
        }
        KhmelPlugin plugin = Bukkit.getPluginManager().getPlugin("Khmel") instanceof KhmelPlugin kp ? kp : null;
        if (plugin == null) return;
        ShowerSession session = new ShowerSession(key, head, extras);
        session.lastToggle = now;
        ACTIVE.put(key, session);
        session.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(key, session), 1L, 1L);
        Text.send(player, "&bДуш включён. &7ПКМ по люку ещё раз — выключить.");
        wash(player, session);
    }

    public static synchronized void stopAll() {
        for (ShowerSession session : new ArrayList<>(ACTIVE.values())) {
            if (session.task != null) session.task.cancel();
        }
        ACTIVE.clear();
    }

    private static void stop(String key, boolean cancel) {
        ShowerSession session = ACTIVE.remove(key);
        if (session != null && cancel && session.task != null) session.task.cancel();
    }

    private static void wash(Player player, ShowerSession session) {
        if (!session.washed.add(player.getUniqueId())) return;
        if (showerMethod == null || session.extras == null) return;
        try {
            showerMethod.invoke(session.extras, player, session.head);
        } catch (Throwable ignored) {
        }
    }

    private static void tick(String key, ShowerSession s) {
        if (ACTIVE.get(key) != s) {
            if (s.task != null) s.task.cancel();
            return;
        }
        World world = s.head.getWorld();
        if (world == null) {
            stop(key, true);
            return;
        }
        int bx = s.head.getX(), by = s.head.getY(), bz = s.head.getZ();
        if (!world.isChunkLoaded(bx >> 4, bz >> 4)) return;
        Block block = world.getBlockAt(bx, by, bz);
        if (!Tag.TRAPDOORS.isTagged(block.getType())
                || !(block.getBlockData() instanceof Waterlogged wl) || !wl.isWaterlogged()) {
            stop(key, true);
            return;
        }
        s.ticks++;
        double cx = bx + 0.5, cz = bz + 0.5;
        double topY = by + 0.1;
        double landY = by - 3.5;
        for (int y = by - 1; y >= by - 8; y--) {
            Block below = world.getBlockAt(bx, y, bz);
            if (below.getType().isSolid()) {
                landY = y + 1.0;
                break;
            }
        }
        List<Player> under = new ArrayList<>();
        for (Player p : world.getPlayers()) {
            Location loc = p.getLocation();
            double dx = Math.abs(loc.getX() - cx);
            double dz = Math.abs(loc.getZ() - cz);
            double dy = (by + 1.0) - loc.getY();
            if (dx <= 1.3 && dz <= 1.3 && dy >= 1.5 && dy <= 3.3) {
                under.add(p);
                p.setFireTicks(0);
                wash(p, s);
            }
        }
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < 2; i++) {
            double ox = (rnd.nextDouble() - 0.5) * 0.8;
            double oz = (rnd.nextDouble() - 0.5) * 0.8;
            world.spawnParticle(Particle.DRIPPING_WATER, cx + ox, topY, cz + oz, 1, 0.0, 0.0, 0.0, 0.0);
        }
        double span = Math.max(0.4, topY - landY);
        for (int i = 0; i < 4; i++) {
            double ox = (rnd.nextDouble() - 0.5) * 0.85;
            double oz = (rnd.nextDouble() - 0.5) * 0.85;
            double y = topY - rnd.nextDouble() * span;
            world.spawnParticle(Particle.FALLING_WATER, cx + ox, y, cz + oz, 1, 0.0, 0.0, 0.0, 0.0);
        }
        if (under.isEmpty()) {
            if (s.ticks % 2 == 0) {
                world.spawnParticle(Particle.SPLASH, cx, landY + 0.03, cz, 5, 0.3, 0.02, 0.3, 0.02);
            }
        } else {
            for (Player p : under) {
                Location loc = p.getLocation();
                world.spawnParticle(Particle.SPLASH, loc.getX(), loc.getY() + 1.75, loc.getZ(), 4, 0.28, 0.06, 0.28, 0.02);
            }
            if (s.ticks % 4 == 0) {
                world.spawnParticle(Particle.SPLASH, cx, landY + 0.03, cz, 4, 0.3, 0.02, 0.3, 0.02);
            }
        }
        if (s.ticks % 12 == 0) {
            double ox = (rnd.nextDouble() - 0.5) * 0.6;
            double oz = (rnd.nextDouble() - 0.5) * 0.6;
            world.playSound(new Location(world, cx + ox, topY, cz + oz),
                    Sound.BLOCK_POINTED_DRIPSTONE_DRIP_WATER, 0.55f, 1.15f + rnd.nextFloat() * 0.45f);
        }
        if (s.ticks % 50 == 0) {
            world.playSound(new Location(world, cx, by + 0.5, cz), Sound.BLOCK_WATER_AMBIENT, 0.28f, 1.35f);
        }
    }
}
