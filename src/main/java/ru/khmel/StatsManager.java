package ru.khmel;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/** Статистика игроков, достижения и таблица лидеров (файл stats.yml). */
public final class StatsManager {
    public static final class PlayerData {
        public String name;
        public int drinks;
        public final Set<String> unique = new HashSet<>();
        public int smoked;
        public int hookahPuffs;
        public int hookahBroken;
        public int vomits;
        public final Set<String> achievements = new HashSet<>();
    }

    private static final Map<String, String[]> ACHIEVEMENTS = new LinkedHashMap<>();

    static {
        ACHIEVEMENTS.put("first_drink", new String[]{"Первый глоток", "выпить первый напиток"});
        ACHIEVEMENTS.put("collector", new String[]{"Дегустатор", "попробовать все напитки"});
        ACHIEVEMENTS.put("smoker", new String[]{"Дымный перерыв", "выкурить 10 сигарет/сигар/косяков"});
        ACHIEVEMENTS.put("hookah_lover", new String[]{"Кальянщик", "сделать 10 затяжек кальяна"});
        ACHIEVEMENTS.put("hookah_breaker", new String[]{"Громила", "разбить кальян"});
        ACHIEVEMENTS.put("drunk_90", new String[]{"На краю", "достичь 90% опьянения"});
        ACHIEVEMENTS.put("vomited", new String[]{"Не выдержал", "впервые вырвать"});
    }

    private static KhmelPlugin plugin;
    private static StatsManager instance;
    private static BukkitTask task;
    private static boolean dirty;

    private final Map<UUID, PlayerData> data = new HashMap<>();
    private final Map<String, UUID> byName = new HashMap<>();
    private final File file;

    private StatsManager(KhmelPlugin owner) {
        this.file = new File(owner.getDataFolder(), "stats.yml");
        load();
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new StatsManager(owner);
        task = Bukkit.getScheduler().runTaskTimer(owner, () -> {
            if (dirty) instance.save();
        }, 600L, 600L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (instance != null) {
            instance.save();
            instance = null;
        }
        plugin = null;
    }

    private static PlayerData dataOf(Player player) {
        if (instance == null) return null;
        PlayerData d = instance.data.computeIfAbsent(player.getUniqueId(), id -> new PlayerData());
        d.name = player.getName();
        instance.byName.put(player.getName().toLowerCase(Locale.ROOT), player.getUniqueId());
        return d;
    }

    public static void drink(Player player, Drink drink) {
        PlayerData d = dataOf(player);
        if (d == null) return;
        d.drinks++;
        d.unique.add(drink.id());
        dirty = true;
        if (d.drinks == 1) grant(player, "first_drink");
        if (d.unique.size() >= plugin.drinks().all().size()) grant(player, "collector");
    }

    public static void smoke(Player player) {
        PlayerData d = dataOf(player);
        if (d == null) return;
        d.smoked++;
        dirty = true;
        if (d.smoked >= 10) grant(player, "smoker");
    }

    public static void hookahPuff(Player player) {
        PlayerData d = dataOf(player);
        if (d == null) return;
        d.hookahPuffs++;
        dirty = true;
        if (d.hookahPuffs >= 10) grant(player, "hookah_lover");
    }

    public static void hookahBroken(Player player) {
        PlayerData d = dataOf(player);
        if (d == null) return;
        d.hookahBroken++;
        dirty = true;
        grant(player, "hookah_breaker");
    }

    public static void drunkMax(Player player) {
        grant(player, "drunk_90");
    }

    public static void vomited(Player player) {
        PlayerData d = dataOf(player);
        if (d == null) return;
        d.vomits++;
        dirty = true;
        grant(player, "vomited");
    }

    public static void grant(Player player, String id) {
        PlayerData d = dataOf(player);
        if (d == null) return;
        if (!d.achievements.add(id)) return;
        dirty = true;
        String[] info = ACHIEVEMENTS.getOrDefault(id, new String[]{id, ""});
        for (Player online : Bukkit.getOnlinePlayers()) {
            Text.send(online, "&6[Хмель] &e" + player.getName() + " &7получил достижение &f«" + info[0] + "»&7 — " + info[1] + ".");
        }
        player.playSound(player.getLocation(), org.bukkit.Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
    }

    public static void sendStats(org.bukkit.command.CommandSender sender, String targetName) {
        if (instance == null) {
            Text.send(sender, "&cСтатистика ещё не загружена.");
            return;
        }
        PlayerData d = null;
        String display = targetName;
        if (targetName == null) {
            if (!(sender instanceof Player player)) {
                Text.send(sender, "&cУкажите игрока: /khmel stats <игрок>");
                return;
            }
            d = dataOf(player);
            display = player.getName();
        } else {
            UUID id = instance.byName.get(targetName.toLowerCase(Locale.ROOT));
            if (id != null) {
                d = instance.data.get(id);
                if (d != null && d.name != null) display = d.name;
            }
        }
        if (d == null) {
            Text.send(sender, "&cНет статистики по игроку: " + targetName);
            return;
        }
        Text.send(sender, "&6&lСтатистика: &f" + display);
        Text.send(sender, "&7Выпито напитков: &f" + d.drinks + " &8(уникальных: &f" + d.unique.size() + "&8/&f" + plugin.drinks().all().size() + "&8)");
        Text.send(sender, "&7Выкурено сигарет/сигар/косяков: &f" + d.smoked);
        Text.send(sender, "&7Затяжек кальяна: &f" + d.hookahPuffs + " &8• &7разбито кальянов: &f" + d.hookahBroken);
        Text.send(sender, "&7Приступов рвоты: &f" + d.vomits);
        List<String> names = new ArrayList<>();
        for (String id : d.achievements) names.add(ACHIEVEMENTS.getOrDefault(id, new String[]{id, ""})[0]);
        Text.send(sender, "&7Достижения (" + names.size() + "/" + ACHIEVEMENTS.size() + "): &f" + (names.isEmpty() ? "—" : String.join(", ", names)));
    }

    public static void sendTop(org.bukkit.command.CommandSender sender) {
        if (instance == null) {
            Text.send(sender, "&cСтатистика ещё не загружена.");
            return;
        }
        List<Map.Entry<UUID, PlayerData>> list = new ArrayList<>(instance.data.entrySet());
        list.sort(Comparator.comparingInt((Map.Entry<UUID, PlayerData> e) -> e.getValue().unique.size()).reversed()
                .thenComparing(Comparator.comparingInt((Map.Entry<UUID, PlayerData> e) -> e.getValue().drinks).reversed()));
        Text.send(sender, "&6&lТоп дегустаторов:");
        int shown = 0;
        for (Map.Entry<UUID, PlayerData> e : list) {
            PlayerData d = e.getValue();
            if (d.drinks == 0 && d.smoked == 0) continue;
            shown++;
            Text.send(sender, "&e" + shown + ". &f" + (d.name == null ? "?" : d.name) + " &7— напитков: &f" + d.drinks
                    + " &8(уникальных " + d.unique.size() + ")&7, кальян: &f" + d.hookahPuffs);
            if (shown >= 5) break;
        }
        if (shown == 0) Text.send(sender, "&7Пока никто ничего не пил и не курил.");
    }

    private void load() {
        if (!file.isFile()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        for (String key : yml.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            PlayerData d = new PlayerData();
            d.name = yml.getString(key + ".name");
            d.drinks = yml.getInt(key + ".drinks");
            d.unique.addAll(yml.getStringList(key + ".unique"));
            d.smoked = yml.getInt(key + ".smoked");
            d.hookahPuffs = yml.getInt(key + ".hookah-puffs");
            d.hookahBroken = yml.getInt(key + ".hookah-broken");
            d.vomits = yml.getInt(key + ".vomits");
            d.achievements.addAll(yml.getStringList(key + ".achievements"));
            data.put(id, d);
            if (d.name != null) byName.put(d.name.toLowerCase(Locale.ROOT), id);
        }
    }

    private void save() {
        dirty = false;
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerData> e : data.entrySet()) {
            String key = e.getKey().toString();
            PlayerData d = e.getValue();
            yml.set(key + ".name", d.name);
            yml.set(key + ".drinks", d.drinks);
            yml.set(key + ".unique", new ArrayList<>(d.unique));
            yml.set(key + ".smoked", d.smoked);
            yml.set(key + ".hookah-puffs", d.hookahPuffs);
            yml.set(key + ".hookah-broken", d.hookahBroken);
            yml.set(key + ".vomits", d.vomits);
            yml.set(key + ".achievements", new ArrayList<>(d.achievements));
        }
        try {
            if (!file.getParentFile().isDirectory()) file.getParentFile().mkdirs();
            yml.save(file);
        } catch (Exception ex) {
            if (plugin != null) plugin.getLogger().warning("Не удалось сохранить stats.yml: " + ex.getMessage());
        }
    }
}
