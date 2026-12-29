package ru.khmel;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Самогонный аппарат: медный змеевик ставится на котёл и ускоряет варку/перегонку в 1.5 раза. */
public final class StillManager implements Listener {
    private static final Set<String> BOOSTED = new HashSet<>();
    private static KhmelPlugin plugin;
    private static StillManager listener;
    private static File file;

    private StillManager() {
    }

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        file = new File(owner.getDataFolder(), "still.yml");
        BOOSTED.clear();
        load();
        if (listener != null) return;
        listener = new StillManager();
        Bukkit.getPluginManager().registerEvents(listener, owner);
    }

    public static synchronized void uninstall() {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        save();
        BOOSTED.clear();
        plugin = null;
    }

    public static boolean isBoosted(Location loc) {
        return loc != null && loc.getWorld() != null && BOOSTED.contains(key(loc));
    }

    private static String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (plugin == null || !"still_coil".equals(plugin.items().idOf(hand))) return;
        Material type = clicked.getType();
        if (type != Material.CAULDRON && type != Material.WATER_CAULDRON) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        String key = key(clicked.getLocation());
        if (BOOSTED.contains(key)) {
            Text.send(player, "&eНа этом котле змеевик уже стоит.");
            return;
        }
        BOOSTED.add(key);
        save();
        if (hand.getAmount() <= 1) player.getInventory().setItemInMainHand(null);
        else hand.setAmount(hand.getAmount() - 1);
        Location c = clicked.getLocation().add(0.5, 0.2, 0.5);
        clicked.getWorld().playSound(c, Sound.BLOCK_COPPER_PLACE, 0.9f, 1.1f);
        clicked.getWorld().spawnParticle(org.bukkit.Particle.WAX_ON, c, 8, 0.25, 0.15, 0.25);
        Text.send(player, "&6Змеевик установлен! &7Самогонный аппарат ускоряет варку и перегонку на 50%.");
        StatsManager.grant(player, "still");
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (event.getBlock() == null || event.getBlock().getWorld() == null) return;
        String key = key(event.getBlock().getLocation());
        if (!BOOSTED.remove(key)) return;
        save();
        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.3, 0.5), Snacks.stillCoil(1));
    }

    private static void load() {
        if (file == null || !file.exists()) return;
        try {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            BOOSTED.addAll(y.getStringList("stills"));
        } catch (Throwable ignored) {
        }
    }

    private static void save() {
        if (file == null) return;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            YamlConfiguration y = new YamlConfiguration();
            y.set("stills", new ArrayList<>(BOOSTED));
            y.save(file);
        } catch (Throwable ignored) {
        }
    }
}
