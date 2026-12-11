package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.GameState;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import io.mczju.mcgo.game.MatchPhase;
import io.mczju.mcgo.game.RoomModes;
import io.mczju.mcgo.game.mode.Mode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.List;

/**
 * 房间设置：模式 / 获胜局数 / 回合时间 / 队伍上限 / 自动平衡 / 模式白名单；地图只读。
 *
 * <p>可选模式由 {@link RoomModes} 决定：房间显式白名单优先，否则按已绑定点位推导
 * （docs/design/13 §2.1）。没绑生化/幽灵点的房间不会出现这两个模式。
 */
public final class RoomSettingsMenu {

    private RoomSettingsMenu() {
    }

    public static void open(Player player, McGOGame game) {
        McGORoom room = (McGORoom) game.getGameRoom();
        if (room == null) {
            player.sendMessage(Component.text("房间不存在。", NamedTextColor.RED));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.SETTINGS, game, room);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("McGO · 房间设置", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);

        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        for (int slot : new int[]{9, 17, 18, 26}) {
            inventory.setItem(slot, null);
        }

        // 个人死斗没有回合准备阶段，允许房主在 LIVE 中继续调整房间设置。
        boolean ffaLive = game.session() != null && game.session().isFfa();
        boolean locked = !ffaLive && (game.getState() == GameState.RUNNING
                || (game.session() != null
                && game.session().phase() != MatchPhase.WAITING));

        inventory.setItem(0, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(8, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到队伍面板"));

        List<Mode> available = RoomModes.available(room);
        Mode current = Mode.fromRoomValueOrDefault(room.mode, Mode.TDM);
        boolean modeLocked = game.session() != null && game.session().isFfa()
                && game.session().phase() == MatchPhase.LIVE;
        inventory.setItem(10, modeLocked
                ? GuiItems.button(Material.BARRIER, "模式（对局中锁定）", NamedTextColor.RED,
                "当前  " + current.displayName(), "FFA 对局中不能切换模式")
                : GuiItems.button(Material.IRON_SWORD, "模式", NamedTextColor.WHITE,
                "当前  " + current.displayName(),
                "可切换  " + RoomModes.describe(room),
                "点击切换（只在本房间的点位支持的模式之间轮换）"));

        int teamCapMax = current.maxPlayersPerTeam() > 0 ? current.maxPlayersPerTeam() : 10;
        String roundsLabel = current == Mode.BIOCHEM ? "回合数（生化）" : "获胜局数";
        String roundsHint = current == Mode.BIOCHEM
                ? "生化：打满这么多回合，按积分排名（范围 5~9）"
                : "范围 5~9，可为偶数";
        inventory.setItem(11, GuiItems.button(Material.DIAMOND_SWORD, roundsLabel, NamedTextColor.WHITE,
                "当前  " + room.winRounds + (current == Mode.BIOCHEM
                        ? " 回合" : "（总回合 " + (room.winRounds * 2 - 1) + "）"),
                roundsHint));
        inventory.setItem(12, GuiItems.button(Material.CLOCK, "回合时间", NamedTextColor.WHITE,
                "当前  " + room.roundSeconds + " 秒", "范围 60~300 秒"));
        inventory.setItem(13, GuiItems.button(Material.PLAYER_HEAD, "每队上限", NamedTextColor.WHITE,
                "当前  " + room.teamCap + " 人", "范围 1~" + teamCapMax + " 人"));
        inventory.setItem(14, GuiItems.button(
                Boolean.TRUE.equals(room.autoBalance) ? Material.LIME_DYE : Material.GRAY_DYE,
                "自动平衡", NamedTextColor.WHITE,
                "当前  " + (Boolean.TRUE.equals(room.autoBalance) ? "开" : "关"), "点击切换"));
        inventory.setItem(15, GuiItems.button(Material.MAP, "地图（只读）", NamedTextColor.YELLOW,
                "当前  " + room.mapId, "地图与房间绑定，测试时再配置"));
        inventory.setItem(16, GuiItems.button(Material.NAME_TAG, "模式白名单", NamedTextColor.WHITE,
                "当前  " + whitelistText(room),
                "可用  " + RoomModes.describe(room),
                "自动 = 按已绑定点位推导；点击切换 自动 / 全部"));
        boolean friendlyFire = room.friendlyFire == null || room.friendlyFire;
        inventory.setItem(17, GuiItems.button(Material.SHIELD,
                "友伤（仅爆破）", friendlyFire ? NamedTextColor.WHITE : NamedTextColor.GRAY,
                "当前  " + (friendlyFire ? "开" : "关"),
                "关闭后同队之间不造成伤害（爆破 / 幽灵）",
                "点击切换"));
        inventory.setItem(22, GuiItems.button(Material.BARRIER, "结束游戏", NamedTextColor.RED,
                "仅房主可用", "结束当前对局，房间回到等待状态"));

        if (locked) {
            for (int slot : new int[]{10, 11, 12, 13, 14, 16, 17}) {
                inventory.setItem(slot, GuiItems.button(Material.BARRIER, "对局进行中", NamedTextColor.RED,
                        "结束对局后才能修改"));
            }
        }
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        McGOGame game = holder.game();
        McGORoom room = holder.room();
        if (game == null || room == null) {
            player.closeInventory();
            return;
        }
        if (slot == 0) {
            player.closeInventory();
            player.performCommand("mgc leave");
            return;
        }
        if (slot == 8) {
            player.closeInventory();
            TeamMenu.open(player, game);
            return;
        }
        if (slot == 22) {
            if (game.session() == null || !game.session().isOwner(player.getUniqueId())
                    && !player.hasPermission("mcgo.admin")) {
                player.sendMessage(Component.text("只有房主能结束游戏。", NamedTextColor.RED));
                return;
            }
            if (game.getState() == GameState.RUNNING) {
                player.closeInventory();
                MCZJUGameCore.getGameManager().endGame(game);
            } else {
                player.sendMessage(Component.text("当前没有进行中的游戏。", NamedTextColor.YELLOW));
            }
            return;
        }
        boolean ffaLive = game.session() != null && game.session().isFfa();
        if (!ffaLive && (game.getState() == GameState.RUNNING
                || (game.session() != null
                && game.session().phase() != MatchPhase.WAITING))) {
            player.sendMessage(Component.text("对局进行中不能改设置。", NamedTextColor.RED));
            return;
        }
        if (slot == 10 && game.session() != null && game.session().isFfa()
                && game.session().phase() == MatchPhase.LIVE) {
            player.sendMessage(Component.text("个人死斗对局中不能切换模式。", NamedTextColor.RED));
            return;
        }
        switch (slot) {
            case 10 -> {
                List<Mode> available = RoomModes.available(room);
                if (available.size() <= 1) {
                    player.sendMessage(Component.text("该房间只绑了 "
                            + available.get(0).displayName() + " 的点位，无法切换模式。", NamedTextColor.YELLOW));
                    return;
                }
                room.mode = nextMode(room.mode, available);
            }
            case 11 -> room.winRounds = cycle(room.winRounds, 5, 9);
            case 12 -> room.roundSeconds = cycle(room.roundSeconds, 60, 300, 15);
            case 13 -> {
                Mode current = Mode.fromRoomValueOrDefault(room.mode, Mode.TDM);
                int max = current.maxPlayersPerTeam() > 0 ? current.maxPlayersPerTeam() : 10;
                long cap = room.teamCap == null ? 1 : Math.min(room.teamCap, max);
                room.teamCap = cycle(cap, 1, max);
            }
            case 14 -> room.autoBalance = !Boolean.TRUE.equals(room.autoBalance);
            case 17 -> {
                room.friendlyFire = !(room.friendlyFire == null || room.friendlyFire);
                if (game.session() != null) {
                    game.session().refreshFriendlyFire();
                }
            }
            case 16 -> {
                room.modeWhitelist = nextWhitelist(room.modeWhitelist);
                // 白名单收紧后，当前模式可能不再可用，自动挪到第一个可用模式。
                if (!RoomModes.allows(room, Mode.fromRoomValueOrDefault(room.mode, Mode.TDM))) {
                    room.mode = RoomModes.available(room).get(0).name();
                }
            }
            default -> {
                return;
            }
        }
        room.save();
        open(player, game);
    }

    private static String nextMode(String current, List<Mode> available) {
        Mode value = Mode.fromRoomValueOrDefault(current, available.get(0));
        int index = available.indexOf(value);
        return available.get((index + 1) % available.size()).name();
    }

    /** 自动（空）→ 全部（CSV）→ 自动。 */
    private static String nextWhitelist(String current) {
        if (current == null || current.isBlank()) {
            StringBuilder builder = new StringBuilder();
            for (Mode mode : Mode.values()) {
                if (builder.length() > 0) {
                    builder.append(',');
                }
                builder.append(mode.name());
            }
            return builder.toString();
        }
        return "";
    }

    private static String whitelistText(McGORoom room) {
        return room.modeWhitelist == null || room.modeWhitelist.isBlank()
                ? "自动（按绑定点位）" : "手动：" + room.modeWhitelist;
    }

    private static long cycle(Long current, long min, long max) {
        long value = current == null ? min : current;
        return value >= max ? min : value + 1;
    }

    private static long cycle(Long current, long min, long max, long step) {
        long value = current == null ? min : current;
        return value + step > max ? min : value + step;
    }
}
