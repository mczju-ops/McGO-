package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.game.AbstractGame;
import com.github.mczjuops.mczjugamecore.game.AutoReconnect;
import com.github.mczjuops.mczjugamecore.game.GameMeta;
import com.github.mczjuops.mczjugamecore.game.strategy.wait.GameWaitStrategy;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.github.mczjuops.mczjugamecore.player.strategy.AbstractPlayerDeathStrategy;
import com.github.mczjuops.mczjugamecore.player.strategy.AbstractPlayerQuitStrategy;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.mode.Mode;
import org.bukkit.Material;

import java.util.List;

/**
 * McGO 对局类（M0 骨架）。
 *
 * <p>构造器由 MGC 反射调用，里面不要碰配置/世界；重活放 {@code onGameInit}/{@code onGameStart}。
 * 结束/中止必须由 {@code GameManager.endGame/abortGame} 触发，不能只调本类的方法。
 */
public final class McGOGame extends AbstractGame implements AutoReconnect {

    public static final String ID = "mcgo";

    private MatchSession session;

    public McGOGame() {
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public GameMeta getGameMeta() {
        return GameMeta.builder()
                .displayName("<gold>McGO！！！！！</gold>")
                .icon(Material.SPYGLASS)
                .author("_YamatoMaya_")
                .description(List.of("MC版CS", "来一把纯粹的瞄准"))
                .build();
    }

    @Override
    public GameWaitStrategy getGameWaitStrategy() {
        return new McgoWaitStrategy(this);
    }

    @Override
    public AbstractPlayerQuitStrategy getPlayerQuitStrategy() {
        return new McgoQuitStrategy(this);
    }

    @Override
    public AbstractPlayerDeathStrategy getPlayerDeathStrategy() {
        // 默认策略会取消死亡，射击玩法必须换成放行策略。
        return new McgoDeathStrategy(this);
    }

    /** M1 的会话层；onGameInit 之后才非空。 */
    public MatchSession session() {
        return session;
    }

    @Override
    protected boolean onGameInit() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || !(getGameRoom() instanceof McGORoom room)) {
            return false;
        }
        try {
            this.session = new MatchSession(this, room);
        } catch (IllegalArgumentException error) {
            plugin.getLogger().severe("McGO 开局失败：房间 " + roomName() + " 的模式无效（"
                    + room.mode + "）：" + error.getMessage());
            this.session = null;
            return false;
        }
        if (plugin.config().debug()) {
            plugin.getLogger().info("McGO 对局初始化：房间=" + roomName() + " 模式=" + session.modeType());
        }
        if (!RoomModes.allows(room, session.modeType())) {
            // 只告警不拒绝：老房间可能还没绑新点位，直接拒绝开局会让现场很难受。
            plugin.getLogger().warning("房间 " + roomName() + " 的模式 " + session.modeType()
                    + " 不在白名单内（可用：" + RoomModes.describe(room) + "），请检查绑定点位或房间设置");
        }
        return true;
    }

    @Override
    protected void onGameStart() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().info("McGO 对局开始：房间=" + roomName());
        }
        if (session != null) {
            session.start();
        }
    }

    @Override
    protected void onGameCancel() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().info("McGO 对局取消（等待阶段）：房间=" + roomName());
        }
        if (session != null) {
            session.stop();
            session = null;
        }
    }

    @Override
    protected void onGameAbort() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        // 关服时 MGC 可能在 McGO 已 disabled 之后回调；这里只做不依赖调度器的清理，
        // 不要因为 isEnabled()=false 就跳过清场（否则实体/状态会残留到重启）。
        if (plugin != null && plugin.isEnabled()) {
            plugin.getLogger().info("McGO 对局中止：房间=" + roomName());
        }
        if (session != null) {
            session.stop();
            session = null;
        }
    }

    @Override
    protected void onGameEnd() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().info("McGO 对局结束：房间=" + roomName());
        }
        if (session != null) {
            session.stop();
            session = null;
        }
    }

    @Override
    public boolean onPlayerMidJoin(PlayerExt player) {
        // 中途加入不走 wait strategy，容量得在这里再挡一次（按模式 maxPlayers，目前全为 20）。
        if (getGameRoom() instanceof McGORoom room) {
            Mode mode = Mode.fromRoomValueOrDefault(room.mode, Mode.TDM);
            if (getPlayers().size() > mode.maxPlayers()) {
                player.player().sendMessage(net.kyori.adventure.text.Component.text(
                        "该房间为 " + mode.displayName() + "（" + mode.maxPlayers() + " 人），已满",
                        net.kyori.adventure.text.format.NamedTextColor.RED));
                return false;
            }
        }
        // M1 先允许所有中途加入；M3/M4 按模式细分（爆破中途加入只给观战）。
        if (session != null) {
            session.onJoin(player);
        }
        return true;
    }

    private String roomName() {
        return getGameRoom() == null ? "unknown" : getGameRoom().getRoomName();
    }
}
