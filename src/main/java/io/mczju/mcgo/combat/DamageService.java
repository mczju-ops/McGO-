package io.mczju.mcgo.combat;

import org.bukkit.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 伤害结算：McGO 的护甲是"吸收"而不是原版护甲点，所以直接扣吸收再扣血，
 * 不调用 {@code damage()}（那会再吃一遍原版护甲/减伤）。
 */
public final class DamageService {

    private final Map<UUID, UUID> lastDamager = new ConcurrentHashMap<>();

    public double apply(LivingEntity victim, double damage, UUID attacker) {
        if (victim == null || victim.isDead() || damage <= 0) {
            return 0;
        }
        if (attacker != null && !attacker.equals(victim.getUniqueId())) {
            lastDamager.put(victim.getUniqueId(), attacker);
        }
        // 04 §4.4：伤害四舍五入到 0.1。
        damage = Math.round(damage * 10.0) / 10.0;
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

    public UUID lastDamager(LivingEntity victim) {
        return victim == null ? null : lastDamager.get(victim.getUniqueId());
    }

    public void clear(LivingEntity victim) {
        if (victim != null) {
            lastDamager.remove(victim.getUniqueId());
        }
    }
}
