package ru.khmel;

import net.kyori.adventure.text.Component;

/** Яркие цвета для диалогового справочника: серый и тёмный текст на тёмном/пёстром фоне сливается. */
public final class GuideStyle {
    private GuideStyle() {
    }

    public static Component c(String legacy) {
        if (legacy == null) return Component.empty();
        return Text.c(legacy.replace("&7", "&f").replace("&8", "&b"));
    }
}
