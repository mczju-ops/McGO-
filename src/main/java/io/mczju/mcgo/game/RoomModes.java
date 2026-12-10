package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.mode.Mode;
import io.mczju.mcgo.map.RoomBindingService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 房间「模式白名单」的唯一判定入口。
 *
 * <p>规则（docs/design/13 §2.1）：
 * <ol>
 *   <li>房间显式写了 {@code modeWhitelist}（CSV）→ 只认它；</li>
 *   <li>没写 → 按已绑定点位**自动推导**（只绑了 FFA 点的房间就只能打 FFA）；</li>
 *   <li>什么都没绑 → 退回 TDM（老房间的兼容行为）。</li>
 * </ol>
 *
 * <p>为什么不用 MGC 的 List 字段：MGC 房间字段类型白名单只到
 * {@code String/boolean/数字/Location}，放不了 List（docs/design/10 §2.4）。
 */
public final class RoomModes {

    private RoomModes() {
    }

    public static List<Mode> available(McGORoom room) {
        if (room == null) {
            return List.of(Mode.TDM);
        }
        List<Mode> explicit = parse(room.modeWhitelist);
        if (!explicit.isEmpty()) {
            return explicit;
        }
        List<Mode> derived = derive(room);
        return derived.isEmpty() ? List.of(Mode.TDM) : derived;
    }

    public static boolean allows(McGORoom room, Mode mode) {
        return mode != null && available(room).contains(mode);
    }

    /** 解析 CSV 白名单；未知项跳过（手改 JSON 写错不应让整个房间不可用）。 */
    public static List<Mode> parse(String csv) {
        List<Mode> modes = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return modes;
        }
        for (String part : csv.split(",")) {
            String value = part.trim();
            if (value.isEmpty()) {
                continue;
            }
            try {
                Mode mode = Mode.fromRoomValue(value.toUpperCase(Locale.ROOT));
                if (!modes.contains(mode)) {
                    modes.add(mode);
                }
            } catch (IllegalArgumentException ignored) {
                // 未知模式：跳过。
            }
        }
        return modes;
    }

    /** 纯函数版推导，方便单测（不依赖 Bukkit）。 */
    static List<Mode> derive(boolean red, boolean blue, boolean ffa, boolean sites,
                             boolean bio, boolean supply) {
        List<Mode> modes = new ArrayList<>();
        if (ffa) {
            modes.add(Mode.FFA);
        }
        if (red && blue) {
            modes.add(Mode.TDM);
            if (sites) {
                modes.add(Mode.DEFUSE);
            }
        }
        if (bio && supply) {
            modes.add(Mode.BIOCHEM);
        }
        if (red && blue && sites && supply) {
            modes.add(Mode.GHOST);
        }
        return modes;
    }

    /** 给 GUI 的 lore 用：把当前可用的模式串成 "个人死斗 / 团队死斗 / 爆破"。 */
    public static String describe(McGORoom room) {
        StringBuilder builder = new StringBuilder();
        for (Mode mode : available(room)) {
            if (builder.length() > 0) {
                builder.append(" / ");
            }
            builder.append(mode.displayName());
        }
        return builder.toString();
    }

    private static List<Mode> derive(McGORoom room) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.roomBindings() == null) {
            return List.of();
        }
        RoomBindingService.Binding binding = plugin.roomBindings().get(room.getRoomName());
        if (binding == null) {
            return List.of();
        }
        return derive(
                !binding.spawns("red").isEmpty(),
                !binding.spawns("blue").isEmpty(),
                !binding.spawns("ffa").isEmpty(),
                !binding.sites.isEmpty(),
                !binding.spawns("bio").isEmpty(),
                binding.spawns("supply").size() >= 5);
    }
}
