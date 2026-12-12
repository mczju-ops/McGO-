package io.mczju.mcgo.game.mode;

import java.util.Locale;

/**
 * McGO 的五种游戏模式。
 *
 * <p>房间里的 {@code mode} 字段仍然是字符串（MGC 房间只支持标量，见 docs/design/10 §2.4），
 * 这里是**枚举真值**：任何玩法分支都应该走 {@code session.modeType()}，不要再比字符串。
 *
 * <p>为什么要有它：1.0 用 {@code isFfa()/isTdm()/isDefuse()} 三个布尔散落在 MatchSession 的
 * 70 多处，加第四、第五个模式会把每个三元分支变成五元分支（docs/design/13 §9 P1-1）。
 */
public enum Mode {

    /** 个人死斗：无队伍、无时限、全武器免费。 */
    FFA("个人死斗", false, BuyPolicy.FREE, 20, 0),

    /** 团队死斗：红蓝两队、10 分钟、全武器免费。 */
    TDM("团队死斗", true, BuyPolicy.FREE, 20, 10),

    /** 爆破：红蓝两队、10v10、回合制、局内经济。 */
    DEFUSE("爆破", true, BuyPolicy.ROUND_ECONOMY, 20, 10),

    /** 生化：人类 / 僵尸两阵营（不是红蓝队）、回合制、每回合固定预算。 */
    BIOCHEM("生化", false, BuyPolicy.BUDGET, 20, 0),

    /** 幽灵：红蓝两队、10v10、无购买、进攻方隐身只有刀。 */
    GHOST("幽灵", true, BuyPolicy.NONE, 20, 10);

    /** 购买口径。 */
    public enum BuyPolicy {
        /** 全武器免费（FFA / TDM）。 */
        FREE,
        /** 回合经济（爆破）。 */
        ROUND_ECONOMY,
        /** 每回合固定预算（生化）。 */
        BUDGET,
        /** 完全禁止购买（幽灵）。 */
        NONE
    }

    private final String displayName;
    private final boolean teamBased;
    private final BuyPolicy buyPolicy;
    private final int maxPlayers;
    private final int maxPlayersPerTeam;

    Mode(String displayName, boolean teamBased, BuyPolicy buyPolicy, int maxPlayers, int maxPlayersPerTeam) {
        this.displayName = displayName;
        this.teamBased = teamBased;
        this.buyPolicy = buyPolicy;
        this.maxPlayers = maxPlayers;
        this.maxPlayersPerTeam = maxPlayersPerTeam;
    }

    public String displayName() {
        return displayName;
    }

    /** 是否使用红蓝两队（生化用人类/僵尸两阵营，不算）。 */
    public boolean teamBased() {
        return teamBased;
    }

    public BuyPolicy buyPolicy() {
        return buyPolicy;
    }

    public int maxPlayers() {
        return maxPlayers;
    }

    /** 每队上限；无队伍的模式返回 0。 */
    public int maxPlayersPerTeam() {
        return maxPlayersPerTeam;
    }

    /** 是否有「回合」概念（FFA / TDM 没有）。 */
    public boolean roundBased() {
        return this == DEFUSE || this == BIOCHEM || this == GHOST;
    }

    /**
     * 把房间里的字符串映射成枚举。
     *
     * <p>**未知值直接抛错**，不再像 1.0 的 {@code modeName()} 那样静默落回 TDM——
     * 静默兜底会让「手改房间 JSON 写错模式」变成「悄悄打了一局 TDM」，很难排查。
     */
    public static Mode fromRoomValue(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("房间模式为空，无法开局");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        for (Mode mode : values()) {
            if (mode.name().equals(value)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("未知的房间模式：" + raw);
    }

    /** 宽容版：解析失败返回 fallback，只用于「日志/展示」这类不该因脏数据崩溃的地方。 */
    public static Mode fromRoomValueOrDefault(String raw, Mode fallback) {
        try {
            return fromRoomValue(raw);
        } catch (IllegalArgumentException error) {
            return fallback;
        }
    }
}
