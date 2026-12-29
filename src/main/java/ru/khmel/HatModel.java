package ru.khmel;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import org.bukkit.inventory.ItemStack;

/** Войлочная шапка: случайный фасон, 3D-модель на голове и невидимый ванильный слой. */
public final class HatModel {
    private static final Key ASSET = Key.key("khmel", "banya_hat");

    private HatModel() {
    }

    public static boolean apply(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        boolean changed = HatDisplay.ensureStyle(stack);
        try {
            Equippable base = stack.getData(DataComponentTypes.EQUIPPABLE);
            if (base != null && !ASSET.equals(base.assetId())) {
                stack.setData(DataComponentTypes.EQUIPPABLE, base.toBuilder().assetId(ASSET).build());
                changed = true;
            }
        } catch (Throwable ignored) {
        }
        return changed;
    }
}
