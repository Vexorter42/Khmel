package ru.khmel;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;

/** Проверяет новые релизы Khmel на GitHub и пишет админам в чат, когда вышло обновление. */
public final class UpdateNotifier implements Listener {
    private static final String API = "https://api.github.com/repos/Vexorter42/Khmel/releases/latest";
    private static final String FALLBACK_URL = "https://github.com/Vexorter42/Khmel/releases/latest";
    private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern URL = Pattern.compile("\"html_url\"\\s*:\\s*\"([^\"]+)\"");

    private static KhmelPlugin plugin;
    private static UpdateNotifier listener;
    private static BukkitTask task;
    private static String currentVersion = "";
    private static volatile String latestTag;
    private static volatile String latestUrl;
    private static volatile String announcedTag;

    private UpdateNotifier() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (listener != null) return;
        listener = new UpdateNotifier();
        Bukkit.getPluginManager().registerEvents(listener, owner);
        try {
            currentVersion = normalize(owner.getPluginMeta().getVersion());
        } catch (Throwable t) {
            currentVersion = normalize(owner.getDescription().getVersion());
        }
        task = Bukkit.getScheduler().runTaskTimerAsynchronously(owner, UpdateNotifier::check, 60L, 20L * 60L * 60L * 3L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        latestTag = null;
        latestUrl = null;
        announcedTag = null;
        plugin = null;
    }

    private static String normalize(String version) {
        if (version == null) return "";
        String v = version.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        return v;
    }

    private static void check() {
        KhmelPlugin owner = plugin;
        if (owner == null) return;
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(API))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "Khmel-UpdateChecker/" + currentVersion)
                    .header("Accept", "application/vnd.github+json")
                    .GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return;
            String body = response.body();
            Matcher tm = TAG.matcher(body);
            if (!tm.find()) return;
            String tag = normalize(tm.group(1));
            Matcher um = URL.matcher(body);
            String url = um.find() ? um.group(1) : FALLBACK_URL;
            if (!isNewer(tag, currentVersion)) return;
            latestTag = tag;
            latestUrl = url;
            boolean first = !tag.equals(announcedTag);
            if (!first) return;
            announcedTag = tag;
            owner.getLogger().info("Доступно обновление Khmel: v" + tag + " (установлено v" + currentVersion + "). Скачать: " + url);
            Bukkit.getScheduler().runTask(owner, () -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (isAdmin(player)) send(player);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean isNewer(String remote, String local) {
        if (remote == null || remote.isEmpty()) return false;
        if (local == null || local.isEmpty()) return true;
        try {
            String[] a = remote.split("[.\\-]");
            String[] b = local.split("[.\\-]");
            int n = Math.max(a.length, b.length);
            for (int i = 0; i < n; i++) {
                int x = i < a.length ? Integer.parseInt(a[i].replaceAll("[^0-9]", "")) : 0;
                int y = i < b.length ? Integer.parseInt(b[i].replaceAll("[^0-9]", "")) : 0;
                if (x != y) return x > y;
            }
            return false;
        } catch (Throwable t) {
            return !remote.equals(local);
        }
    }

    private static boolean isAdmin(Player player) {
        return player.isOp() || player.hasPermission("khmel.admin");
    }

    private static void send(Player player) {
        String tag = latestTag;
        String url = latestUrl == null ? FALLBACK_URL : latestUrl;
        if (tag == null) return;
        Text.send(player, "&6[Хмель] &eВышло обновление плагина: &fv" + tag + " &7(у тебя v" + currentVersion + ").");
        Text.send(player, "&7Скачать: &f" + url);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isAdmin(player) || latestTag == null || plugin == null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) send(player);
        }, 40L);
    }
}
