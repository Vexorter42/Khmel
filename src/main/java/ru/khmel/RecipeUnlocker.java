package ru.khmel;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Открывает игроку все рецепты плагина в ванильной книге рецептов. */
public final class RecipeUnlocker implements Listener {
    private final KhmelPlugin plugin;

    public RecipeUnlocker(KhmelPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> unlock(event.getPlayer()), 20L);
    }

    public int unlock(Player player) {
        List<String> names = new ArrayList<>();
        for (String base : new String[]{"malt", "dark_malt", "dried_tobacco", "dried_herb"}) {
            names.add(base + "_furnace");
            names.add(base + "_smoker");
        }
        for (String name : new String[]{"yeast", "cigarette", "cigar", "joint", "hookah_empty", "mouthpiece",
                "broom_birch", "broom_oak", "broom_juniper",
                "broom_birch_alt", "broom_oak_alt", "broom_juniper_alt", "guide_book", "ladle", "banya_hat"}) {
            names.add(name);
        }
        for (String flavor : Items.HOOKAH_FLAVORS) names.add("hookah_" + flavor);
        int count = 0;
        for (String name : names) {
            try {
                if (player.discoverRecipe(new NamespacedKey("khmel", name))) count++;
            } catch (Throwable ignored) {
            }
        }
        return count;
    }

    public void unlockAll() {
        for (Player player : Bukkit.getOnlinePlayers()) unlock(player);
    }
}
