package io.mczju.mcgo.weapon;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 读取 jar 内 {@code data/weapons.yml} + {@code data/falloff.yml}，解析成不可变快照。
 *
 * <p>缺文件/缺字段直接抛异常，让启动阶段就炸出来，避免运行到一半才发现数值缺失。
 */
public final class WeaponCatalog {

    private final Map<String, WeaponSpec> weapons = new LinkedHashMap<>();
    private final Map<String, FalloffProfile> falloffs = new LinkedHashMap<>();
    private double maxRange = 128.0;
    private double knifeDamage = 10.0;
    private String defaultPistol = "block19";

    public WeaponCatalog(JavaPlugin plugin) {
        reload(plugin);
    }

    public void reload(JavaPlugin plugin) {
        File weaponsFile = copyIfMissing(plugin, "data/weapons.yml");
        File falloffFile = copyIfMissing(plugin, "data/falloff.yml");
        YamlConfiguration weaponsYaml = YamlConfiguration.loadConfiguration(weaponsFile);
        YamlConfiguration falloffYaml = YamlConfiguration.loadConfiguration(falloffFile);

        double loadedMax = weaponsYaml.getDouble("meta.max-range",
                falloffYaml.getDouble("meta.max-range", 128.0));
        this.maxRange = loadedMax;
        this.knifeDamage = weaponsYaml.getDouble("meta.knife-damage", 10.0);
        this.defaultPistol = weaponsYaml.getString("meta.default-pistol", "block19");

        ConfigurationSection presets = falloffYaml.getConfigurationSection("presets");
        if (presets == null) {
            throw new IllegalStateException("falloff.yml 缺少 presets");
        }
        Map<String, FalloffProfile> loadedFalloffs = new LinkedHashMap<>();
        for (String key : presets.getKeys(false)) {
            loadedFalloffs.put(key.toLowerCase(Locale.ROOT), FalloffProfile.of(presets.getList(key)));
        }

        ConfigurationSection section = weaponsYaml.getConfigurationSection("weapons");
        if (section == null) {
            throw new IllegalStateException("weapons.yml 缺少 weapons");
        }
        Map<String, WeaponSpec> loadedWeapons = new LinkedHashMap<>();
        for (String id : section.getKeys(false)) {
            ConfigurationSection w = section.getConfigurationSection(id);
            if (w == null) {
                continue;
            }
            requireFields(id, w);
            WeaponSpec spec = new WeaponSpec(
                    id,
                    w.getString("name", id),
                    w.getString("category", "PISTOL"),
                    w.getInt("price", 0),
                    w.getDouble("damage"),
                    w.getDouble("headshot", 1.0),
                    w.getInt("magazine", 1),
                    w.getInt("reload", 0),
                    w.getString("reload-mode", "MAGAZINE"),
                    w.getDouble("move-speed", 1.0),
                    w.getInt("switch-ticks", 0),
                    w.getInt("fire-interval", 10),
                    w.getString("fire-mode", "SEMI"),
                    w.getBoolean("suppressed", false),
                    w.getString("range-preset", "MID"),
                    w.getString("hit-shape", "RAY"),
                    w.getDouble("cone-angle-degrees", 60.0),
                    w.getDouble("cone-range", 8.0),
                    w.getString("scope", "NONE"),
                    w.getInt("burst-count", 0),
                    w.getInt("burst-cooldown", 0),
                    w.getString("description", "")
            );
            if (spec.damage() <= 0) {
                throw new IllegalStateException("武器 " + id + " 的 damage 必须 > 0");
            }
            if (spec.isShotgun() && (spec.coneAngle() <= 0 || spec.coneRange() <= 0)) {
                throw new IllegalStateException("霰弹 " + id + " 的 cone-angle-degrees/cone-range 必须 > 0");
            }
            if (spec.isBurst() && spec.burstCount() <= 0) {
                throw new IllegalStateException("连发武器 " + id + " 缺少 burst-count");
            }
            if (!loadedFalloffs.containsKey(spec.rangePreset().toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException("武器 " + id + " 引用了不存在的 falloff: " + spec.rangePreset());
            }
            loadedWeapons.put(id, spec);
        }
        if (loadedWeapons.isEmpty()) {
            throw new IllegalStateException("weapons.yml 没有解析出任何武器");
        }

        this.weapons.clear();
        this.weapons.putAll(loadedWeapons);
        this.falloffs.clear();
        this.falloffs.putAll(loadedFalloffs);
    }

    /** AGENTS §5 / 05 §2：必填字段缺失时启动期直接报错，不静默用默认值。 */
    private void requireFields(String id, ConfigurationSection section) {
        for (String key : java.util.List.of("name", "category", "price", "damage", "headshot",
                "magazine", "reload", "reload-mode", "move-speed", "switch-ticks", "fire-interval",
                "fire-mode", "suppressed", "range-preset", "hit-shape", "scope")) {
            if (!section.contains(key)) {
                throw new IllegalStateException("武器 " + id + " 缺少必填字段: " + key);
            }
        }
    }

    private File copyIfMissing(JavaPlugin plugin, String resourcePath) {
        File file = new File(plugin.getDataFolder(), resourcePath);
        int bundledVersion = bundledVersion(plugin, resourcePath);
        int existingVersion = file.exists()
                ? YamlConfiguration.loadConfiguration(file).getInt("meta.data-version", 0)
                : 0;

        if (!file.exists()) {
            plugin.saveResource(resourcePath, false);
            plugin.getLogger().info("已释放数据文件 " + resourcePath + "（v" + bundledVersion + "）");
        } else if (bundledVersion > existingVersion) {
            try {
                Files.copy(file.toPath(), file.toPath().resolveSibling(
                        file.getName() + ".bak-" + System.currentTimeMillis()));
            } catch (IOException e) {
                plugin.getLogger().warning("备份 " + resourcePath + " 失败：" + e);
            }
            plugin.saveResource(resourcePath, true);
            plugin.getLogger().info("数据文件已更新 " + resourcePath
                    + "（v" + existingVersion + " -> v" + bundledVersion + "）");
        } else if (bundledVersion < existingVersion) {
            plugin.getLogger().warning("本地数据文件 " + resourcePath + " 版本 v" + existingVersion
                    + " 高于 jar 内 v" + bundledVersion + "，保留本地文件");
        }

        if (!file.exists()) {
            throw new IllegalStateException("缺少资源 " + resourcePath);
        }
        return file;
    }

    private int bundledVersion(JavaPlugin plugin, String resourcePath) {
        try (InputStream in = plugin.getResource(resourcePath)) {
            if (in == null) {
                return 0;
            }
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(in, StandardCharsets.UTF_8)).getInt("meta.data-version", 0);
        } catch (IOException e) {
            return 0;
        }
    }

    public WeaponSpec weapon(String id) {
        return weapons.get(id);
    }

    public Collection<WeaponSpec> weapons() {
        return weapons.values();
    }

    /** 按价格从低到高排列某分类，用于购买/图鉴从左到右。 */
    public List<WeaponSpec> weaponsByPrice(String category) {
        return weapons.values().stream()
                .filter(spec -> category == null || spec.category().equalsIgnoreCase(category))
                .sorted(Comparator.comparingInt(WeaponSpec::price))
                .toList();
    }

    public FalloffProfile falloff(String preset) {
        if (preset == null) {
            return null;
        }
        return falloffs.get(preset.toLowerCase(Locale.ROOT));
    }

    public double maxRange() {
        return maxRange;
    }

    public double knifeDamage() {
        return knifeDamage;
    }

    public String defaultPistol() {
        return defaultPistol;
    }

    public int size() {
        return weapons.size();
    }
}
