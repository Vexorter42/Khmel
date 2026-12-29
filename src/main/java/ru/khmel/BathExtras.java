package ru.khmel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Банные дополнения: купель (вода после пара) и медовый скраб. */
public final class BathExtras implements Listener {
    private static final long STEAM_WINDOW_MS = 15000L;
    private static final long PLUNGE_COOLDOWN_MS = 8000L;
    private static final Map<UUID, Long> LAST_STEAM = new HashMap<>();
    private static final Map<UUID, Long> LAST_PLUNGE = new HashMap<>();
    private static KhmelPlugin plugin;
    private static BathExtras listener;

    private BathExtras() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        if (listener != null) return;
        listener = new BathExtras();
        Bukkit.getPluginManager().registerEvents(listener, owner);
    }

    public static synchronized void uninstall() {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        LAST_STEAM.clear();
        LAST_PLUNGE.clear();
        plugin = null;
    }

    public static void steam(Player player) {
        LAST_STEAM.put(player.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null) return;
        Player player = event.getPlayer();
        if (!player.isInWater()) return;
        long now = System.currentTimeMillis();
        Long steamAt = LAST_STEAM.get(player.getUniqueId());
        if (steamAt == null || now - steamAt > STEAM_WINDOW_MS) return;
        long cooldown = LAST_PLUNGE.getOrDefault(player.getUniqueId(), 0L);
        if (now < cooldown) return;
        LAST_PLUNGE.put(player.getUniqueId(), now + PLUNGE_COOLDOWN_MS);
        LAST_STEAM.remove(player.getUniqueId());
        player.setFireTicks(0);
        player.removePotionEffect(PotionEffectType.NAUSEA);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        sober(player, 25, "Купель");
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 600, 0, true, true, true));
        Location c = player.getLocation().add(0, 1, 0);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 1f, 0.9f);
        player.getWorld().spawnParticle(Particle.SPLASH, c, 24, 0.35, 0.4, 0.35, 0.05);
        Text.send(player, "&bКупель после пара — контраст! &7Скорость на 30 с, похмелье смыто.");
        StatsManager.grant(player, "cold_plunge");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (plugin == null || !"bath_scrub".equals(plugin.items().idOf(hand))) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        if (hand.getAmount() <= 1) player.getInventory().setItemInMainHand(null);
        else hand.setAmount(hand.getAmount() - 1);
        player.removePotionEffect(PotionEffectType.NAUSEA);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.removePotionEffect(PotionEffectType.WEAKNESS);
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 200, 0, true, true, true));
        sober(player, 4, "Банный скраб");
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_HONEY_BOTTLE_DRINK, 0.8f, 1.2f);
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 12, 0.35, 0.45, 0.35);
        Text.send(player, "&6Натёрся медовым скрабом: &7кожа гладкая, голова ясная.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        LAST_STEAM.remove(event.getPlayer().getUniqueId());
        LAST_PLUNGE.remove(event.getPlayer().getUniqueId());
    }

    private static void sober(Player player, int amount, String cause) {
        try {
            Field instField = DrunkManager.class.getDeclaredField("instance");
            instField.setAccessible(true);
            Object manager = instField.get(null);
            if (manager == null) return;
            Method method = DrunkManager.class.getDeclaredMethod("sober", Player.class, int.class, String.class);
            method.setAccessible(true);
            method.invoke(manager, player, amount, cause);
        } catch (Throwable ignored) {
        }
    }
}
