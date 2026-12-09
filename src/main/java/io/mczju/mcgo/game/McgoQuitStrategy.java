package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.github.mczjuops.mczjugamecore.player.strategy.PlayerQuitReason;
import com.github.mczjuops.mczjugamecore.player.strategy.impl.DefaultPlayerQuitStrategy;
import io.mczju.mcgo.McGOPlugin;

/**
 * 退出/掉线统一清理：先摘掉 McGO 物品与会话状态，再交给 MGC 默认策略。
 *
 * <p>不清理会出现在"带枪出房间"的问题；只删自己的 PDC 物品，不碰大厅道具。
 */
public final class McgoQuitStrategy extends DefaultPlayerQuitStrategy {

    private final McGOGame mcgoGame;

    public McgoQuitStrategy(McGOGame game) {
        super(game);
        this.mcgoGame = game;
    }

    @Override
    public void onPlayerQuit(PlayerExt player, PlayerQuitReason reason) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled()) {
            // 关服时 McGO 已 disabled，默认策略可能再注册任务；这里直接跳过。
            return;
        }
        if (player.player().isOnline()) {
            if (plugin.weaponService() != null) {
                plugin.weaponService().removeMcgoItems(player.player());
            }
            if (plugin.armorService() != null) {
                plugin.armorService().remove(player.player());
            }
        }
        MatchSession session = mcgoGame.session();
        if (session != null) {
            session.onLeave(player);
        }
        super.onPlayerQuit(player, reason);
        if (reason == PlayerQuitReason.COMMAND_QUIT) {
            String roomName = mcgoGame.getGameRoom() == null ? null : mcgoGame.getGameRoom().getRoomName();
            org.bukkit.Location target = null;
            if (roomName != null && plugin.roomBindings() != null) {
                var binding = plugin.roomBindings().get(roomName);
                if (binding != null) {
                    target = binding.returnPoint;
                }
            }
            if (target == null && mcgoGame.getGameRoom() instanceof McGORoom room) {
                target = room.returnLocation;
            }
            if (target != null && target.getWorld() != null) {
                org.bukkit.Location finalTarget = target;
                org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.player().isOnline()) {
                        player.player().teleport(finalTarget);
                    }
                });
            }
        }
    }
}
