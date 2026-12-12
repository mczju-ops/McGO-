package io.mczju.mcgo.economy;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 读取 {@code data/shop.yml}；商品/价格/档位唯一来源。 */
public final class ShopCatalog {

    public enum Category {
        TRAIL, HIT, KNIFE, ZOMBIE
    }

    public enum Tier {
        DEFAULT, RARE, EPIC, LEGENDARY
    }

    public record ShopItem(
            String id,
            Category category,
            String name,
            Tier tier,
            long price,
            String particle,
            String particle2,
            String color,
            String color2,
            String material,
            String materialFallback,
            boolean hiddenName,
            String description
    ) {
    }

    private final JavaPlugin plugin;
    private final Map<String, ShopItem> items = new LinkedHashMap<>();

    public ShopCatalog(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = copyIfMissing();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("items");
        if (root == null) {
            throw new IllegalStateException("shop.yml 缺少 items");
        }
        Map<String, ShopItem> loaded = new LinkedHashMap<>();
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) {
                continue;
            }
            Category category = parseCategory(section.getString("category", "TRAIL"));
            Tier tier = parseTier(section.getString("tier", "EPIC"));
            String name = section.getString("name", id);
            long price = section.getLong("price", 0);
            String particle = section.getString("particle", "CRIT");
            String particle2 = section.getString("particle2");
            String material = section.getString("material");
            if ((category == Category.TRAIL || category == Category.HIT) && particle == null) {
                throw new IllegalStateException("商品 " + id + " 缺少 particle");
            }
            // ZOMBIE 的行为/图标在 ZombieSkill 枚举里，不需要 particle/material。
            if (category == Category.KNIFE && material == null) {
                throw new IllegalStateException("商品 " + id + " 缺少 material");
            }
            loaded.put(id, new ShopItem(id, category, name, tier, price,
                    particle, particle2,
                    section.getString("color"), section.getString("color2"),
                    material, section.getString("material-fallback"),
                    section.getBoolean("hidden-name", false),
                    section.getString("description", "")));
        }
        if (loaded.isEmpty()) {
            throw new IllegalStateException("shop.yml 没有解析出任何商品");
        }
        items.clear();
        items.putAll(loaded);
    }

    private File copyIfMissing() {
        File file = new File(plugin.getDataFolder(), "data/shop.yml");
        int bundled = bundledVersion();
        int existing = file.exists()
                ? YamlConfiguration.loadConfiguration(file).getInt("meta.data-version", 0) : 0;
        if (!file.exists()) {
            plugin.saveResource("data/shop.yml", false);
        } else if (bundled > existing) {
            try {
                Files.copy(file.toPath(), file.toPath().resolveSibling(
                        file.getName() + ".bak-" + System.currentTimeMillis()));
            } catch (IOException e) {
                plugin.getLogger().warning("备份 shop.yml 失败：" + e);
            }
            plugin.saveResource("data/shop.yml", true);
        }
        if (!file.exists()) {
            throw new IllegalStateException("缺少资源 data/shop.yml");
        }
        return file;
    }

    private int bundledVersion() {
        try (InputStream in = plugin.getResource("data/shop.yml")) {
            if (in == null) {
                return 0;
            }
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getInt("meta.data-version", 0);
        } catch (IOException e) {
            return 0;
        }
    }

    private Category parseCategory(String raw) {
        if (raw == null) {
            return Category.TRAIL;
        }
        try {
            return Category.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Category.TRAIL;
        }
    }

    private Tier parseTier(String raw) {
        if (raw == null) {
            return Tier.EPIC;
        }
        try {
            return Tier.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Tier.EPIC;
        }
    }

    public ShopItem item(String id) {
        return id == null ? null : items.get(id);
    }

    public Collection<ShopItem> items() {
        return items.values();
    }

    public List<ShopItem> items(Category category) {
        List<ShopItem> result = new ArrayList<>();
        for (ShopItem item : items.values()) {
            if (item.category() == category) {
                result.add(item);
            }
        }
        return result;
    }

    public ShopItem defaultItem(Category category) {
        for (ShopItem item : items.values()) {
            if (item.category() == category && item.tier() == Tier.DEFAULT) {
                return item;
            }
        }
        return items.values().stream().filter(i -> i.category() == category).findFirst().orElse(null);
    }

    public int size() {
        return items.size();
    }
}
