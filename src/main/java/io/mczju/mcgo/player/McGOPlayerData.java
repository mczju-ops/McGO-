package io.mczju.mcgo.player;

import com.github.mczjuops.mczjugamecore.player.data.JsonPlayerData;

import java.util.ArrayList;
import java.util.List;

/**
 * McGO 玩家持久数据。
 *
 * <p>字段必须 public、非 final/static/transient（MGC 用 Gson 反射读写）；
 * 写操作后调用 {@link #setModified(boolean)}，否则不会落盘。
 * 集合字段必须初始化为空集合，避免反序列化后为 null。
 */
public final class McGOPlayerData extends JsonPlayerData {

    /** 默认解锁的四个生化角色：狂暴 / 闪光 / 烟雾 / 剧毒。 */
    private static final List<String> DEFAULT_ZOMBIE_SKILLS =
            List.of("berserk", "flash", "smoke", "poison");
    /** 当前版本全部角色 id；用于校验档案里的 selected 是否合法。 */
    private static final List<String> KNOWN_ZOMBIE_SKILLS =
            List.of("berserk", "grenade", "flash", "smoke", "poison",
                    "disguise", "leap", "regen", "harden");

    public long goCoins;

    /** 最后一次已知游戏名，用于排行榜显示；离线也能显示。 */
    public String lastKnownName = "";

    public int matches;
    public int wins;
    public int kills;
    public int deaths;
    public int headshots;
    public int plants;
    public int defuses;

    /** FFA 每日击杀榜用；dailyDate 形如 2026-12-08。 */
    public int dailyKills;
    public String dailyDate = "";
    /** 保留字段（v1 不做每日首胜，M5 若启用再用）。 */
    public String dailyFirstWin = "";

    public List<String> ownedTrails = new ArrayList<>();
    public List<String> ownedHitEffects = new ArrayList<>();
    public List<String> ownedKnives = new ArrayList<>();

    /** 已解锁的生化角色/技能 id。默认四项由 ensureDefaults 补齐。 */
    public List<String> unlockedZombieSkills = new ArrayList<>();
    /** 当前选中的生化角色/技能 id。 */
    public String selectedZombieSkill = "berserk";
    /** 技术标记：生化对局状态未还原（崩溃/关服兜底）。 */
    public boolean bioStateDirty = false;

    public String equippedTrail = "default";
    public String equippedHitEffect = "default";
    public String equippedKnife = "default";

    public boolean shakeEnabled = true;
    public boolean hitParticlesEnabled = true;
    public boolean trailParticlesEnabled = true;
    public boolean damageNumbersEnabled = true;

    /** 镜头抖动：0 关 / 1 低 / 2 高。 */
    public int shakeLevel = 1;
    public boolean lowHealthWarning = true;
    /** 默认聊天频道：TEAM / GLOBAL。 */
    public String chatChannelDefault = "TEAM";

    /** 连续 0 击杀对局数（M5 防刷）。 */
    public int zeroKillStreak;

    /** 档案版本；只增不改，供将来迁移。 */
    public int dataVersion = 1;

    /** 所有写操作的统一入口：确保落盘。 */
    public void touch() {
        setModified(true);
    }

    /** 旧档案补默认值；M5 首登只发一次 5000 Go 币。 */
    public void ensureDefaults() {
        boolean changed = false;
        if (lastKnownName == null) {
            lastKnownName = "";
            changed = true;
        }
        if (ownedTrails == null) {
            ownedTrails = new ArrayList<>();
            changed = true;
        }
        if (ownedHitEffects == null) {
            ownedHitEffects = new ArrayList<>();
            changed = true;
        }
        if (ownedKnives == null) {
            ownedKnives = new ArrayList<>();
            changed = true;
        }
        if (unlockedZombieSkills == null) {
            unlockedZombieSkills = new ArrayList<>();
            changed = true;
        }
        for (String skill : DEFAULT_ZOMBIE_SKILLS) {
            if (!unlockedZombieSkills.contains(skill)) {
                unlockedZombieSkills.add(skill);
                changed = true;
            }
        }
        if (selectedZombieSkill == null || !KNOWN_ZOMBIE_SKILLS.contains(selectedZombieSkill)
                || !unlockedZombieSkills.contains(selectedZombieSkill)) {
            selectedZombieSkill = "berserk";
            changed = true;
        }
        if (equippedTrail == null || equippedTrail.isBlank()) {
            equippedTrail = "default";
            changed = true;
        }
        if (equippedHitEffect == null || equippedHitEffect.isBlank()) {
            equippedHitEffect = "default";
            changed = true;
        }
        if (equippedKnife == null || equippedKnife.isBlank()) {
            equippedKnife = "default";
            changed = true;
        }
        if (chatChannelDefault == null || chatChannelDefault.isBlank()) {
            chatChannelDefault = "TEAM";
            changed = true;
        }
        if (dataVersion < 2) {
            // 只给“刚建档、还没打过一局”的旧档案补初始 5000，避免给老玩家重复发。
            if (goCoins == 0 && matches == 0) {
                goCoins = 5000;
            }
            dataVersion = 2;
            changed = true;
        }
        if (dataVersion < 3) {
            // 1.2 生化角色：补默认四项 + 合法 selected 已在上面处理。
            dataVersion = 3;
            changed = true;
        }
        if (changed) {
            touch();
        }
    }
}
