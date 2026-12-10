package io.mczju.mcgo.game.supply;

/**
 * 补给箱的「锚点」换算（纯函数，方便单测）。
 *
 * <p>两条实机结论（2026-12-11）：
 * <ol>
 *   <li>{@code BlockDisplay} 的渲染锚点是方块的**最小角**（0,0,0），不是中心——
 *       实体放在点位坐标（方块中心）会让箱子偏半格，看起来像「一个角钉在中心」；</li>
 *   <li>拾取必须是**脚踩在那一格**，不能用 1.5 格半径（隔着一格也会被捡走）。</li>
 * </ol>
 */
public final class SupplyAnchor {

    /** 文字在箱子上方多高。 */
    public static final double TEXT_HEIGHT = 1.15;

    private SupplyAnchor() {
    }

    /** 绑定点（方块中心，x/z 是 .5）→ 该方块的最小角坐标。 */
    public static int[] cornerOf(double x, double y, double z) {
        return new int[]{(int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)};
    }

    /** 玩家脚所在方块是否就是补给箱那一格。 */
    public static boolean isStandingOn(double feetX, double feetY, double feetZ,
                                       int blockX, int blockY, int blockZ) {
        return (int) Math.floor(feetX) == blockX
                && (int) Math.floor(feetY) == blockY
                && (int) Math.floor(feetZ) == blockZ;
    }
}
