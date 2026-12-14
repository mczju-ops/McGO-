package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.game.strategy.wait.DefaultGameWaitStrategy;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.github.mczjuops.mczjugamecore.player.party.Party;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.mode.Mode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * McGO 的加入策略：
 * <ul>
 *   <li>普通加入：交给 DefaultGameWaitStrategy（max=20, min=2）；</li>
 *   <li>按房间模式二次限流：目前各模式上限均为 20 人（爆破/幽灵 2026-12-12 取消 10 人限制）；</li>
 *   <li>把加入/离开同步给 {@link MatchSession}，用于侧边栏与队伍维护。</li>
 * </ul>
 *
 * <p>2026-12-13 修复两个生命周期漏口：
 * <ul>
 *   <li>最后一人离开时，super 会先 cancelGame 把 {@code game.session()} 置空；
 *       必须先拿住 session 做清理，否则 Tab 会残留到大厅；</li>
 *   <li>MGC 的队伍加入只调用 {@code onPartyJoin}，不会回调 {@code onPlayerJoin}；
 *       不覆写它，队伍进房后 {@code MatchSession.onJoin} 一次都不会执行，房间没有房主。</li>
 * </ul>
 */
public final class McgoWaitStrategy extends DefaultGameWaitStrategy {

    private final McGOGame mcgoGame;

    public McgoWaitStrategy(McGOGame game) {
        // FFA 由下面的“第一人进房直接 startGame()”绕过 tryStart，所以 min=2 不影响 FFA；
        // TDM/爆破至少 1v1（02 §1、03 §3.4）。
        super(game, 20, 2);
        this.mcgoGame = game;
    }

    @Override
    public boolean onPlayerJoin(PlayerExt player) {
        // 全局上限仍是 20（MGC 写死）；按模式 maxPlayers 再拦一道，提示比默认的“房间已满”更准确。
        // 2026-12-12 起爆破/幽灵也恢复到 20 人，这个分支目前对所有模式等价于全局上限。
        if (tooManyPlayers()) {
            player.player().sendMessage(Component.text(
                    "该房间为 " + mode().displayName() + "（" + mode().maxPlayers() + " 人），已满",
                    NamedTextColor.RED));
            return false;
        }
        MatchSession session = mcgoGame.session();
        if (session == null) {
            player.player().sendMessage(Component.text("房间尚未初始化，请稍后再试。", NamedTextColor.RED));
            return false;
        }
        // 先让会话接住玩家，再交给 super：
        // super 在满员时会同步 startGame()，如果反过来，第 20 人/整队会漏出 matchRoster。
        session.onJoin(player);
        boolean accepted = super.onPlayerJoin(player);
        if (!accepted) {
            session.onLeave(player);
            return false;
        }
        return true;
    }

    /**
     * MGC 的队伍加入入口：DefaultGameManager 已经对每个成员 joinGame，然后只调用本方法，
     * 不会再回调 {@link #onPlayerJoin(PlayerExt)}。必须在这里把整队同步进 MatchSession。
     */
    @Override
    public boolean onPartyJoin(Party party) {
        if (party == null || party.getLeader() == null) {
            return false;
        }
        // 注意：MGC 在调用本方法前已经把整队 joinGame 了，getPlayers() 已包含队伍；
        // 不能再加 party.size()，否则会误判超员。
        if (tooManyPlayers()) {
            party.sender().warn("该房间为 " + mode().displayName()
                    + "（" + mode().maxPlayers() + " 人），队伍人数超出上限");
            return false;
        }
        MatchSession session = mcgoGame.session();
        if (session == null) {
            party.sender().warn("房间尚未初始化，队伍无法加入。");
            return false;
        }
        // 队长先入会话：owner == null 时第一人自动成为房主，保证空房整队加入时队长是房主。
        session.onJoin(party.getLeader());
        for (PlayerExt member : party.getMembers()) {
            session.onJoin(member);
        }
        // 交给 MGC 做加入提示/满员开局；失败时回滚会话，避免留下半队幽灵成员。
        boolean accepted = super.onPartyJoin(party);
        if (!accepted) {
            session.onLeave(party.getLeader());
            for (PlayerExt member : party.getMembers()) {
                session.onLeave(member);
            }
        }
        return accepted;
    }

    @Override
    public void onPlayerLeave(PlayerExt player) {
        // 必须先拿住 session：最后一人离开时 super 会 cancelGame → session.stop() → game.session()=null。
        // 顺序反过来会跳过 clearTab，Tab 的页眉/页脚/房间前缀就会留在大厅。
        MatchSession session = mcgoGame.session();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.locatorBar() != null) {
            // session 可能因为最后一人离开已经没了；定位栏清理不能只依赖 session。
            plugin.locatorBar().restore(player.player());
        }
        if (session != null) {
            session.onLeave(player);
            session.clearTab(player.player());
        }
        super.onPlayerLeave(player);
    }

    private Mode mode() {
        if (mcgoGame.getGameRoom() instanceof McGORoom room && room.mode != null) {
            return Mode.fromRoomValueOrDefault(room.mode, Mode.TDM);
        }
        return Mode.TDM;
    }

    /**
     * 是否超出房间人数上限。
     *
     * <p>MGC 在调用 onPlayerJoin/onPartyJoin 之前已经把玩家/整队 joinGame 了，
     * {@code getPlayers()} 已包含本次加入者，所以这里只能判 {@code >}，不能再加人数。
     */
    private boolean tooManyPlayers() {
        return mcgoGame.getPlayers().size() > mode().maxPlayers();
    }
}
