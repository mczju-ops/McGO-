package io.mczju.mcgo.economy;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 商店购买/装备/预览与外观渲染。
 *
 * <p>所有外观只改表现，不改伤害/射速/移速。预览只发给玩家本人。
 */
public final class ShopService {

    private final McGOPlugin plugin;
    private final ShopCatalog catalog;
    private final GoCoinService goCoins;
    private final Map<UUID, BukkitTask> previewTasks = new HashMap<>();

    public ShopService(McGOPlugin plugin, ShopCatalog catalog, GoCoinService goCoins) {
        this.plugin = plugin;
        this.catalog = catalog;
        this.goCoins = goCoins;
    }

    public ShopCatalog catalog() {
        return catalog;
    }

    public McGOPlayerData data(Player player) {
        return goCoins.data(player.getUniqueId());
    }

    public ShopCatalog.ShopItem equippedTrail(McGOPlayerData data) {
        if (data == null) {
            return catalog.defaultItem(ShopCatalog.Category.TRAIL);
        }
        ShopCatalog.ShopItem item = catalog.item(data.equippedTrail);
        return item != null && item.category() == ShopCatalog.Category.TRAIL
                ? item : catalog.defaultItem(ShopCatalog.Category.TRAIL);
    }

    public ShopCatalog.ShopItem equippedHit(McGOPlayerData data) {
        if (data == null) {
            return catalog.defaultItem(ShopCatalog.Category.HIT);
        }
        ShopCatalog.ShopItem item = catalog.item(data.equippedHitEffect);
        return item != null && item.category() == ShopCatalog.Category.HIT
                ? item : catalog.defaultItem(ShopCatalog.Category.HIT);
    }

    public ShopCatalog.ShopItem equippedKnife(McGOPlayerData data) {
        if (data == null) {
            return catalog.defaultItem(ShopCatalog.Category.KNIFE);
        }
        ShopCatalog.ShopItem item = catalog.item(data.equippedKnife);
        return item != null && item.category() == ShopCatalog.Category.KNIFE
                ? item : catalog.defaultItem(ShopCatalog.Category.KNIFE);
    }

    public boolean owns(McGOPlayerData data, ShopCatalog.ShopItem item) {
        if (data == null || item == null) {
            return false;
        }
        if (item.tier() == ShopCatalog.Tier.DEFAULT) {
            return true;
        }
        return switch (item.category()) {
            case TRAIL -> data.ownedTrails.contains(item.id());
            case HIT -> data.ownedHitEffects.contains(item.id());
            case KNIFE -> data.ownedKnives.contains(item.id());
        };
    }

    public boolean buy(Player player, ShopCatalog.ShopItem item) {
        McGOPlayerData data = data(player);
        if (data == null || item == null) {
            return false;
        }
        if (owns(data, item)) {
            equip(player, item);
            return true;
        }
        if (!goCoins.spend(player.getUniqueId(), item.price(), "购买 " + item.name())) {
            player.sendMessage(plugin.messages().text("shop.insufficient",
                    "missing", String.valueOf(item.price() - goCoins.balance(player.getUniqueId()))));
            return false;
        }
        switch (item.category()) {
            case TRAIL -> data.ownedTrails.add(item.id());
            case HIT -> data.ownedHitEffects.add(item.id());
            case KNIFE -> data.ownedKnives.add(item.id());
        }
        equip(player, item);
        goCoins.save(player.getUniqueId());
        return true;
    }

    public void equip(Player player, ShopCatalog.ShopItem item) {
        McGOPlayerData data = data(player);
        if (data == null || item == null) {
            return;
        }
        if (!owns(data, item)) {
            player.sendMessage(plugin.messages().text("shop.not-owned"));
            return;
        }
        switch (item.category()) {
            case TRAIL -> data.equippedTrail = item.id();
            case HIT -> data.equippedHitEffect = item.id();
            case KNIFE -> data.equippedKnife = item.id();
        }
        data.touch();
        goCoins.save(player.getUniqueId());
        player.sendMessage(plugin.messages().text("shop.equipped", "item", item.name()));
    }

    public void preview(Player player, ShopCatalog.ShopItem item) {
        if (item == null) {
            return;
        }
        cancelPreview(player.getUniqueId());
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticks = 60;

            @Override
            public void run() {
                if (ticks <= 0 || !player.isOnline()) {
                    cancelPreview(player.getUniqueId());
                    return;
                }
                ticks -= 5;
                Location center = player.getLocation().add(0, 1.0, 0);
                switch (item.category()) {
                    case TRAIL -> {
                        for (int i = 0; i < 18; i++) {
                            double angle = i * Math.PI * 2 / 18 + ticks * 0.12;
                            Location point = center.clone().add(Math.cos(angle) * 1.2, 0.1, Math.sin(angle) * 1.2);
                            spawnTrail(player, item, point, i);
                        }
                    }
                    case HIT -> {
                        for (int i = 0; i < 3; i++) {
                            spawnHit(player, item, center.clone().add(
                                    (Math.random() - 0.5) * 1.2,
                                    (Math.random() - 0.5) * 1.2,
                                    (Math.random() - 0.5) * 1.2));
                        }
                    }
                    case KNIFE -> player.spawnParticle(Particle.WITCH,
                            center, 8, 0.6, 0.8, 0.6, 0.5);
                }
            }
        }, 0L, 5L);
        previewTasks.put(player.getUniqueId(), task);
    }

    public void cancelPreview(UUID uuid) {
        BukkitTask task = previewTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public void spawnTrail(Player viewer, ShopCatalog.ShopItem item, Location point, int step) {
        if (item == null || viewer == null) {
            return;
        }
        boolean second = item.particle2() != null && step % 2 == 1;
        String raw = second ? item.particle2() : item.particle();
        String color = second ? item.color2() : item.color();
        Particle particle = particle(raw, Particle.CRIT);
        if (particle == Particle.DUST) {
            viewer.spawnParticle(particle, point, 1, 0, 0, 0, 0,
                    new Particle.DustOptions(color(color), 1.1f));
        } else {
            viewer.spawnParticle(particle, point, 1, 0, 0, 0, 0);
        }
        // 诅咒额外叠加附魔符文；金闪闪额外叠加末地烛白光。
        if ("trail_witch".equals(item.id())) {
            viewer.spawnParticle(Particle.ENCHANT, point, 1, 0.15, 0.15, 0.15, 0);
        } else if ("trail_wax".equals(item.id())) {
            viewer.spawnParticle(Particle.END_ROD, point, 1, 0.05, 0.05, 0.05, 0);
        }
    }

    public void spawnHit(Player viewer, ShopCatalog.ShopItem item, Location location) {
        if (item == null || viewer == null) {
            return;
        }
        // 命中迸发：范围更大、粒子更多，让命中反馈更明显。
        if ("BLOCK".equalsIgnoreCase(item.particle())) {
            Material material = material(item.material(), Material.IRON_BLOCK);
            viewer.spawnParticle(Particle.BLOCK, location, 26, 0.55, 0.55, 0.55, 0.08,
                    material.createBlockData());
        } else {
            viewer.spawnParticle(particle(item.particle(), Particle.BLOCK),
                    location, 26, 0.55, 0.55, 0.55, 0.08);
        }
        if (item.particle2() != null) {
            viewer.spawnParticle(particle(item.particle2(), Particle.FLAME),
                    location, 18, 0.5, 0.5, 0.5, 0.06);
        }
    }

    public Material knifeMaterial(ShopCatalog.ShopItem item) {
        if (item == null) {
            return Material.IRON_SWORD;
        }
        Material material = Material.matchMaterial(item.material());
        if (material == null && item.materialFallback() != null) {
            material = Material.matchMaterial(item.materialFallback());
        }
        return material == null ? Material.IRON_SWORD : material;
    }

    public String knifeName(ShopCatalog.ShopItem item) {
        if (item == null) {
            return "小刀";
        }
        return item.hiddenName() ? "？？？？" : item.name();
    }

    private Particle particle(String raw, Particle fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Particle.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private Color color(String raw) {
        if (raw == null || raw.isBlank()) {
            return Color.WHITE;
        }
        try {
            String value = raw.startsWith("#") ? raw.substring(1) : raw;
            return Color.fromRGB(Integer.parseInt(value, 16));
        } catch (RuntimeException e) {
            return Color.WHITE;
        }
    }

    private Material material(String raw, Material fallback) {
        if (raw == null) {
            return fallback;
        }
        Material material = Material.matchMaterial(raw);
        return material == null ? fallback : material;
    }

    public ItemStack shopIcon(ShopCatalog.ShopItem item) {
        if (item.category() == ShopCatalog.Category.KNIFE) {
            return new ItemStack(knifeMaterial(item));
        }
        if (item.category() == ShopCatalog.Category.HIT) {
            return new ItemStack(hitIcon(item));
        }
        return new ItemStack(trailIcon(item));
    }

    /** 烟花弹道统一用烟火之星；其他弹道按表现挑材质，避免整页同图标。 */
    private Material trailIcon(ShopCatalog.ShopItem item) {
        String id = item.id();
        if (id.startsWith("trail_firework")) {
            return Material.FIREWORK_STAR;
        }
        return switch (id) {
            case "trail_default" -> Material.ARROW;
            case "trail_crystal" -> Material.AMETHYST_SHARD;
            case "trail_yellow_purple", "trail_yellowgreen_white", "trail_red_yellow",
                    "trail_gray_white", "trail_pink_lightblue", "trail_red_green" ->
                    Material.GLOWSTONE_DUST;
            case "trail_yellow_black" -> Material.GOLD_NUGGET;
            case "trail_wax" -> Material.HONEYCOMB;
            case "trail_witch" -> Material.SPIDER_EYE;
            case "trail_ash" -> Material.GUNPOWDER;
            case "trail_soul" -> Material.SOUL_LANTERN;
            default -> Material.BLAZE_POWDER;
        };
    }

    /** 命中特效也逐项换图标，避免全部用 IRON_BLOCK。 */
    private Material hitIcon(ShopCatalog.ShopItem item) {
        return switch (item.id()) {
            case "hit_default" -> Material.TARGET;
            case "hit_egg" -> Material.EGG;
            case "hit_crystal" -> Material.AMETHYST_SHARD;
            case "hit_dirt" -> Material.DIRT;
            case "hit_sea_lantern" -> Material.SEA_LANTERN;
            case "hit_gold" -> Material.GOLD_INGOT;
            case "hit_soul" -> Material.SOUL_LANTERN;
            case "hit_flame" -> Material.BLAZE_POWDER;
            case "hit_cherry" -> Material.PINK_PETALS;
            case "hit_water" -> Material.LILY_PAD;
            default -> material(item.material(), Material.IRON_BLOCK);
        };
    }
}
