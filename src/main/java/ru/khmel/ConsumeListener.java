package ru.khmel;

import org.bukkit.Sound;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Употребление напитков и уксуса. */
public final class ConsumeListener implements Listener {
    private final KhmelPlugin plugin;

    public ConsumeListener(KhmelPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        String id = plugin.items().idOf(item);
        if (id == null) return;
        var player = event.getPlayer();

        if (id.equals("must") || id.equals("braga")) {
            event.setCancelled(true);
            Text.send(player, "&cЭто полуфабрикат — его нужно бродить, перегонять или выдерживать.");
            return;
        }
        if (id.equals("vinegar")) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 8 * 20, 0, true, true, true));
            Text.send(player, "&7Кисло... Вы выпили уксус.");
            return;
        }
        if (!id.startsWith("drink_")) return;

        if (!"final".equals(plugin.items().stageOf(item))) {
            event.setCancelled(true);
            Text.send(player, "&cМолодой напиток ещё не готов — поставьте его в бочку на выдержку.");
            return;
        }
        Drink d = plugin.drinks().get(plugin.items().drinkIdOf(item));
        if (d == null) return;
        Quality q = plugin.items().qualityOf(item, Quality.NORMAL);
        d.category().applyEffects(player, d, q);
        DrunkManager.onDrink(player, d, q);
        StatsManager.drink(player, d);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.8f, 1f);
        Text.send(player, "&7Вы выпили: " + d.category().color() + d.name() + " &7(" + q.color() + q.display() + "&7).");
    }
}
