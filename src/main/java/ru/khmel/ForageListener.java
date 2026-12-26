package ru.khmel;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/** Дикорастущее сырьё: хмель, виноград, табак, травы, можжевельник. */
public final class ForageListener implements Listener {
    private final KhmelPlugin plugin;

    public ForageListener(KhmelPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (event.isCancelled()) return;
        Block block = event.getBlock();
        Material type = block.getType();
        Location dropAt = block.getLocation().add(0.5, 0.25, 0.5);
        switch (type) {
            case VINE, CAVE_VINES, CAVE_VINES_PLANT -> chance(dropAt, "hops", 0.15);
            case JUNGLE_LEAVES -> chance(dropAt, "hops", 0.06);
            case SWEET_BERRY_BUSH -> chance(dropAt, "grapes", 0.20);
            case FERN, LARGE_FERN -> chance(dropAt, "tobacco_leaf", 0.12);
            case SHORT_GRASS, TALL_GRASS -> {
                chance(dropAt, "hemp", 0.08);
                chance(dropAt, "mint", 0.07);
            }
            case DEAD_BUSH -> chance(dropAt, "wormwood", 0.30);
            case SPRUCE_LEAVES -> chance(dropAt, "juniper", 0.10);
            default -> {
            }
        }
    }

    private void chance(Location at, String rawId, double probability) {
        if (ThreadLocalRandom.current().nextDouble() < probability) {
            at.getWorld().dropItemNaturally(at, plugin.items().raw(rawId, 1));
        }
    }
}
