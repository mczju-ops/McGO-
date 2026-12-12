package io.mczju.mcgo.economy;

/**
 * 局外 Go 币数值（纯函数，与 {@code docs/design/07} §2 同步）。
 *
 * <p>Go 币只买外观，不影响任何对局数值。
 */
public final class GoCoinRules {

    public static final long INITIAL = 5000;
    public static final long MAX = 999_999;
    public static final long MATCH_COMPLETE = 500;
    public static final long MATCH_WIN_BONUS = 500;
    public static final long FFA_PER_3_MINUTES = 100;
    /** 生化每完成一局固定奖励（不叠加胜利、不吃 0 击杀拦截）。 */
    public static final long BIO_MATCH_COMPLETE = 1000;
    public static final int ZERO_KILL_STREAK_LIMIT = 3;
    public static final long SETTLE_COOLDOWN_MILLIS = 60_000L;

    private GoCoinRules() {
    }

    public static long matchReward(boolean win) {
        return MATCH_COMPLETE + (win ? MATCH_WIN_BONUS : 0);
    }

    public static long ffaReward(long minutes) {
        return Math.max(0, minutes) * FFA_PER_3_MINUTES;
    }

    public static long cap(long balance) {
        return Math.max(0, Math.min(MAX, balance));
    }

    public static long add(long balance, long amount) {
        if (amount <= 0) {
            return cap(balance);
        }
        return cap(balance + amount);
    }

    public static boolean zeroKillBlocks(int zeroKillStreak) {
        return zeroKillStreak >= ZERO_KILL_STREAK_LIMIT;
    }
}
