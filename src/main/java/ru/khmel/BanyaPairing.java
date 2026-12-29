package ru.khmel;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

/** Банные тонкости: «правильная парка» веником в пару и полок из деревянных плит. */
public final class BanyaPairing {
    private static final String[] WOODS = {"OAK_", "SPRUCE_", "BIRCH_", "JUNGLE_", "ACACIA_", "DARK_OAK_",
            "MANGROVE_", "CHERRY_", "PALE_OAK_", "BAMBOO_", "CRIMSON_", "WARPED_"};
    private static final Map<String, long[]> HITS = new HashMap<>();
    private static KhmelPlugin plugin;
    private static BukkitTask task;
    private static Field instanceField;
    private static Field lastSteamField;
    private static boolean fieldsReady;

    private BanyaPairing() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        registerAchievements(owner);
        if (task != null) return;
        task = Bukkit.getScheduler().runTaskTimer(owner, BanyaPairing::tick, 20L, 10L);
    }

    public static synchronized void uninstall() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        HITS.clear();
        plugin = null;
    }

    private static void registerAchievements(KhmelPlugin owner) {
        try {
            Field field = StatsManager.class.getDeclaredField("ACHIEVEMENTS");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, String[]> map = (Map<String, String[]>) field.get(null);
            map.put("proper_steam", new String[]{"Правильная парка", "попарить друга веником в пару"});
            map.put("polok", new String[]{"На полке", "париться на деревянном полке"});
        } catch (Throwable t) {
            owner.getLogger().warning("Не удалось добавить банные достижения: " + t);
        }
    }

    private static long steamAt(Player player) {
        try {
            if (!fieldsReady) {
                instanceField = Extras.class.getDeclaredField("instance");
                instanceField.setAccessible(true);
                lastSteamField = Extras.class.getDeclaredField("lastSteam");
                lastSteamField.setAccessible(true);
                fieldsReady = true;
            }
            Object extras = instanceField.get(null);
            if (extras == null) return 0L;
            Object map = lastSteamField.get(extras);
            if (!(map instanceof Map<?, ?> m)) return 0L;
            Object v = m.get(player.getUniqueId());
            return v instanceof Long l ? l : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static boolean inSteam(Player player, long windowMs) {
        long at = steamAt(player);
        return at > 0L && System.currentTimeMillis() - at <= windowMs;
    }

    /** Вызывается из Brooms.slap после обычного шлепка. */
    public static void beat(Player attacker, Player victim) {
        if (plugin == null || attacker == null || victim == null) return;
        if (!inSteam(attacker, 5000L) && !inSteam(victim, 5000L)) return;
        long now = System.currentTimeMillis();
        String key = attacker.getUniqueId() + "_" + victim.getUniqueId();
        long[] rec = HITS.computeIfAbsent(key, k -> new long[]{0L, 0L});
        if (now - rec[1] > 12000L) rec[0] = 0L;
        rec[0]++;
        rec[1] = now;
        if (rec[0] < 3L) {
            attacker.sendActionBar(Text.c("&7Правильная парка: &f" + rec[0] + "/3"));
            return;
        }
        rec[0] = 0L;
        victim.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 1, true, true, true));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 300, 0, true, true, true));
        victim.removePotionEffect(PotionEffectType.NAUSEA);
        victim.removePotionEffect(PotionEffectType.SLOWNESS);
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 0.8f);
        victim.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, victim.getLocation().add(0, 1.2, 0), 16, 0.4, 0.5, 0.4);
        Text.send(attacker, "&6Правильная парка! &7" + victim.getName() + " распарен как надо.");
        Text.send(victim, "&6Вам устроили правильную парку! &7Регенерация и поглощение.");
        StatsManager.grant(attacker, "proper_steam");
        StatsManager.grant(victim, "proper_steam");
    }

    private static void tick() {
        if (plugin == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!inSteam(player, 3000L)) continue;
            if (!onWoodenShelf(player)) continue;
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 1, true, false, true));
            StatsManager.grant(player, "polok");
        }
    }

    private static boolean onWoodenShelf(Player player) {
        Location loc = player.getLocation();
        Block a = loc.getBlock();
        Block b = loc.clone().add(0, -1, 0).getBlock();
        return woodenShelf(a.getType()) || woodenShelf(b.getType());
    }

    private static boolean woodenShelf(Material m) {
        if (m == null) return false;
        String n = m.name();
        if (!n.endsWith("_SLAB") && !n.endsWith("_STAIRS")) return false;
        for (String wood : WOODS) {
            if (n.startsWith(wood)) return true;
        }
        return false;
    }
}
