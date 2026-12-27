package ru.khmel;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.block.Block;
import org.bukkit.scheduler.BukkitTask;

/** Состояние включённого душа: люк, задача капель и кто уже помылся. */
final class ShowerSession {
    final String key;
    final Block head;
    final Extras extras;
    final Set<UUID> washed = new HashSet<>();
    BukkitTask task;
    long lastToggle;
    int ticks;

    ShowerSession(String key, Block head, Extras extras) {
        this.key = key;
        this.head = head;
        this.extras = extras;
    }
}
