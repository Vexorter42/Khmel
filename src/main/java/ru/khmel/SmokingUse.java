package ru.khmel;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.FoodProperties;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import net.kyori.adventure.key.Key;
import org.bukkit.inventory.ItemStack;

/** Делает предмет «используемым» (consumable), иначе клиент не шлёт ПКМ по воздуху. */
public final class SmokingUse {
    private SmokingUse() {
    }

    public static void makeUsable(ItemStack stack) {
        stack.setData(DataComponentTypes.FOOD, FoodProperties.food()
                .nutrition(0).saturation(0f).canAlwaysEat(true).build());
        stack.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable()
                .consumeSeconds(0.1f)
                .animation(ItemUseAnimation.EAT)
                .sound(Key.key("minecraft", "entity.generic.eat"))
                .hasConsumeParticles(false)
                .build());
    }
}
