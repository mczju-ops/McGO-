package io.mczju.mcgo.combat;

import org.bukkit.entity.LivingEntity;

/**
 * 伤害结算：McGO 的护甲是"吸收"而不是原版护甲点，所以直接扣吸收再扣血，
 * 不调用 {@code damage()}（那会再吃一遍原版护甲/减伤）。
 */
public final class DamageService {

    public double apply(LivingEntity victim, double damage) {
        if (victim == null || victim.isDead() || damage <= 0) {
            return 0;
        }
        double[] result = CombatMath.applyAbsorption(damage, victim.getAbsorptionAmount());
        double healthDamage = result[0];
        double absorptionLeft = result[1];
        victim.setAbsorptionAmount(absorptionLeft);
        if (healthDamage <= 0) {
            return damage;
        }
        victim.setNoDamageTicks(0);
        double health = victim.getHealth();
        victim.setHealth(Math.max(0.0, health - healthDamage));
        return damage;
    }
}
