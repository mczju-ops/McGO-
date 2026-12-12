package io.mczju.mcgo.map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 每个 MGC 房间自己的场地绑定：等待/观战/回程点、红/蓝/FFA 出生点、包点立方体。
 * 存于 plugins/McGO/room-bindings/<room>.yml，不写地图文件。
 */
public final class RoomBindingService {

    public record Cuboid(double minX, double minY, double minZ,
                         double maxX, double maxY, double maxZ) {
        public boolean contains(Location loc) {
            return loc.getX() >= minX && loc.getX() <= maxX
                    && loc.getY() >= minY && loc.getY() <= maxY
                    && loc.getZ() >= minZ && loc.getZ() <= maxZ;
        }
    }

    public static final class Binding {
        public String mapId = "dust";
        /** 仅用于 /mcgo 菜单显示，不改变 MGC 内部房间名。 */
        public String displayName = "";
        /** true = 不在 /mcgo 房间列表显示，只能靠 /mcgo join 或 /mgc joinroom 加入。 */
        public boolean hidden = false;
        public Location waiting;
        public Location spectator;
        public Location returnPoint;
        public final Map<String, List<Location>> spawns = new HashMap<>();
        public final Map<String, Cuboid> sites = new HashMap<>();

        public List<Location> spawns(String type) {
            return spawns.computeIfAbsent(type.toLowerCase(Locale.ROOT), k -> new ArrayList<>());
        }
    }

    private final JavaPlugin plugin;
    private final File dir;
    private final Map<String, Binding> bindings = new HashMap<>();

    /** 已加载绑定的房间名（补给兜底清理等需要遍历自己管辖的房间）。 */
    public java.util.Set<String> rooms() {
        return java.util.Set.copyOf(bindings.keySet());
    }

    private final Map<UUID, Location[]> selections = new HashMap<>();

    public RoomBindingService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "room-bindings");
    }

    public void reload() {
        bindings.clear();
        if (!dir.exists() && !dir.mkdirs()) {
            plugin.getLogger().warning("无法创建房间绑定目录 " + dir);
            return;
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".yml"));
        if (files == null) {
            return;
        }
        for (File file : files) {
            String room = file.getName().substring(0, file.getName().length() - 4);
            Binding binding = load(room, file);
            if (binding != null) {
                bindings.put(room, binding);
            }
        }
        plugin.getLogger().info("已加载 " + bindings.size() + " 个房间绑定");
    }

    private Binding load(String room, File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        Binding binding = new Binding();
        binding.mapId = yaml.getString("map-id", "dust");
        binding.displayName = yaml.getString("display-name", "");
        binding.hidden = yaml.getBoolean("hidden", false);
        String worldName = yaml.getString("world", "lobby");
        World world = Bukkit.getWorld(worldName);
        binding.waiting = location(yaml.getConfigurationSection("waiting-spawn"), world);
        binding.spectator = location(yaml.getConfigurationSection("spectator-spawn"), world);
        binding.returnPoint = location(yaml.getConfigurationSection("return-spawn"), world);
        ConfigurationSection spawns = yaml.getConfigurationSection("spawns");
        if (spawns != null) {
            for (String type : spawns.getKeys(false)) {
                for (String raw : spawns.getStringList(type)) {
                    Location loc = parse(raw, world);
                    if (loc != null) {
                        binding.spawns(type).add(loc);
                    }
                }
            }
        }
        ConfigurationSection sites = yaml.getConfigurationSection("sites");
        if (sites != null) {
            for (String name : sites.getKeys(false)) {
                String raw = sites.getString(name);
                if (raw != null) {
                    Cuboid cuboid = parseCuboid(raw);
                    if (cuboid != null) {
                        binding.sites.put(name.toUpperCase(Locale.ROOT), cuboid);
                    }
                }
            }
        }
        return binding;
    }

    public void save(String room) {
        Binding binding = bindings.get(room);
        if (binding == null) {
            return;
        }
        if (!dir.exists() && !dir.mkdirs()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("room", room);
        yaml.set("map-id", binding.mapId);
        if (binding.displayName != null && !binding.displayName.isBlank()) {
            yaml.set("display-name", binding.displayName);
        }
        if (binding.hidden) {
            yaml.set("hidden", true);
        }
        String world = worldName(binding);
        yaml.set("world", world);
        writeLocation(yaml, "waiting-spawn", binding.waiting);
        writeLocation(yaml, "spectator-spawn", binding.spectator);
        writeLocation(yaml, "return-spawn", binding.returnPoint);
        for (Map.Entry<String, List<Location>> entry : binding.spawns.entrySet()) {
            List<String> values = new ArrayList<>();
            for (Location loc : entry.getValue()) {
                values.add(format(loc));
            }
            yaml.set("spawns." + entry.getKey(), values);
        }
        for (Map.Entry<String, Cuboid> entry : binding.sites.entrySet()) {
            Cuboid c = entry.getValue();
            yaml.set("sites." + entry.getKey(), c.minX() + "," + c.minY() + "," + c.minZ()
                    + "," + c.maxX() + "," + c.maxY() + "," + c.maxZ());
        }
        try {
            yaml.save(new File(dir, room + ".yml"));
        } catch (Exception e) {
            plugin.getLogger().warning("保存房间绑定失败 " + room + "：" + e);
        }
    }

    private String worldName(Binding binding) {
        if (binding.waiting != null && binding.waiting.getWorld() != null) {
            return binding.waiting.getWorld().getName();
        }
        if (binding.spectator != null && binding.spectator.getWorld() != null) {
            return binding.spectator.getWorld().getName();
        }
        if (binding.returnPoint != null && binding.returnPoint.getWorld() != null) {
            return binding.returnPoint.getWorld().getName();
        }
        for (List<Location> list : binding.spawns.values()) {
            for (Location loc : list) {
                if (loc.getWorld() != null) {
                    return loc.getWorld().getName();
                }
            }
        }
        return "lobby";
    }

    public Binding get(String room) {
        return bindings.get(room);
    }

    public Binding getOrCreate(String room) {
        return bindings.computeIfAbsent(room, k -> new Binding());
    }

    /** 菜单显示名；未配置时回退内部房间名。 */
    public String displayName(String room) {
        Binding binding = bindings.get(room);
        return binding == null || binding.displayName == null || binding.displayName.isBlank()
                ? room : binding.displayName;
    }

    public boolean hidden(String room) {
        Binding binding = bindings.get(room);
        return binding != null && binding.hidden;
    }

    public void setDisplayName(String room, String displayName) {
        Binding binding = getOrCreate(room);
        binding.displayName = displayName == null ? "" : displayName.trim();
        save(room);
    }

    public void setHidden(String room, boolean hidden) {
        Binding binding = getOrCreate(room);
        binding.hidden = hidden;
        save(room);
    }

    public void clear(String room) {
        bindings.remove(room);
        File file = new File(dir, room + ".yml");
        if (file.exists()) {
            file.delete();
        }
    }

    public void setSelection(Player player, int index, Location location) {
        Location[] selection = selections.computeIfAbsent(player.getUniqueId(), k -> new Location[2]);
        selection[index] = location;
    }

    public Location[] selection(Player player) {
        return selections.get(player.getUniqueId());
    }

    public boolean siteContains(String room, Location location) {
        Binding binding = bindings.get(room);
        if (binding == null || binding.sites.isEmpty()) {
            return true;
        }
        for (Cuboid cuboid : binding.sites.values()) {
            if (cuboid.contains(location)) {
                return true;
            }
        }
        return false;
    }

    public Location waiting(String room) {
        Binding binding = bindings.get(room);
        return binding == null ? null : binding.waiting;
    }

    public Location randomSpawn(String room, String type, Random random) {
        Binding binding = bindings.get(room);
        if (binding == null) {
            return null;
        }
        List<Location> list = binding.spawns(type);
        if (list.isEmpty()) {
            return null;
        }
        return list.get(random.nextInt(list.size()));
    }

    private void writeLocation(YamlConfiguration yaml, String path, Location location) {
        if (location == null) {
            return;
        }
        yaml.set(path + ".x", location.getX());
        yaml.set(path + ".y", location.getY());
        yaml.set(path + ".z", location.getZ());
        yaml.set(path + ".yaw", location.getYaw());
        yaml.set(path + ".pitch", location.getPitch());
    }

    private Location location(ConfigurationSection section, World world) {
        if (section == null || world == null) {
            return null;
        }
        return new Location(world, section.getDouble("x"), section.getDouble("y"),
                section.getDouble("z"), (float) section.getDouble("yaw"),
                (float) section.getDouble("pitch"));
    }

    private String format(Location loc) {
        return loc.getX() + "," + loc.getY() + "," + loc.getZ()
                + "," + loc.getYaw() + "," + loc.getPitch();
    }

    private Location parse(String raw, World world) {
        if (raw == null || world == null) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 3) {
            return null;
        }
        try {
            return new Location(world, Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    parts.length > 3 ? Float.parseFloat(parts[3]) : 0f,
                    parts.length > 4 ? Float.parseFloat(parts[4]) : 0f);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Cuboid parseCuboid(String raw) {
        String[] parts = raw.split(",");
        if (parts.length != 6) {
            return null;
        }
        try {
            return new Cuboid(Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]), Double.parseDouble(parts[3]),
                    Double.parseDouble(parts[4]), Double.parseDouble(parts[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
