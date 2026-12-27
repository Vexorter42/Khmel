package ru.khmel;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** Приводит старые предметы плагина к актуальным шаблонам (материал/компоненты), чтобы совпадали рецепты и работал ПКМ. */
public final class ItemMigration {
    private static final Key SOUND = Key.key("minecraft", "entity.generic.eat");

    private ItemMigration() {
    }

    private static boolean smoking(String id) {
        return id.equals("cigarette") || id.equals("cigar") || id.equals("joint")
                || (id.startsWith("hookah_") && !id.equals("hookah_empty"));
    }

    public static int fix(Player player, Items items) {
        int changed = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) continue;
            String id = items.idOf(stack);
            if (id == null) continue;
            ItemStack fresh = null;
            if (Items.RAW.containsKey(id)) {
                fresh = items.raw(id, stack.getAmount());
            } else if (id.equals("hookah_empty") || id.equals("mouthpiece")) {
                fresh = items.fromId(id, stack.getAmount());
            } else if (smoking(id)) {
                if (id.equals("cigarette") || id.equals("cigar") || id.equals("joint")) {
                    fresh = items.fromId(id, stack.getAmount());
                } else {
                    int charges = items.chargesOf(stack);
                    if (charges > 0) fresh = items.hookah(id.substring("hookah_".length()), charges);
                }
            }
            if (fresh == null) {
                boolean hatChanged = "banya_hat".equals(id) && HatModel.apply(stack);
                boolean drinkChanged = DrinkTooltip.applyToExisting(stack, items);
                if (hatChanged || drinkChanged) {
                    inv.setItem(i, stack);
                    changed++;
                }
                continue;
            }
            if (fresh.equals(stack)) continue;
            inv.setItem(i, fresh);
            changed++;
        }
        return changed;
    }
}
