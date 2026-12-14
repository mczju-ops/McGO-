package io.mczju.mcgo.config;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import io.mczju.mcgo.weapon.HitSlow;

/**
 * McGO 配置快照。
 *
 * <p>当前解析房间数量、大厅落点、调试开关与枪械命中判定半径；后续按
 * {@code docs/data/round-rules.yml} 扩展为模式/回合/经济等完整快照。
 * 加载时一次性解析完成，业务代码只读快照，避免在热路径反复读 YAML。
 */
public final class ConfigManager {

    private final JavaPlugin plugin;
    private volatile Snapshot snapshot = Snapshot.defaults();

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** 重新读取 config.yml；失败时保留旧快照并抛出，由调用方决定是否提示。 */
    public void load() {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        int roomCount = Math.max(0, Math.min(20, config.getInt("rooms.default-count", 0)));
        String world = config.getString("lobby.world", "lobby");
        double x = config.getDouble("lobby.spawn.x", 0);
        double y = config.getDouble("lobby.spawn.y", 65);
        double z = config.getDouble("lobby.spawn.z", 0);
        float yaw = (float) config.getDouble("lobby.spawn.yaw", 0);
        float pitch = (float) config.getDouble("lobby.spawn.pitch", 0);
        boolean debug = config.getBoolean("debug", false);
        // 命中判定半径：负数/超大/非数值都归一到安全区间，避免误配后整局打不中或"吸星大法"。
        double rawHitRaySize = config.getDouble("combat.hitbox.ray-size", 0.0);
        double hitRaySize = Double.isFinite(rawHitRaySize)
                ? Math.max(0.0, Math.min(1.0, rawHitRaySize))
                : 0.0;
        boolean hitSlowEnabled = config.getBoolean("combat.hit-slow.enabled", true);
        int hitSlowTicks = HitSlow.clampTicks(config.getInt(
                "combat.hit-slow.ticks", HitSlow.DEFAULT_TICKS));
        int hitSlowAmplifier = HitSlow.clampAmplifier(config.getInt(
                "combat.hit-slow.amplifier", HitSlow.DEFAULT_AMPLIFIER));

        this.snapshot = new Snapshot(roomCount, world, x, y, z, yaw, pitch, debug, hitRaySize,
                hitSlowEnabled, hitSlowTicks, hitSlowAmplifier);
    }

    public Snapshot snapshot() {
        return snapshot;
    }

    /** 枪械命中判定：射线包裹实体碰撞箱的半径（格）；0 = 严格贴合原版碰撞箱。 */
    public double hitRaySize() {
        return snapshot.hitRaySize();
    }

    public int defaultRoomCount() {
        return snapshot.defaultRoomCount();
    }

    /** 枪械命中减速是否启用。 */
    public boolean hitSlowEnabled() {
        return snapshot.hitSlowEnabled();
    }

    public int hitSlowTicks() {
        return snapshot.hitSlowTicks();
    }

    public int hitSlowAmplifier() {
        return snapshot.hitSlowAmplifier();
    }

    public boolean debug() {
        return snapshot.debug();
    }

    /** 大厅落点；世界未加载时返回 null，调用方必须 fail-safe 跳过传送。 */
    public Location lobbySpawn() {
        Snapshot current = snapshot;
        World lobbyWorld = Bukkit.getWorld(current.lobbyWorld());
        if (lobbyWorld == null) {
            return null;
        }
        return new Location(lobbyWorld, current.x(), current.y(), current.z(), current.yaw(), current.pitch());
    }

    public record Snapshot(
            int defaultRoomCount,
            String lobbyWorld,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            boolean debug,
            double hitRaySize,
            boolean hitSlowEnabled,
            int hitSlowTicks,
            int hitSlowAmplifier
    ) {
        public static Snapshot defaults() {
            return new Snapshot(0, "lobby", 0, 65, 0, 0, 0, false, 0.0,
                    true, HitSlow.DEFAULT_TICKS, HitSlow.DEFAULT_AMPLIFIER);
        }
    }
}
