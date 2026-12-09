package io.mczju.mcgo.game;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashSet;

/**
 * 仅对敌人隐藏头顶名称。
 *
 * <p>Bukkit 的 Team.NAME_TAG_VISIBILITY 是“客户端按自己收到的 Scoreboard 渲染”的，
 * 因此给每个观察者使用自己的 Scoreboard（MGC Sidebar 已经按玩家创建），
 * 把队友放进 ALWAYS、敌人放进 NEVER 两个 Team，即可做到只对敌人隐身。
 * 不隐藏玩家实体、不影响 Tab 列表。
 */
public final class NameTagService {

    private static final String VISIBLE = "mcgo_nt_v";
    private static final String HIDDEN = "mcgo_nt_h";

    public void refreshAll(MatchSession session) {
        if (session == null) {
            return;
        }
        for (var ext : session.players()) {
            refresh(ext.player(), session);
        }
    }

    private void refresh(Player viewer, MatchSession session) {
        if (viewer == null || !viewer.isOnline()) {
            return;
        }
        Scoreboard board = viewer.getScoreboard();
        var manager = Bukkit.getScoreboardManager();
        if (manager == null || board == manager.getMainScoreboard()) {
            // 不往全局主计分板加 Team，避免影响大厅/别的玩法。
            return;
        }
        Team visible = team(board, VISIBLE, Team.OptionStatus.ALWAYS);
        Team hidden = team(board, HIDDEN, Team.OptionStatus.NEVER);
        clear(visible);
        clear(hidden);

        boolean spectator = session.isSpectator(viewer.getUniqueId());
        var viewerTeam = session.teamOf(viewer.getUniqueId());
        for (var ext : session.players()) {
            Player target = ext.player();
            if (target == null || !target.isOnline()) {
                continue;
            }
            boolean sameTeam = !session.isFfa()
                    && viewerTeam != null && viewerTeam == session.teamOf(target.getUniqueId());
            if (spectator || target.getUniqueId().equals(viewer.getUniqueId()) || sameTeam) {
                visible.addEntry(target.getName());
            } else {
                hidden.addEntry(target.getName());
            }
        }
    }

    private Team team(Scoreboard board, String name, Team.OptionStatus visibility) {
        Team team = board.getTeam(name);
        if (team == null) {
            team = board.registerNewTeam(name);
        }
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, visibility);
        return team;
    }

    private void clear(Team team) {
        for (String entry : new HashSet<>(team.getEntries())) {
            team.removeEntry(entry);
        }
    }
}
