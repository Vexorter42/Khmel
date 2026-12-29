package ru.khmel;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Lightable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Котёл с водой над огнём: варка сусла из ингредиентов и перегонка браги.
 * Огонь — костёр, душевой костёр, магма, огонь или лава под котлом.
 */
public final class CauldronManager implements Listener {
    private final KhmelPlugin plugin;
    private final Map<String, CauldronState> cauldrons = new LinkedHashMap<>();
    private final Set<String> boilTokens = new LinkedHashSet<>();
    private final File file;
    private int saveCounter;

    public CauldronManager(KhmelPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "cauldrons.yml");
        for (Drink d : plugin.drinks().all()) {
            for (String token : d.ingredients()) boilTokens.add(token);
        }
    }

    public void start() {
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 10L);
    }

    public void stop() {
        save();
    }

    public Collection<CauldronState> states() {
        return cauldrons.values();
    }

    // ------------------------------------------------------------------ взаимодействие

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.WATER_CAULDRON) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        String key = key(block);
        CauldronState st = cauldrons.get(key);

        if (st != null) {
            st.loc = block.getLocation();
            if (st.ready()) {
                deny(event);
                collect(player, st, block);
                cauldrons.remove(key);
                save();
                return;
            }
            deny(event);
            if (st.mode == CauldronState.Mode.BOIL && st.collecting()) {
                String token = plugin.items().tokenOf(hand);
                if (boilTokens.contains(token)) {
                    addIngredient(player, block, st, token);
                } else {
                    sendStatus(player, st);
                }
            } else {
                sendStatus(player, st);
            }
            return;
        }

        String id = plugin.items().idOf(hand);
        if ("braga".equals(id)) {
            deny(event);
            startDistill(player, block, hand);
            return;
        }

        String token = plugin.items().tokenOf(hand);
        if (!boilTokens.contains(token)) {
            if (id != null) {
                deny(event);
                Text.send(player, "&eЭтот предмет не добавляют в котёл с водой.");
            }
            return;
        }
        deny(event);
        CauldronState ns = new CauldronState();
        ns.loc = block.getLocation();
        ns.mode = CauldronState.Mode.BOIL;
        ns.required = 0;
        ns.added = new ArrayList<>();
        addIngredient(player, block, ns, token);
    }

    /** Добавляет один ингредиент в котёл (новый или уже собирающий набор). */
    private void addIngredient(Player player, Block block, CauldronState st, String token) {
        if (!hasHeat(block)) {
            Text.send(player, "&cПод котлом нет огня. Поставьте костёр, магму, огонь или лаву.");
            return;
        }
        List<String> candidate = new ArrayList<>(st.added);
        candidate.add(token);
        if (!plugin.drinks().canStillMatch(candidate)) {
            if (st.added.isEmpty()) {
                Text.send(player, "&cЭтот ингредиент не подходит ни к одному рецепту из книги.");
            } else {
                Text.send(player, "&cНе подходит к текущему набору. В котле: " + describeAdded(st.added) + ".");
            }
            return;
        }
        consumeMainHand(player, 1);
        st.added = candidate;
        String key = key(block);
        Drink exact = plugin.drinks().findExact(candidate);
        if (exact != null) {
            int perSet = plugin.boilPortions();
            int cap = Math.max(perSet, Math.min(27, plugin.getConfig().getInt("cauldron-capacity", 27)));
            int maxSets = Math.max(1, cap / perSet);
            int sets = 1 + CauldronFill.takeExtraSets(player, exact.ingredients(), maxSets - 1, plugin.items());
            st.drinkId = exact.id();
            st.batches = sets;
            st.required = exact.boilSeconds();
            st.progress = 0;
            st.outputPortions = sets * perSet;
            cauldrons.put(key, st);
            Text.send(player, "&aВарка началась: &f" + exact.name() + "&7. Наборов: &f" + sets
                    + "&7, порций: &f" + st.outputPortions + "&7 (котёл до " + cap + "). Время: " + exact.boilMinutes()
                    + " мин. Не убирайте огонь и снимите точно в срок!");
            player.getWorld().playSound(block.getLocation(), Sound.BLOCK_CAMPFIRE_CRACKLE, 1f, 1f);
        } else {
            cauldrons.put(key, st);
            Text.send(player, "&eДобавлено: &f" + plugin.items().tokenName(token)
                    + "&7. В котле: " + describeAdded(st.added) + ". Продолжайте добавлять ингредиенты.");
        }
        save();
    }

    private void startDistill(Player player, Block block, ItemStack hand) {
        if (!hasHeat(block)) {
            Text.send(player, "&cПод котлом нет огня. Поставьте костёр, магму, огонь или лаву.");
            return;
        }
        String drinkId = plugin.items().drinkIdOf(hand);
        Drink d = plugin.drinks().get(drinkId);
        if (d == null || !d.distill()) {
            Text.send(player, "&cЭту брагу не нужно перегонять.");
            return;
        }
        int cap = Math.max(1, Math.min(27, plugin.getConfig().getInt("cauldron-capacity", 27)));
        int batches = Math.min(hand.getAmount(), cap);
        int left = hand.getAmount() - batches;
        CauldronState st = new CauldronState();
        st.loc = block.getLocation();
        st.mode = CauldronState.Mode.DISTILL;
        st.drinkId = drinkId;
        st.batches = batches;
        st.outputPortions = batches;
        st.inputQuality = plugin.items().qualityOf(hand, Quality.NORMAL);
        st.required = plugin.distillSeconds() * batches;
        st.progress = 0;
        cauldrons.put(key(block), st);
        consumeMainHand(player, batches);
        Text.send(player, "&aПерегонка началась: &f" + d.name() + " &7(" + batches + "/" + cap + " порц.)."
                + (left > 0 ? " &7Осталось в руке: &f" + left + "&7 — залейте в следующий котёл." : "")
                + " Время: " + Text.time((int) st.required) + ". Не убирайте огонь!");
        player.getWorld().playSound(block.getLocation(), Sound.BLOCK_CAMPFIRE_CRACKLE, 1f, 0.8f);
        save();
    }

    private void sendStatus(Player player, CauldronState st) {
        Drink d = plugin.drinks().get(st.drinkId);
        if (st.mode == CauldronState.Mode.BOIL && st.collecting()) {
            Text.send(player, "&6Котёл: &fсобираются ингредиенты &7(" + describeAdded(st.added)
                    + "). Добавляйте следующие по рецепту из книги.");
            return;
        }
        if (d == null) return;
        if (st.mode == CauldronState.Mode.BOIL) {
            int minutes = (int) Math.floor(Math.max(0.0, st.progress) / 60.0);
            if (st.ready()) {
                Quality q = boilQuality(st.progress, d);
                Text.send(player, "&aГотово: &f" + d.name() + " &7(" + Math.max(1, st.outputPortions)
                        + " порц.) — ПКМ по котлу, чтобы забрать.");
                Text.send(player, "&7Сейчас сорт варки: " + q.color() + q.display()
                        + "&7. Передержите — станет хуже.");
            } else if (minutes < 1) {
                Text.send(player, "&6Котёл только начал варить. &7(" + d.name() + ", нужно "
                        + d.boilMinutes() + " мин.)");
            } else {
                Text.send(player, "&6Котёл варит уже &f" + minutes + " &6мин. &7(" + d.name() + ", нужно "
                        + d.boilMinutes() + " мин.)");
            }
            if (!st.ready()) {
                double pct = st.required > 0 ? Math.min(100, st.progress / st.required * 100) : 0;
                Text.send(player, "&7Готовность: &f" + String.format(Locale.ROOT, "%.0f", pct)
                        + "% &7(идёт, пока под котлом огонь).");
            }
            if (!hasHeat(st.loc.getBlock())) {
                Text.send(player, "&eОгонь под котлом погас — процесс приостановлен.");
            } else if (!st.ready()) {
                Text.send(player, "&7Точное время варки — лучший сорт.");
            }
            return;
        }
        double pct = st.required > 0 ? Math.min(100, st.progress / st.required * 100) : 0;
        Text.send(player, "&6Перегонка: &f" + d.name() + " &7(" + st.batches + " порц.) — готово &f"
                + String.format(Locale.ROOT, "%.0f", pct) + "% &7(идёт, пока под котлом огонь).");
        if (!hasHeat(st.loc.getBlock())) {
            Text.send(player, "&eОгонь под котлом погас — процесс приостановлен.");
        } else {
            Text.send(player, "&7ПКМ по котлу, когда закончится, чтобы забрать продукт.");
        }
    }

    private void collect(Player player, CauldronState st, Block block) {
        Drink d = plugin.drinks().get(st.drinkId);
        if (d == null) return;
        int portions = Math.max(1, st.outputPortions);
        ItemStack out;
        if (st.mode == CauldronState.Mode.BOIL) {
            Quality boilQ = boilQuality(st.progress, d);
            if (d.isHot()) {
                out = plugin.items().drink(d, boilQ, false, portions);
                Text.send(player, "&aГотово: &f" + d.name() + " &7(" + portions + " порц., сорт: "
                        + boilQ.color() + boilQ.display() + "&7).");
            } else {
                out = plugin.items().must(d, boilQ, portions);
                Text.send(player, "&aСусло готово: &f" + d.name() + " &7(" + portions + " порц., сорт варки: "
                        + boilQ.color() + boilQ.display() + "&7). Перелейте в бочку и добавьте дрожжи.");
            }
        } else {
            boolean needsAging = d.ageYears() > 0;
            out = plugin.items().drink(d, st.inputQuality, needsAging, portions);
            if (needsAging) {
                Text.send(player, "&aПерегонка завершена: &f" + d.name() + " &7(" + portions + " порц.). Поставьте в бочку на выдержку: "
                        + d.ageYears() + " лет (" + Text.time(d.ageSeconds(plugin.agingYearSeconds())) + ").");
            } else {
                Text.send(player, "&aГотово: &f" + d.name() + " &7(" + portions + " порц., качество: "
                        + st.inputQuality.color() + st.inputQuality.display() + "&7).");
            }
        }
        boolean wasDistill = st.mode == CauldronState.Mode.DISTILL;
        if (out != null) Extras.stampBottles(List.of(out), player, d);
        block.setBlockData(Material.CAULDRON.createBlockData());
        block.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, block.getLocation().add(0.5, 1.0, 0.5), 8, 0.3, 0.2, 0.3, 0.02);
        block.getWorld().playSound(block.getLocation(), wasDistill ? Sound.BLOCK_BREWING_STAND_BREW : Sound.ITEM_BOTTLE_FILL, 1f, 1f);
        plugin.items().give(player, block.getLocation().add(0.5, 1.0, 0.5), out);
    }

    // ------------------------------------------------------------------ огонь и тик

    public static boolean hasHeat(Block cauldron) {
        Block below = cauldron.getRelative(BlockFace.DOWN);
        Material m = below.getType();
        if (m == Material.MAGMA_BLOCK || m == Material.FIRE || m == Material.SOUL_FIRE || m == Material.LAVA) return true;
        if (m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE) {
            return below.getBlockData() instanceof Lightable l && l.isLit();
        }
        return false;
    }

    /** Допуск по времени варки: четверть рецепта, но не меньше минуты. */
    public static double boilToleranceSeconds(Drink d) {
        return Math.max(1, d.boilMinutes() / 4) * 60.0;
    }

    /** Точность варки: ровно в срок — «Отличное», к концу допуска — «Низкое». */
    public static Quality boilQuality(double progress, Drink d) {
        double late = Math.max(0.0, progress - d.boilSeconds());
        return Quality.fromScore(1.0 - late / boilToleranceSeconds(d));
    }

    private void tick() {
        if (cauldrons.isEmpty()) return;
        boolean dirty = false;
        Iterator<Map.Entry<String, CauldronState>> it = cauldrons.entrySet().iterator();
        while (it.hasNext()) {
            CauldronState st = it.next().getValue();
            if (!st.loc.getWorld().isChunkLoaded(st.loc.getBlockX() >> 4, st.loc.getBlockZ() >> 4)) continue;
            Block block = st.loc.getBlock();
            if (block.getType() != Material.WATER_CAULDRON) {
                it.remove();
                dirty = true;
                continue;
            }
            if (st.collecting()) continue;
            Drink d = plugin.drinks().get(st.drinkId);
            if (d == null) continue;
            double cap = st.required;
            if (st.mode == CauldronState.Mode.BOIL) cap += boilToleranceSeconds(d);
            World w = block.getWorld();
            Location center = block.getLocation().add(0.5, 1.05, 0.5);
            if (st.progress >= cap) {
                if (Math.random() < 0.35) {
                    w.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, center, 3, 0.25, 0.2, 0.25);
                }
                continue;
            }
            if (!hasHeat(block)) continue;
            boolean wasReady = st.progress >= st.required;
            double step = StillManager.isBoosted(st.loc) ? 0.75 : 0.5;
            st.progress = Math.min(cap, st.progress + step);
            dirty = true;
            if (st.mode == CauldronState.Mode.BOIL) {
                w.spawnParticle(org.bukkit.Particle.CAMPFIRE_COSY_SMOKE, center.add(0, 0.2, 0), 1, 0.12, 0.04, 0.12, 0.004);
                w.spawnParticle(org.bukkit.Particle.BUBBLE, center.add(0, -0.15, 0), 3, 0.22, 0.02, 0.22, 0.01);
            } else {
                w.spawnParticle(org.bukkit.Particle.SMOKE, center, 2, 0.15, 0.1, 0.15, 0.01);
                w.spawnParticle(org.bukkit.Particle.CLOUD, center.add(0, 0.2, 0), 1, 0.12, 0.03, 0.12, 0.005);
            }
            if (st.progress >= st.required) {
                if (!wasReady) {
                    w.playSound(block.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 1f, 1f);
                    w.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, center, 12, 0.3, 0.25, 0.3);
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (p.getWorld().equals(w) && p.getLocation().distanceSquared(block.getLocation()) < 256) {
                            Text.send(p, "&a" + (st.mode == CauldronState.Mode.BOIL ? "Варка" : "Перегонка")
                                    + " завершена: &f" + d.name() + "&7. ПКМ по котлу, чтобы забрать"
                                    + (st.mode == CauldronState.Mode.BOIL ? " (точно в срок — лучший сорт)." : "."));
                        }
                    }
                } else if (Math.random() < 0.35) {
                    w.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, center, 3, 0.25, 0.2, 0.25);
                }
            }
        }
        if (dirty && ++saveCounter >= 10) {
            saveCounter = 0;
            save();
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (event.isCancelled()) return;
        Block block = event.getBlock();
        String key = key(block);
        if (cauldrons.remove(key) != null) save();
    }

    private static boolean deny(PlayerInteractEvent event) {
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        return true;
    }

    private static void consumeMainHand(Player player, int amount) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        int left = hand.getAmount() - amount;
        if (left <= 0) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(left);
            player.getInventory().setItemInMainHand(hand);
        }
    }

    private String describeAdded(List<String> tokens) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String t : tokens) counts.merge(t, 1, Integer::sum);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getValue()).append("× ").append(plugin.items().tokenName(e.getKey()));
        }
        return sb.toString();
    }

    private static String key(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    // ------------------------------------------------------------------ сохранение

    public void load() {
        cauldrons.clear();
        if (!file.exists()) return;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            YamlConfiguration y = new YamlConfiguration();
            y.load(reader);
            for (Map<?, ?> m : y.getMapList("cauldrons")) {
                World w = Bukkit.getWorld(String.valueOf(m.get("world")));
                if (w == null) continue;
                CauldronState st = new CauldronState();
                st.loc = new Location(w, num(m.get("x")), num(m.get("y")), num(m.get("z")));
                st.mode = CauldronState.Mode.valueOf(String.valueOf(m.get("mode")));
                Object drink = m.get("drink");
                st.drinkId = drink == null ? null : String.valueOf(drink);
                st.added = new ArrayList<>();
                if (m.get("added") instanceof List<?> list) {
                    for (Object o : list) st.added.add(String.valueOf(o));
                }
                st.batches = (int) num(m.get("batches"));
                st.inputQuality = Quality.parse(m.get("quality") == null ? null : String.valueOf(m.get("quality")));
                st.required = num(m.get("required"));
                st.progress = num(m.get("progress"));
                st.outputPortions = (int) num(m.get("out"));
                cauldrons.put(key(st.loc.getBlock()), st);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось загрузить cauldrons.yml: " + e.getMessage());
        }
    }

    public void save() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            List<Map<String, Object>> list = new ArrayList<>();
            for (CauldronState st : cauldrons.values()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("world", st.loc.getWorld().getName());
                m.put("x", st.loc.getBlockX());
                m.put("y", st.loc.getBlockY());
                m.put("z", st.loc.getBlockZ());
                m.put("mode", st.mode.name());
                m.put("drink", st.drinkId);
                m.put("added", new ArrayList<>(st.added));
                m.put("batches", st.batches);
                m.put("quality", st.inputQuality.name());
                m.put("required", st.required);
                m.put("progress", st.progress);
                m.put("out", st.outputPortions);
                list.add(m);
            }
            YamlConfiguration y = new YamlConfiguration();
            y.set("cauldrons", list);
            Files.writeString(file.toPath(), y.saveToString(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось сохранить cauldrons.yml: " + e.getMessage());
        }
    }

    private static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0.0;
    }
}
