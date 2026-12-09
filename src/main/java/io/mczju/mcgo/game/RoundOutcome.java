package io.mczju.mcgo.game;

/**
 * 爆破回合结果纯函数（02 §5.2 / 10 §G12）。
 *
 * <p>优先级：炸弹爆炸 &gt; 拆包成功 &gt; 防守方全灭 &gt; 进攻方全灭（未下包）&gt; 时间到（未下包）。
 * 已下包后进攻方全灭不判负——必须等拆包或爆炸。
 */
public final class RoundOutcome {

    public enum Outcome {
        NONE,
        ATTACKERS_WIN,
        DEFENDERS_WIN
    }

    private RoundOutcome() {
    }

    public static Outcome decide(boolean bombExploded, boolean bombDefused,
                                 int attackersAlive, int defendersAlive,
                                 boolean timeExpired, boolean bombPlanted) {
        if (bombExploded) {
            return Outcome.ATTACKERS_WIN;
        }
        if (bombDefused) {
            return Outcome.DEFENDERS_WIN;
        }
        if (defendersAlive <= 0) {
            return Outcome.ATTACKERS_WIN;
        }
        if (attackersAlive <= 0 && !bombPlanted) {
            return Outcome.DEFENDERS_WIN;
        }
        if (timeExpired && !bombPlanted) {
            return Outcome.DEFENDERS_WIN;
        }
        return Outcome.NONE;
    }
}
