package ru.khmel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Тошнота в пару: без войлочной шапки после пары секунд в облаке начинает мутить, в шапке — нет. */
public final class BathNausea {
    private static final Map<UUID, long[]> DATA = new HashMap<>();
    private static final long DELAY_MS = 1200L;
    private static final long KEEP_MS = 1200L;
    private static final long REFRESH_MS = 900L;

    private BathNausea() {
    }

    /** Игрок стоит в пару без шапки. */
    public static void expose(Player player) {
        long now = System.currentTimeMillis();
        long[] data = DATA.get(player.getUniqueId());
        if (data == null) {
            data = new long[]{now, now + KEEP_MS, 0L};
            DATA.put(player.getUniqueId(), data);
        }
        data[1] = now + KEEP_MS;
        if (now - data[0] >= DELAY_MS && now >= data[2]) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 50, 0, true, true, true));
            data[2] = now + REFRESH_MS;
        }
    }

    /** Игрок в шапке: тошнота в пару проходит. */
    public static void calm(Player player) {
        long[] data = DATA.remove(player.getUniqueId());
        if (data != null) player.removePotionEffect(PotionEffectType.NAUSEA);
    }

    public static boolean active(Player player) {
        long[] data = DATA.get(player.getUniqueId());
        if (data == null) return false;
        if (System.currentTimeMillis() > data[1]) {
            DATA.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    public static void clear(Player player) {
        DATA.remove(player.getUniqueId());
    }
}
