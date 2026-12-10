package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.GameState;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** 房间设置：模式/胜场/回合时间/队伍上限/自动平衡；地图只读。 */
public final class RoomSettingsMenu {

    private static final String[] MODES = {"FFA", "TDM", "DEFUSE"};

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
                && game.session().phase() != io.mczju.mcgo.game.MatchPhase.WAITING));

        inventory.setItem(0, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(8, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到队伍面板"));

        boolean modeLocked = game.session() != null && game.session().isFfa()
                && game.session().phase() == io.mczju.mcgo.game.MatchPhase.LIVE;
        inventory.setItem(10, modeLocked
                ? GuiItems.button(Material.BARRIER, "模式（对局中锁定）", NamedTextColor.RED,
                "当前  " + modeName(room.mode), "FFA 对局中不能切换模式")
                : GuiItems.button(Material.IRON_SWORD, "模式", NamedTextColor.WHITE,
                "当前  " + modeName(room.mode), "点击切换 FFA / TDM / 爆破"));
        inventory.setItem(11, GuiItems.button(Material.DIAMOND_SWORD, "获胜局数", NamedTextColor.WHITE,
                "当前  " + room.winRounds + "（总回合 " + (room.winRounds * 2 - 1) + "）",
                "范围 5~9，可为偶数"));
        inventory.setItem(12, GuiItems.button(Material.CLOCK, "回合时间", NamedTextColor.WHITE,
                "当前  " + room.roundSeconds + " 秒", "范围 60~300 秒"));
        inventory.setItem(13, GuiItems.button(Material.PLAYER_HEAD, "每队上限", NamedTextColor.WHITE,
                "当前  " + room.teamCap + " 人", "范围 1~10"));
        inventory.setItem(14, GuiItems.button(
                Boolean.TRUE.equals(room.autoBalance) ? Material.LIME_DYE : Material.GRAY_DYE,
                "自动平衡", NamedTextColor.WHITE,
                "当前  " + (Boolean.TRUE.equals(room.autoBalance) ? "开" : "关"), "点击切换"));
        inventory.setItem(15, GuiItems.button(Material.MAP, "地图（只读）", NamedTextColor.YELLOW,
                "当前  " + room.mapId, "地图与房间绑定，测试时再配置"));
        inventory.setItem(22, GuiItems.button(Material.BARRIER, "结束游戏", NamedTextColor.RED,
                "仅房主可用", "结束当前对局，房间回到等待状态"));

        if (locked) {
            for (int slot : new int[]{10, 11, 12, 13, 14}) {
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
                && game.session().phase() != io.mczju.mcgo.game.MatchPhase.WAITING))) {
            player.sendMessage(Component.text("对局进行中不能改设置。", NamedTextColor.RED));
            return;
        }
        if (slot == 10 && game.session() != null && game.session().isFfa()
                && game.session().phase() == io.mczju.mcgo.game.MatchPhase.LIVE) {
            player.sendMessage(Component.text("个人死斗对局中不能切换模式。", NamedTextColor.RED));
            return;
        }
        switch (slot) {
            case 10 -> room.mode = nextMode(room.mode);
            case 11 -> room.winRounds = cycle(room.winRounds, 5, 9);
            case 12 -> room.roundSeconds = cycle(room.roundSeconds, 60, 300, 15);
            case 13 -> room.teamCap = cycle(room.teamCap, 1, 10);
            case 14 -> room.autoBalance = !Boolean.TRUE.equals(room.autoBalance);
            default -> {
                return;
            }
        }
        room.save();
        open(player, game);
    }

    private static String nextMode(String current) {
        String value = current == null ? "TDM" : current.toUpperCase();
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i].equals(value)) {
                return MODES[(i + 1) % MODES.length];
            }
        }
        return "TDM";
    }

    private static long cycle(Long current, long min, long max) {
        long value = current == null ? min : current;
        return value >= max ? min : value + 1;
    }

    private static long cycle(Long current, long min, long max, long step) {
        long value = current == null ? min : current;
        return value + step > max ? min : value + step;
    }

    private static String modeName(String mode) {
        if (mode == null) {
            return "团队死斗";
        }
        return switch (mode.toUpperCase()) {
            case "FFA" -> "个人死斗";
            case "DEFUSE" -> "爆破";
            default -> "团队死斗";
        };
    }
}
