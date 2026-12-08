package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.GameState;
import com.github.mczjuops.mczjugamecore.game.kit.hud.Sidebar;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 一局 McGO 的会话层：房间参数 + 阶段 + 队伍 + 房主 + 侧边栏。
 *
 * <p>M1 只做“房间/队伍/倒计时/侧边栏”闭环，不碰地图、武器、经济。
 * 所有方法都必须在主线程调用。
 */
public final class MatchSession {

    private final McGOGame game;
    private final McGORoom room;
    private final Map<UUID, TeamColor> teams = new HashMap<>();
    private final Set<UUID> ready = new HashSet<>();
    private final Random random = new Random();

    private MatchPhase phase = MatchPhase.WAITING;
    private UUID owner;
    private boolean transferSelecting;
    private int countdownSeconds = 10;

    private Sidebar sidebar;
    private BukkitTask countdownTask;
    private BukkitTask sidebarTask;

    public MatchSession(McGOGame game, McGORoom room) {
        this.game = game;
        this.room = room;
    }

    public McGOGame game() {
        return game;
    }

    public McGORoom room() {
        return room;
    }

    public MatchPhase phase() {
        return phase;
    }

    public String mode() {
        return room.mode == null ? "TDM" : room.mode;
    }

    public boolean isFfa() {
        return "FFA".equalsIgnoreCase(mode());
    }

    public UUID owner() {
        return owner;
    }

    public boolean isOwner(UUID uuid) {
        return owner != null && owner.equals(uuid);
    }

    public boolean transferSelecting() {
        return transferSelecting;
    }

    public void setTransferSelecting(boolean value) {
        this.transferSelecting = value;
    }

    public TeamColor teamOf(UUID uuid) {
        return teams.get(uuid);
    }

    public boolean isReady(UUID uuid) {
        return ready.contains(uuid);
    }

    public int teamCount(TeamColor team) {
        int count = 0;
        for (TeamColor value : teams.values()) {
            if (value == team) {
                count++;
            }
        }
        return count;
    }

    public List<PlayerExt> players() {
        return new ArrayList<>(game.getPlayers());
    }

    public String ownerName() {
        if (owner == null) {
            return "无";
        }
        Player player = Bukkit.getPlayer(owner);
        return player == null ? owner.toString().substring(0, 8) : player.getName();
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    public void start() {
        if (phase == MatchPhase.LIVE || phase == MatchPhase.COUNTDOWN) {
            return;
        }
        if (isFfa()) {
            beginLive();
            return;
        }
        phase = MatchPhase.COUNTDOWN;
        countdownSeconds = 10;
        ensureSidebar();
        countdownTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), () -> {
            if (phase != MatchPhase.COUNTDOWN) {
                return;
            }
            if (countdownSeconds <= 0) {
                beginLive();
                return;
            }
            for (PlayerExt player : players()) {
                player.player().showTitle(Title.title(
                        Component.text(countdownSeconds, NamedTextColor.GOLD),
                        Component.text("准备", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200))
                ));
            }
            countdownSeconds--;
        }, 0L, 20L);
    }

    private void beginLive() {
        if (phase == MatchPhase.ENDED) {
            return;
        }
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        phase = MatchPhase.LIVE;
        if (!isFfa()) {
            assignBalanced();
        }
        ensureSidebar();
        for (PlayerExt player : players()) {
            player.player().showTitle(Title.title(
                    Component.text("开始", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.text(isFfa() ? "自由击杀" : "祝好运", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(1), Duration.ofMillis(300))
            ));
        }
        updateSidebar();
    }

    public void stop() {
        phase = MatchPhase.ENDED;
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (sidebarTask != null) {
            sidebarTask.cancel();
            sidebarTask = null;
        }
        if (sidebar != null) {
            for (PlayerExt player : players()) {
                sidebar.detach(player.player());
            }
            sidebar = null;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null) {
            for (PlayerExt player : players()) {
                if (player.player().isOnline()) {
                    plugin.weaponService().removeMcgoItems(player.player());
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 玩家进出
    // ------------------------------------------------------------------

    public void onJoin(PlayerExt player) {
        if (owner == null) {
            owner = player.getUniqueId();
            player.player().sendMessage(Component.text("你成为了房主。", NamedTextColor.GOLD));
        }
        if (!isFfa() && phase == MatchPhase.LIVE) {
            assignTeam(player.getUniqueId());
        }
        ensureSidebar();
        if (sidebar != null) {
            sidebar.attach(player.player());
        }
        updateTab(player);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().removeMcgoItems(player.player());
            plugin.weaponService().items().giveDefaultLoadout(player.player(), plugin.weapons());
        }
        updateSidebar();
    }

    public void onLeave(PlayerExt player) {
        UUID uuid = player.getUniqueId();
        teams.remove(uuid);
        ready.remove(uuid);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && player.player().isOnline()) {
            plugin.weaponService().removeMcgoItems(player.player());
        }
        if (sidebar != null) {
            sidebar.detach(player.player());
        }
        if (owner != null && owner.equals(uuid)) {
            owner = players().stream()
                    .map(PlayerExt::getUniqueId)
                    .filter(id -> !id.equals(uuid))
                    .findFirst()
                    .orElse(null);
        }
        if (isFfa() && game.getState() == GameState.RUNNING && players().isEmpty()) {
            McGOPlugin current = McGOPlugin.getInstance();
            if (current != null && current.isEnabled()) {
                // 延迟一拍：让 MGC 先把离开流程走完，避免在自己的 leave 回调里结束对局。
                Bukkit.getScheduler().runTask(current, () -> {
                    if (game.getState() == GameState.RUNNING && game.getPlayers().isEmpty()) {
                        MCZJUGameCore.getGameManager().endGame(game);
                    }
                });
            }
        }
        updateSidebar();
    }

    // ------------------------------------------------------------------
    // 队伍/准备/房主
    // ------------------------------------------------------------------

    public void switchTeam(UUID uuid) {
        if (isFfa() || phase == MatchPhase.LIVE || phase == MatchPhase.ENDED) {
            return;
        }
        TeamColor current = teams.get(uuid);
        TeamColor next = current == null ? TeamColor.RED : current.opposite();
        if (teamCount(next) >= teamCap()) {
            return;
        }
        teams.put(uuid, next);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            updateTab(new PlayerExt(player));
        }
        if (player != null) {
            player.sendMessage(Component.text("已加入 " + next.displayName(), next.color()));
        }
        updateSidebar();
    }

    public void toggleReady(UUID uuid) {
        if (phase == MatchPhase.LIVE || phase == MatchPhase.ENDED) {
            return;
        }
        if (!ready.remove(uuid)) {
            ready.add(uuid);
        }
    }

    public void assignTeam(UUID uuid) {
        if (isFfa()) {
            return;
        }
        if (teamCount(TeamColor.RED) <= teamCount(TeamColor.BLUE)) {
            teams.put(uuid, TeamColor.RED);
        } else {
            teams.put(uuid, TeamColor.BLUE);
        }
    }

    public void assignBalanced() {
        if (isFfa()) {
            return;
        }
        for (PlayerExt player : players()) {
            assignTeam(player.getUniqueId());
        }
    }

    public void randomizeTeams() {
        if (isFfa()) {
            return;
        }
        teams.clear();
        List<PlayerExt> list = players();
        list.sort(Comparator.comparing(PlayerExt::getName));
        java.util.Collections.shuffle(list, random);
        for (int i = 0; i < list.size(); i++) {
            teams.put(list.get(i).getUniqueId(), i % 2 == 0 ? TeamColor.RED : TeamColor.BLUE);
        }
        updateSidebar();
    }

    public void balanceTeams() {
        if (isFfa()) {
            return;
        }
        int red = teamCount(TeamColor.RED);
        int blue = teamCount(TeamColor.BLUE);
        while (red - blue > 1) {
            UUID moved = firstPlayerOf(TeamColor.RED);
            if (moved == null) {
                break;
            }
            teams.put(moved, TeamColor.BLUE);
            red--;
            blue++;
        }
        while (blue - red > 1) {
            UUID moved = firstPlayerOf(TeamColor.BLUE);
            if (moved == null) {
                break;
            }
            teams.put(moved, TeamColor.RED);
            blue--;
            red++;
        }
        updateSidebar();
    }

    private UUID firstPlayerOf(TeamColor team) {
        for (Map.Entry<UUID, TeamColor> entry : teams.entrySet()) {
            if (entry.getValue() == team) {
                return entry.getKey();
            }
        }
        return null;
    }

    public void transferOwner(UUID target) {
        if (target == null || !game.getPlayers().stream().anyMatch(p -> p.getUniqueId().equals(target))) {
            return;
        }
        owner = target;
        transferSelecting = false;
        for (PlayerExt player : players()) {
            player.player().sendMessage(Component.text(ownerName() + " 成为了新房主。", NamedTextColor.GOLD));
        }
    }

    public long teamCap() {
        return room.teamCap == null ? 5L : Math.max(1L, Math.min(10L, room.teamCap));
    }

    // ------------------------------------------------------------------
    // 侧边栏
    // ------------------------------------------------------------------

    private void ensureSidebar() {
        if (sidebar != null) {
            return;
        }
        sidebar = new Sidebar("mcgo_sidebar", "<gold><b>McGO！！！！！");
        for (PlayerExt player : players()) {
            sidebar.attach(player.player());
        }
        if (sidebarTask == null) {
            sidebarTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), this::updateSidebar, 20L, 20L);
        }
    }

    private void updateTab(PlayerExt ext) {
        TeamColor team = teams.get(ext.getUniqueId());
        ext.player().playerListName(Component.text(
                ext.getName(), team == null ? NamedTextColor.WHITE : team.color()));
    }

    private void updateSidebar() {
        if (sidebar == null) {
            return;
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.text(modeName(), NamedTextColor.GOLD, TextDecoration.BOLD));
        lines.add(Sidebar.divider());
        lines.add(Component.text("阶段  " + phaseName(), NamedTextColor.GRAY));
        if (isFfa()) {
            lines.add(Component.text("在线  " + players().size(), NamedTextColor.WHITE));
        } else {
            lines.add(Component.text("红 " + teamCount(TeamColor.RED)
                    + "   蓝 " + teamCount(TeamColor.BLUE), NamedTextColor.WHITE));
        }
        lines.add(Component.text("房主  " + ownerName(), NamedTextColor.GRAY));
        lines.add(Sidebar.divider());
        lines.add(Component.text("mcgo", NamedTextColor.DARK_GRAY));
        sidebar.update(lines);
    }

    private String modeName() {
        return switch (mode().toUpperCase()) {
            case "FFA" -> "个人死斗";
            case "DEFUSE" -> "爆破";
            default -> "团队死斗";
        };
    }

    private String phaseName() {
        return switch (phase) {
            case WAITING -> "等待";
            case COUNTDOWN -> "倒计时 " + Math.max(0, countdownSeconds + 1);
            case LIVE -> "进行中";
            case ENDED -> "结束";
        };
    }
}
