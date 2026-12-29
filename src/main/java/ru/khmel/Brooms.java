package ru.khmel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Банные веники: дубовый, берёзовый и можжевеловый. Шлёпают только игроков — пар, листья и бодрость. */
public final class Brooms implements Listener {
    private static final NamespacedKey KEY_ITEM = new NamespacedKey("khmel", "item");
    private static KhmelPlugin plugin;
    private static Brooms instance;

    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> notes = new HashMap<>();

    private Brooms() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new Brooms();
        Bukkit.getPluginManager().registerEvents(instance, owner);
    }

    public static synchronized void stop() {
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        plugin = null;
    }

    public static ItemStack item(String id) {
        String type = id.startsWith("broom_") ? id.substring("broom_".length()) : id;
        String name;
        String lore;
        switch (type) {
            case "oak" -> {
                name = "&6Дубовый веник";
                lore = "&7Плотный и жаркий: даёт поглощение";
            }
            case "juniper" -> {
                name = "&2Хвойный веник";
                lore = "&7Хвойный аромат: даёт стойкость";
            }
            default -> {
                type = "birch";
                name = "&aБерёзовый веник";
                lore = "&7Классика бани: даёт скорость";
            }
        }
        ItemStack stack = new ItemStack(Material.STICK);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.c(name));
        meta.lore(List.of(Text.c("&7Ударь им по игроку — пар, листья и бодрость"), Text.c(lore)));
        meta.setItemModel(new NamespacedKey("khmel", "broom_" + type));
        meta.setMaxStackSize(1);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(KEY_ITEM, PersistentDataType.STRING, "broom_" + type);
        stack.setItemMeta(meta);
        return stack;
    }

    public static String typeOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        String id = stack.getPersistentDataContainer().get(KEY_ITEM, PersistentDataType.STRING);
        if (id == null || !id.startsWith("broom_")) return null;
        return id.substring("broom_".length());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        String type = typeOf(attacker.getInventory().getItemInMainHand());
        if (type == null) return;
        event.setCancelled(true);
        if (!(event.getEntity() instanceof Player victim) || victim.getUniqueId().equals(attacker.getUniqueId())) {
            long now = System.currentTimeMillis();
            if (now >= notes.getOrDefault(attacker.getUniqueId(), 0L)) {
                notes.put(attacker.getUniqueId(), now + 1200L);
                attacker.sendActionBar(Text.c("&7Веником можно шлёпать только по игрокам."));
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (now < cooldowns.getOrDefault(attacker.getUniqueId(), 0L)) return;
        cooldowns.put(attacker.getUniqueId(), now + 500L);
        slap(attacker, victim, type);
    }

    private static void slap(Player attacker, Player victim, String type) {
        World world = victim.getWorld();
        Location mid = victim.getLocation().add(0, 1.05, 0);
        float pitch = ThreadLocalRandom.current().nextFloat(0.88f, 1.16f);
        world.playSound(victim.getLocation(), "khmel:broom_slap", 1.0f, pitch);
        Material leaves = switch (type) {
            case "oak" -> Material.OAK_LEAVES;
            case "juniper" -> Material.SPRUCE_LEAVES;
            default -> Material.BIRCH_LEAVES;
        };
        world.spawnParticle(Particle.BLOCK, mid, 26, 0.35, 0.42, 0.35, 0.08, leaves.createBlockData());
        world.spawnParticle(Particle.CLOUD, mid, 10, 0.3, 0.32, 0.3, 0.04);
        world.spawnParticle(Particle.SMOKE, mid, 6, 0.25, 0.3, 0.25, 0.02);
        victim.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 0, true, true, true));
        switch (type) {
            case "oak" -> victim.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 0, true, true, true));
            case "juniper" -> victim.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 200, 0, true, true, true));
            default -> victim.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 300, 0, true, true, true));
        }
        Vector push = victim.getLocation().toVector().subtract(attacker.getLocation().toVector());
        if (push.lengthSquared() > 1e-6) push.normalize().multiply(0.22);
        push.setY(0.16);
        victim.setVelocity(victim.getVelocity().add(push));
        String broomName = switch (type) {
            case "oak" -> "дубовым веником";
            case "juniper" -> "хвойным веником";
            default -> "берёзовым веником";
        };
        victim.sendActionBar(Text.c("&6Вас отшлёпали " + broomName + "! &7Пар и бодрость."));
        attacker.sendActionBar(Text.c("&aШлёп! &7Вы отшлёпали &f" + victim.getName() + " &7" + broomName + "."));
        BanyaPairing.beat(attacker, victim);
    }
}
