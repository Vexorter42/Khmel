package ru.khmel;

import java.util.HashMap;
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
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * Общее опьянение (в духе BreweryX): растёт от крепости напитка, выветривается со временем.
 * 50% — подташнивает, 80% — сильно мутит, 90% — постоянная тошнота и рвота, 95%+ — чаще и сильнее.
 * После сильного опьянения бывает похмелье; вода, молоко, еда и безалкогольные напитки отрезвляют.
 */
public final class DrunkManager implements Listener {
    private static final NamespacedKey KEY_DRUNK = new NamespacedKey("khmel", "drunk");
    private static final NamespacedKey KEY_ITEM = new NamespacedKey("khmel", "item");
    private static final double DECAY_PER_SECOND = 2.0 / 60.0;
    private static final double THRESHOLD_VOMIT = 90.0;
    private static final int VOMIT_INTERVAL_SECONDS = 4;

    private static JavaPlugin plugin;
    private static DrunkManager instance;
    private static BukkitTask task;

    private final Map<UUID, Double> levels = new HashMap<>();
    private final Map<UUID, Integer> vomitTimers = new HashMap<>();
    private final Map<UUID, Integer> tiers = new HashMap<>();
    private final Map<UUID, Integer> hangoverSeconds = new HashMap<>();
    private final Map<UUID, Double> peaks = new HashMap<>();

    private DrunkManager() {
    }

    public static synchronized void start(JavaPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new DrunkManager();
        Bukkit.getPluginManager().registerEvents(instance, owner);
        task = Bukkit.getScheduler().runTaskTimer(owner, instance::tick, 20L, 20L);
        for (Player player : Bukkit.getOnlinePlayers()) {
            instance.load(player);
        }
    }

    public static synchronized void stop() {
        if (instance != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                instance.save(player);
            }
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        if (task != null) {
            task.cancel();
            task = null;
        }
        plugin = null;
    }

    public static void onDrink(Player player, Drink drink, Quality quality) {
        if (instance == null || drink == null || !enabled()) return;
        if (drink.abv() <= 0) {
            if (drink.category() == Category.SOFT) instance.sober(player, 15, "Безалкогольный напиток");
            return;
        }
        instance.add(player, drink.abv() * 1.2 * quality.effectScale());
    }

    public static int percent(Player player) {
        if (instance == null) return 0;
        return (int) Math.round(instance.level(player.getUniqueId()));
    }

    public static boolean enabled() {
        return plugin == null || plugin.getConfig().getBoolean("drunk-enabled", true);
    }

    public static void setEnabled(boolean value) {
        if (plugin == null) return;
        plugin.getConfig().set("drunk-enabled", value);
        plugin.saveConfig();
    }

    public static void resetAll() {
        if (instance == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            instance.levels.put(id, 0.0);
            instance.tiers.put(id, 0);
            instance.vomitTimers.put(id, VOMIT_INTERVAL_SECONDS);
            instance.hangoverSeconds.remove(id);
            instance.peaks.put(id, 0.0);
            player.getPersistentDataContainer().set(KEY_DRUNK, PersistentDataType.DOUBLE, 0.0);
            player.removePotionEffect(PotionEffectType.NAUSEA);
            player.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    private double level(UUID id) {
        return levels.getOrDefault(id, 0.0);
    }

    private void load(Player player) {
        UUID id = player.getUniqueId();
        Double stored = player.getPersistentDataContainer().get(KEY_DRUNK, PersistentDataType.DOUBLE);
        double value = stored == null ? 0.0 : Math.max(0.0, Math.min(100.0, stored));
        levels.put(id, value);
        peaks.put(id, value);
        vomitTimers.putIfAbsent(id, VOMIT_INTERVAL_SECONDS);
        tiers.putIfAbsent(id, tier(value));
    }

    private void save(Player player) {
        Double level = levels.get(player.getUniqueId());
        if (level == null) return;
        player.getPersistentDataContainer().set(KEY_DRUNK, PersistentDataType.DOUBLE, level);
    }

    private void add(Player player, double amount) {
        UUID id = player.getUniqueId();
        double before = level(id);
        double after = Math.min(100.0, before + amount);
        levels.put(id, after);
        peaks.put(id, Math.max(peaks.getOrDefault(id, 0.0), after));
        int newTier = tier(after);
        int oldTier = tiers.getOrDefault(id, tier(before));
        if (newTier > oldTier) {
            switch (newTier) {
                case 1 -> Text.send(player, "&eВы захмелели.");
                case 2 -> Text.send(player, "&6Вас заметно развезло.");
                case 3 -> Text.send(player, "&cВас мутит...");
                case 4 -> Text.send(player, "&c&lВас сейчас вырвет!");
                default -> {
                }
            }
        }
        if (after >= 90.0) StatsManager.drunkMax(player);
        tiers.put(id, newTier);
        player.sendActionBar(Text.c(DrunkHud.line(after, false)));
    }

    private static int tier(double level) {
        if (level >= 90.0) return 4;
        if (level >= 80.0) return 3;
        if (level >= 50.0) return 2;
        if (level >= 20.0) return 1;
        return 0;
    }

    private void sober(Player player, int amount, String cause) {
        UUID id = player.getUniqueId();
        double cur = level(id);
        boolean any = false;
        if (cur > 0) {
            double next = Math.max(0.0, cur - amount);
            levels.put(id, next);
            player.getPersistentDataContainer().set(KEY_DRUNK, PersistentDataType.DOUBLE, next);
            if (next <= 0) {
                peaks.put(id, 0.0);
                tiers.put(id, 0);
            }
            player.sendActionBar(Text.c("&b" + cause + " &7−" + amount + "% &8• " + DrunkHud.line(next, false)));
            any = true;
        }
        Integer hang = hangoverSeconds.get(id);
        if (hang != null && hang > 0) {
            int next = Math.max(0, hang - amount);
            hangoverSeconds.put(id, next);
            if (next == 0) {
                player.removePotionEffect(PotionEffectType.SLOWNESS);
                player.removePotionEffect(PotionEffectType.NAUSEA);
                Text.send(player, "&aПохмелье прошло.");
            }
            any = true;
        }
        if (!any) return;
    }

    private void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            double current = level(id);
            if (current <= 0.0) {
                if (tiers.getOrDefault(id, 0) != 0) tiers.put(id, 0);
                vomitTimers.put(id, VOMIT_INTERVAL_SECONDS);
                int hang = hangoverSeconds.getOrDefault(id, 0);
                if (hang > 0) {
                    int left = Math.max(0, hang - 1);
                    hangoverSeconds.put(id, left);
                    player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 40, 0, true, true, true));
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, true, true, true));
                    player.sendActionBar(Text.c(DrunkHud.hangover(left)));
                    if (left == 0) {
                        peaks.put(id, 0.0);
                        Text.send(player, "&aПохмелье прошло.");
                    }
                }
                continue;
            }
            current = Math.max(0.0, current - DECAY_PER_SECOND);
            levels.put(id, current);
            player.getPersistentDataContainer().set(KEY_DRUNK, PersistentDataType.DOUBLE, current);
            player.sendActionBar(Text.c(DrunkHud.line(current, false)));
            if (current >= THRESHOLD_VOMIT) {
                player.removePotionEffect(PotionEffectType.NAUSEA);
                boolean strong = current >= 95.0;
                int interval = strong ? 3 : VOMIT_INTERVAL_SECONDS;
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, true, true, true));
                int timer = vomitTimers.getOrDefault(id, 0) - 1;
                if (timer <= 0) {
                    vomit(player, strong);
                    timer = interval;
                }
                vomitTimers.put(id, timer);
            } else if (current > 80.0 && !Extras.hasBanyaHat(player)) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 200, 0, false, true, true));
                vomitTimers.put(id, VOMIT_INTERVAL_SECONDS);
            } else {
                if (!BathNausea.active(player)) player.removePotionEffect(PotionEffectType.NAUSEA);
                vomitTimers.put(id, VOMIT_INTERVAL_SECONDS);
            }
            if (current <= 0.0) {
                levels.put(id, 0.0);
                tiers.put(id, 0);
                double peak = peaks.getOrDefault(id, 0.0);
                peaks.put(id, 0.0);
                if (peak >= 70.0) {
                    int hang = (int) Math.round((peak - 50.0) * 2.0);
                    if (hang > 0) {
                        hangoverSeconds.put(id, hang);
                        Text.send(player, "&7Похмелье... Выпейте воды, молока или съешьте что-нибудь.");
                        if (peak >= 95.0) Belochka.trigger(player);
                    }
                }
            }
        }
    }

    /** Приступ рвоты: сгустки слизи и души изо рта — вместо куска песка душ. */
    private static void vomit(Player player, boolean strong) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Location mouth = eye.clone().add(dir.multiply(0.35)).add(0, -0.28, 0);
        World world = player.getWorld();
        int n = strong ? 14 : 10;
        world.spawnParticle(Particle.SOUL, mouth, n, 0.16, 0.10, 0.16, 0.02);
        world.spawnParticle(Particle.ITEM_SLIME, mouth, n, 0.14, 0.08, 0.14, 0.06);
        world.spawnParticle(Particle.CLOUD, mouth, strong ? 8 : 5, 0.15, 0.08, 0.15, 0.02);
        world.playSound(mouth, Sound.ENTITY_PLAYER_BURP, 1.0f, 0.55f);
        world.playSound(mouth, Sound.BLOCK_SLIME_BLOCK_PLACE, 0.7f, 0.6f);
        if (strong) world.playSound(mouth, Sound.ENTITY_PLAYER_BURP, 0.7f, 0.45f);
        StatsManager.vomited(player);
        PukeStream.spawn(player, strong);
    }

    @EventHandler
    public void onConsume(PlayerItemConsumeEvent event) {
        if (instance == null) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (instance.level(id) <= 0.0 && instance.hangoverSeconds.getOrDefault(id, 0) <= 0) return;
        ItemStack item = event.getItem();
        if (item.getPersistentDataContainer().has(KEY_ITEM, PersistentDataType.STRING)) return;
        Material type = item.getType();
        int amount = 0;
        String cause = null;
        if (type == Material.MILK_BUCKET) {
            amount = 20;
            cause = "Молоко";
        } else if (type == Material.POTION) {
            if (item.getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() == PotionType.WATER) {
                amount = 10;
                cause = "Вода";
            }
        } else if (type == Material.HONEY_BOTTLE) {
            amount = 6;
            cause = "Мёд";
        } else if (type.isEdible()) {
            amount = 2;
            cause = "Еда";
        }
        if (amount > 0) instance.sober(player, amount, cause);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        save(player);
        UUID id = player.getUniqueId();
        levels.remove(id);
        vomitTimers.remove(id);
        tiers.remove(id);
        hangoverSeconds.remove(id);
        peaks.remove(id);
    }
}
