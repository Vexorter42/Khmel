package ru.khmel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** Догружает в котёл дополнительные наборы ингредиентов из инвентаря (до объёма котла). */
public final class CauldronFill {
    private CauldronFill() {
    }

    public static int takeExtraSets(Player player, List<String> recipe, int maxExtra, Items items) {
        if (maxExtra <= 0) return 0;
        Map<String, Integer> need = new LinkedHashMap<>();
        for (String token : recipe) need.merge(token, 1, Integer::sum);
        Inventory inv = player.getInventory();
        int sets = 0;
        for (int n = 0; n < maxExtra; n++) {
            if (!available(inv, need, items)) break;
            consume(inv, need, items);
            sets++;
        }
        return sets;
    }

    private static boolean available(Inventory inv, Map<String, Integer> need, Items items) {
        for (Map.Entry<String, Integer> e : need.entrySet()) {
            int count = 0;
            for (ItemStack stack : inv.getContents()) {
                if (stack != null && !stack.getType().isAir() && e.getKey().equals(items.tokenOf(stack))) {
                    count += stack.getAmount();
                    if (count >= e.getValue()) break;
                }
            }
            if (count < e.getValue()) return false;
        }
        return true;
    }

    private static void consume(Inventory inv, Map<String, Integer> need, Items items) {
        for (Map.Entry<String, Integer> e : need.entrySet()) {
            int left = e.getValue();
            for (int slot = 0; slot < inv.getSize() && left > 0; slot++) {
                ItemStack stack = inv.getItem(slot);
                if (stack == null || stack.getType().isAir() || !e.getKey().equals(items.tokenOf(stack))) continue;
                int take = Math.min(left, stack.getAmount());
                stack.setAmount(stack.getAmount() - take);
                if (stack.getAmount() <= 0) inv.setItem(slot, null);
                else inv.setItem(slot, stack);
                left -= take;
            }
        }
    }
}
