package ru.khmel;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import org.bukkit.inventory.ItemStack;

/** Надеваемая модель войлочной шапки: подменяет equipment-ассет на khmel:banya_hat. */
public final class HatModel {
    private static final Key ASSET = Key.key("khmel", "banya_hat");

    private HatModel() {
    }

    public static boolean apply(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        try {
            Equippable base = stack.getData(DataComponentTypes.EQUIPPABLE);
            if (base == null || ASSET.equals(base.assetId())) return false;
            stack.setData(DataComponentTypes.EQUIPPABLE, base.toBuilder().assetId(ASSET).build());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
