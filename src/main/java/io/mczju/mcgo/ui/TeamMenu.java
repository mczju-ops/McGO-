package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.GameState;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.TeamColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/** 队伍面板：27 格，0/8 列只放返回/离开；含转让房主。 */
public final class TeamMenu {

    private static final int[] HEAD_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    private TeamMenu() {
    }

    public static void open(Player player, McGOGame game) {
        MatchSession session = game.session();
        if (session == null) {
            player.sendMessage(Component.text("对局尚未初始化。", NamedTextColor.RED));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.TEAM, game, session.room());
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("McGO · 队伍", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);

        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        for (int slot : new int[]{9, 17, 18, 26}) {
            inventory.setItem(slot, null);
        }

        inventory.setItem(0, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(1, GuiItems.button(Material.RED_DYE, "换边", NamedTextColor.WHITE, "红队 ↔ 蓝队"));
        inventory.setItem(2, GuiItems.button(
                session.isReady(player.getUniqueId()) ? Material.LIME_DYE : Material.GRAY_DYE,
                session.isReady(player.getUniqueId()) ? "已准备" : "准备",
                NamedTextColor.WHITE, "点击切换准备状态"));
        inventory.setItem(3, GuiItems.button(Material.COMPASS, "随机分队", NamedTextColor.WHITE, "打乱当前队伍"));
        inventory.setItem(4, GuiItems.button(Material.ANVIL, "平衡分队", NamedTextColor.WHITE, "把人数差压到 1 以内"));
        inventory.setItem(5, GuiItems.button(
                session.isOwner(player.getUniqueId()) ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                "开始对局", NamedTextColor.GREEN, "仅房主可用"));
        inventory.setItem(6, GuiItems.button(
                session.transferSelecting() ? Material.RED_DYE : Material.NAME_TAG,
                session.transferSelecting() ? "取消转让" : "转让房主",
                session.transferSelecting() ? NamedTextColor.RED : NamedTextColor.WHITE,
                session.transferSelecting() ? "点击再次取消" : "点击后选择玩家头像"));
        inventory.setItem(7, GuiItems.button(Material.COMPARATOR, "房间设置", NamedTextColor.WHITE, "模式/胜场/回合时间"));
        inventory.setItem(8, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到房间列表"));

        List<PlayerExt> players = game.getPlayers();
        int index = 0;
        for (PlayerExt ext : players) {
            if (index >= HEAD_SLOTS.length) {
                break;
            }
            int slot = HEAD_SLOTS[index];
            TeamColor team = session.teamOf(ext.getUniqueId());
            String teamName = team == null ? "未分队" : team.displayName();
            NamedTextColor color = team == null ? NamedTextColor.GRAY : team.color();
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(ext.getUniqueId()));
            meta.displayName(Component.text(ext.getName(), color, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("队伍  " + teamName, NamedTextColor.GRAY),
                    Component.text("房主  " + (session.isOwner(ext.getUniqueId()) ? "是" : "否"), NamedTextColor.GRAY),
                    Component.text(session.transferSelecting() ? "点击转让房主" : "", NamedTextColor.DARK_GRAY)
            ));
            head.setItemMeta(meta);
            inventory.setItem(slot, head);
            index++;
        }

        inventory.setItem(18, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(26, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到房间列表"));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        McGOGame game = holder.game();
        MatchSession session = game == null ? null : game.session();
        if (session == null) {
            player.closeInventory();
            return;
        }
        switch (slot) {
            case 0, 18 -> {
                player.closeInventory();
                player.performCommand("mgc leave");
            }
            case 8, 26 -> {
                player.closeInventory();
                RoomListMenu.open(player);
            }
            case 1 -> {
                session.switchTeam(player.getUniqueId());
                open(player, game);
            }
            case 2 -> {
                session.toggleReady(player.getUniqueId());
                open(player, game);
            }
            case 3 -> {
                session.randomizeTeams();
                open(player, game);
            }
            case 4 -> {
                session.balanceTeams();
                open(player, game);
            }
            case 5 -> {
                if (!session.isOwner(player.getUniqueId())) {
                    player.sendMessage(Component.text("只有房主能开始对局。", NamedTextColor.RED));
                    return;
                }
                if (!session.isFfa() && (session.teamCount(TeamColor.RED) == 0
                        || session.teamCount(TeamColor.BLUE) == 0)) {
                    player.sendMessage(Component.text("红蓝两队各至少 1 人才能开始。", NamedTextColor.RED));
                    return;
                }
                if (game.getState() == GameState.WAITING) {
                    MCZJUGameCore.getGameManager().startGame(game);
                }
                player.closeInventory();
            }
            case 6 -> {
                if (!session.isOwner(player.getUniqueId())) {
                    player.sendMessage(Component.text("只有房主能转让。", NamedTextColor.RED));
                    return;
                }
                session.setTransferSelecting(!session.transferSelecting());
                open(player, game);
            }
            case 7 -> {
                if (session.isOwner(player.getUniqueId()) || player.hasPermission("mcgo.admin")) {
                    RoomSettingsMenu.open(player, game);
                } else {
                    player.sendMessage(Component.text("只有房主能改设置。", NamedTextColor.RED));
                }
            }
            default -> {
                int index = headIndex(slot);
                if (index >= 0 && session.transferSelecting()) {
                    List<PlayerExt> players = game.getPlayers();
                    if (index < players.size()) {
                        session.transferOwner(players.get(index).getUniqueId());
                    }
                    open(player, game);
                }
            }
        }
    }

    private static int headIndex(int slot) {
        for (int i = 0; i < HEAD_SLOTS.length; i++) {
            if (HEAD_SLOTS[i] == slot) {
                return i;
            }
        }
        return -1;
    }
}
