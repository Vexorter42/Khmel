package ru.khmel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** Голограммы над бочками и котлами: этап, готовность, время, климат, сорт и статус огня. */
public final class HologramManager {
    private static KhmelPlugin plugin;
    private static HologramManager instance;
    private static BukkitTask task;

    private final Map<String, UUID> displays = new HashMap<>();

    private HologramManager() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new HologramManager();
        task = Bukkit.getScheduler().runTaskTimer(owner, instance::updateAll, 20L, 20L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (instance != null) {
            for (UUID id : instance.displays.values()) {
                Entity e = Bukkit.getEntity(id);
                if (e != null) e.remove();
            }
            instance.displays.clear();
            instance = null;
        }
        plugin = null;
    }

    private void updateAll() {
        if (plugin == null) return;
        Set<String> active = new HashSet<>();
        if (plugin.barrels() != null) {
            for (BarrelState st : plugin.barrels().states()) {
                String key = "B:" + key(st.hatch);
                String text = barrelText(st);
                if (text == null) continue;
                active.add(key);
                Location top = BarrelShape.topCenter(st.hatch.getBlock());
                int sideX = top == null ? 0 : st.hatch.getBlockX() - top.getBlockX();
                int sideZ = top == null ? 0 : st.hatch.getBlockZ() - top.getBlockZ();
                double hy = st.hatch.getBlockY() + (sideX == 0 && sideZ == 0 ? 1.45 : 1.15);
                Location loc = new Location(st.hatch.getWorld(),
                        st.hatch.getBlockX() + 0.5 + sideX * 0.9, hy,
                        st.hatch.getBlockZ() + 0.5 + sideZ * 0.9);
                update(key, loc, text, 0.72f);
            }
        }
        if (plugin.cauldrons() != null) {
            for (CauldronState st : plugin.cauldrons().states()) {
                String key = "C:" + key(st.loc);
                String text = cauldronText(st);
                if (text == null) continue;
                active.add(key);
                Location loc = st.loc.clone().add(0.5, 1.35, 0.5);
                update(key, loc, text, 0.68f);
            }
        }
        new HashSet<>(displays.keySet()).stream().filter(k -> !active.contains(k)).forEach(k -> {
            UUID id = displays.remove(k);
            if (id != null) {
                Entity e = Bukkit.getEntity(id);
                if (e != null) e.remove();
            }
        });
    }

    private void update(String key, Location loc, String text, float scale) {
        UUID id = displays.get(key);
        Entity existing = id == null ? null : Bukkit.getEntity(id);
        if (existing instanceof TextDisplay display && display.isValid()) {
            if (!display.getWorld().equals(loc.getWorld()) || display.getLocation().distanceSquared(loc) > 0.05) {
                display.teleport(loc);
            }
            display.text(Text.c(text));
            return;
        }
        if (existing != null) existing.remove();
        if (loc.getWorld() == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;
        TextDisplay display = loc.getWorld().spawn(loc, TextDisplay.class);
        display.setPersistent(false);
        display.setBillboard(Display.Billboard.CENTER);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setLineWidth(220);
        display.setShadowed(true);
        display.setSeeThrough(false);
        display.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                new Vector3f(scale, scale, scale), new AxisAngle4f()));
        display.text(Text.c(text));
        displays.put(key, display.getUniqueId());
    }

    private static String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    private static String barrelText(BarrelState st) {
        Drink d = plugin.drinks().get(st.drinkId);
        if (d == null) return null;
        String stage = st.stage == BarrelState.Stage.FERMENT ? "брожение" : "выдержка";
        if (!st.started) {
            return "&6Бочка &8— &f" + d.name() + "\n&7Ждёт дрожжей &8• &7сусла: &f" + st.portions;
        }
        if (st.done()) {
            Quality q = BarrelQuality.predicted(st, d, plugin.agingYearSeconds());
            return "&a&lГотово! &7ПКМ по люку &8• &7" + stage + "\n&f" + d.name() + " &8• &7сорт: "
                    + q.color() + q.display();
        }
        Category c = d.category();
        Env.Climate climate = EnvSampler.sample(st.hatch);
        double fit = Env.fit(climate, c);
        double speed = Env.speedFactor(fit) * (st.stage == BarrelState.Stage.FERMENT
                ? plugin.fermentSpeed() : plugin.agingSpeed());
        double pct = Math.min(100.0, st.progress / Math.max(0.01, st.required) * 100.0);
        double left = Math.max(0.0, (st.required - st.progress) / Math.max(0.01, speed));
        String extra = st.spoiled ? " &c(перегрев!)" : "";
        return "&6" + d.name() + " &8• &7" + stage + extra + "\n"
                + "&7Готовность: &f" + Math.round(pct) + "% &8• &7условия: &f" + Math.round(fit * 100) + "%\n"
                + "&7" + fmt1(climate.tempC()) + "°C, " + Math.round(climate.humidity()) + "% &8• &7осталось ~&f"
                + Text.time((int) Math.ceil(left));
    }

    private static String cauldronText(CauldronState st) {
        if (st.collecting()) {
            if (st.added.isEmpty()) return "&6Котёл &8— &7пусто\n&8ПКМ сырьём по рецепту";
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (String token : st.added) counts.merge(token, 1, Integer::sum);
            StringBuilder sb = new StringBuilder("&6Котёл &8— &7сбор сырья");
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                sb.append("\n&f").append(e.getValue()).append("× ").append(plugin.items().tokenName(e.getKey()));
            }
            return sb.toString();
        }
        Drink d = plugin.drinks().get(st.drinkId);
        String name = d != null ? d.name() : "?";
        String mode = st.mode == CauldronState.Mode.DISTILL ? "Перегонка" : "Варка";
        if (st.ready()) {
            return "&a&lГотово! &7ПКМ по котлу\n&6" + mode + ": &f" + name;
        }
        boolean heat = CauldronManager.hasHeat(st.loc.getBlock());
        double pct = Math.min(100.0, st.progress / Math.max(0.01, st.required) * 100.0);
        double left = Math.max(0.0, st.required - st.progress);
        return "&6" + mode + ": &f" + name + "\n"
                + "&7Готовность: &f" + Math.round(pct) + "% &8• &7осталось ~&f" + Text.time((int) Math.ceil(left)) + "\n"
                + (heat ? "&7Котёл на огне" : "&cНет огня — процесс стоит");
    }

    private static String fmt1(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
