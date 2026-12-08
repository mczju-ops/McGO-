package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.game.AbstractGame;
import com.github.mczjuops.mczjugamecore.game.GameMeta;
import com.github.mczjuops.mczjugamecore.game.MidGameJoinable;
import com.github.mczjuops.mczjugamecore.game.strategy.wait.DefaultGameWaitStrategy;
import com.github.mczjuops.mczjugamecore.game.strategy.wait.GameWaitStrategy;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import org.bukkit.Material;

import java.util.List;

/**
 * McGO 对局类（M0 骨架）。
 *
 * <p>构造器由 MGC 反射调用，里面不要碰配置/世界；重活放 {@code onGameInit}/{@code onGameStart}。
 * 结束/中止必须由 {@code GameManager.endGame/abortGame} 触发，不能只调本类的方法。
 */
public final class McGOGame extends AbstractGame implements MidGameJoinable {

    public static final String ID = "mcgo";

    public McGOGame() {
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public GameMeta getGameMeta() {
        return GameMeta.builder()
                .displayName("McGO！！！！！")
                .icon(Material.CROSSBOW)
                .author("_YamatoMaya_")
                .description(List.of("MC版CS", "来一把纯粹的瞄准"))
                .build();
    }

    @Override
    public GameWaitStrategy getGameWaitStrategy() {
        // M0：最多 20 人、最少 1 人；FFA 的"进人即开"在 M1 用自定义策略替换。
        return new DefaultGameWaitStrategy(this, 20, 1);
    }

    @Override
    protected boolean onGameInit() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null) {
            return false;
        }
        if (plugin.config().debug()) {
            plugin.getLogger().info("McGO 对局初始化：房间=" + roomName());
        }
        return true;
    }

    @Override
    protected void onGameStart() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().info("McGO 对局开始：房间=" + roomName());
        }
    }

    @Override
    protected void onGameCancel() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().info("McGO 对局取消（等待阶段）：房间=" + roomName());
        }
    }

    @Override
    protected void onGameAbort() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        // 关服时 MGC 可能在 McGO 已 disabled 之后回调；此时不要碰调度器/配置。
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }
        plugin.getLogger().info("McGO 对局中止：房间=" + roomName());
    }

    @Override
    protected void onGameEnd() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().info("McGO 对局结束：房间=" + roomName());
        }
    }

    @Override
    public boolean onPlayerMidJoin(PlayerExt player) {
        // M0 先允许所有中途加入；M3 按模式细分（FFA 直接参战、TDM 直接参战、爆破只观战）。
        return true;
    }

    private String roomName() {
        return getGameRoom() == null ? "unknown" : getGameRoom().getRoomName();
    }
}
