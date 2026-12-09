package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.game.GameState;
import com.github.mczjuops.mczjugamecore.game.strategy.wait.DefaultGameWaitStrategy;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import org.bukkit.Bukkit;

/**
 * McGO 的加入策略：
 * <ul>
 *   <li>普通加入：交给 DefaultGameWaitStrategy（max=20, min=1）；</li>
 *   <li>FFA：第一个玩家进房就自动开局，不等房主点开始；</li>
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
        boolean accepted = super.onPlayerJoin(player);
        if (!accepted) {
            return false;
        }
        MatchSession session = mcgoGame.session();
        if (session != null) {
            session.onJoin(player);
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (session != null && session.isFfa() && game.getState() == GameState.WAITING
                && plugin != null && plugin.isEnabled()) {
            // 不能在本 tick 直接 startGame（MGC 还在 join 流程里），下一 tick 再开。
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (game.getState() == GameState.WAITING) {
                    startGame();
                }
            });
        }
        return true;
    }

    @Override
    public void onPlayerLeave(PlayerExt player) {
        // 先让 MGC 把人从 getPlayers() 里移除，再处理房主移交，否则会移交给正在离开的人。
        super.onPlayerLeave(player);
        MatchSession session = mcgoGame.session();
        if (session != null) {
            session.onLeave(player);
        }
    }
}
