package io.mczju.mcgo.game;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

/**
 * 隐身状态的可见粒子：幽灵模式和暗影幽灵统一使用幽匿灵魂粒子。
 *
 * <p>只在玩家当前位置生成少量粒子，不做范围扫描，也不写入任何状态。
 * 2026-12-15：只有实际位移时才播放，静止时完全隐身；
 * 生成频率压到原来的约 1/4，蹲下移动时再减半。
 */
public final class InvisibilityParticles {

    /** 幽灵模式与暗影幽灵统一：普通移动间隔 20t。 */
    public static final int INTERVAL_TICKS = 20;
    /** 统一蹲下移动间隔 80t（更少）。 */
    public static final int SNEAK_INTERVAL_TICKS = 80;

    /** 位移阈值平方（0.1 格）：只转视角不算移动。 */
    private static final double MOVE_EPSILON_SQ = 0.01;

    private InvisibilityParticles() {
    }

    public static boolean moved(Location previous, Location current) {
        if (previous == null || current == null) {
            return false;
        }
        if (previous.getWorld() != current.getWorld()) {
            return true;
        }
        double dx = previous.getX() - current.getX();
        double dy = previous.getY() - current.getY();
        double dz = previous.getZ() - current.getZ();
        return dx * dx + dy * dy + dz * dz > MOVE_EPSILON_SQ;
    }

    public static void ghost(Player player) {
        spawn(player, Particle.SCULK_SOUL);
    }

    public static void shadow(Player player) {
        // 2026-12-15 用户要求：生化模式改用幽灵模式同款粒子。
        spawn(player, Particle.SCULK_SOUL);
    }

    /** 幽灵/暗影统一：普通 20t，蹲下 80t。 */
    public static int intervalTicks(boolean sneaking) {
        return sneaking ? SNEAK_INTERVAL_TICKS : INTERVAL_TICKS;
    }

    private static void spawn(Player player, Particle particle) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.getWorld().spawnParticle(particle, player.getLocation().add(0.0, 1.0, 0.0),
                3, 0.25, 0.35, 0.25, 0.0);
    }
}
