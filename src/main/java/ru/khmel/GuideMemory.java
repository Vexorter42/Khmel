package ru.khmel;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

/** Помнит последнюю открытую страницу справочника, чтобы /khmel guide возвращался на неё. */
public final class GuideMemory {
    private static final Map<UUID, String> LAST = new ConcurrentHashMap<>();

    private GuideMemory() {
    }

    public static void remember(Player player, String page) {
        LAST.put(player.getUniqueId(), page);
    }

    public static String last(Player player) {
        return LAST.get(player.getUniqueId());
    }

    public static void clear(Player player) {
        LAST.remove(player.getUniqueId());
    }
}
