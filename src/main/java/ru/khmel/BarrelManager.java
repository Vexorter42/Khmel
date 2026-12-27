package ru.khmel;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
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
 * Мультиблочная бочка 3×3×4: дно из досок, два яруса стен (углы — брёвна, стороны — доски),
 * сверху такое же кольцо, в центре крыши — обычная бочка (люк). Внутри пусто.
 * Люк используется для закладки сусла/дрожжей/молодых напитков и сбора готового.
 */
public final class BarrelManager implements Listener {
    private final KhmelPlugin plugin;
    private final Map<String, BarrelState> barrels = new LinkedHashMap<>();
    private final File file;
    private int saveCounter;

    public BarrelManager(KhmelPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "barrels.yml");
    }

    public void start() {
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 20L);
    }

    public void stop() {
        save();
    }

    public Collection<BarrelState> states() {
        return barrels.values();
    }

    // ------------------------------------------------------------------ структура

    public static boolean isValidBarrel(Block hatch) {
        return BarrelShape.isValid(hatch);
    }

    private static final String HINT = "&cЭто не бочка. Нужна постройка 3×3×4: дно 3×3 из досок, три яруса стен "
            + "(доски и брёвна вперемешку — для фактуры), крыша закрыта, внутри пусто; "
            + "люк-бочка — по центру любой боковой стены (на нижнем или среднем ярусе).";

    // ------------------------------------------------------------------ взаимодействие

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.BARREL) return;
        if (event.isCancelled()) return;

        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isValidBarrel(clicked)) {
            if (plugin.items().isPluginItem(hand)) {
                event.setCancelled(true);
                Text.send(player, HINT);
            }
            return;
        }

        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);

        String key = key(clicked);
        BarrelState state = barrels.get(key);
        if (state != null) {
            BarrelState live = state;
            live.hatch = clicked.getLocation();
            if (live.done()) {
                collect(player, live, clicked);
                barrels.remove(key);
                save();
                return;
            }
            handleOccupiedClick(player, live, hand);
            return;
        }

        String id = plugin.items().idOf(hand);
        if (id == null) {
            sendEmptyHelp(player);
            return;
        }
        String drinkId = plugin.items().drinkIdOf(hand);
        Drink d = plugin.drinks().get(drinkId);

        if (id.equals("must") && d != null) {
            if (d.isHot()) {
                Text.send(player, "&cГорячие напитки не бродят — их варят в котле сразу.");
                return;
            }
            if (!startFerment(player, clicked, d, hand)) return;
        } else if (id.startsWith("drink_") && "young".equals(plugin.items().stageOf(hand)) && d != null) {
            if (d.ageYears() <= 0) {
                Text.send(player, "&cЭтот напиток не требует выдержки.");
                return;
            }
            startAging(player, clicked, d, hand);
        } else if (id.equals("yeast")) {
            Text.send(player, "&eСначала залейте в бочку сусло.");
        } else if (id.equals("braga")) {
            Text.send(player, "&eБрагу перегоняют в котле над огнём, а не в бочке.");
        } else {
            sendEmptyHelp(player);
        }
    }

    private void sendEmptyHelp(Player player) {
        Text.send(player, "&6Бочка пуста. &7Заливайте сусло (ПКМ), затем дрожжи (ПКМ). Молодые напитки ставят на выдержку.");
    }

    private boolean startFerment(Player player, Block hatch, Drink d, ItemStack hand) {
        int capacity = plugin.barrelCapacity();
        int add = Math.min(hand.getAmount(), capacity);
        if (add <= 0) return false;
        int left = hand.getAmount() - add;
        BarrelState st = new BarrelState();
        st.hatch = hatch.getLocation();
        st.drinkId = d.id();
        st.stage = BarrelState.Stage.FERMENT;
        st.portions = add;
        st.started = false;
        st.required = d.fermentSeconds();
        st.inputQuality = plugin.items().qualityOf(hand, Quality.NORMAL);
        barrels.put(key(hatch), st);
        consumeMainHand(player, add);
        Text.send(player, "&aВ бочку залито сусло: &f" + d.name() + " &7(" + add + "/" + capacity + " порц.)."
                + (left > 0 ? " &7Осталось в руке: &f" + left + "&7 — залейте в следующую бочку." : "")
                + " Добавьте &fдрожжи&7 (ПКМ по люку).");
        player.getWorld().playSound(hatch.getLocation(), Sound.ITEM_BOTTLE_FILL, 1f, 1f);
        save();
        return true;
    }

    private void startAging(Player player, Block hatch, Drink d, ItemStack hand) {
        int capacity = plugin.barrelCapacity();
        int add = Math.min(hand.getAmount(), capacity);
        if (add <= 0) return;
        int left = hand.getAmount() - add;
        BarrelState st = new BarrelState();
        st.hatch = hatch.getLocation();
        st.drinkId = d.id();
        st.stage = BarrelState.Stage.AGE;
        st.portions = add;
        st.started = true;
        st.required = d.ageSeconds(plugin.agingYearSeconds());
        st.inputQuality = plugin.items().qualityOf(hand, Quality.NORMAL);
        barrels.put(key(hatch), st);
        consumeMainHand(player, add);
        Category c = d.category();
        Text.send(player, "&aНачалась выдержка: &f" + d.name() + " &7(" + add + "/" + capacity + " порц.)."
                + (left > 0 ? " &7Осталось в руке: &f" + left + "&7 — залейте в следующую бочку." : "")
                + " Нужно " + d.ageYears() + " лет (" + Text.time((int) st.required) + "), идеал: " + fmt(c.tempMin()) + "–" + fmt(c.tempMax())
                + "°C и " + fmt(c.humMin()) + "–" + fmt(c.humMax()) + "% влажности.");
        player.getWorld().playSound(hatch.getLocation(), Sound.BLOCK_BARREL_CLOSE, 1f, 0.8f);
        save();
    }

    private void handleOccupiedClick(Player player, BarrelState st, ItemStack hand) {
        Drink d = plugin.drinks().get(st.drinkId);
        if (d == null) {
            barrels.remove(key(st.hatch));
            return;
        }
        String id = plugin.items().idOf(hand);
        if (st.stage == BarrelState.Stage.FERMENT && !st.started) {
            if ("yeast".equals(id)) {
                consumeMainHand(player, 1);
                st.started = true;
                st.required = d.fermentSeconds();
                st.progress = 0;
                Text.send(player, "&aБрожение началось: &f" + d.name() + "&7. Ожидаемое время: "
                        + Text.time(d.fermentSeconds()) + " (зависит от температуры и влажности).");
                player.getWorld().playSound(st.hatch, Sound.BLOCK_BARREL_OPEN, 1f, 0.9f);
                save();
                return;
            }
            if ("must".equals(id) && d.id().equals(plugin.items().drinkIdOf(hand))) {
                int capacity = plugin.barrelCapacity();
                int room = capacity - st.portions;
                if (room > 0) {
                    int add = Math.min(room, hand.getAmount());
                    int left = hand.getAmount() - add;
                    st.portions += add;
                    consumeMainHand(player, add);
                    Text.send(player, "&aДолито сусла: &f" + add + "&7. Всего порций: &f" + st.portions + "/" + capacity + "&7."
                            + (left > 0 ? " Осталось в руке: &f" + left + "&7 — залейте в следующую бочку." : "")
                            + " Не забудьте дрожжи!");
                    player.getWorld().playSound(st.hatch, Sound.ITEM_BOTTLE_FILL, 1f, 1f);
                    save();
                    return;
                }
            }
        }
        sendStatus(player, st, d);
    }

    private void sendStatus(Player player, BarrelState st, Drink d) {
        Category c = d.category();
        Env.Climate climate = EnvSampler.sample(st.hatch);
        double fit = Env.fit(climate, c);
        double speed = Env.speedFactor(fit) * (st.stage == BarrelState.Stage.FERMENT
                ? plugin.fermentSpeed() : plugin.agingSpeed());

        Text.send(player, "&6Бочка &7— &f" + d.name() + " &8(" + (st.stage == BarrelState.Stage.FERMENT ? "брожение" : "выдержка") + ")");
        if (!st.started) {
            Text.send(player, "&7Ждёт дрожжей. Сусла: &f" + st.portions + "/" + plugin.barrelCapacity() + " порц.");
        } else if (st.done()) {
            Text.send(player, "&aГотово! &7ПКМ по люку — собрать (" + st.portions + " порц.).");
            if (st.stage == BarrelState.Stage.AGE) {
                Quality q = BarrelQuality.predicted(st, d, plugin.agingYearSeconds());
                Text.send(player, "&7Сорт выдержки сейчас: " + q.color() + q.display()
                        + "&7. Передержите — станет хуже.");
            } else {
                Quality q = BarrelQuality.predicted(st, d, plugin.agingYearSeconds());
                Text.send(player, "&7Итоговый сорт: " + q.color() + q.display() + "&7.");
            }
        } else {
            double pct = Math.min(100, st.progress / st.required * 100.0);
            if (st.stage == BarrelState.Stage.AGE) {
                double years = st.progress / Math.max(1, plugin.agingYearSeconds());
                Text.send(player, "&7Выдержано: &f" + String.format(Locale.ROOT, "%.1f", years) + " &7из &f"
                        + d.ageYears() + " лет");
            }
            Text.send(player, "&7Готовность: &f" + String.format(Locale.ROOT, "%.0f", pct) + "% &7| условия: &f"
                    + String.format(Locale.ROOT, "%.0f", fit * 100) + "% &7| скорость: &fx" + String.format(Locale.ROOT, "%.2f", speed));
            Text.send(player, "&7Сейчас: &f" + String.format(Locale.ROOT, "%.1f", climate.tempC()) + "°C&7, влажность &f"
                    + String.format(Locale.ROOT, "%.0f", climate.humidity()) + "%");
            Text.send(player, "&7Идеал: &f" + fmt(c.tempMin()) + "–" + fmt(c.tempMax()) + "°C&7, &f"
                    + fmt(c.humMin()) + "–" + fmt(c.humMax()) + "%");
            if (st.spoiled) {
                Text.send(player, "&cПерегрев! Брожение испорчено — при сборе выйдет уксус.");
            } else if (st.stage == BarrelState.Stage.FERMENT && climate.tempC() > c.tempMax() + 8) {
                Text.send(player, "&cСлишком жарко! Бочку нужно срочно охладить, иначе сусло скиснет.");
            } else if (climate.tempC() > c.tempMax() || climate.tempC() < c.tempMin()
                    || climate.humidity() > c.humMax() || climate.humidity() < c.humMin()) {
                Text.send(player, "&eУсловия далеки от идеальных — процесс идёт медленнее, качество может пострадать.");
            }
        }
    }

    private void collect(Player player, BarrelState st, Block hatch) {
        Drink d = plugin.drinks().get(st.drinkId);
        if (d == null) return;
        List<ItemStack> out = new ArrayList<>();
        Quality envQ = st.quality();
        if (st.stage == BarrelState.Stage.FERMENT) {
            Quality q = Quality.combine(st.inputQuality, envQ);
            if (st.spoiled) {
                out.add(plugin.items().vinegar(st.portions));
                Text.send(player, "&cБрожение перегрелось — получился уксус.");
            } else if (d.distill()) {
                out.add(plugin.items().braga(d, q, st.portions));
                Text.send(player, "&6Собрана брага: &f" + d.name() + " &7(" + st.portions + " порц., качество: "
                        + q.color() + q.display() + "&7). Перегоните её в котле над огнём.");
            } else if (d.ageYears() > 0) {
                out.add(plugin.items().drink(d, q, true, st.portions));
                Text.send(player, "&eСобрано молодое: &f" + d.name() + " &7(" + st.portions + " порц., качество: "
                        + q.color() + q.display() + "&7). Поставьте в бочку на выдержку " + d.ageYears() + " лет.");
            } else {
                out.add(plugin.items().drink(d, q, false, st.portions));
                Text.send(player, "&aГотово: &f" + d.name() + " &7(" + st.portions + " порц., качество: "
                        + q.color() + q.display() + "&7).");
            }
        } else {
            // Выдержка: среднее из сырья, климата и точности срока, затем сорт повышается на ступень.
            Quality ageQ = agingAccuracy(st.progress, st.required, d.ageYears(), plugin.agingYearSeconds());
            Quality agedQ = Quality.combine(st.inputQuality, Quality.combine(envQ, ageQ));
            Quality finalQ = agedQ == Quality.POOR ? Quality.NORMAL : agedQ.upgrade();
            out.add(plugin.items().drink(d, finalQ, false, st.portions));
            Text.send(player, "&aВыдержка завершена: &f" + d.name() + " &7(" + st.portions + " порц., качество: "
                    + finalQ.color() + finalQ.display() + "&7).");
        }
        Extras.stampBottles(out, player, d);
        plugin.items().give(player, hatch.getLocation().add(0.5, 1.0, 0.5), out.toArray(ItemStack[]::new));
        player.getWorld().playSound(hatch.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 1f, 1f);
    }

    /** Допуск по сроку выдержки: четверть срока, но не меньше года. */
    public static double agingToleranceSeconds(int ageYears, int yearSeconds) {
        return Math.max(1, ageYears / 4) * (double) yearSeconds;
    }

    /** Точность срока выдержки: ровно к сроку — «Отличное», к концу допуска — «Низкое». */
    public static Quality agingAccuracy(double progress, double required, int ageYears, int yearSeconds) {
        double late = Math.max(0.0, progress - required);
        double tolerance = agingToleranceSeconds(ageYears, yearSeconds);
        return Quality.fromScore(tolerance <= 0 ? 1.0 : 1.0 - late / tolerance);
    }

    // ------------------------------------------------------------------ тик

    private void tick() {
        if (barrels.isEmpty()) return;
        boolean dirty = false;
        Iterator<Map.Entry<String, BarrelState>> it = barrels.entrySet().iterator();
        while (it.hasNext()) {
            BarrelState st = it.next().getValue();
            if (!st.started) continue;
            Drink d = plugin.drinks().get(st.drinkId);
            if (d == null) {
                it.remove();
                dirty = true;
                continue;
            }
            double cap = st.required;
            if (st.stage == BarrelState.Stage.AGE) {
                cap += agingToleranceSeconds(d.ageYears(), plugin.agingYearSeconds());
            }
            if (st.progress >= cap) continue;
            if (!st.hatch.getWorld().isChunkLoaded(st.hatch.getBlockX() >> 4, st.hatch.getBlockZ() >> 4)) continue;
            Block hatch = st.hatch.getBlock();
            if (hatch.getType() != Material.BARREL || !isValidBarrel(hatch)) continue;
            Category c = d.category();
            Env.Climate climate = EnvSampler.sample(hatch.getLocation());
            double fit = Env.fit(climate, c);
            double speed = Env.speedFactor(fit) * (st.stage == BarrelState.Stage.FERMENT
                    ? plugin.fermentSpeed() : plugin.agingSpeed());
            boolean wasDone = st.progress >= st.required;
            st.progress = Math.min(cap, st.progress + speed);
            st.envTime += 1.0;
            st.envScore += fit;
            if (st.stage == BarrelState.Stage.FERMENT && climate.tempC() > c.tempMax() + 8) {
                st.heatExposure += 1.0;
                if (st.heatExposure >= 60.0) {
                    st.spoiled = true;
                    st.progress = st.required;
                }
            }
            dirty = true;
            if (!wasDone && st.progress >= st.required) {
                hatch.getWorld().spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER,
                        hatch.getLocation().add(0.5, 1.1, 0.5), 10, 0.35, 0.25, 0.35);
                hatch.getWorld().playSound(hatch.getLocation(), Sound.BLOCK_BARREL_CLOSE, 0.6f, 0.7f);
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
        if (block.getType() != Material.BARREL) return;
        BarrelState st = barrels.remove(key(block));
        if (st != null) {
            Text.send(event.getPlayer(), "&cБочка с содержимым разрушена — напиток потерян.");
            save();
        }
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

    private static String key(Block block) {
        return key(block.getLocation());
    }

    private static String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    private static String fmt(double value) {
        if (value == Math.rint(value)) return String.valueOf((int) value);
        return String.format(Locale.ROOT, "%.1f", value);
    }

    // ------------------------------------------------------------------ сохранение

    public void load() {
        barrels.clear();
        if (!file.exists()) return;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            YamlConfiguration y = new YamlConfiguration();
            y.load(reader);
            for (Map<?, ?> m : y.getMapList("barrels")) {
                World w = Bukkit.getWorld(String.valueOf(m.get("world")));
                if (w == null) continue;
                BarrelState st = new BarrelState();
                st.hatch = new Location(w, num(m.get("x")), num(m.get("y")), num(m.get("z")));
                st.drinkId = String.valueOf(m.get("drink"));
                st.stage = BarrelState.Stage.valueOf(String.valueOf(m.get("stage")));
                st.portions = (int) num(m.get("portions"));
                st.started = Boolean.parseBoolean(String.valueOf(m.get("started")));
                st.progress = num(m.get("progress"));
                st.required = num(m.get("required"));
                st.envTime = num(m.get("envTime"));
                st.envScore = num(m.get("envScore"));
                st.heatExposure = num(m.get("heat"));
                st.spoiled = Boolean.parseBoolean(String.valueOf(m.get("spoiled")));
                st.inputQuality = Quality.parse(m.get("inputQuality") == null ? null : String.valueOf(m.get("inputQuality")));
                barrels.put(key(st.hatch.getBlock()), st);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось загрузить barrels.yml: " + e.getMessage());
        }
    }

    public void save() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            List<Map<String, Object>> list = new ArrayList<>();
            for (BarrelState st : barrels.values()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("world", st.hatch.getWorld().getName());
                m.put("x", st.hatch.getBlockX());
                m.put("y", st.hatch.getBlockY());
                m.put("z", st.hatch.getBlockZ());
                m.put("drink", st.drinkId);
                m.put("stage", st.stage.name());
                m.put("portions", st.portions);
                m.put("started", st.started);
                m.put("progress", st.progress);
                m.put("required", st.required);
                m.put("envTime", st.envTime);
                m.put("envScore", st.envScore);
                m.put("heat", st.heatExposure);
                m.put("spoiled", st.spoiled);
                m.put("inputQuality", st.inputQuality.name());
                list.add(m);
            }
            YamlConfiguration y = new YamlConfiguration();
            y.set("barrels", list);
            Files.writeString(file.toPath(), y.saveToString(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось сохранить barrels.yml: " + e.getMessage());
        }
    }

    private static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0.0;
    }
}
