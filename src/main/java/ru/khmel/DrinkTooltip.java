package ru.khmel;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Прячет ванильное «Без эффектов» у напитков и пишет в лор их настоящие эффекты. */
public final class DrinkTooltip {
    private static final NamespacedKey KEY = new NamespacedKey("khmel", "effects_lore");

    private DrinkTooltip() {
    }

    public static boolean apply(ItemStack stack, Drink d, boolean young) {
        if (stack == null || d == null) return false;
        boolean[] changed = {false};
        stack.editMeta(meta -> {
            var pdc = meta.getPersistentDataContainer();
            if (!pdc.has(KEY, PersistentDataType.BYTE)) {
                List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                int at = lore.size();
                for (int i = 0; i < lore.size(); i++) {
                    String plain = Text.plain(lore.get(i));
                    if (plain.startsWith("ПКМ — выпить") || plain.startsWith("Молодое") || plain.startsWith("Выдержка")) {
                        at = i;
                        break;
                    }
                }
                lore.add(at, Text.c(effectsLine(d)));
                meta.lore(lore);
                pdc.set(KEY, PersistentDataType.BYTE, (byte) 1);
                changed[0] = true;
            }
        });
        try {
            stack.setData(DataComponentTypes.TOOLTIP_DISPLAY,
                    TooltipDisplay.tooltipDisplay().addHiddenComponents(DataComponentTypes.POTION_CONTENTS).build());
        } catch (Throwable ignored) {
        }
        return changed[0];
    }

    /** Для старых бутылок в инвентаре: дописать эффекты и спрятать «Без эффектов». */
    public static boolean applyToExisting(ItemStack stack, Items items) {
        if (stack == null || items == null) return false;
        String id = items.idOf(stack);
        if (id == null || !id.startsWith("drink_")) return false;
        KhmelPlugin plugin = Bukkit.getPluginManager().getPlugin("Khmel") instanceof KhmelPlugin kp ? kp : null;
        if (plugin == null) return false;
        Drink d = plugin.drinks().get(items.drinkIdOf(stack));
        if (d == null) return false;
        boolean young = "young".equals(items.stageOf(stack));
        return apply(stack, d, young);
    }

    static String effectsLine(Drink d) {
        List<String> names = new ArrayList<>();
        Category c = d.category();
        if (c == Category.BEER) {
            names.add("скорость");
        } else if (c == Category.CIDER || c == Category.WINE) {
            names.add("скорость");
            names.add("регенерация");
        } else if (c == Category.SPIRIT) {
            names.add("сила");
            names.add("скорость");
        } else if (c == Category.LIQUEUR) {
            names.add("регенерация");
            names.add("скорость");
        } else if (c == Category.SOFT) {
            names.add("регенерация");
            names.add("насыщение");
        } else if (c == Category.HOT) {
            names.add("огнестойкость");
            names.add("регенерация");
            names.add("скорость");
        }
        if (d.extra() != null) {
            String raw = d.extra();
            String extra;
            if (raw.equals("night_vision")) extra = "ночное зрение";
            else if (raw.equals("absorption")) extra = "поглощение";
            else if (raw.equals("regeneration")) extra = "регенерация";
            else if (raw.equals("speed")) extra = "скорость";
            else if (raw.equals("strength")) extra = "сила";
            else if (raw.equals("fire_resistance")) extra = "огнестойкость";
            else if (raw.equals("jump_boost")) extra = "прыгучесть";
            else if (raw.equals("water_breathing")) extra = "подводное дыхание";
            else if (raw.equals("invisibility")) extra = "невидимость";
            else extra = raw.replace('_', ' ');
            names.add(extra);
        }
        String line = "&7Эффекты: &f" + String.join(", ", names);
        if (d.abv() > 0) line += "&7, тошнота";
        return line;
    }
}
