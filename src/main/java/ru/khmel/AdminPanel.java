package ru.khmel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Админ-панель /khmel admin: кальян, опьянение, выдача предметов и тайминги. */
public final class AdminPanel implements Listener, InventoryHolder {
    private static AdminPanel instance;
    private static KhmelPlugin plugin;
    private final Inventory inventory;
    private boolean givePage;
    private final Map<Integer, ItemStack> giveSlots = new HashMap<>();
    private final List<Integer> agingOptions = List.of(10, 20, 30, 40, 60);
    private final List<Integer> distillOptions = List.of(15, 30, 45, 60, 90);
    private final List<Integer> boilOptions = List.of(1, 2, 3, 4);
    private final List<Integer> barrelOptions = List.of(3, 6, 9, 12, 27);

    private AdminPanel() {
        inventory = Bukkit.createInventory(this, 45, Text.c("&6Хмель — админ-панель"));
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new AdminPanel();
        Bukkit.getPluginManager().registerEvents(instance, owner);
    }

    public static synchronized void stop() {
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        plugin = null;
    }

    public static void open(Player player) {
        if (instance == null) return;
        instance.givePage = false;
        instance.renderMain();
        player.openInventory(instance.inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private static void filler(Inventory inv, int slot) {
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = glass.getItemMeta();
        meta.displayName(Text.c(" "));
        glass.setItemMeta(meta);
        inv.setItem(slot, glass);
    }

    private static ItemStack button(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.c(name));
        if (lore.length > 0) {
            List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
            for (String line : lore) lines.add(Text.c(line));
            meta.lore(lines);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    private void frame() {
        inventory.clear();
        for (int i = 0; i < 45; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8) filler(inventory, i);
        }
    }

    private void renderMain() {
        frame();
        boolean infinite = HookahManager.isInfinite();
        inventory.setItem(10, button(Material.GLASS_BOTTLE,
                "&6Бесконечный кальян: " + (infinite ? "&aВКЛ" : "&cВЫКЛ"),
                "&7Нажмите, чтобы переключить", "&7Затяжки не расходуются"));
        inventory.setItem(12, button(Material.POTION,
                "&cОпьянение: " + (DrunkManager.enabled() ? "&aВКЛ" : "&cВЫКЛ"),
                "&7Нажмите, чтобы переключить", "&7Запрет новых порций опьянения"));
        inventory.setItem(14, button(Material.MILK_BUCKET,
                "&eСбросить опьянение всем", "&7Обнуляет шкалу и похмелье онлайн-игрокам"));
        inventory.setItem(16, button(Material.BARRIER,
                "&cУбрать все кальяны в мире", "&7Удаляет поставленные кальяны", "&7в загруженных чанках"));
        inventory.setItem(22, button(Material.CHEST,
                "&eВыдать предметы", "&7Термометр, мундштуки, кальяны,", "&7сигареты, книга"));
        inventory.setItem(28, button(Material.CLOCK,
                "&eГод выдержки: &f" + plugin.agingYearMinutes() + " мин",
                "&7Нажмите, чтобы переключить", "&8config: aging-year-minutes"));
        inventory.setItem(30, button(Material.BREWING_STAND,
                "&eПерегонка: &f" + plugin.distillSeconds() + " с",
                "&7Нажмите, чтобы переключить", "&8config: distill-seconds"));
        inventory.setItem(32, button(Material.CAULDRON,
                "&eПорций из варки: &f" + plugin.boilPortions(),
                "&7Нажмите, чтобы переключить", "&8config: boil-portions"));
        inventory.setItem(34, button(Material.BARREL,
                "&eЁмкость бочки: &f" + plugin.barrelCapacity(),
                "&7Нажмите, чтобы переключить", "&8config: barrel-capacity"));
    }

    private void renderGive() {
        frame();
        giveSlots.clear();
        addGive(10, plugin.items().fromId("thermometer", 1), "&bТермометр");
        addGive(11, plugin.items().fromId("mouthpiece", 4), "&eМундштук ×4");
        addGive(12, plugin.items().hookahEmpty(), "&6Пустой кальян");
        addGive(13, plugin.items().hookah("mint", 24), "&bКальян (мятный)");
        addGive(14, plugin.items().hookah("apple", 24), "&cКальян (яблочный)");
        addGive(15, plugin.items().hookah("choco", 24), "&6Кальян (шоколадный)");
        addGive(16, plugin.items().hookah("juniper", 24), "&2Кальян (хвойный)");
        addGive(17, plugin.items().hookah("grape", 24), "&dКальян (виноградный)");
        addGive(19, plugin.items().hookah("melon", 24), "&aКальян (дынный)");
        addGive(20, plugin.items().fromId("cigarette", 4), "&fСигареты ×4");
        addGive(21, plugin.items().fromId("cigar", 1), "&6Сигара");
        addGive(22, plugin.items().fromId("joint", 2), "&aКосяк ×2");
        addGive(23, GuideBook.create(plugin.drinks(), plugin.agingYearMinutes()), "&6Книга хмелевара");
        addGive(24, plugin.items().fromId("okurok", 4), "&8Окурки ×4");
        inventory.setItem(31, button(Material.ARROW, "&8« Назад", "&7Вернуться в админ-панель"));
    }

    private void addGive(int slot, ItemStack stack, String label) {
        if (stack == null) return;
        stack = stack.clone();
        ItemStack display = stack.clone();
        ItemMeta meta = display.getItemMeta();
        meta.lore(List.of(Text.c("&eНажмите, чтобы выдать"), Text.c(label)));
        display.setItemMeta(meta);
        inventory.setItem(slot, display);
        giveSlots.put(slot, stack);
    }

    private static int nextOption(List<Integer> options, int current) {
        for (int v : options) {
            if (v > current) return v;
        }
        return options.getFirst();
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof AdminPanel panel) || panel != instance) return;
        event.setCancelled(true);
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(top)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getSlot();
        if (givePage) {
            if (slot == 31) {
                givePage = false;
                renderMain();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
                return;
            }
            ItemStack give = giveSlots.get(slot);
            if (give != null) {
                plugin.items().give(player, player.getLocation(), give.clone());
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.2f);
                Text.send(player, "&aВыдано: " + give.getAmount() + " шт.");
            }
            return;
        }
        switch (slot) {
            case 10 -> {
                boolean next = !HookahManager.isInfinite();
                HookahManager.setInfinite(next);
                renderMain();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, next ? 1.3f : 0.8f);
                Text.send(player, "&6Бесконечный кальян: " + (next ? "&aвключён" : "&cвыключен"));
            }
            case 12 -> {
                boolean next = !DrunkManager.enabled();
                DrunkManager.setEnabled(next);
                renderMain();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, next ? 1.3f : 0.8f);
                Text.send(player, "&cОпьянение: " + (next ? "&aвключено" : "&cвыключено"));
            }
            case 14 -> {
                DrunkManager.resetAll();
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.7f, 1.2f);
                Text.send(player, "&aОпьянение и похмелье сброшены у всех онлайн-игроков.");
            }
            case 16 -> {
                int removed = HookahManager.removeAll();
                player.playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 1f);
                Text.send(player, "&eУбрано кальянов: &f" + removed);
            }
            case 22 -> {
                givePage = true;
                renderGive();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
            }
            case 28 -> cycle("aging-year-minutes", agingOptions, plugin.agingYearMinutes(), player, "Год выдержки");
            case 30 -> cycle("distill-seconds", distillOptions, plugin.distillSeconds(), player, "Перегонка");
            case 32 -> cycle("boil-portions", boilOptions, plugin.boilPortions(), player, "Порций из варки");
            case 34 -> cycle("barrel-capacity", barrelOptions, plugin.barrelCapacity(), player, "Ёмкость бочки");
            default -> {
            }
        }
    }

    private void cycle(String key, List<Integer> options, int current, Player player, String label) {
        int next = nextOption(options, current);
        plugin.getConfig().set(key, next);
        plugin.saveConfig();
        renderMain();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
        Text.send(player, "&e" + label + ": &f" + next);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof AdminPanel panel && panel == instance) event.setCancelled(true);
    }
}
