package io.mczju.mcgo.game.bio;

/**
 * 生化开局抽僵尸人数（纯函数）。
 *
 * <p>规则（docs/design/13 §3.3.1）：`max(1, ceil(人数 × 20%))`，且不超过 `人数 − 1`（至少留 1 名人类）。
 * 房间最低 2 人——1 人房会把唯一玩家变僵尸，等于没有人类。
 */
public final class ZombiePicker {

    private ZombiePicker() {
    }

    /**
     * @param players 本局玩家数
     * @param percent 百分比（20 = 20%）
     * @param min     至少几名僵尸
     * @return 僵尸数量；{@code players < 2} 时返回 0（不该开局）
     */
    public static int count(int players, int percent, int min) {
        if (players < 2) {
            return 0;
        }
        int byPercent = (int) Math.ceil(players * (percent / 100.0));
        int wanted = Math.max(Math.max(1, min), byPercent);
        return Math.min(wanted, players - 1);
    }
}
