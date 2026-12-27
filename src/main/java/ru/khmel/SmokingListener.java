package ru.khmel;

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
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Сигареты, сигара, косяк, кальян и помол табака на точильном камне. */
public final class SmokingListener implements Listener {
    private final KhmelPlugin plugin;
    private final Map<UUID, Long> cooldownUntil = new HashMap<>();

    public SmokingListener(KhmelPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cooldownUntil.remove(event.getPlayer().getUniqueId());
    }

    /** Сушёный лист табака перетирается в крошку ПКМ по точильному камню. */
    @EventHandler(ignoreCancelled = true)
    public void onGrindstone(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.GRINDSTONE) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        String id = plugin.items().idOf(hand);
        if ("tobacco_leaf".equals(id)) {
            event.setCancelled(true);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            Text.send(player, "&eЛист сначала высушите в печи или коптильне.");
            return;
        }
        if (!"dried_tobacco".equals(id)) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        int left = hand.getAmount() - 1;
        if (left <= 0) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(left);
            player.getInventory().setItemInMainHand(hand);
        }
        plugin.items().give(player, player.getLocation(), plugin.items().raw("tobacco_crumbs", 1));
        clicked.getWorld().playSound(clicked.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1f, 0.8f);
        clicked.getWorld().spawnParticle(Particle.CLOUD, clicked.getLocation().add(0.5, 0.6, 0.5), 4, 0.2, 0.1, 0.2, 0.01);
        Text.send(player, "&6Сушёный лист перетёрт в табачную крошку.");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        String id = plugin.items().idOf(hand);
        if (id == null) return;

        boolean hookah = id.startsWith("hookah_") && !id.equals("hookah_empty");
        if (!hookah && !id.equals("cigarette") && !id.equals("joint") && !id.equals("cigar")) return;

        if (player.isSneaking()) {
            event.setCancelled(true);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            Extras.blowSmokeRing(player, id, hand);
            return;
        }

        if (hookah && event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            event.setCancelled(true);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            HookahManager.tryPlace(player, hand, id, event.getClickedBlock(), event.getBlockFace());
            return;
        }
        if (hookah && !HookahManager.isMouthpiece(player.getInventory().getItemInOffHand())) {
            event.setCancelled(true);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            Text.send(player, "&eВозьмите мундштук во вторую руку, чтобы курить кальян из рук. Или поставьте его в мир (ПКМ по блоку).");
            return;
        }

        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);

        long now = System.currentTimeMillis();
        long until = cooldownUntil.getOrDefault(player.getUniqueId(), 0L);
        if (now < until) return;

        if (hookah) {
            smokeHookah(player, hand, id);
        } else if (id.equals("cigar")) {
            smokeCigar(player, hand);
        } else {
            smokeRolled(player, hand, id.equals("joint"));
        }
    }

    private void smokeCigar(Player player, ItemStack hand) {
        cooldownUntil.put(player.getUniqueId(), System.currentTimeMillis() + 3000);
        int left = hand.getAmount() - 1;
        if (left <= 0) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(left);
            player.getInventory().setItemInMainHand(hand);
        }
        Location mouth = mouth(player, 0.35);
        player.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, mouth, 6, 0.1, 0.1, 0.1, 0.008);
        player.getWorld().spawnParticle(Particle.SMOKE, mouth, 5, 0.08, 0.06, 0.08, 0.01);
        apply(player, PotionEffectType.SPEED, 30);
        apply(player, PotionEffectType.REGENERATION, 10);
        Text.send(player, "&6Вы раскурили сигару. &7Бодрость и силы на 30 секунд.");
        StatsManager.smoke(player);
        SmokeAmbience.lit(player, "cigar");
        smokeSounds(player, false, 0.78f);
    }

    private void smokeRolled(Player player, ItemStack hand, boolean joint) {
        cooldownUntil.put(player.getUniqueId(), System.currentTimeMillis() + (joint ? 2000 : 1200));
        int left = hand.getAmount() - 1;
        if (left <= 0) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(left);
            player.getInventory().setItemInMainHand(hand);
        }
        Location mouth = mouth(player, 0.35);
        if (joint) {
            player.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, mouth, 4, 0.08, 0.08, 0.08, 0.005);
            player.getWorld().spawnParticle(Particle.SMOKE, mouth, 5, 0.1, 0.05, 0.1, 0.01);
            apply(player, PotionEffectType.SLOWNESS, 10);
            apply(player, PotionEffectType.REGENERATION, 8);
            Text.send(player, "&aВы закурили косяк. &7Мир немного замедлился...");
        } else {
            player.getWorld().spawnParticle(Particle.SMOKE, mouth, 6, 0.06, 0.06, 0.06, 0.01);
            apply(player, PotionEffectType.SPEED, 15);
            Text.send(player, "&fВы закурили сигарету. &7Бодрость на 15 секунд.");
        }
        smokeSounds(player, false, joint ? 0.9f : 1.12f);
        StatsManager.smoke(player);
        SmokeAmbience.lit(player, joint ? "joint" : "cigarette");
    }

    private void smokeHookah(Player player, ItemStack hand, String id) {
        int charges = plugin.items().chargesOf(hand);
        if (charges <= 0) {
            Text.send(player, "&eКальян пуст — заправьте его заново.");
            return;
        }
        cooldownUntil.put(player.getUniqueId(), System.currentTimeMillis() + 1500);
        String flavor = id.substring("hookah_".length());
        boolean infinite = HookahManager.isInfinite();
        int left = infinite ? charges : charges - 1;

        Location mouth = mouth(player, 0.8);
        player.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, mouth, 8, 0.35, 0.25, 0.35, 0.01);
        player.getWorld().spawnParticle(Particle.CLOUD, mouth, 6, 0.3, 0.2, 0.3, 0.01);
        smokeSounds(player, true, 1.0f);
        StatsManager.hookahPuff(player);
        HookahManager.applyFlavor(player, flavor);

        if (!infinite && left <= 0) {
            player.getInventory().setItemInMainHand(plugin.items().hookahEmpty());
            Text.send(player, "&7Кальян опустел — заправьте его заново (пустой кальян + табак + вкус).");
        } else {
            if (!infinite) plugin.items().setHookahCharges(hand, left);
            player.getInventory().setItemInMainHand(hand);
            Text.send(player, infinite ? "&6Затяжка! &7Кальян бесконечный." : "&6Затяжка! &7Осталось: &f" + left);
        }
        MouthpieceWear.wearOff(player);
    }

    /** Затяжка и выдох дыма: свои звуки khmel:puff / khmel:hookah_draw, khmel:ember, khmel:exhale. */
    private void smokeSounds(Player player, boolean hookah, float pitch) {
        Location loc = player.getLocation();
        if (hookah) {
            player.playSound(loc, "khmel:hookah_draw", 0.9f, pitch);
            player.playSound(loc, "khmel:ember", 0.35f, 1.05f);
        } else {
            player.playSound(loc, "khmel:puff", 0.85f, pitch);
            player.playSound(loc, "khmel:ember", 0.4f, 1.1f);
        }
        long delay = hookah ? 22L : 12L;
        Bukkit.getScheduler().runTaskLater(plugin,
                () -> player.playSound(player.getLocation(), "khmel:exhale", 0.8f, hookah ? 0.9f : 1.0f), delay);
    }

    private static Location mouth(Player player, double forward) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize().multiply(forward);
        return eye.clone().add(dir).add(0, -0.12, 0);
    }

    private static void apply(Player player, PotionEffectType type, double seconds) {
        player.addPotionEffect(new PotionEffect(type, (int) Math.round(seconds * 20), 0, true, true, true));
    }
}
