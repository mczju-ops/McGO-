package io.mczju.mcgo.game.bio;

/**
 * 生化的伤害预估（纯函数）：判断「这一下会不会致死」时必须先把抗性算进去。
 *
 * <p>2026-12-11 实机 bug：`BioListener` 用 {@code event.getDamage()}（**减伤前**）判断致死，
 * 于是开着暴走（抗性 IV，-80%）的人类，被僵尸一刀 20（实际只吃 4）也被判成致命并感染。
 * 这里把「抗性减免后」的值算出来再比。
 */
public final class BioDamage {

    private BioDamage() {
    }

    /** 抗性每级 -20%，最高 V（amplifier 4）到 100%。 */
    public static double afterResistance(double rawDamage, int amplifier) {
        if (rawDamage <= 0) {
            return 0;
        }
        if (amplifier < 0) {
            return rawDamage;
        }
        double multiplier = Math.max(0.0, 1.0 - 0.2 * (amplifier + 1));
        return rawDamage * multiplier;
    }

    /** 这一下是否会致死（对人类：吸收先扣，再扣血）。 */
    public static boolean lethal(double rawDamage, double health, double absorption, int resistanceAmplifier) {
        double effective = afterResistance(rawDamage, resistanceAmplifier);
        return effective >= health + absorption;
    }
}
