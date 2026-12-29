package ru.khmel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

/** «Белочка» — белая горячка после тяжёлой пьянки: игроку мерещатся белые зверьки вокруг. */
public final class Belochka {
    private static final String TAG = "khmel_belochka";
    private static final Map<UUID, BukkitTask> TASKS = new HashMap<>();
    private static final Map<UUID, List<ItemDisplay>> DISPLAYS = new HashMap<>();

    private Belochka() {
    }

    private static ItemStack squirrelItem() {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("khmel", "belochka"));
        stack.setItemMeta(meta);
        return stack;
    }

    public static void trigger(Player player) {
        if (player == null || TASKS.containsKey(player.getUniqueId())) return;
        KhmelPlugin plugin = Bukkit.getPluginManager().getPlugin("Khmel") instanceof KhmelPlugin kp ? kp : null;
        if (plugin == null) return;
        World world = player.getWorld();
        Location base = player.getLocation();
        List<ItemDisplay> displays = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            double angle = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
            double radius = 2.2 + ThreadLocalRandom.current().nextDouble() * 1.6;
            Location at = base.clone().add(Math.cos(angle) * radius, 0.35, Math.sin(angle) * radius);
            ItemDisplay display = world.spawn(at, ItemDisplay.class);
            display.setItemStack(squirrelItem());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
            display.setShadowRadius(0f);
            display.setShadowStrength(0f);
            display.setPersistent(false);
            display.addScoreboardTag(TAG);
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.getUniqueId().equals(player.getUniqueId())) other.hideEntity(plugin, display);
            }
            displays.add(display);
        }
        DISPLAYS.put(player.getUniqueId(), displays);
        world.playSound(player.getLocation(), Sound.ENTITY_RABBIT_AMBIENT, 0.9f, 1.7f);
        world.spawnParticle(Particle.CLOUD, player.getLocation().add(0, 1.2, 0), 20, 0.6, 0.4, 0.6, 0.02);
        Text.send(player, "&eЧто-то белое мелькнуло по углам... &7Белочка пришла!");
        StatsManager.grant(player, "belochka");
        int[] tick = {0};
        BukkitTask[] ref = new BukkitTask[1];
        ref[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tick[0]++;
            if (tick[0] > 260 || !player.isOnline()) {
                ref[0].cancel();
                stop(player.getUniqueId(), player.isOnline());
                return;
            }
            World w = player.getWorld();
            Location p = player.getLocation();
            int alive = 0;
            for (int i = 0; i < displays.size(); i++) {
                ItemDisplay display = displays.get(i);
                if (!display.isValid()) continue;
                alive++;
                double angle = tick[0] * 0.11 + i * 2.1;
                double radius = 2.2 + Math.sin(tick[0] * 0.09 + i) * 0.5;
                double y = p.getY() + 0.32 + Math.abs(Math.sin(tick[0] * 0.22 + i * 1.7)) * 0.35;
                Location loc = new Location(w, p.getX() + Math.cos(angle) * radius, y, p.getZ() + Math.sin(angle) * radius);
                loc.setYaw((float) (-Math.toDegrees(angle)) - 90f);
                display.teleport(loc);
            }
            if (tick[0] % 20 == 0) {
                w.playSound(p, Sound.ENTITY_RABBIT_AMBIENT, 0.55f, 1.5f + ThreadLocalRandom.current().nextFloat() * 0.5f);
            }
            if (tick[0] % 30 == 0 && alive > 0) {
                ItemDisplay d = displays.get(ThreadLocalRandom.current().nextInt(displays.size()));
                if (d.isValid()) w.spawnParticle(Particle.CLOUD, d.getLocation(), 4, 0.15, 0.1, 0.15, 0.01);
            }
        }, 2L, 2L);
        TASKS.put(player.getUniqueId(), ref[0]);
    }

    public static void stop(Player player) {
        if (player == null) return;
        stop(player.getUniqueId(), true);
    }

    private static void stop(UUID id, boolean message) {
        BukkitTask task = TASKS.remove(id);
        if (task != null) task.cancel();
        List<ItemDisplay> list = DISPLAYS.remove(id);
        if (list != null) {
            for (ItemDisplay display : list) {
                if (display != null && display.isValid()) display.remove();
            }
        }
        if (message) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                Text.send(player, "&aБелочка убежала. &7Проспись, мужик.");
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_RABBIT_HURT, 0.5f, 1.6f);
            }
        }
    }

    public static void stopAll() {
        for (UUID id : new ArrayList<>(TASKS.keySet())) stop(id, false);
        for (World world : Bukkit.getWorlds()) {
            for (ItemDisplay display : world.getEntitiesByClass(ItemDisplay.class)) {
                if (display.getScoreboardTags().contains(TAG)) display.remove();
            }
        }
    }
}
