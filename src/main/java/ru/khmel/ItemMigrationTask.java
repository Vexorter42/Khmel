package ru.khmel;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/** Периодически чинит старые предметы плагина в инвентарях (чтобы они совпадали с рецептами и умели ПКМ по воздуху). */
public final class ItemMigrationTask implements Runnable {
    private static KhmelPlugin plugin;
    private static BukkitTask task;

    private ItemMigrationTask() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (task != null) return;
        task = Bukkit.getScheduler().runTaskTimer(owner, new ItemMigrationTask(), 40L, 40L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        plugin = null;
    }

    @Override
    public void run() {
        if (plugin == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            ItemMigration.fix(player, plugin.items());
        }
    }
}
