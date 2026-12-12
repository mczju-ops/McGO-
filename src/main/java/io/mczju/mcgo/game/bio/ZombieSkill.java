package io.mczju.mcgo.game.bio;

import org.bukkit.Color;
import org.bukkit.Material;

import java.util.Locale;

/**
 * 生化角色/技能元数据（docs/design/14 §3.2）。
 *
 * <p>行为不写在枚举里，由 {@link ZombieSkillService} 按 id 分派；
 * 枚举只负责「id / 名字 / 胸甲色 / 图标 / 冷却 / 解锁 / 文案」，
 * 这样商店、技能物品、档案校验共用同一份真值。
 */
public enum ZombieSkill {

    BERSERK("berserk", "绿巨人", "狂暴", Color.fromRGB(0x33AA33), Material.ROTTEN_FLESH,
            30, true, 0,
            "10 秒速度 V",
            "伤害吸收 II"),

    GRENADE("grenade", "灵魂忍者", "手雷", Color.fromRGB(0x000000), Material.GUNPOWDER,
            20, false, 1000,
            "获得 1 枚手雷",
            "速度 III 常驻"),

    FLASH("flash", "炫目幽灵", "闪光", Color.fromRGB(0xD3D3D3), Material.GLOWSTONE_DUST,
            20, true, 0,
            "获得 1 枚闪光弹",
            "立刻获得 2 枚闪光弹"),

    SMOKE("smoke", "迷雾幽灵", "烟雾", Color.fromRGB(0x8B4513), Material.SUGAR,
            20, true, 0,
            "获得 1 枚烟雾弹",
            "立刻恢复全部生命值"),

    POISON("poison", "腐蚀幽灵", "剧毒", Color.fromRGB(0x9ACD32), Material.SPIDER_EYE,
            20, true, 0,
            "获得 1 枚毒气弹",
            "生命恢复 I 常驻"),

    DISGUISE("disguise", "暗影幽灵", "伪装", Color.fromRGB(0x800080), Material.ENDER_PEARL,
            40, false, 1000,
            "10 秒完全隐身",
            "永久隐身（本回合，死亡清空）"),

    LEAP("leap", "疯狂宝贝", "狂跃", Color.fromRGB(0xFFFFFF), Material.RABBIT_FOOT,
            40, false, 1000,
            "10 秒跳跃提升 V",
            "跳跃提升 II 常驻"),

    REGEN("regen", "幽灵母体", "再生", Color.fromRGB(0xCC3333), Material.GHAST_TEAR,
            30, false, 1000,
            "10 秒生命恢复 III",
            "生命提升 V（最大生命 40，不补当前血）"),

    HARDEN("harden", "钙化幽灵", "硬化", Color.fromRGB(0x3366CC), Material.IRON_INGOT,
            30, false, 1000,
            "4 秒缓慢 III + 抗性提升 V + 无法被击退",
            "技能不再施加缓慢");

    private final String id;
    private final String roleName;
    private final String displayName;
    private final Color chestColor;
    private final Material icon;
    private final int cooldownSeconds;
    private final boolean defaultUnlocked;
    private final long price;
    private final String activeText;
    private final String evolutionText;

    ZombieSkill(String id, String roleName, String displayName, Color chestColor, Material icon,
                int cooldownSeconds, boolean defaultUnlocked, long price,
                String activeText, String evolutionText) {
        this.id = id;
        this.roleName = roleName;
        this.displayName = displayName;
        this.chestColor = chestColor;
        this.icon = icon;
        this.cooldownSeconds = cooldownSeconds;
        this.defaultUnlocked = defaultUnlocked;
        this.price = price;
        this.activeText = activeText;
        this.evolutionText = evolutionText;
    }

    public String id() {
        return id;
    }

    public String roleName() {
        return roleName;
    }

    public String displayName() {
        return displayName;
    }

    public Color chestColor() {
        return chestColor;
    }

    public Material icon() {
        return icon;
    }

    public int cooldownSeconds() {
        return cooldownSeconds;
    }

    public boolean defaultUnlocked() {
        return defaultUnlocked;
    }

    public long price() {
        return price;
    }

    public String activeText() {
        return activeText;
    }

    public String evolutionText() {
        return evolutionText;
    }

    /** 商店/档案里的统一显示名：角色 · 技能。 */
    public String fullName() {
        return roleName + " · " + displayName;
    }

    public static ZombieSkill byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        for (ZombieSkill skill : values()) {
            if (skill.id.equals(value)) {
                return skill;
            }
        }
        return null;
    }

    /** 旧档案/未知值回退；默认狂暴。 */
    public static ZombieSkill byIdOrDefault(String raw) {
        ZombieSkill skill = byId(raw);
        return skill == null ? BERSERK : skill;
    }
}
