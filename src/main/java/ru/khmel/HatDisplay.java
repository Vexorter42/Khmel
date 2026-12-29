package ru.khmel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Надеваемая войлочная шапка: 3D-модель на голове (ItemDisplay) и случайный фасон при крафте. */
public final class HatDisplay implements Listener {
    private static final String[] STYLES = {"classic", "flaps", "pointed", "beret"};
    private static final String TAG = "khmel_hat";
    private static final NamespacedKey KEY_ITEM = new NamespacedKey("khmel", "item");
    private static final NamespacedKey KEY_STYLE = new NamespacedKey("khmel", "hat_style");
    private static final NamespacedKey KEY_LORE = new NamespacedKey("khmel", "hat_style_lore");

    private static KhmelPlugin plugin;
    private static HatDisplay listener;
    private static BukkitTask task;
    private static final Map<UUID, UUID> DISPLAYS = new HashMap<>();

    private HatDisplay() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (task != null) return;
        listener = new HatDisplay();
        Bukkit.getPluginManager().registerEvents(listener, owner);
        for (World world : Bukkit.getWorlds()) {
            for (ItemDisplay display : world.getEntitiesByClass(ItemDisplay.class)) {
                if (display.getScoreboardTags().contains(TAG)) display.remove();
            }
        }
        task = Bukkit.getScheduler().runTaskTimer(owner, HatDisplay::tick, 1L, 1L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        for (UUID id : new ArrayList<>(DISPLAYS.values())) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        DISPLAYS.clear();
        plugin = null;
    }

    public static boolean validStyle(String style) {
        if (style == null) return false;
        for (String s : STYLES) {
            if (s.equals(style)) return true;
        }
        return false;
    }

    public static String randomStyle() {
        return STYLES[ThreadLocalRandom.current().nextInt(STYLES.length)];
    }

    public static String styleName(String style) {
        if ("flaps".equals(style)) return "ушастая";
        if ("pointed".equals(style)) return "остроконечная";
        if ("beret".equals(style)) return "берет";
        return "колпак";
    }

    /** Назначает случайный фасон и модель предмету, если их ещё нет. Возвращает true, если что-то изменил. */
    public static boolean ensureStyle(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        String current = stack.getPersistentDataContainer().get(KEY_STYLE, PersistentDataType.STRING);
        String chosen = validStyle(current) ? current : randomStyle();
        NamespacedKey model = new NamespacedKey("khmel", "banya_hat_" + chosen);
        boolean[] changed = {false};
        stack.editMeta(meta -> {
            var pdc = meta.getPersistentDataContainer();
            if (!validStyle(current)) {
                pdc.set(KEY_STYLE, PersistentDataType.STRING, chosen);
                changed[0] = true;
            }
            if (!meta.hasItemModel() || !model.equals(meta.getItemModel())) {
                meta.setItemModel(model);
                changed[0] = true;
            }
            List<Component> want = new ArrayList<>();
            want.add(Text.c("&7Наденьте на голову — в пару"));
            want.add(Text.c("&7не мутит и не тошнит с перепою"));
            want.add(Text.c("&7Фасон: &f" + styleName(chosen)));
            List<Component> have = meta.lore() == null ? List.of() : meta.lore();
            boolean same = have.size() == want.size();
            if (same) {
                for (int i = 0; i < want.size(); i++) {
                    if (!Text.plain(have.get(i)).equals(Text.plain(want.get(i)))) {
                        same = false;
                        break;
                    }
                }
            }
            if (!same) {
                meta.lore(want);
                pdc.set(KEY_LORE, PersistentDataType.BYTE, (byte) 1);
                changed[0] = true;
            }
        });
        return changed[0];
    }

    private static ItemStack modelItem(String style) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("khmel", "banya_hat_" + style));
        stack.setItemMeta(meta);
        return stack;
    }

    private static String hatStyle(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        String id = stack.getPersistentDataContainer().get(KEY_ITEM, PersistentDataType.STRING);
        if (!"banya_hat".equals(id)) return null;
        String style = stack.getPersistentDataContainer().get(KEY_STYLE, PersistentDataType.STRING);
        return validStyle(style) ? style : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepare(PrepareItemCraftEvent event) {
        if (plugin == null || event.getRecipe() == null) return;
        ItemStack result = event.getInventory().getResult();
        if (result == null || result.getType().isAir()) return;
        if (!"banya_hat".equals(plugin.items().idOf(result))) return;
        event.getInventory().setResult(Extras.banyaHat());
    }

    private static void tick() {
        if (plugin == null) return;
        Set<UUID> online = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            online.add(player.getUniqueId());
            ItemStack helmet = player.getInventory().getHelmet();
            String style = hatStyle(helmet);
            if (style == null && helmet != null && "banya_hat".equals(helmet.getPersistentDataContainer().get(KEY_ITEM, PersistentDataType.STRING))) {
                if (HatModel.apply(helmet)) player.getInventory().setHelmet(helmet);
                style = hatStyle(helmet);
            }
            if (style == null) {
                removeDisplay(player.getUniqueId());
                continue;
            }
            World world = player.getWorld();
            ItemDisplay display = currentDisplay(player.getUniqueId());
            if (display != null && (!display.isValid() || display.getWorld() != world
                    || display.getVehicle() != player
                    || display.getLocation().distanceSquared(player.getLocation()) > 9.0)) {
                removeDisplay(player.getUniqueId());
                display = null;
            }
            if (display == null) {
                Location at = player.getLocation();
                display = world.spawn(at, ItemDisplay.class);
                display.setItemStack(modelItem(style));
                display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                display.setBillboard(Display.Billboard.FIXED);
                display.setShadowRadius(0f);
                display.setShadowStrength(0f);
                display.setInterpolationDuration(1);
                display.setInterpolationDelay(0);
                display.setPersistent(false);
                display.addScoreboardTag(TAG);
                DISPLAYS.put(player.getUniqueId(), display.getUniqueId());
                if (!player.addPassenger(display)) {
                    display.teleport(player.getEyeLocation().add(0, 0.125, 0));
                }
            }
            NamespacedKey want = new NamespacedKey("khmel", "banya_hat_" + style);
            ItemStack shown = display.getItemStack();
            if (shown == null || !shown.hasItemMeta() || !shown.getItemMeta().hasItemModel()
                    || !want.equals(shown.getItemMeta().getItemModel())) {
                display.setItemStack(modelItem(style));
            }
            float yaw = player.getLocation().getYaw();
            float pitch = player.getLocation().getPitch();
            Quaternionf rot = new Quaternionf()
                    .rotationY((float) Math.toRadians(-yaw))
                    .rotateX((float) Math.toRadians(pitch));
            display.setTransformation(new Transformation(new Vector3f(0f, -0.05f, 0f), new Quaternionf(),
                    new Vector3f(1f, 1f, 1f), rot));
            display.setInterpolationDuration(1);
            display.setInterpolationDelay(0);
        }
        Iterator<Map.Entry<UUID, UUID>> it = DISPLAYS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, UUID> entry = it.next();
            if (!online.contains(entry.getKey())) {
                Entity entity = Bukkit.getEntity(entry.getValue());
                if (entity != null) entity.remove();
                it.remove();
            }
        }
    }

    private static ItemDisplay currentDisplay(UUID playerId) {
        UUID id = DISPLAYS.get(playerId);
        if (id == null) return null;
        Entity entity = Bukkit.getEntity(id);
        return entity instanceof ItemDisplay display ? display : null;
    }

    private static void removeDisplay(UUID playerId) {
        UUID id = DISPLAYS.remove(playerId);
        if (id == null) return;
        Entity entity = Bukkit.getEntity(id);
        if (entity != null) entity.remove();
    }
}
