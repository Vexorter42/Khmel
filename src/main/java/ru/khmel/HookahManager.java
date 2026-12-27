package ru.khmel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Кальян в мире: ItemDisplay + Interaction (3D-модель из ресурспака).
 * Курится с мундштуком в руке без прицеливания в пол — достаточно быть в радиусе 6 блоков от кальяна.
 * Воду можно красить красителями; Shift+ПКМ или Шёлковое касание снимают кальян целиком,
 * обычный удар разбивает колбу.
 */
public final class HookahManager implements Listener {
    private static final String[] FLAVORS = {"tobacco", "mint", "berry", "honey", "apple", "choco", "glow", "juniper", "grape", "melon"};
    private static final NamespacedKey KEY_FLAVOR = new NamespacedKey("khmel", "hookah_flavor");
    private static final NamespacedKey KEY_CHARGES = new NamespacedKey("khmel", "hookah_charges");
    private static final NamespacedKey KEY_VISUAL = new NamespacedKey("khmel", "hookah_visual");
    private static final NamespacedKey KEY_DISPLAY = new NamespacedKey("khmel", "hookah_display");
    private static final NamespacedKey KEY_COALS = new NamespacedKey("khmel", "hookah_coals");
    private static final NamespacedKey KEY_ITEM = new NamespacedKey("khmel", "item");
    private static final long PUFF_COOLDOWN_MS = 1500L;
    private static final double REACH = 6.0;
    private static final Vector3f DISPLAY_OFFSET = new Vector3f(0f, 0.5f, 0f);
    private static final Map<Material, String> DYES = new HashMap<>();
    private static final Map<String, Integer> DYE_RGB = new HashMap<>();
    private static final Map<String, String> DYE_RU = new HashMap<>();

    static {
        dye(Material.WHITE_DYE, "white", 0xF9FFFE, "белый");
        dye(Material.ORANGE_DYE, "orange", 0xF9801D, "оранжевый");
        dye(Material.MAGENTA_DYE, "magenta", 0xC74EBD, "малиновый");
        dye(Material.LIGHT_BLUE_DYE, "light_blue", 0x3AB3DA, "голубой");
        dye(Material.YELLOW_DYE, "yellow", 0xFED83D, "жёлтый");
        dye(Material.LIME_DYE, "lime", 0x80C71F, "салатовый");
        dye(Material.PINK_DYE, "pink", 0xF38BAA, "розовый");
        dye(Material.GRAY_DYE, "gray", 0x474F52, "серый");
        dye(Material.LIGHT_GRAY_DYE, "light_gray", 0x9D9D97, "светло-серый");
        dye(Material.CYAN_DYE, "cyan", 0x169C9C, "бирюзовый");
        dye(Material.PURPLE_DYE, "purple", 0x8932B8, "фиолетовый");
        dye(Material.BLUE_DYE, "blue", 0x3C44AA, "синий");
        dye(Material.BROWN_DYE, "brown", 0x835432, "коричневый");
        dye(Material.GREEN_DYE, "green", 0x5E7C16, "зелёный");
        dye(Material.RED_DYE, "red", 0xB02E26, "красный");
        dye(Material.BLACK_DYE, "black", 0x1D1D21, "чёрный");
    }

    private static void dye(Material material, String name, int rgb, String ru) {
        DYES.put(material, name);
        DYE_RGB.put(name, rgb);
        DYE_RU.put(name, ru);
    }

    private static KhmelPlugin plugin;
    private static HookahManager instance;
    private static BukkitTask task;

    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> lastDye = new HashMap<>();
    private final Set<UUID> seen = new HashSet<>();
    private int ticks;

    private HookahManager() {
    }

    public static synchronized void start(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new HookahManager();
        Bukkit.getPluginManager().registerEvents(instance, owner);
        task = Bukkit.getScheduler().runTaskTimer(owner, instance::particles, 40L, 10L);
    }

    public static synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        plugin = null;
    }

    public static boolean isInfinite() {
        return plugin != null && plugin.getConfig().getBoolean("hookah-infinite", false);
    }

    public static void setInfinite(boolean value) {
        if (plugin == null) return;
        plugin.getConfig().set("hookah-infinite", value);
        plugin.saveConfig();
    }

    public static String[] flavors() {
        return FLAVORS.clone();
    }

    public static boolean isMouthpiece(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        return "mouthpiece".equals(stack.getPersistentDataContainer().get(KEY_ITEM, PersistentDataType.STRING));
    }

    /** Эффекты затяжки для вкуса (и для кальяна в руке, и для поставленного). */
    public static void applyFlavor(Player player, String flavor) {
        switch (flavor == null ? "tobacco" : flavor) {
            case "mint" -> {
                effect(player, PotionEffectType.SPEED, 20);
                effect(player, PotionEffectType.REGENERATION, 4);
            }
            case "berry" -> {
                effect(player, PotionEffectType.REGENERATION, 8);
                effect(player, PotionEffectType.ABSORPTION, 15);
            }
            case "honey" -> {
                effect(player, PotionEffectType.ABSORPTION, 20);
                effect(player, PotionEffectType.REGENERATION, 6);
            }
            case "apple" -> {
                effect(player, PotionEffectType.REGENERATION, 10);
                effect(player, PotionEffectType.SATURATION, 6);
            }
            case "choco" -> {
                effect(player, PotionEffectType.STRENGTH, 15);
                effect(player, PotionEffectType.SATURATION, 6);
            }
            case "glow" -> {
                effect(player, PotionEffectType.NIGHT_VISION, 30);
                effect(player, PotionEffectType.REGENERATION, 8);
            }
            case "juniper" -> {
                effect(player, PotionEffectType.RESISTANCE, 15);
                effect(player, PotionEffectType.REGENERATION, 6);
            }
            case "grape" -> {
                effect(player, PotionEffectType.REGENERATION, 8);
                effect(player, PotionEffectType.SPEED, 15);
            }
            case "melon" -> {
                effect(player, PotionEffectType.SATURATION, 8);
                effect(player, PotionEffectType.ABSORPTION, 15);
            }
            default -> effect(player, PotionEffectType.REGENERATION, 8);
        }
    }

    private static void effect(Player player, PotionEffectType type, double seconds) {
        player.addPotionEffect(new PotionEffect(type, (int) Math.round(seconds * 20), 0, true, true, true));
    }

    // ------------------------------------------------------------------ установка и снятие

    /** ПКМ по блоку кальяном из рук: поставить 3D-кальян. */
    public static boolean tryPlace(Player player, ItemStack hand, String id, Block clicked, BlockFace face) {
        if (plugin == null || clicked == null || face == null) return false;
        if (!id.startsWith("hookah_") || id.equals("hookah_empty")) return false;
        String flavor = id.substring("hookah_".length());
        int charges = plugin.items().chargesOf(hand);
        if (charges <= 0) {
            Text.send(player, "&7Кальян пуст — заправьте его.");
            return false;
        }
        Block target = clicked.getRelative(face);
        if (target.getType().isSolid() || target.getRelative(0, 1, 0).getType().isSolid()) {
            Text.send(player, "&7Здесь не хватает места для кальяна.");
            return true;
        }
        Location loc = target.getLocation().add(0.5, 0, 0.5);
        loc.setYaw(player.getLocation().getYaw() + 180f);
        loc.setPitch(0f);
        World world = loc.getWorld();

        Interaction interaction = world.spawn(loc, Interaction.class);
        interaction.setInteractionWidth(0.9f);
        interaction.setInteractionHeight(1.35f);
        interaction.setResponsive(true);
        interaction.getPersistentDataContainer().set(KEY_FLAVOR, PersistentDataType.STRING, flavor);
        interaction.getPersistentDataContainer().set(KEY_VISUAL, PersistentDataType.STRING, flavor);
        interaction.getPersistentDataContainer().set(KEY_CHARGES, PersistentDataType.INTEGER, charges);
        interaction.getPersistentDataContainer().set(KEY_COALS, PersistentDataType.INTEGER, 100);

        ItemDisplay display = world.spawn(loc, ItemDisplay.class);
        display.setItemStack(displayItem(flavor, true));
        display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        display.setTransformation(new Transformation(DISPLAY_OFFSET, new AxisAngle4f(), new Vector3f(1f, 1f, 1f), new AxisAngle4f()));
        display.setShadowRadius(0.35f);
        display.setShadowStrength(0.7f);
        display.setRotation(loc.getYaw(), 0f);
        interaction.getPersistentDataContainer().set(KEY_DISPLAY, PersistentDataType.STRING, display.getUniqueId().toString());

        if (player.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                hand.setAmount(hand.getAmount() - 1);
                player.getInventory().setItemInMainHand(hand);
            }
        }
        world.playSound(loc, Sound.BLOCK_GLASS_PLACE, 0.9f, 1.1f);
        world.playSound(loc, Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.7f, 1f);
        Text.send(player, "&6Кальян установлен. &7Держите &fмундштук&7 и жмите ПКМ рядом (6 блоков) — затяжка. "
                + "Угли прогорают: ПКМ &fуглём&7. Краситель красит воду, ПКМ &fтабаком&7 меняет вкус, Shift+ПКМ — снять.");
        return true;
    }

    private static ItemStack displayItem(String visual, boolean hot) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("khmel", "hookah_placed_" + (hot ? "" : "cold_") + visual));
        meta.displayName(Text.c("&6Кальян"));
        stack.setItemMeta(meta);
        return stack;
    }

    private static int coals(Interaction interaction) {
        Integer stored = interaction.getPersistentDataContainer().get(KEY_COALS, PersistentDataType.INTEGER);
        return stored == null ? 100 : Math.max(0, Math.min(100, stored));
    }

    private void setCoals(Interaction interaction, int value) {
        int clamped = Math.max(0, Math.min(100, value));
        boolean wasHot = coals(interaction) > 0;
        interaction.getPersistentDataContainer().set(KEY_COALS, PersistentDataType.INTEGER, clamped);
        if ((clamped > 0) != wasHot) refreshDisplay(interaction);
    }

    private void pickup(Player player, Interaction interaction) {
        String flavor = interaction.getPersistentDataContainer().get(KEY_FLAVOR, PersistentDataType.STRING);
        Integer charges = interaction.getPersistentDataContainer().get(KEY_CHARGES, PersistentDataType.INTEGER);
        int left = charges == null ? 0 : charges;
        remove(interaction);
        ItemStack item = left > 0 && flavor != null ? plugin.items().hookah(flavor, left) : plugin.items().hookahEmpty();
        plugin.items().give(player, player.getLocation(), item);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.7f, 0.8f);
        Text.send(player, "&7Кальян снят" + (left > 0 ? " &7(затяжек: &f" + left + "&7)." : " &7(пустой)."));
    }

    private static void remove(Interaction interaction) {
        String displayId = interaction.getPersistentDataContainer().get(KEY_DISPLAY, PersistentDataType.STRING);
        if (displayId != null) {
            try {
                Entity display = Bukkit.getEntity(UUID.fromString(displayId));
                if (display != null) display.remove();
            } catch (IllegalArgumentException ignored) {
            }
        }
        interaction.remove();
    }

    /** Удар без Шёлкового касания: колба разбивается, содержимое теряется. */
    private void shatter(Player player, Interaction interaction) {
        Location loc = interaction.getLocation().add(0, 0.55, 0);
        World world = interaction.getWorld();
        remove(interaction);
        world.spawnParticle(Particle.BLOCK, loc, 35, 0.25, 0.35, 0.25, 0.05, Material.GLASS.createBlockData());
        world.spawnParticle(Particle.SPLASH, loc, 12, 0.2, 0.15, 0.2, 0.05);
        world.spawnParticle(Particle.SMOKE, loc.clone().add(0, 0.3, 0), 8, 0.15, 0.15, 0.15, 0.02);
        world.playSound(loc, Sound.BLOCK_GLASS_BREAK, 1f, 1f);
        world.playSound(loc, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.3f);
        StatsManager.hookahBroken(player);
        Text.send(player, "&cКальян разбит! &7Снять целым: Shift+ПКМ или инструмент с Шёлковым касанием.");
    }

    /** Убрать все поставленные кальяны в загруженных чанках (админ-панель). */
    public static int removeAll() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Interaction interaction : new ArrayList<>(world.getEntitiesByClass(Interaction.class))) {
                if (!interaction.getPersistentDataContainer().has(KEY_FLAVOR, PersistentDataType.STRING)) continue;
                remove(interaction);
                removed++;
            }
        }
        return removed;
    }

    // ------------------------------------------------------------------ покраска воды

    private static String dyeName(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        return DYES.get(stack.getType());
    }

    private static String visual(Interaction interaction) {
        String visual = interaction.getPersistentDataContainer().get(KEY_VISUAL, PersistentDataType.STRING);
        if (visual != null) return visual;
        String flavor = interaction.getPersistentDataContainer().get(KEY_FLAVOR, PersistentDataType.STRING);
        return flavor == null ? "empty" : flavor;
    }

    private void refreshDisplay(Interaction interaction) {
        String displayId = interaction.getPersistentDataContainer().get(KEY_DISPLAY, PersistentDataType.STRING);
        if (displayId == null) return;
        try {
            Entity entity = Bukkit.getEntity(UUID.fromString(displayId));
            if (entity instanceof ItemDisplay display) {
                display.setItemStack(displayItem(visual(interaction), coals(interaction) > 0));
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void dye(Player player, Interaction interaction, String dyeName, ItemStack dyeStack) {
        if (dyeName == null) return;
        long now = System.currentTimeMillis();
        Long last = lastDye.get(player.getUniqueId());
        if (last != null && now - last < 250L) return;
        lastDye.put(player.getUniqueId(), now);
        interaction.getPersistentDataContainer().set(KEY_VISUAL, PersistentDataType.STRING, "dye_" + dyeName);
        refreshDisplay(interaction);
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (dyeStack.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                dyeStack.setAmount(dyeStack.getAmount() - 1);
                player.getInventory().setItemInMainHand(dyeStack);
            }
        }
        Location flask = interaction.getLocation().add(0, 0.35, 0);
        World world = interaction.getWorld();
        int rgb = DYE_RGB.getOrDefault(dyeName, 0xFFFFFF);
        world.spawnParticle(Particle.DUST, flask, 14, 0.12, 0.12, 0.12, 0.02,
                new Particle.DustOptions(Color.fromRGB(rgb), 1.2f));
        world.spawnParticle(Particle.BUBBLE, flask, 6, 0.1, 0.1, 0.1, 0.02);
        world.playSound(flask, Sound.ITEM_DYE_USE, 1f, 1f);
        world.playSound(flask, Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.5f, 1.3f);
        Text.send(player, "&eВода в кальяне окрашена: " + DYE_RU.getOrDefault(dyeName, dyeName) + "&e.");
    }

    // ------------------------------------------------------------------ курение

    private Interaction nearest(Player player, double radius) {
        Interaction best = null;
        double bestDist = radius * radius;
        for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof Interaction interaction)) continue;
            if (!interaction.getPersistentDataContainer().has(KEY_FLAVOR, PersistentDataType.STRING)) continue;
            double dist = interaction.getLocation().distanceSquared(player.getLocation());
            if (dist <= bestDist) {
                bestDist = dist;
                best = interaction;
            }
        }
        return best;
    }

    private void puff(Player player, Interaction interaction) {
        if (!isMouthpiece(player.getInventory().getItemInMainHand())) {
            Text.send(player, "&eВозьмите мундштук в руку, чтобы затянуться по кальяну.");
            return;
        }
        long now = System.currentTimeMillis();
        if (now < cooldowns.getOrDefault(player.getUniqueId(), 0L)) return;
        cooldowns.put(player.getUniqueId(), now + PUFF_COOLDOWN_MS);

        String flavor = interaction.getPersistentDataContainer().get(KEY_FLAVOR, PersistentDataType.STRING);
        Integer stored = interaction.getPersistentDataContainer().get(KEY_CHARGES, PersistentDataType.INTEGER);
        int charges = stored == null ? 0 : stored;
        if (flavor == null) return;
        if (charges <= 0) {
            Text.send(player, "&7Кальян пуст — заберите его (Shift+ПКМ или Шёлковое касание).");
            return;
        }
        int coals = coals(interaction);
        if (coals <= 0) {
            Text.send(player, "&eУгли прогорели — нажмите ПКМ углём или древесным углём, чтобы разжечь заново.");
            return;
        }
        boolean infinite = isInfinite();
        if (!infinite) {
            charges--;
            interaction.getPersistentDataContainer().set(KEY_CHARGES, PersistentDataType.INTEGER, charges);
        }
        int coalsLeft = Math.max(0, coals - 6);
        setCoals(interaction, coalsLeft);
        applyFlavor(player, flavor);
        StatsManager.hookahPuff(player);

        Location mouth = player.getEyeLocation();
        Vector dir = mouth.getDirection().normalize();
        mouth.add(dir.multiply(0.4)).add(0, -0.12, 0);
        World world = player.getWorld();
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, mouth, 8, 0.35, 0.25, 0.35, 0.01);
        world.spawnParticle(Particle.CLOUD, mouth, 6, 0.3, 0.2, 0.3, 0.01);

        Location base = interaction.getLocation();
        Location coalLoc = base.clone().add(0, 1.27, 0);
        if (coalsLeft > 0) {
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, coalLoc, coalsLeft > 25 ? 3 : 1, 0.08, 0.06, 0.08, 0.01);
            world.spawnParticle(Particle.SMOKE, coalLoc, coalsLeft > 25 ? 3 : 1, 0.06, 0.05, 0.06, 0.01);
            if (coalsLeft > 25) {
                world.spawnParticle(Particle.SMALL_FLAME, coalLoc, 2, 0.05, 0.02, 0.05, 0.0);
            }
        }

        // бульканье воды в колбе и дымная дорожка от углей к губам
        Location flask = base.clone().add(0, 0.35, 0);
        world.spawnParticle(Particle.BUBBLE, flask, 8, 0.12, 0.10, 0.12, 0.02);
        world.spawnParticle(Particle.BUBBLE_POP, flask, 3, 0.05, 0.05, 0.05, 0.01);
        world.playSound(flask, Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT, 0.45f, 1.3f);
        Vector line = mouth.toVector().subtract(coalLoc.toVector());
        for (int step = 1; step <= 4; step++) {
            Location point = coalLoc.clone().add(line.clone().multiply(step / 5.0));
            world.spawnParticle(Particle.SMOKE, point, 1, 0.01, 0.01, 0.01, 0.0);
        }

        player.playSound(player.getLocation(), "khmel:hookah_draw", 0.9f, 1.0f);
        player.playSound(player.getLocation(), "khmel:ember", 0.35f, 1.05f);
        Bukkit.getScheduler().runTaskLater(plugin,
                () -> player.playSound(player.getLocation(), "khmel:exhale", 0.8f, 0.9f), 22L);

        if (!infinite && charges <= 0) {
            Location loc = interaction.getLocation();
            remove(interaction);
            Item dropped = world.dropItemNaturally(loc.clone().add(0, 0.2, 0), plugin.items().hookahEmpty());
            dropped.setPickupDelay(10);
            Text.send(player, "&6Затяжка! &7Кальян опустел и выпал пустым.");
        } else if (infinite) {
            Text.send(player, "&6Затяжка! &7Кальян бесконечный." + coalNote(coalsLeft));
        } else {
            Text.send(player, "&6Затяжка! &7Осталось: &f" + charges + coalNote(coalsLeft));
        }
        MouthpieceWear.wearMain(player);
    }

    private static String coalNote(int coalsLeft) {
        if (coalsLeft <= 0) return " &cУгли прогорели!";
        if (coalsLeft <= 20) return " &8• &eугли " + coalsLeft + "%";
        return "";
    }

    // ------------------------------------------------------------------ события

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction interaction)) return;
        if (!interaction.getPersistentDataContainer().has(KEY_FLAVOR, PersistentDataType.STRING)) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (player.isSneaking()) {
            pickup(player, interaction);
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        String dyeName = dyeName(hand);
        if (dyeName != null) {
            dye(player, interaction, dyeName, hand);
            return;
        }
        Material type = hand.getType();
        int coalsNow = coals(interaction);
        if (type == Material.COAL || type == Material.CHARCOAL) {
            if (coalsNow >= 100) {
                Text.send(player, "&7Угли ещё не прогорели (100%).");
                return;
            }
            int next = Math.min(100, coalsNow + 50);
            setCoals(interaction, next);
            consumeMainHand(player, hand);
            Location coalsLoc = interaction.getLocation().add(0, 1.27, 0);
            World world = interaction.getWorld();
            world.spawnParticle(Particle.FLAME, coalsLoc, 8, 0.08, 0.04, 0.08, 0.01);
            world.spawnParticle(Particle.SMOKE, coalsLoc, 5, 0.06, 0.04, 0.06, 0.01);
            world.playSound(coalsLoc, Sound.ITEM_FLINTANDSTEEL_USE, 0.8f, 1.2f);
            Text.send(player, "&6Угли разожжены: &f" + next + "%&6.");
            return;
        }
        String handId = plugin.items().idOf(hand);
        if (handId != null && handId.startsWith("hookah_") && !handId.equals("hookah_empty")) {
            int newCharges = plugin.items().chargesOf(hand);
            if (newCharges <= 0) {
                Text.send(player, "&7Этот кальян пуст.");
                return;
            }
            String newFlavor = handId.substring("hookah_".length());
            interaction.getPersistentDataContainer().set(KEY_FLAVOR, PersistentDataType.STRING, newFlavor);
            interaction.getPersistentDataContainer().set(KEY_CHARGES, PersistentDataType.INTEGER, newCharges);
            interaction.getPersistentDataContainer().set(KEY_VISUAL, PersistentDataType.STRING, newFlavor);
            setCoals(interaction, Math.min(100, coalsNow + 30));
            refreshDisplay(interaction);
            consumeMainHand(player, hand);
            interaction.getWorld().playSound(interaction.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.8f, 1.2f);
            Text.send(player, "&6Табак заменён: &f" + Items.hookahName(newFlavor) + "&6. Затяжек: &f" + newCharges + "&6.");
            return;
        }
        if ("tobacco_crumbs".equals(handId)) {
            Integer stored = interaction.getPersistentDataContainer().get(KEY_CHARGES, PersistentDataType.INTEGER);
            int cur = stored == null ? 0 : stored;
            if (cur >= 24) {
                Text.send(player, "&7В кальяне уже полный запас табака (24).");
                return;
            }
            int next = Math.min(24, cur + 8);
            interaction.getPersistentDataContainer().set(KEY_CHARGES, PersistentDataType.INTEGER, next);
            consumeMainHand(player, hand);
            interaction.getWorld().playSound(interaction.getLocation(), Sound.ITEM_BUNDLE_INSERT, 0.7f, 1.2f);
            Text.send(player, "&6Досыпано табака: &f" + next + " &6затяжек.");
            return;
        }
        puff(player, interaction);
    }

    private static void consumeMainHand(Player player, ItemStack stack) {
        if (player.getGameMode() == GameMode.CREATIVE) return;
        if (stack.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            stack.setAmount(stack.getAmount() - 1);
            player.getInventory().setItemInMainHand(stack);
        }
    }

    /** ПКМ мундштуком или красителем рядом с кальяном (до 6 блоков) — без прицеливания в пол. */
    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            if (event.getHand() == EquipmentSlot.OFF_HAND
                    && isMouthpiece(event.getPlayer().getInventory().getItemInOffHand())) {
                event.setCancelled(true);
                event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            }
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (player.isSneaking()) return;
        ItemStack hand = event.getItem();
        boolean mouthpiece = isMouthpiece(hand);
        String dyeName = dyeName(hand);
        if (!mouthpiece && dyeName == null) return;
        Interaction target = nearest(player, REACH);
        if (mouthpiece || target != null) {
            event.setCancelled(true);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        }
        if (target == null) {
            if (mouthpiece) Text.send(player, "&7Рядом нет кальяна (нужно в радиусе 6 блоков).");
            return;
        }
        if (mouthpiece) puff(player, target);
        else dye(player, target, dyeName, hand);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Interaction interaction)) return;
        if (!interaction.getPersistentDataContainer().has(KEY_FLAVOR, PersistentDataType.STRING)) return;
        event.setCancelled(true);
        if (!(event.getDamager() instanceof Player player)) return;
        ItemStack weapon = player.getInventory().getItemInMainHand();
        if (weapon != null && weapon.containsEnchantment(Enchantment.SILK_TOUCH)) {
            pickup(player, interaction);
        } else {
            shatter(player, interaction);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        cooldowns.remove(id);
        lastDye.remove(id);
    }

    /** Дымок и искры от горячих угольков, редкие пузырьки в колбе. */
    private void particles() {
        ticks++;
        seen.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            for (Entity entity : player.getNearbyEntities(24, 24, 24)) {
                if (!(entity instanceof Interaction interaction)) continue;
                if (!interaction.getPersistentDataContainer().has(KEY_FLAVOR, PersistentDataType.STRING)) continue;
                if (!seen.add(interaction.getUniqueId())) continue;
                Location loc = interaction.getLocation();
                World world = loc.getWorld();
                if (world == null) continue;
                int coalsNow = coals(interaction);
                if (ticks % 4 == 0 && coalsNow > 0) {
                    coalsNow = Math.max(0, coalsNow - 1);
                    setCoals(interaction, coalsNow);
                }
                if (coalsNow <= 0) continue;
                Location coals = loc.clone().add(0, 1.27, 0);
                world.spawnParticle(Particle.SMOKE, coals, 1, 0.05, 0.04, 0.05, 0.004);
                if (ticks % 3 == 0 && coalsNow > 20) {
                    world.spawnParticle(Particle.SMALL_FLAME, loc.clone().add(0, 1.25, 0), 1, 0.04, 0.02, 0.04, 0.0);
                }
                if (ticks % 7 == 0) {
                    world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 1.35, 0), 1, 0.02, 0.03, 0.02, 0.006);
                }
                if (ticks % 40 == 0) {
                    world.spawnParticle(Particle.BUBBLE, loc.clone().add(0, 0.38, 0), 1, 0.1, 0.06, 0.1, 0.01);
                }
            }
        }
    }
}
