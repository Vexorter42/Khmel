package ru.khmel;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Lightable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Дополнения 1.1: черпак, душ из водяного люка, банные эффекты, войлочная шапка,
 * чоканье, пьяный чат и дымовые кольца. Отдельный класс, чтобы ставить на живой сервер без рестарта.
 */
public final class Extras implements Listener {
    private static final NamespacedKey KEY_ID = new NamespacedKey("khmel", "item");
    private static final NamespacedKey KEY_STAGE = new NamespacedKey("khmel", "stage");
    private static final NamespacedKey KEY_BREWER = new NamespacedKey("khmel", "brewer");
    private static final NamespacedKey KEY_AGE = new NamespacedKey("khmel", "age_years");

    public static final String GUIDE_BANYA = "&7Баня, душ и черпак:\n\n"
            + "&eЧерпак:&7 медь + палка. ПКМ по котлу с водой — черпнуть 1/3 котла (котёл не опустошается сразу). "
            + "ПКМ черпаком с водой по печке — пар, как от ведра.\n\n"
            + "&eШапка:&7 5 белой шерсти + 1 нить (ШШШ / ШНШ). "
            + "В пару без шапки мутит; в шапке не тошнит ни от пара, ни с перепою.\n\n"
            + "&eПар:&7 в облаке пара — регенерация и снятие усталости. "
            + "Потом облейся ведром воды (Shift+ПКМ) — скорость и снятие похмелья.\n\n"
            + "&eДуш:&7 водяной люк (trapdoor) над головой, ПКМ — освежает и смывает хмель.\n\n"
            + "&eЧоканье:&7 ПКМ по игроку с напитком в руке — бафф обоим. С тремя разными — достижение.\n\n"
            + "&eДымные кольца:&7 Shift+ПКМ с сигаретой, сигарой, косяком или кальяном.";
    public static final String DRUNK_ADDON = "\n\n&eПьяный чат:&7 с 25% речь начинает заплетаться — чем больше выпил, тем сильнее.";

    private static KhmelPlugin plugin;
    private static Extras instance;
    private static final List<NamespacedKey> recipes = new ArrayList<>();

    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<String, Long> showerCooldown = new HashMap<>();
    private final Map<UUID, Long> lastSteam = new HashMap<>();
    private final Map<UUID, Set<UUID>> clinked = new HashMap<>();

    private Extras() {
    }

    // ------------------------------------------------------------------ запуск

    public static synchronized void install(KhmelPlugin owner) {
        plugin = owner;
        if (instance != null) return;
        instance = new Extras();
        Bukkit.getPluginManager().registerEvents(instance, owner);
        HatDisplay.start(owner);
        Snacks.install(owner);
        StillManager.install(owner);
        BathExtras.install(owner);
        registerRecipes(owner);
        registerAchievements(owner);
    }

    public static synchronized void uninstall() {
        ShowerManager.stopAll();
        HatDisplay.stop();
        Snacks.uninstall();
        StillManager.uninstall();
        BathExtras.uninstall();
        Belochka.stopAll();
        if (instance != null) {
            HandlerList.unregisterAll(instance);
            instance = null;
        }
        for (NamespacedKey key : recipes) {
            Bukkit.removeRecipe(key);
        }
        recipes.clear();
        plugin = null;
    }

    private static void registerRecipes(KhmelPlugin owner) {
        NamespacedKey ladleKey = new NamespacedKey(owner, "ladle");
        ShapelessRecipe ladle = new ShapelessRecipe(ladleKey, ladle(false));
        ladle.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        ladle.addIngredient(Material.COPPER_INGOT);
        ladle.addIngredient(Material.STICK);
        put(ladle, ladleKey);

        NamespacedKey hatKey = new NamespacedKey(owner, "banya_hat");
        ShapedRecipe hat = new ShapedRecipe(hatKey, banyaHat());
        hat.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
        hat.shape("WWW", "WSW");
        hat.setIngredient('W', Material.WHITE_WOOL);
        hat.setIngredient('S', Material.STRING);
        put(hat, hatKey);
    }

    private static void put(org.bukkit.inventory.Recipe recipe, NamespacedKey key) {
        Bukkit.removeRecipe(key);
        Bukkit.addRecipe(recipe);
        recipes.add(key);
    }

    @SuppressWarnings("unchecked")
    private static void registerAchievements(KhmelPlugin owner) {
        try {
            Field field = StatsManager.class.getDeclaredField("ACHIEVEMENTS");
            field.setAccessible(true);
            Map<String, String[]> map = (Map<String, String[]>) field.get(null);
            map.put("toast", new String[]{"Душа компании", "чокнуться с тремя разными игроками"});
            map.put("smoke_ring", new String[]{"Кольцами", "выпустить дымовое кольцо"});
            map.put("sauna", new String[]{"Настоящий банщик", "попариться в бане"});
            map.put("contrast", new String[]{"Контраст", "облиться водой после пара"});
            map.put("shower", new String[]{"Чистюля", "принять душ под водяным люком"});
        } catch (Throwable t) {
            owner.getLogger().warning("Не удалось добавить достижения: " + t);
        }
    }

    // ------------------------------------------------------------------ предметы

    public static ItemStack ladle(boolean water) {
        String id = water ? "ladle_water" : "ladle";
        ItemStack stack = new ItemStack(Material.COPPER_INGOT);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.c(water ? "&bЧерпак с водой" : "&6Черпак"));
        meta.lore(water
                ? List.of(Text.c("&7ПКМ по печке — плеснуть воды"), Text.c("&7и поддать пару в бане"))
                : List.of(Text.c("&7ПКМ по котлу с водой — черпнуть"), Text.c("&7по чуть-чуть, не весь котёл")));
        meta.setItemModel(new NamespacedKey("khmel", water ? "ladle_water" : "ladle"));
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(KEY_ID, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack banyaHat() {
        ItemStack stack = new ItemStack(Material.LEATHER_HELMET);
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof LeatherArmorMeta leather) {
            leather.setColor(Color.fromRGB(0xF2EFE6));
        }
        meta.displayName(Text.c("&fВойлочная шапка для бани"));
        meta.lore(List.of(
                Text.c("&7Наденьте на голову — в пару"),
                Text.c("&7не мутит и не тошнит с перепою")));
        meta.setItemModel(new NamespacedKey("khmel", "banya_hat"));
        meta.setMaxStackSize(1);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(KEY_ID, PersistentDataType.STRING, "banya_hat");
        stack.setItemMeta(meta);
        HatModel.apply(stack);
        return stack;
    }

    public static ItemStack fromId(Items items, String token, int amount) {
        if (token == null) return null;
        ItemStack snack = Snacks.fromId(items, token, amount);
        if (snack != null) return snack;
        return switch (token) {
            case "ladle" -> ladle(false);
            case "ladle_water" -> ladle(true);
            case "banya_hat" -> banyaHat();
            default -> null;
        };
    }

    public static boolean hasBanyaHat(Player player) {
        ItemStack helmet = player.getInventory().getHelmet();
        if (helmet == null) return false;
        return "banya_hat".equals(helmet.getPersistentDataContainer().get(KEY_ID, PersistentDataType.STRING));
    }

    /** Подписывает готовые бутылки: кто варил, сорт и выдержка. */
    public static void stampBottles(List<ItemStack> out, Player player, Drink d) {
        if (out == null || player == null || d == null) return;
        for (ItemStack stack : out) {
            if (stack == null) continue;
            var pdc = stack.getPersistentDataContainer();
            String id = pdc.get(KEY_ID, PersistentDataType.STRING);
            if (id == null || !id.startsWith("drink_")) continue;
            if (!"final".equals(pdc.get(KEY_STAGE, PersistentDataType.STRING))) continue;
            if (pdc.has(KEY_BREWER, PersistentDataType.STRING)) continue;
            stack.editMeta(meta -> {
                var m = meta.getPersistentDataContainer();
                m.set(KEY_BREWER, PersistentDataType.STRING, player.getName());
                if (d.ageYears() > 0) m.set(KEY_AGE, PersistentDataType.INTEGER, d.ageYears());
                List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                lore.add(Text.c("&8Варка: &7" + player.getName()));
                lore.add(Text.c("&8Сорт: &7" + d.name()));
                if (d.ageYears() > 0) lore.add(Text.c("&8Выдержка: &7" + d.ageYears() + " г."));
                lore.add(Text.c("&8ПКМ по игроку с напитком — чокнуться"));
                meta.lore(lore);
            });
        }
    }

    // ------------------------------------------------------------------ хуки из существующих классов

    /** Вызывается из SaunaSteam.tick: паруем игроков рядом с печкой. */
    public static void steamTick(World world, Location base, double progress) {
        Extras self = instance;
        if (self == null || world == null) return;
        long now = System.currentTimeMillis();
        for (Player player : world.getPlayers()) {
            Location loc = player.getLocation();
            double dx = loc.getX() - base.getX();
            double dz = loc.getZ() - base.getZ();
            double dy = loc.getY() - base.getY();
            if (dx * dx + dz * dz > 81.0 || dy < -4.0 || dy > 5.0) continue;
            self.lastSteam.put(player.getUniqueId(), now);
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 0, true, false, true));
            player.removePotionEffect(PotionEffectType.MINING_FATIGUE);
            player.removePotionEffect(PotionEffectType.WEAKNESS);
            player.removePotionEffect(PotionEffectType.SLOWNESS);
            if (player.getGameMode() != GameMode.SPECTATOR) {
                if (hasBanyaHat(player)) {
                    BathNausea.calm(player);
                } else if (DrunkManager.percent(player) < 90) {
                    BathNausea.expose(player);
                }
            }
            BathExtras.steam(player);
            StatsManager.grant(player, "sauna");
        }
    }

    /** Вызывается из SmokingListener при Shift+ПКМ курительным предметом. */
    public static void blowSmokeRing(Player player, String id, ItemStack hand) {
        Extras self = instance;
        if (self == null || player == null || id == null) return;
        if (id.startsWith("hookah_") && id.equals("hookah_empty")) return;
        long now = System.currentTimeMillis();
        if (now < self.cooldowns.getOrDefault(cdKey(player, "ring"), 0L)) return;
        self.cooldowns.put(cdKey(player, "ring"), now + 1500L);

        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Vector right = dir.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1e-6) right = new Vector(1, 0, 0);
        right.normalize();
        Vector up = right.clone().crossProduct(dir).normalize();
        Location mouth = eye.clone().add(dir.clone().multiply(0.35)).add(0, -0.12, 0);
        World world = player.getWorld();
        world.playSound(player.getLocation(), "khmel:exhale", 0.6f, 1.25f);
        for (int step = 0; step <= 3; step++) {
            double dist = 1.0 + step * 0.28;
            double radius = 0.32 + step * 0.07;
            int count = step == 0 ? 24 : 18;
            for (int i = 0; i < count; i++) {
                double a = Math.PI * 2 * i / count;
                Location at = mouth.clone()
                        .add(dir.clone().multiply(dist))
                        .add(right.clone().multiply(Math.cos(a) * radius))
                        .add(up.clone().multiply(Math.sin(a) * radius));
                world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, at, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
        StatsManager.grant(player, "smoke_ring");
        Text.send(player, "&7Вы выдули дымовое кольцо.");
    }

    // ------------------------------------------------------------------ события

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        String id = hand.getPersistentDataContainer().get(KEY_ID, PersistentDataType.STRING);
        Action action = event.getAction();
        Block clicked = event.getClickedBlock();

        if (action == Action.RIGHT_CLICK_BLOCK && clicked != null && id != null) {
            if (id.equals("ladle") && clicked.getType() == Material.WATER_CAULDRON) {
                deny(event);
                takeWater(player, clicked);
                return;
            }
            if (id.equals("ladle_water")) {
                Block heat = findHeat(clicked);
                if (heat != null) {
                    deny(event);
                    pourLadle(player, heat);
                    return;
                }
            }
        }

        if (action == Action.RIGHT_CLICK_BLOCK && clicked != null && isShowerHead(clicked) && isUnder(player, clicked)) {
            deny(event);
            ShowerManager.toggle(player, clicked, this);
            return;
        }

        boolean pourTarget = clicked != null && (isHot(clicked) || clicked.getType() == Material.WATER_CAULDRON);
        if (player.isSneaking() && hand.getType() == Material.WATER_BUCKET && !pourTarget
                && (action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR)) {
            if (recentSteam(player, 15000L)) {
                deny(event);
                douse(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;
        Player player = event.getPlayer();
        if (player.getUniqueId().equals(target.getUniqueId())) return;
        ItemStack mine = player.getInventory().getItemInMainHand();
        ItemStack theirs = target.getInventory().getItemInMainHand();
        if (!isFinalDrink(mine) || !isFinalDrink(theirs)) return;
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        if (now < cooldowns.getOrDefault(cdKey(player, "toast"), 0L)) return;
        cooldowns.put(cdKey(player, "toast"), now + 1200L);
        cooldowns.put(cdKey(target, "toast"), now + 1200L);

        Location a = player.getEyeLocation();
        Location b = target.getEyeLocation();
        Location mid = a.clone().add(b).multiply(0.5);
        World world = player.getWorld();
        world.playSound(mid, Sound.BLOCK_GLASS_HIT, 1.0f, 1.45f);
        world.playSound(mid, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.6f);
        world.spawnParticle(Particle.HAPPY_VILLAGER, mid, 10, 0.25, 0.2, 0.25, 0.0);
        world.spawnParticle(Particle.CRIT, mid, 8, 0.2, 0.2, 0.2, 0.05);

        for (Player p : List.of(player, target)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 0, true, true, true));
            p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 0, true, true, true));
        }
        Text.send(player, "&6Чокнулись с &f" + target.getName() + "&6! &7За компанию веселее.");
        Text.send(target, "&6Чокнулись с &f" + player.getName() + "&6! &7За компанию веселее.");
        Set<UUID> mineSet = clinked.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>());
        if (mineSet.add(target.getUniqueId()) && mineSet.size() >= 3) StatsManager.grant(player, "toast");
        Set<UUID> theirSet = clinked.computeIfAbsent(target.getUniqueId(), k -> new HashSet<>());
        if (theirSet.add(player.getUniqueId()) && theirSet.size() >= 3) StatsManager.grant(target, "toast");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        int percent = DrunkManager.percent(player);
        if (percent < 25) return;
        String raw = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (raw.isBlank()) return;
        event.message(Component.text(distort(raw, percent)));
    }

    // ------------------------------------------------------------------ черпак, душ, обливание

    private void takeWater(Player player, Block block) {
        if (isBrewCauldron(block)) {
            Text.send(player, "&eВ котле варится напиток — черпать из него нельзя.");
            return;
        }
        if (!(block.getBlockData() instanceof Levelled levelled)) return;
        int level = levelled.getLevel();
        if (level <= 0) return;
        long now = System.currentTimeMillis();
        UUID uid = player.getUniqueId();
        if (now < cooldowns.getOrDefault(cdKey(player, "ladle"), 0L)) return;
        cooldowns.put(cdKey(player, "ladle"), now + 600L);
        if (level <= 1) {
            block.setBlockData(Material.CAULDRON.createBlockData());
        } else {
            levelled.setLevel(level - 1);
            block.setBlockData(levelled);
        }
        player.getInventory().setItemInMainHand(ladle(true));
        Location c = block.getLocation().add(0.5, 0.85, 0.5);
        block.getWorld().playSound(c, Sound.ITEM_BOTTLE_FILL, 0.9f, 0.8f);
        block.getWorld().spawnParticle(Particle.SPLASH, c, 10, 0.25, 0.15, 0.25, 0.02);
        Text.send(player, "&bЧерпнули воды. &7В котле осталось: &f" + (level - 1) + "&7/3.");
    }

    private void pourLadle(Player player, Block heat) {
        long now = System.currentTimeMillis();
        if (now < cooldowns.getOrDefault(cdKey(player, "ladle"), 0L)) return;
        cooldowns.put(cdKey(player, "ladle"), now + 700L);
        player.getInventory().setItemInMainHand(ladle(false));
        Location center = heat.getLocation().add(0.5, 0.9, 0.5);
        World world = heat.getWorld();
        world.playSound(center, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 0.7f);
        world.playSound(center, Sound.BLOCK_LAVA_EXTINGUISH, 0.6f, 1.3f);
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, center, 18, 0.35, 0.25, 0.35, 0.04);
        world.spawnParticle(Particle.CLOUD, center, 8, 0.3, 0.2, 0.3, 0.03);
        activateSteam(center);
        Text.send(player, "&7Плеснули воды на печку — пар пошёл!");
    }

    @SuppressWarnings("unchecked")
    private static void activateSteam(Location center) {
        try {
            Field instField = SaunaSteam.class.getDeclaredField("instance");
            instField.setAccessible(true);
            Object steam = instField.get(null);
            if (steam == null) return;
            Field activeField = SaunaSteam.class.getDeclaredField("active");
            activeField.setAccessible(true);
            Map<Location, Integer> active = (Map<Location, Integer>) activeField.get(steam);
            active.put(center.clone(), 0);
        } catch (Throwable ignored) {
        }
    }

    private void douse(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() != Material.WATER_BUCKET) return;
        long now = System.currentTimeMillis();
        if (now < cooldowns.getOrDefault(cdKey(player, "douse"), 0L)) return;
        cooldowns.put(cdKey(player, "douse"), now + 1500L);
        player.getInventory().setItemInMainHand(new ItemStack(Material.BUCKET));
        Location chest = player.getLocation().add(0, 1, 0);
        World world = player.getWorld();
        world.playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.9f, 1.0f);
        world.spawnParticle(Particle.SPLASH, chest, 25, 0.35, 0.5, 0.35, 0.05);
        world.spawnParticle(Particle.DRIPPING_WATER, chest, 20, 0.3, 0.5, 0.3, 0.0);
        player.setFireTicks(0);
        boolean hadSteam = recentSteam(player, 15000L);
        sober(player, hadSteam ? 25 : 10, hadSteam ? "Контрастное обливание" : "Обливание");
        player.removePotionEffect(PotionEffectType.NAUSEA);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        if (hadSteam) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 600, 0, true, true, true));
            StatsManager.grant(player, "contrast");
            Text.send(player, "&bКонтрастное обливание! &7Похмелье смыто, бодрость на 30 с.");
        } else {
            Text.send(player, "&bВы облились водой. &7Освежает.");
        }
    }

    private void shower(Player player, Block head) {
        World world = player.getWorld();
        Location c = head.getLocation().add(0.5, 0.0, 0.5);
        Location feet = player.getLocation();
        world.playSound(c, Sound.ENTITY_PLAYER_SPLASH, 0.9f, 1.1f);
        world.playSound(c, Sound.BLOCK_WATER_AMBIENT, 0.7f, 1.2f);
        for (int i = 0; i < 40; i++) {
            double t = i / 39.0;
            double y = c.getY() - t * Math.max(0.5, c.getY() - (feet.getY() + 0.1));
            world.spawnParticle(Particle.DRIPPING_WATER, c.getX(), y, c.getZ(), 1, 0.18, 0.05, 0.18, 0.0);
        }
        world.spawnParticle(Particle.SPLASH, feet.clone().add(0, 0.2, 0), 18, 0.35, 0.15, 0.35, 0.05);
        player.setFireTicks(0);
        boolean contrast = recentSteam(player, 15000L);
        player.removePotionEffect(PotionEffectType.NAUSEA);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        sober(player, 12, "Душ");
        if (contrast) {
            sober(player, 15, "Контрастный душ");
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 600, 0, true, true, true));
            StatsManager.grant(player, "contrast");
            Text.send(player, "&bДуш после пара — контраст! &7Скорость на 30 с, похмелье смыто.");
        } else {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 200, 0, true, true, true));
            Text.send(player, "&bДуш освежил: &7скорость на 10 с, хмель смывается.");
        }
        StatsManager.grant(player, "shower");
    }

    private static void sober(Player player, int amount, String cause) {
        try {
            Field instField = DrunkManager.class.getDeclaredField("instance");
            instField.setAccessible(true);
            Object manager = instField.get(null);
            if (manager == null) return;
            Method method = DrunkManager.class.getDeclaredMethod("sober", Player.class, int.class, String.class);
            method.setAccessible(true);
            method.invoke(manager, player, amount, cause);
        } catch (Throwable ignored) {
        }
    }

    private boolean recentSteam(Player player, long windowMs) {
        Long at = lastSteam.get(player.getUniqueId());
        return at != null && System.currentTimeMillis() - at <= windowMs;
    }

    private static boolean isFinalDrink(ItemStack stack) {
        if (stack == null) return false;
        var pdc = stack.getPersistentDataContainer();
        String id = pdc.get(KEY_ID, PersistentDataType.STRING);
        return id != null && id.startsWith("drink_") && "final".equals(pdc.get(KEY_STAGE, PersistentDataType.STRING));
    }

    private static boolean isBrewCauldron(Block block) {
        if (plugin == null) return false;
        for (CauldronState st : plugin.cauldrons().states()) {
            Location loc = st.loc;
            if (loc == null || loc.getWorld() == null) continue;
            if (loc.getWorld().equals(block.getWorld())
                    && loc.getBlockX() == block.getX() && loc.getBlockY() == block.getY() && loc.getBlockZ() == block.getZ()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isShowerHead(Block block) {
        return Tag.TRAPDOORS.isTagged(block.getType())
                && block.getBlockData() instanceof Waterlogged w && w.isWaterlogged();
    }

    private static boolean isUnder(Player player, Block block) {
        Location loc = player.getLocation();
        double dx = Math.abs(loc.getX() - (block.getX() + 0.5));
        double dz = Math.abs(loc.getZ() - (block.getZ() + 0.5));
        double dy = (block.getY() + 1.0) - loc.getY();
        return dx <= 1.3 && dz <= 1.3 && dy >= 1.5 && dy <= 3.3;
    }

    private static boolean isHot(Block block) {
        Material m = block.getType();
        if (m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE) {
            return !(block.getBlockData() instanceof Lightable lightable) || lightable.isLit();
        }
        return m == Material.FURNACE || m == Material.BLAST_FURNACE || m == Material.SMOKER
                || m == Material.MAGMA_BLOCK || m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE;
    }

    private static Block findHeat(Block clicked) {
        if (clicked.getType() == Material.WATER_CAULDRON) return null;
        if (isHot(clicked)) return clicked;
        Block best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    double d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 > 6 || d2 == 0) continue;
                    Block b = clicked.getRelative(dx, dy, dz);
                    if (isHot(b) && d2 < bestDist) {
                        bestDist = d2;
                        best = b;
                    }
                }
            }
        }
        return best;
    }

    private static void deny(PlayerInteractEvent event) {
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
    }

    private static String blockKey(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    private static String cdKey(Player player, String kind) {
        return kind + ":" + player.getUniqueId();
    }

    // ------------------------------------------------------------------ пьяный чат

    /** Искажает сообщение пропорционально опьянению (25–100%). */
    public static String distort(String raw, int percent) {
        if (raw == null || raw.isEmpty() || percent < 25) return raw;
        double power = Math.max(0.0, Math.min(1.0, (percent - 25) / 75.0));
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        String[] words = raw.split(" ", -1);
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (out.length() > 0) out.append(' ');
            out.append(distortWord(word, power, rnd));
        }
        String s = out.toString();
        if (power >= 0.35 && rnd.nextDouble() < 0.35 + power * 0.4) s += power > 0.65 ? " *ик*" : "…";
        return s;
    }

    private static String distortWord(String word, double power, ThreadLocalRandom rnd) {
        if (word.length() < 2 || word.startsWith("http") || word.startsWith("@")) return word;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            char ch = word.charAt(i);
            if (rnd.nextDouble() < 0.06 + power * 0.25) {
                sb.append(ch).append(ch);
            } else {
                sb.append(ch);
            }
            if (i + 1 < word.length() && rnd.nextDouble() < power * 0.14) {
                sb.append(word.charAt(i + 1)).append(ch);
                i++;
            }
        }
        if (power > 0.6 && rnd.nextDouble() < 0.25) sb.append("а-а");
        else if (power > 0.4 && rnd.nextDouble() < 0.2) sb.append("...");
        return sb.toString();
    }
}
