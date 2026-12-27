package ru.khmel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

public final class KhmelCommand implements CommandExecutor, TabCompleter {
    private final KhmelPlugin plugin;

    public KhmelCommand(KhmelPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "guide" -> {
                if (args.length >= 2) {
                    String guideSub = args[1].toLowerCase(Locale.ROOT);
                    if (guideSub.equals("close")) {
                        if (sender instanceof Player player) player.closeDialog();
                        return true;
                    }
                    if (guideSub.equals("book")) {
                        if (!(sender instanceof Player player)) {
                            Text.send(sender, "&cКнигу можно выдать только игроку.");
                            return true;
                        }
                        plugin.items().give(player, player.getLocation(), GuideBook.create(plugin.drinks(), plugin.agingYearMinutes()));
                        Text.send(player, "&6Хмель: &7книга-предмет у вас в инвентаре (ПКМ открывает справочник).");
                        return true;
                    }
                    if (!(sender instanceof Player player)) {
                        Text.send(sender, "&cСправочник доступен только игроку.");
                        return true;
                    }
                    switch (guideSub) {
                        case "menu" -> {
                            GuideMemory.clear(player);
                            GuideGui.openMenu(player);
                        }
                        case "cat" -> {
                            if (args.length >= 3) GuideGui.openCategory(player, args[2]);
                            else GuideGui.openMenu(player);
                        }
                        case "drink" -> {
                            if (args.length >= 3) GuideGui.openDrink(player, args[2]);
                            else GuideGui.openMenu(player);
                        }
                        case "info" -> {
                            if (args.length >= 3) GuideGui.openInfo(player, args[2]);
                            else GuideGui.openMenu(player);
                        }
                        default -> GuideGui.openMenu(player);
                    }
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    Text.send(sender, "&cСправочник доступен только игроку (в чате: /khmel list, /khmel help).");
                    return true;
                }
                GuideGui.openMenu(player);
                return true;
            }
            case "list" -> list(sender, args.length > 1 ? args[1] : null);
            case "status" -> {
                if (!(sender instanceof Player player)) {
                    Text.send(sender, "&cТолько для игрока.");
                    return true;
                }
                Env.Climate climate = EnvSampler.sample(player.getLocation());
                Text.send(player, "&6Климат здесь: &f" + String.format(Locale.ROOT, "%.1f", climate.tempC()) + "°C&7, влажность &f"
                        + String.format(Locale.ROOT, "%.0f", climate.humidity()) + "%");
                Text.send(player, "&7Опьянение: &f" + DrunkManager.percent(player) + "%");
                for (Category c : Category.values()) {
                    if (c == Category.HOT) continue;
                    double fit = Env.fit(climate, c);
                    String color = fit >= 0.85 ? "&a" : fit >= 0.5 ? "&e" : "&c";
                    Text.send(player, " &7• " + c.color() + c.display() + "&7: " + color
                            + String.format(Locale.ROOT, "%.0f", fit * 100) + "% &8(идеал " + fmt(c.tempMin()) + "–"
                            + fmt(c.tempMax()) + "°C, " + fmt(c.humMin()) + "–" + fmt(c.humMax()) + "%)");
                }
                Text.send(player, "&8Подсказка: закрытый подвал без неба смягчает климат, вода повышает влажность, лёд охлаждает.");
            }
            case "give" -> {
                if (!sender.hasPermission("khmel.admin")) {
                    Text.send(sender, "&cНет прав (khmel.admin).");
                    return true;
                }
                if (args.length < 3) {
                    Text.send(sender, "&cИспользование: /khmel give <игрок> <id> [кол-во]");
                    Text.send(sender, "&7Примеры: lager, drink_lager, must:lager, braga:whisky, young:whisky, guide_book, thermometer, mouthpiece, ladle, ladle_water, banya_hat, hookah_mint, hookah_juniper, hops, yeast, cigarette, cigar");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    Text.send(sender, "&cИгрок не найден: " + args[1]);
                    return true;
                }
                int amount = 1;
                if (args.length >= 4) {
                    try {
                        amount = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
                    } catch (NumberFormatException e) {
                        Text.send(sender, "&cКоличество должно быть числом.");
                        return true;
                    }
                }
                ItemStack item;
                if (args[2].equalsIgnoreCase("guide_book") || args[2].equalsIgnoreCase("guide")) {
                    item = GuideBook.create(plugin.drinks(), plugin.agingYearMinutes());
                    amount = 1;
                } else {
                    item = plugin.items().fromId(args[2], amount);
                }
                if (item == null) {
                    Text.send(sender, "&cНеизвестный id: " + args[2] + ". Смотрите /khmel give для примеров.");
                    return true;
                }
                plugin.items().give(target, target.getLocation(), item);
                Text.send(sender, "&aВыдано: &f" + args[2] + " ×" + amount + " &7игроку " + target.getName());
            }
            case "admin" -> {
                if (!sender.hasPermission("khmel.admin")) {
                    Text.send(sender, "&cНет прав (khmel.admin).");
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    Text.send(sender, "&cАдмин-панель доступна только игроку.");
                    return true;
                }
                AdminPanel.open(player);
            }
            case "stats" -> StatsManager.sendStats(sender, args.length > 1 ? args[1] : null);
            case "top" -> StatsManager.sendTop(sender);
            case "reload" -> {
                if (!sender.hasPermission("khmel.admin")) {
                    Text.send(sender, "&cНет прав (khmel.admin).");
                    return true;
                }
                plugin.reloadAll();
                Text.send(sender, "&aКонфигурация Хмеля перезагружена.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender sender) {
        Text.send(sender, "&6&lХмель &7— пивоварение, вино, перегонка и курение");
        Text.send(sender, "&e/khmel guide &7— справочник: рецепты, курение, кальян, правила");
        Text.send(sender, "&e/khmel list [категория] &7— список напитков");
        Text.send(sender, "&e/khmel status &7— температура, влажность и опьянение в этом месте");
        Text.send(sender, "&e/khmel stats [игрок] &7— статистика и достижения");
        Text.send(sender, "&e/khmel top &7— топ дегустаторов");
        if (sender.hasPermission("khmel.admin")) {
            Text.send(sender, "&e/khmel admin &7— админ-панель (бесконечный кальян, сброс опьянения)");
            Text.send(sender, "&e/khmel give <игрок> <id> [кол-во] &7— выдать предмет");
            Text.send(sender, "&e/khmel reload &7— перечитать config.yml");
        }
    }

    private void list(CommandSender sender, String categoryArg) {
        Category filter = null;
        if (categoryArg != null) {
            try {
                filter = Category.valueOf(categoryArg.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                Text.send(sender, "&cКатегории: beer, cider, wine, spirit, liqueur, hot");
                return;
            }
        }
        for (Category c : Category.values()) {
            if (filter != null && c != filter) continue;
            List<Drink> list = plugin.drinks().byCategory(c);
            if (list.isEmpty()) continue;
            Text.send(sender, c.color() + "&l" + c.display() + " &8(" + list.size() + ")");
            for (Drink d : list) {
                StringBuilder sb = new StringBuilder(" &7• &f").append(d.name());
                if (d.abv() > 0) sb.append(" &8(").append(d.abvText()).append(")");
                sb.append(" &8— варка ").append(d.boilMinutes()).append(" мин");
                if (!d.isHot()) {
                    sb.append(", брожение ").append(Text.time(d.fermentSeconds()));
                    if (d.distill()) sb.append(", перегонка");
                    if (d.ageYears() > 0) sb.append(", выдержка ").append(d.ageYears()).append(" лет");
                }
                Text.send(sender, sb.toString());
            }
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String @NotNull [] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("guide", "list", "status", "stats", "top", "give", "admin", "reload", "help")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("stats")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> tokens = new ArrayList<>(Items.RAW.keySet());
            tokens.addAll(List.of("vinegar", "cigarette", "joint", "cigar", "hookah_empty", "hookah_tobacco", "hookah_mint", "hookah_berry", "hookah_honey", "hookah_apple", "hookah_choco", "hookah_glow", "hookah_juniper", "hookah_grape", "hookah_melon", "mouthpiece", "okurok", "broom_birch", "broom_oak", "broom_juniper", "guide_book", "thermometer", "ladle", "ladle_water", "banya_hat"));
            for (Drink d : plugin.drinks().all()) {
                tokens.add(d.id());
                tokens.add(d.itemId());
                tokens.add("must:" + d.id());
                if (d.distill()) tokens.add("braga:" + d.id());
                if (d.ageYears() > 0) tokens.add("young:" + d.id());
            }
            for (String t : tokens) {
                if (t.startsWith(prefix)) out.add(t);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("list")) {
            for (Category c : Category.values()) {
                String name = c.name().toLowerCase(Locale.ROOT);
                if (name.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(name);
            }
        }
        return out;
    }

    private static String fmt(double value) {
        if (value == Math.rint(value)) return String.valueOf((int) value);
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
