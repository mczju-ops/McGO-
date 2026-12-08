package io.mczju.mcgo.game;

import net.kyori.adventure.text.format.NamedTextColor;

/** 爆破/TDM 的队伍颜色；FFA 不使用。 */
public enum TeamColor {
    RED("红队", NamedTextColor.RED),
    BLUE("蓝队", NamedTextColor.BLUE);

    private final String displayName;
    private final NamedTextColor color;

    TeamColor(String displayName, NamedTextColor color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public NamedTextColor color() {
        return color;
    }

    public TeamColor opposite() {
        return this == RED ? BLUE : RED;
    }
}
