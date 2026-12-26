package ru.khmel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;

/** Густой пар в бане: находит объём помещения вокруг печки и заполняет его клубами по всей площади. */
public final class SaunaMist {
    private static final int MAX_BLOCKS = 3500;
    private static final int MAX_RADIUS = 14;
    private static final int MAX_HEIGHT = 9;
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][] STARTS = {{0, 1, 0}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
            {0, 2, 0}, {1, 2, 0}, {-1, 2, 0}, {0, 2, 1}, {0, 2, -1}, {0, 0, 0}};

    private static final Map<String, List<Location>> ROOMS = new HashMap<>();

    private SaunaMist() {
    }

    /** Вызывает из SaunaSteam каждые 2 тика; progress 0..1 — доля времени горения пара. */
    public static void emit(World world, Location base, double progress) {
        List<Location> room = room(world, base);
        if (room.isEmpty()) return;

        double fade;
        if (progress < 0.03) fade = progress / 0.03;
        else if (progress > 0.88) fade = Math.max(0.0, (1.0 - progress) / 0.12);
        else fade = 1.0;
        fade = Math.max(0.2, fade);

        List<Location> pool = room;
        double spread = Math.min(1.0, progress / 0.08);
        if (spread < 1.0) {
            double reach = 1.2 + spread * 13.0;
            double reach2 = reach * reach;
            List<Location> near = new ArrayList<>();
            for (Location p : room) {
                double dx = p.getX() - base.getX();
                double dz = p.getZ() - base.getZ();
                if (dx * dx + dz * dz <= reach2) near.add(p);
            }
            if (!near.isEmpty()) pool = near;
        }

        int total = Math.max(24, Math.min(110, room.size() / 2));
        int n = (int) Math.round(total * fade);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            Location p = pool.get(rnd.nextInt(pool.size()));
            double x = p.getX() + (rnd.nextDouble() - 0.5) * 0.9;
            double y = p.getY() + (rnd.nextDouble() - 0.5) * 0.7;
            double z = p.getZ() + (rnd.nextDouble() - 0.5) * 0.9;
            int kind = rnd.nextInt(5);
            if (kind == 0) {
                world.spawnParticle(Particle.CLOUD, x, y, z, 1, 0.12, 0.08, 0.12, 0.0);
            } else {
                world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, x, y, z, 1, 0.1, 0.08, 0.1, 0.004);
            }
        }
    }

    private static List<Location> room(World world, Location base) {
        String key = world.getName() + ":" + base.getBlockX() + ":" + base.getBlockY() + ":" + base.getBlockZ();
        List<Location> cached = ROOMS.get(key);
        if (cached != null) return cached;
        if (ROOMS.size() >= 32) ROOMS.clear();
        List<Location> found = discover(world, base.getBlockX(), base.getBlockY(), base.getBlockZ());
        ROOMS.put(key, found);
        return found;
    }

    private static boolean open(Block b) {
        Material m = b.getType();
        return m.isAir() || (!m.isSolid() && !b.isLiquid());
    }

    /** Заливка (BFS) по проходимым блокам от печки: стены/пол/потолок ограничивают комнату. */
    private static List<Location> discover(World world, int bx, int by, int bz) {
        Block start = null;
        for (int[] t : STARTS) {
            if (!world.isChunkLoaded((bx + t[0]) >> 4, (bz + t[2]) >> 4)) continue;
            Block b = world.getBlockAt(bx + t[0], by + t[1], bz + t[2]);
            if (open(b)) {
                start = b;
                break;
            }
        }
        if (start == null) return List.of();

        int sx = start.getX();
        int sy = start.getY();
        int sz = start.getZ();
        List<Location> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        seen.add(pack(0, 0, 0));
        queue.add(new int[]{0, 0, 0});
        while (!queue.isEmpty() && out.size() < MAX_BLOCKS) {
            int[] c = queue.poll();
            int x = sx + c[0];
            int y = sy + c[1];
            int z = sz + c[2];
            out.add(new Location(world, x + 0.5, y + 0.5, z + 0.5));
            for (int[] d : DIRS) {
                int nx = c[0] + d[0];
                int ny = c[1] + d[1];
                int nz = c[2] + d[2];
                if (Math.abs(nx) > MAX_RADIUS || Math.abs(nz) > MAX_RADIUS || ny < -3 || ny > MAX_HEIGHT) continue;
                if (!world.isChunkLoaded((sx + nx) >> 4, (sz + nz) >> 4)) continue;
                long k = pack(nx, ny, nz);
                if (!seen.add(k)) continue;
                if (open(world.getBlockAt(sx + nx, sy + ny, sz + nz))) queue.add(new int[]{nx, ny, nz});
            }
        }
        return out;
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x + 64) << 40) | ((long) (y + 64) << 20) | (long) (z + 64);
    }
}
