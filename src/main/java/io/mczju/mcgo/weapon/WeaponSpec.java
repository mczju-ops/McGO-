package io.mczju.mcgo.weapon;

/**
 * 一把枪的不可变数值。
 *
 * <p>所有字段来自 {@code data/weapons.yml}；代码里禁止写武器专属数值。
 * 伤害是"每发总伤害"；霰弹枪也是总伤害，不是单颗弹丸。
 */
public record WeaponSpec(
        String id,
        String name,
        String category,
        int price,
        double damage,
        double headshotMultiplier,
        int magazine,
        int reloadTicks,
        String reloadMode,
        double moveSpeed,
        int switchTicks,
        int fireInterval,
        String fireMode,
        boolean suppressed,
        String rangePreset,
        String hitShape,
        double coneAngle,
        double coneRange,
        String scope,
        int burstCount,
        int burstCooldown,
        String description,
        /** 幽灵模式总弹量；0 = 弹匣 × 3（默认），>0 为绝对总弹量（如 Nether 200）。 */
        int ghostTotalAmmo
) {

    public boolean isShotgun() {
        return "CONE".equalsIgnoreCase(hitShape);
    }

    public boolean isSniper() {
        return "SNIPER".equalsIgnoreCase(category);
    }

    public boolean isAuto() {
        return "AUTO".equalsIgnoreCase(fireMode);
    }

    public boolean isBurst() {
        return "BURST".equalsIgnoreCase(fireMode);
    }

    public boolean isSpyglassScope() {
        return "SPYGLASS".equalsIgnoreCase(scope);
    }

    public boolean isFakeScope() {
        return "FAKE".equalsIgnoreCase(scope);
    }
}
