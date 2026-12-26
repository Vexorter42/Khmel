package ru.khmel;

import java.awt.Color;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Термометр-карта: показывает температуру и влажность в точке, где висит в рамке (или у игрока в руке).
 * Карта рисуется в 128×128 пикселей собственным шрифтом; обновляется сама, пока термометр видит игрок.
 */
public final class Thermometer extends MapRenderer implements Listener {
    public static final String ID = "thermometer";
    private static final int SIZE = 128;
    private static final long FRAME_CACHE_MS = 500L;

    private static final byte BG = color(0xE4D8BC);
    private static final byte FRAME_DARK = color(0x3A2616);
    private static final byte FRAME_LIGHT = color(0x8C6A42);
    private static final byte INK = color(0x2B1A12);
    private static final byte LABEL = color(0x5E4630);
    private static final byte GLASS = color(0xC8DCE2);
    private static final byte GLASS_HI = color(0xF2FAFC);
    private static final byte MERCURY = color(0xC8301E);
    private static final byte WARM = color(0x8E1B1B);
    private static final byte COLD = color(0x1F4E8C);

    private static final Map<Character, String[]> FONT = new HashMap<>();

    static {
        font('0', ".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###.");
        font('1', "..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.");
        font('2', ".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####");
        font('3', ".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###.");
        font('4', "...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.");
        font('5', "#####", "#....", "####.", "....#", "....#", "#...#", ".###.");
        font('6', "..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###.");
        font('7', "#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#...");
        font('8', ".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.");
        font('9', ".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##..");
        font('.', ".....", ".....", ".....", ".....", ".....", ".....", "..#..");
        font('-', ".....", ".....", ".....", "#####", ".....", ".....", ".....");
        font('°', "..#..", ".#.#.", "..#..", ".....", ".....", ".....", ".....");
        font('%', "##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##");
        font('C', ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###.");
        font('Т', "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#..");
        font('Е', "#####", "#....", "#....", "####.", "#....", "#....", "#####");
        font('Р', "####.", "#...#", "#...#", "####.", "#....", "#....", "#....");
        font('М', "#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#");
        font('О', ".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.");
        font('В', "####.", "#...#", "#...#", "####.", "#...#", "#...#", "####.");
        font('Л', "..###", ".#..#", ".#..#", ".#..#", ".#..#", ".#..#", "#...#");
        font('А', "..#..", ".#.#.", "#...#", "#...#", "#####", "#...#", "#...#");
        font('Ж', "#.#.#", "#.#.#", "#.#.#", "#####", "#.#.#", "#.#.#", "#.#.#");
        font('Н', "#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#");
        font('С', ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###.");
        font('Ь', "#....", "#....", "#....", "####.", "#...#", "#...#", "####.");
        font('Х', "#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#");
    }

    private static Thermometer instance;
    private static MapView view;
    private final Map<UUID, Location> frameSpots = new HashMap<>();
    private final Map<UUID, Long> frameSpotsUntil = new HashMap<>();

    private Thermometer() {
        super(true);
    }

    /** Запуск (при включении плагина или горячим патчем); повторный вызов безопасен. */
    public static synchronized void start(JavaPlugin owner) {
        if (instance == null) {
            instance = new Thermometer();
            Bukkit.getPluginManager().registerEvents(instance, owner);
        }
        ensureView(owner);
    }

    public static synchronized void stop() {
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            if (view != null) view.removeRenderer(instance);
        }
        instance = null;
        view = null;
    }

    /** Карта термометра; id сохраняется в plugins/Khmel/thermometer.txt, чтобы предметы пережили перезапуск. */
    static MapView mapView() {
        if (view == null) throw new IllegalStateException("Термометр ещё не запущен");
        return view;
    }

    private static void ensureView(JavaPlugin owner) {
        if (view != null) return;
        File file = new File(owner.getDataFolder(), "thermometer.txt");
        int id = -1;
        if (file.isFile()) {
            try {
                id = Integer.parseInt(Files.readString(file.toPath(), StandardCharsets.UTF_8).trim());
            } catch (Exception e) {
                owner.getLogger().warning("Не удалось прочитать id карты термометра: " + e.getMessage());
            }
        }
        MapView loaded = id >= 0 ? Bukkit.getMap(id) : null;
        if (loaded == null) {
            World world = Bukkit.getWorlds().getFirst();
            loaded = Bukkit.createMap(world);
            try {
                if (!owner.getDataFolder().isDirectory()) owner.getDataFolder().mkdirs();
                Files.writeString(file.toPath(), Integer.toString(loaded.getId()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                owner.getLogger().warning("Не удалось сохранить id карты термометра: " + e.getMessage());
            }
        }
        for (MapRenderer old : loaded.getRenderers()) loaded.removeRenderer(old);
        loaded.setScale(MapView.Scale.CLOSEST);
        loaded.setTrackingPosition(false);
        loaded.setUnlimitedTracking(false);
        loaded.addRenderer(instance);
        view = loaded;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        frameSpots.remove(id);
        frameSpotsUntil.remove(id);
    }

    /** Замер: в ближайшей рамке с термометром (если она рядом), иначе вокруг игрока. */
    private Location spot(Player player, int mapId) {
        UUID uid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long until = frameSpotsUntil.get(uid);
        if (until != null && now < until) {
            Location cached = frameSpots.get(uid);
            return cached != null ? cached : player.getLocation();
        }
        Location origin = player.getLocation();
        Location best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : player.getNearbyEntities(32, 24, 32)) {
            if (!(entity instanceof ItemFrame frame)) continue;
            ItemStack item = frame.getItem();
            if (item.getType() != Material.FILLED_MAP) continue;
            if (!(item.getItemMeta() instanceof MapMeta meta)) continue;
            if (!meta.hasMapId() || meta.getMapId() != mapId) continue;
            double dist = frame.getLocation().distanceSquared(origin);
            if (dist < bestDist) {
                bestDist = dist;
                best = frame.getLocation();
            }
        }
        frameSpotsUntil.put(uid, now + FRAME_CACHE_MS);
        if (best == null) {
            frameSpots.remove(uid);
        } else {
            frameSpots.put(uid, best);
        }
        return best != null ? best : origin;
    }

    @Override
    public void render(MapView map, MapCanvas canvas, Player player) {
        Env.Climate climate = EnvSampler.sample(spot(player, map.getId()));
        byte[] pixels = paint(climate.tempC(), climate.humidity());
        for (int y = 0; y < SIZE; y++) {
            int row = y * SIZE;
            for (int x = 0; x < SIZE; x++) {
                canvas.setPixel(x, y, pixels[row + x]);
            }
        }
    }

    // ------------------------------------------------------------------ отрисовка 128×128

    static byte[] paint(double tempC, double humidity) {
        byte[] buf = new byte[SIZE * SIZE];
        Arrays.fill(buf, BG);

        for (int i = 0; i < SIZE; i++) {
            for (int t = 0; t < 3; t++) {
                put(buf, i, t, FRAME_DARK);
                put(buf, i, SIZE - 1 - t, FRAME_DARK);
                put(buf, t, i, FRAME_DARK);
                put(buf, SIZE - 1 - t, i, FRAME_DARK);
            }
            put(buf, i, 3, FRAME_LIGHT);
            put(buf, i, SIZE - 4, FRAME_LIGHT);
            put(buf, 3, i, FRAME_LIGHT);
            put(buf, SIZE - 4, i, FRAME_LIGHT);
        }
        for (int x = 10; x <= 117; x++) put(buf, x, 17, FRAME_LIGHT);

        text(buf, "ТЕРМОМЕТР", 1, INK, 64, 8);
        text(buf, "ХМЕЛЬ", 1, LABEL, 64, 112);

        double t = Math.round(tempC * 10.0) / 10.0;
        drawThermometer(buf, Math.max(-20.0, Math.min(55.0, t)));

        byte tempColor = t >= 25.0 ? WARM : t <= 5.0 ? COLD : INK;
        text(buf, String.format(Locale.ROOT, "%.1f°C", t), 2, tempColor, 80, 30);
        text(buf, "ВЛАЖНОСТЬ", 1, LABEL, 81, 55);
        text(buf, Math.round(humidity) + "%", 3, COLD, 81, 68);
        return buf;
    }

    private static final int CX = 24;
    private static final int BULB_CY = 96;
    private static final int TOP_Y = 30;
    private static final int BOTTOM_Y = 88;

    private static void drawThermometer(byte[] buf, double temp) {
        int yTop = (int) Math.round(BOTTOM_Y - (temp + 20.0) / 75.0 * (BOTTOM_Y - TOP_Y));
        for (int y = 22; y <= 108; y++) {
            for (int x = 10; x <= 38; x++) {
                if (!outside(x, y)) continue;
                if (!inside(x, y)) {
                    put(buf, x, y, FRAME_DARK);
                    continue;
                }
                int dx = x - CX;
                int dy = y - BULB_CY;
                boolean red = dx * dx + dy * dy <= 36
                        || (y >= yTop && y <= BULB_CY && Math.abs(dx) <= 2);
                put(buf, x, y, red ? MERCURY : GLASS);
            }
        }
        // блик на стекле трубки (выше ртути)
        for (int y = 31; y < Math.min(yTop - 1, 85); y++) {
            if (outside(CX - 3, y) && inside(CX - 3, y)) put(buf, CX - 3, y, GLASS_HI);
        }
        put(buf, CX - 5, BULB_CY - 4, GLASS_HI);
        put(buf, CX - 6, BULB_CY - 1, GLASS_HI);
        // деления каждые 10 °C
        for (int mark = -20; mark <= 50; mark += 10) {
            int ty = (int) Math.round(BOTTOM_Y - (mark + 20.0) / 75.0 * (BOTTOM_Y - TOP_Y));
            int len = mark % 20 == 0 ? 5 : 3;
            for (int x = 32; x < 32 + len; x++) put(buf, x, ty, FRAME_DARK);
        }
    }

    /** Внешний контур термометра: трубка с закруглённым верхом + круглая колба. */
    private static boolean outside(int x, int y) {
        int dx = x - CX;
        int dy = y - BULB_CY;
        if (dx * dx + dy * dy <= 100) return true;
        if (y < 24 || y > BULB_CY) return false;
        int ry = y - 24;
        int half = ry == 0 ? 2 : ry == 1 ? 3 : ry == 2 ? 4 : 5;
        return Math.abs(dx) <= half;
    }

    /** Внутренность контура: пиксель и все его соседи внутри силуэта. */
    private static boolean inside(int x, int y) {
        return outside(x, y) && outside(x - 1, y) && outside(x + 1, y)
                && outside(x, y - 1) && outside(x, y + 1);
    }

    private static void text(byte[] buf, String s, int scale, byte color, int centerX, int topY) {
        int width = s.length() * 6 * scale - scale;
        int x0 = centerX - width / 2;
        for (int i = 0; i < s.length(); i++) {
            glyph(buf, s.charAt(i), x0 + i * 6 * scale, topY, scale, color);
        }
    }

    private static void glyph(byte[] buf, char ch, int x0, int y0, int scale, byte color) {
        String[] rows = FONT.get(ch);
        if (rows == null) return;
        for (int ry = 0; ry < rows.length; ry++) {
            String row = rows[ry];
            for (int rx = 0; rx < row.length(); rx++) {
                if (row.charAt(rx) != '#') continue;
                for (int sy = 0; sy < scale; sy++) {
                    for (int sx = 0; sx < scale; sx++) {
                        put(buf, x0 + rx * scale + sx, y0 + ry * scale + sy, color);
                    }
                }
            }
        }
    }

    private static void put(byte[] buf, int x, int y, byte color) {
        if (x >= 0 && x < SIZE && y >= 0 && y < SIZE) buf[y * SIZE + x] = color;
    }

    private static void font(char ch, String... rows) {
        FONT.put(ch, rows);
    }

    private static byte color(int rgb) {
        return MapPalette.matchColor(new Color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
    }
}
