package io.mczju.mcgo.game.bio;

/**
 * 生化回合积分纯函数（docs/design/14 §6.2）。
 *
 * <p>用户 2026-12-13 裁定：僵尸胜利时，**永久出局的僵尸也拿回合分**。
 */
public final class BioPointsRules {

    private BioPointsRules() {
    }

    /**
     * @param humanWin       本回合人类是否获胜
     * @param zombie         该玩家当前是否僵尸
     * @param eliminated     是否永久出局（僵尸胜利时不影响得分）
     * @param enteredThisRound 本回合是否进过图（中途加入只观战不计分）
     */
    public static boolean getsRoundPoint(boolean humanWin, boolean zombie,
                                         boolean eliminated, boolean enteredThisRound) {
        if (!enteredThisRound) {
            return false;
        }
        // eliminated 只影响「人类胜」一侧：僵尸胜时出局僵尸仍 +1；人类胜时出局者本来也不是人类。
        return humanWin ? !zombie : zombie;
    }
}
