package io.mczju.mcgo.game.ghost;

/** 幽灵显形判定（纯函数）：疾跑中、或受伤后 1 秒内。 */
public final class GhostReveal {

    private GhostReveal() {
    }

    public static boolean shouldReveal(boolean sprinting, long revealedUntilTick, long nowTick) {
        return sprinting || revealedUntilTick > nowTick;
    }
}
