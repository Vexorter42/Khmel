package ru.khmel;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** Рвота «струёй»: предметы вылетают по одному за тик вперёд по взгляду и через ~2 с исчезают. */
public final class PukeStream {
    private static final Material[] ITEMS = {
            Material.SOUL_SAND, Material.SLIME_BLOCK, Material.MUD, Material.ROTTEN_FLESH, Material.BONE_MEAL
    };

    private PukeStream() {
    }

    public static void spawn(Player player, boolean strong) {
        KhmelPlugin plugin = (KhmelPlugin) Bukkit.getPluginManager().getPlugin("Khmel");
        int count = strong ? 32 : 20;
        for (int i = 0; i < count; i++) {
            final int delay = i;
            Runnable task = () -> {
                if (!player.isOnline()) return;
                World world = player.getWorld();
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                Location mouth = eye.clone().add(dir.clone().multiply(0.45)).add(0, -0.22, 0);
                Item drop = world.dropItem(mouth, new ItemStack(ITEMS[ThreadLocalRandom.current().nextInt(ITEMS.length)]));
                Vector vel = dir.clone().multiply(0.5 + ThreadLocalRandom.current().nextDouble() * 0.25);
                vel.add(new Vector((ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08,
                        0.08 + ThreadLocalRandom.current().nextDouble() * 0.08,
                        (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08));
                drop.setVelocity(vel);
                drop.setPickupDelay(32767);
                drop.setPersistent(false);
                drop.setTicksLived(5960);
            };
            if (plugin != null) Bukkit.getScheduler().runTaskLater(plugin, task, delay);
            else task.run();
        }
    }
}
