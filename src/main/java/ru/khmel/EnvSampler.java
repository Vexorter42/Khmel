package ru.khmel;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;

/** Сбор входных данных для Env из реального мира (биом, погода, ближайшие блоки). */
public final class EnvSampler {
    private EnvSampler() {
    }

    public static Env.Climate sample(Location loc) {
        World w = loc.getWorld();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        double biomeTemp = w.getTemperature(x, y, z);
        double baseHumidity = w.getHumidity(x, y, z);
        boolean sky = w.getHighestBlockYAt(x, z) <= y;
        boolean raining = w.hasStorm() && sky;
        long time = w.getTime();

        int heat = 0;
        int cold = 0;
        int water = 0;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (dx * dx + dz * dz > 18) continue;
                for (int dy = -2; dy <= 3; dy++) {
                    Block b = w.getBlockAt(x + dx, y + dy, z + dz);
                    Material m = b.getType();
                    if (m == Material.WATER) {
                        water++;
                    } else if (m == Material.LAVA || m == Material.MAGMA_BLOCK || m == Material.FIRE
                            || m == Material.SOUL_FIRE) {
                        heat++;
                    } else if (m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE
                            || m == Material.FURNACE || m == Material.BLAST_FURNACE || m == Material.SMOKER) {
                        if (b.getBlockData() instanceof Lightable lightable && lightable.isLit()) heat++;
                    } else if (m == Material.ICE || m == Material.PACKED_ICE || m == Material.BLUE_ICE
                            || m == Material.SNOW_BLOCK || m == Material.SNOW || m == Material.POWDER_SNOW
                            || m == Material.WATER_CAULDRON) {
                        cold++;
                    }
                }
            }
        }
        return Env.compute(new Env.Inputs(biomeTemp, baseHumidity, y, sky, raining, time, heat, cold, water));
    }
}
