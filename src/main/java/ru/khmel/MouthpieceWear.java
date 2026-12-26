package ru.khmel;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;

/** Износ мундштука: шанс сломаться при каждой затяжке (mouthpiece-break-chance, по умолчанию 15%). */
public final class MouthpieceWear {
    private MouthpieceWear() {
    }

    public static void wearMain(Player player) {
        wear(player, false);
    }

    public static void wearOff(Player player) {
        wear(player, true);
    }

    private static void wear(Player player, boolean offhand) {
        KhmelPlugin plugin = (KhmelPlugin) Bukkit.getPluginManager().getPlugin("Khmel");
        if (plugin == null) return;
        double chance = plugin.getConfig().getDouble("mouthpiece-break-chance", 0.15);
        if (chance <= 0.0 || ThreadLocalRandom.current().nextDouble() >= Math.min(1.0, chance)) return;
        PlayerInventory inv = player.getInventory();
        ItemStack stack = offhand ? inv.getItemInOffHand() : inv.getItemInMainHand();
        ItemStack detected = stack;
        if (detected == null || detected.getType().isAir()) {
            stack = offhand ? inv.getItemInMainHand() : inv.getItemInOffHand();
            offhand = !offhand;
        }
        if (stack == null || stack.getType().isAir()) return;
        if (!"mouthpiece".equals(plugin.items().idOf(stack))) return;
        stack.setAmount(stack.getAmount() - 1);
        if (stack.getAmount() <= 0) {
            if (offhand) inv.setItemInOffHand(null);
            else inv.setItemInMainHand(null);
        } else {
            if (offhand) inv.setItemInOffHand(stack);
            else inv.setItemInMainHand(stack);
        }
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 1.3f);
        Text.send(player, "&eМундштук треснул и сломался! &7Сделайте новый: стекло + медный слиток.");
    }
}
