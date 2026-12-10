package io.mczju.mcgo.weapon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 小刀面板：+19 攻=20 点、-2.4 攻速=1.6（材质自带属性会被整组替换，见 KnifeStats 注释）。 */
class KnifeStatsTest {

    @Test
    void 小刀平砍二十点跳劈三十点() {
        assertEquals(19.0, KnifeStats.ATTACK_DAMAGE_MODIFIER, 0.0001);
        assertEquals(20.0, KnifeStats.damage(), 0.0001);
        assertEquals(30.0, KnifeStats.critDamage(), 0.0001);
    }

    @Test
    void 攻速修饰符把四点零拉到一点六() {
        assertEquals(-2.4, KnifeStats.ATTACK_SPEED_MODIFIER, 0.0001);
        assertEquals(1.6, KnifeStats.PLAYER_BASE_ATTACK_SPEED + KnifeStats.ATTACK_SPEED_MODIFIER, 0.0001);
        assertEquals(0.625, KnifeStats.fullChargeSeconds(), 0.0001);
    }
}
