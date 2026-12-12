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
import org.bukkit.scheduler.BukkitTask;
import io.mczju.mcgo.McGOPlugin;
import java.util.HashMap;
import java.util.Map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 队伍面板：54 格（6 行），容纳每队 10 人。
 * 第 0 行是出口/操作；第 1~3 行左右各 3×3 给红/蓝，第 4 行两端各补 1 格（凑满每队 10）；
 * 底部 12 格留给未分队。整界面只有 0（离开）和 8（返回）一组出口。
 */
public final class TeamMenu {

    /** 队伍模式的成员格：红队 rows1-3 cols1-3 + row4 col1，共 10 格。 */
    private static final int[] RED_SLOTS = {10, 11, 12, 19, 20, 21, 28, 29, 30, 37};
    /** 蓝队与红队镜像：rows1-3 cols5-7 + row4 col7，共 10 格。 */
    private static final int[] BLUE_SLOTS = {14, 15, 16, 23, 24, 25, 32, 33, 34, 43};
    /** 未分队：row4 cols2-6 + row5 cols1-7，共 12 格。 */
    private static final int[] NO_TEAM_SLOTS = {
            38, 39, 40, 41, 42,
            46, 47, 48, 49, 50, 51, 52
    };
    /** 无队伍模式（FFA 等）：rows1-2 cols1-7 + rows3-4 cols1-7，全部成员。 */
    private static final int[] FREE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final Map<UUID, BukkitTask> REFRESH = new HashMap<>();

    private TeamMenu() {
    }

    /** 队伍面板每 100t 自动重绘，别人换队不用退出重开。 */
    private static void startRefresh(UUID uuid) {
        if (REFRESH.containsKey(uuid)) {
            return;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null) {
            return;
        }
        REFRESH.put(uuid, Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current == null || !current.isOnline()
                    || !(current.getOpenInventory().getTopInventory().getHolder()
                    instanceof McGoMenuHolder holder)
                    || holder.type() != McGoMenuHolder.Type.TEAM) {
                stopRefresh(uuid);
                return;
            }
            McGOGame game = holder.game();
            if (game != null && game.session() != null) {
                open(current, game);
            }
        }, 100L, 100L));
    }

    public static void stopRefresh(UUID uuid) {
        BukkitTask task = REFRESH.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public static void open(Player player, McGOGame game) {
        MatchSession session = game.session();
        if (session == null) {
            player.sendMessage(Component.text("对局尚未初始化。", NamedTextColor.RED));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.TEAM, game, session.room());
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("McGO · 队伍", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }

        // 第 0 行：出口 + 操作按钮；1、7 列是「加入红/蓝」。
        inventory.setItem(0, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(1, GuiItems.button(Material.RED_DYE, "加入红队", NamedTextColor.RED,
                "点击加入红队（对局中锁定）"));
        inventory.setItem(2, GuiItems.button(Material.RED_DYE, "换边", NamedTextColor.WHITE, "红队 ↔ 蓝队"));
        inventory.setItem(3, GuiItems.button(Material.COMPASS, "随机分队", NamedTextColor.WHITE, "打乱当前队伍"));
        inventory.setItem(4, GuiItems.button(Material.COMPARATOR, "房间设置", NamedTextColor.WHITE, "模式/胜场/回合时间"));
        inventory.setItem(5, GuiItems.button(
                session.isOwner(player.getUniqueId()) ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                "开始对局", NamedTextColor.GREEN, "仅房主可用"));
        inventory.setItem(6, GuiItems.button(
                session.transferSelecting() ? Material.RED_DYE : Material.NAME_TAG,
                session.transferSelecting() ? "取消转让" : "转让房主",
                session.transferSelecting() ? NamedTextColor.RED : NamedTextColor.WHITE,
                session.transferSelecting() ? "点击再次取消" : "点击后选择玩家头像"));
        inventory.setItem(7, GuiItems.button(Material.BLUE_DYE, "加入蓝队", NamedTextColor.BLUE,
                "点击加入蓝队（对局中锁定）"));
        inventory.setItem(8, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到房间列表"));

        List<PlayerExt> red = new ArrayList<>();
        List<PlayerExt> blue = new ArrayList<>();
        List<PlayerExt> other = new ArrayList<>();
        for (PlayerExt ext : game.getPlayers()) {
            TeamColor team = session.teamOf(ext.getUniqueId());
            if (team == TeamColor.RED) {
                red.add(ext);
            } else if (team == TeamColor.BLUE) {
                blue.add(ext);
            } else {
                other.add(ext);
            }
        }
        Comparator<PlayerExt> byName = Comparator.comparing(PlayerExt::getName, String.CASE_INSENSITIVE_ORDER);
        red.sort(byName);
        blue.sort(byName);
        other.sort(byName);

        boolean teamLayout = session.isDefuse() || session.isTdm();
        if (teamLayout) {
            fill(inventory, holder, session, red, RED_SLOTS);
            fill(inventory, holder, session, blue, BLUE_SLOTS);
            fill(inventory, holder, session, other, NO_TEAM_SLOTS);
        } else {
            List<PlayerExt> all = new ArrayList<>();
            all.addAll(red);
            all.addAll(blue);
            all.addAll(other);
            fill(inventory, holder, session, all, FREE_SLOTS);
        }
        player.openInventory(inventory);
        startRefresh(player.getUniqueId());
    }

    private static void fill(Inventory inventory, McGoMenuHolder holder, MatchSession session,
                             List<PlayerExt> players, int[] slots) {
        for (int i = 0; i < players.size() && i < slots.length; i++) {
            PlayerExt ext = players.get(i);
            holder.roomSlots().put(slots[i], ext.getUniqueId().toString());
            inventory.setItem(slots[i], head(session, ext));
        }
    }

    private static ItemStack head(MatchSession session, PlayerExt ext) {
        TeamColor team = session.teamOf(ext.getUniqueId());
        String teamName = team == null ? "未分队" : team.displayName();
        NamedTextColor color = team == null ? NamedTextColor.GRAY : team.color();
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(ext.getUniqueId()));
        meta.displayName(Component.text(ext.getName(), color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("队伍  " + teamName, NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("房主  " + (session.isOwner(ext.getUniqueId()) ? "是" : "否"), NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text(session.transferSelecting() ? "点击转让房主" : "", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        head.setItemMeta(meta);
        return head;
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        McGOGame game = holder.game();
        MatchSession session = game == null ? null : game.session();
        if (session == null) {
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
            RoomListMenu.open(player);
            return;
        }
        switch (slot) {
            case 1 -> {
                session.joinTeam(player.getUniqueId(), TeamColor.RED);
                open(player, game);
            }
            case 7 -> {
                session.joinTeam(player.getUniqueId(), TeamColor.BLUE);
                open(player, game);
            }
            case 2 -> {
                session.switchTeam(player.getUniqueId());
                open(player, game);
            }
            case 3 -> {
                session.randomizeTeams();
                open(player, game);
            }
            case 5 -> {
                if (!session.isOwner(player.getUniqueId())) {
                    player.sendMessage(Component.text("只有房主能开始对局。", NamedTextColor.RED));
                    return;
                }
                if (!session.isFfa() && !session.isBio() && (session.teamCount(TeamColor.RED) == 0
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
            case 4 -> {
                if (session.isOwner(player.getUniqueId()) || player.hasPermission("mcgo.admin")) {
                    RoomSettingsMenu.open(player, game);
                } else {
                    player.sendMessage(Component.text("只有房主能改设置。", NamedTextColor.RED));
                }
            }
            default -> {
                String raw = holder.roomSlots().get(slot);
                if (raw != null && session.transferSelecting()) {
                    try {
                        session.transferOwner(UUID.fromString(raw));
                    } catch (IllegalArgumentException ignored) {
                    }
                    open(player, game);
                }
            }
        }
    }
}
