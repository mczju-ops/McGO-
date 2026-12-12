package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.game.strategy.wait.DefaultGameWaitStrategy;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.game.mode.Mode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * McGO 的加入策略：
 * <ul>
 *   <li>普通加入：交给 DefaultGameWaitStrategy（max=20, min=1）；</li>
 *   <li>按房间模式二次限流：爆破/幽灵 10 人，其余 20 人（docs/design/13 §2.2）；</li>
 *   <li>把加入/离开同步给 {@link MatchSession}，用于侧边栏与队伍维护。</li>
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
        // 全局上限仍是 20（MGC 写死），但爆破/幽灵只要 10 人：
        // 在交给 MGC 之前先按模式拦一道，提示比默认的“房间已满”更准确。
        if (mcgoGame.getGameRoom() instanceof McGORoom room && room.mode != null) {
            Mode mode = Mode.fromRoomValueOrDefault(room.mode, Mode.TDM);
            if (mcgoGame.getPlayers().size() >= mode.maxPlayers()) {
                player.player().sendMessage(Component.text(
                        "该房间为 " + mode.displayName() + "（" + mode.maxPlayers() + " 人），已满",
                        NamedTextColor.RED));
                return false;
            }
        }
        boolean accepted = super.onPlayerJoin(player);
        if (!accepted) {
            return false;
        }
        MatchSession session = mcgoGame.session();
        if (session != null) {
            session.onJoin(player);
        }
        // FFA 也走 WAITING → 房主主动开始 → COUNTDOWN，不再首人进房自动开局。
        return true;
    }

    @Override
    public void onPlayerLeave(PlayerExt player) {
        // 先让 MGC 把人从 getPlayers() 里移除，再处理房主移交，否则会移交给正在离开的人。
        super.onPlayerLeave(player);
        MatchSession session = mcgoGame.session();
        if (session != null) {
            session.onLeave(player);
            // 未开局退出房间时 MGC 不一定会走对局内的清理路径，这里补一次 Tab 清理。
            session.clearTab(player.player());
        }
    }
}
