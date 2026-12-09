package io.mczju.mcgo.ui;

import net.kyori.adventure.text.format.NamedTextColor;

/** 武器价格档位颜色：<1000 绿，1000~2000 淡蓝，2000~3000 紫，3000+ 金。 */
public final class WeaponColors {

    private WeaponColors() {
    }

    public static NamedTextColor of(int price) {
        if (price < 1000) {
            return NamedTextColor.GREEN;
        }
        if (price < 2000) {
            return NamedTextColor.AQUA;
        }
        if (price < 3000) {
            return NamedTextColor.LIGHT_PURPLE;
        }
        return NamedTextColor.GOLD;
    }
}
