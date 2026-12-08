package io.mczju.mcgo.map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** 只读地图定义：包点区域 + 传送点；不复制/卸载世界。 */
public final class MapService {

    public record Cuboid(double minX, double minY, double minZ,
                         double maxX, double maxY, double maxZ) {
        public boolean contains(Location location) {
            return location.getX() >= minX && location.getX() <= maxX
                    && location.getY() >= minY && location.getY() <= maxY
                    && location.getZ() >= minZ && location.getZ() <= maxZ;
        }
    }

    public record Definition(String id, String world, Map<String, Cuboid> sites) {
    }

    private final JavaPlugin plugin;
    private final Map<String, Definition> maps = new HashMap<>();

    public MapService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        maps.clear();
        File dir = new File(plugin.getDataFolder(), "maps");
        if (!dir.exists() && !dir.mkdirs()) {
            plugin.getLogger().warning("无法创建地图目录 " + dir);
            return;
        }
        File dust = new File(dir, "dust.yml");
        if (!dust.exists()) {
            try (var in = plugin.getResource("data/maps/dust.yml")) {
                if (in != null) {
                    java.nio.file.Files.copy(in, dust.toPath());
                }
            } catch (Exception e) {
                plugin.getLogger().warning("释放 dust.yml 失败：" + e);
            }
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".yml"));
        if (files == null) {
            return;
        }
        for (File file : files) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            String id = yaml.getString("id", file.getName().replace(".yml", ""));
            String world = yaml.getString("world", "lobby");
            Map<String, Cuboid> sites = new HashMap<>();
            ConfigurationSection section = yaml.getConfigurationSection("sites");
            if (section != null) {
                for (String name : section.getKeys(false)) {
                    ConfigurationSection site = section.getConfigurationSection(name);
                    if (site == null) {
                        continue;
                    }
                    Cuboid cuboid = cuboid(site);
                    if (cuboid != null) {
                        sites.put(name.toUpperCase(), cuboid);
                    }
                }
            }
            maps.put(id, new Definition(id, world, sites));
        }
        plugin.getLogger().info("已加载 " + maps.size() + " 张地图定义");
    }

    private Cuboid cuboid(ConfigurationSection site) {
        ConfigurationSection min = site.getConfigurationSection("min");
        ConfigurationSection max = site.getConfigurationSection("max");
        if (min == null || max == null) {
            return null;
        }
        return new Cuboid(min.getDouble("x"), min.getDouble("y"), min.getDouble("z"),
                max.getDouble("x"), max.getDouble("y"), max.getDouble("z"));
    }

    public Definition definition(String mapId) {
        return mapId == null ? null : maps.get(mapId);
    }

    /** 没有地图/没有包点时放行（测试图未配置的情况）。 */
    public boolean isInSite(String mapId, Location location) {
        Definition definition = definition(mapId);
        if (definition == null || definition.sites().isEmpty()) {
            return true;
        }
        World world = Bukkit.getWorld(definition.world());
        if (world == null || !world.equals(location.getWorld())) {
            return false;
        }
        for (Cuboid cuboid : definition.sites().values()) {
            if (cuboid.contains(location)) {
                return true;
            }
        }
        return false;
    }
}
