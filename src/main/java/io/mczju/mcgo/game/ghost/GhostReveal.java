package io.mczju.mcgo.game.ghost;

/**
 * 幽灵显形判定（纯函数）。
 *
 * <p>只保留「受伤显形」：用户 2026-12-11 裁定**疾跑不显形**——脚步和移动粒子已经足够暴露位置，
 * 疾跑再生硬地取消隐身反而让操作手感变差。
 */
public final class GhostReveal {

    private GhostReveal() {
    }

    public static boolean shouldReveal(long revealedUntilTick, long nowTick) {
        return revealedUntilTick > nowTick;
    }
}
