package ru.khmel;

/** Action bar в духе BreweryX: 25 полосок (1 полоска = 4%), последние 4 — красные, остальные тёмные. */
public final class DrunkHud {
    private DrunkHud() {
    }

    public static String line(double level, boolean hangover) {
        int strength = (int) Math.round(Math.max(0.0, Math.min(100.0, level)));
        int bars;
        if (strength <= 0) bars = 0;
        else if (strength == 1) bars = 1;
        else bars = Math.round(strength / 4.0f);
        bars = Math.max(0, Math.min(25, bars));
        StringBuilder sb = new StringBuilder();
        sb.append(hangover ? "&cПохмелье " : "&eОпьянение ").append("&7[");
        if (bars > 0) {
            sb.append(hangover ? "&c" : "&6");
            for (int i = 0; i < bars; i++) {
                sb.append('|');
                if (i == 20) sb.append("&c");
            }
        }
        if (bars < 25) {
            sb.append("&8");
            for (int i = bars; i < 25; i++) sb.append('|');
        }
        sb.append("&7] &f").append(strength).append('%');
        return sb.toString();
    }

    public static String hangover(int seconds) {
        int bars = Math.max(0, Math.min(25, Math.round(Math.max(0, seconds) / 4.0f)));
        StringBuilder sb = new StringBuilder();
        sb.append("&cПохмелье &7[");
        if (bars > 0) {
            sb.append("&c");
            for (int i = 0; i < bars; i++) sb.append('|');
        }
        if (bars < 25) {
            sb.append("&8");
            for (int i = bars; i < 25; i++) sb.append('|');
        }
        sb.append("&7] &f").append(seconds).append(" с &8• выпейте воды или молока");
        return sb.toString();
    }
}
