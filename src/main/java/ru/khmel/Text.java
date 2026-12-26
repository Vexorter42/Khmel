package ru.khmel;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;

public final class Text {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .build();

    private Text() {
    }

    public static Component c(String legacyAmpersand) {
        return LEGACY.deserialize(legacyAmpersand);
    }

    public static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    public static void send(CommandSender to, String legacyAmpersand) {
        to.sendMessage(c(legacyAmpersand));
    }

    /** Человеческое время: 45 с, 4 мин, 6 ч 40 мин. */
    public static String time(int seconds) {
        if (seconds <= 0) return "—";
        if (seconds < 60) return seconds + " с";
        int totalMinutes = seconds / 60;
        int sec = seconds % 60;
        if (totalMinutes < 60) {
            return sec == 0 ? totalMinutes + " мин" : totalMinutes + " мин " + sec + " с";
        }
        int hours = totalMinutes / 60;
        int min = totalMinutes % 60;
        return min == 0 ? hours + " ч" : hours + " ч " + min + " мин";
    }
}
