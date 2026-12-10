package io.mczju.mcgo.combat;

/**
 * 我们主动调用 {@code victim.damage(...)} 时，服务端会再派发一次
 * {@code EntityDamageByEntityEvent}——这会让「受伤时再结算一次」的监听器递归。
 *
 * <p>用法：任何在 {@code EntityDamageEvent} 里会**再次造成伤害/再进一次结算**的监听器，
 * 先判 {@link #isApplying()}，是就跳过。只做记录（lastDamager、脱战计时）的监听器不用管。
 *
 * <p>用深度计数而不是布尔，是因为原版伤害链里可能嵌套（例如反伤、爆炸连锁）。
 */
public final class CombatGuard {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private CombatGuard() {
    }

    /** 当前线程是否正在由本插件主动结算伤害。 */
    public static boolean isApplying() {
        return DEPTH.get() > 0;
    }

    static void enter() {
        DEPTH.set(DEPTH.get() + 1);
    }

    static void exit() {
        int depth = DEPTH.get() - 1;
        DEPTH.set(Math.max(0, depth));
    }
}
