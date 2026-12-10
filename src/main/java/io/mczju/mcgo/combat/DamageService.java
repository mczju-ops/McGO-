package io.mczju.mcgo.combat;

import org.bukkit.Bukkit;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 伤害结算：**走原版伤害管线**（护甲 → 抗性 → 保护 → 吸收 → 生命），不再自己扣血。
 *
 * <p>1.0 的写法是「先手扣吸收、再 {@code setHealth}」，好处是数值完全可控，坏处是所有原版减伤
 * 都不参与，导致「保护 V + 抗性 IV」这种坦度方案无法实现（docs/design/13 §2.12、ADR 0020）。
 *
 * <p>现在只做四件事：记最后一击来源 → 构造 {@code DamageSource} → 调 {@code damage()} → 取消击退。
 * 吸收不用管：原版会先吃吸收再扣血。
 */
public final class DamageService {

    private final Map<UUID, UUID> lastDamager = new ConcurrentHashMap<>();
    private final Map<UUID, DamageKind> lastKind = new ConcurrentHashMap<>();

    public double apply(LivingEntity victim, double damage, UUID attacker) {
        return apply(victim, damage, attacker, DamageKind.GUN);
    }

    /**
     * @param kind 决定 {@code DamageType}，从而决定吃不吃护甲/保护/抗性
     * @return 实际传入原版的伤害（已四舍五入到 0.1），0 表示没打出去
     */
    public double apply(LivingEntity victim, double damage, UUID attacker, DamageKind kind) {
        if (victim == null || victim.isDead() || damage <= 0) {
            return 0;
        }
        if (attacker != null && !attacker.equals(victim.getUniqueId())) {
            lastDamager.put(victim.getUniqueId(), attacker);
            lastKind.put(victim.getUniqueId(), kind);
        }
        // 04 §4.4：伤害四舍五入到 0.1。
        double amount = Math.round(damage * 10.0) / 10.0;
        DamageSource source = buildSource(attacker, kind);
        Vector before = victim.getVelocity();
        CombatGuard.enter();
        try {
            // 原版受伤后有 10t 无敌帧，连发不重置就只有第一发生效（1.0 的老坑，别丢）。
            victim.setNoDamageTicks(0);
            victim.damage(amount, source);
        } finally {
            CombatGuard.exit();
            // 取消原版击退：McGO 的枪没有击退（霰弹的击退是自己加的）。
            victim.setVelocity(before);
        }
        return amount;
    }

    private DamageSource buildSource(UUID attacker, DamageKind kind) {
        Entity entity = attacker == null ? null : Bukkit.getEntity(attacker);
        DamageType type = switch (kind) {
            case GUN, KNIFE -> DamageType.PLAYER_ATTACK;
            case EXPLOSION -> DamageType.PLAYER_EXPLOSION;
            // 真实伤害：绕过护甲/保护/抗性，用于生化手雷这类「处决」道具。
            case TRUE -> DamageType.GENERIC_KILL;
        };
        DamageSource.Builder builder = DamageSource.builder(type);
        if (entity != null) {
            builder.withDirectEntity(entity).withCausingEntity(entity);
        }
        return builder.build();
    }

    public UUID lastDamager(LivingEntity victim) {
        return victim == null ? null : lastDamager.get(victim.getUniqueId());
    }

    /**
     * 只记「最后一击来源」，不自己结算伤害。
     *
     * <p>用于近战：伤害由物品属性 + 原版结算，我们只需要知道「这一下是小刀」，
     * 生化才能判「被刀杀 = 永久死亡」。
     */
    public void note(LivingEntity victim, UUID attacker, DamageKind kind) {
        if (victim == null || attacker == null || attacker.equals(victim.getUniqueId())) {
            return;
        }
        lastDamager.put(victim.getUniqueId(), attacker);
        lastKind.put(victim.getUniqueId(), kind);
    }

    /** 最后一击的来源类型（生化判「被刀杀 = 永久死亡」用）。 */
    public DamageKind lastKind(LivingEntity victim) {
        return victim == null ? null : lastKind.get(victim.getUniqueId());
    }

    public void clear(LivingEntity victim) {
        if (victim == null) {
            return;
        }
        lastDamager.remove(victim.getUniqueId());
        lastKind.remove(victim.getUniqueId());
    }
}
