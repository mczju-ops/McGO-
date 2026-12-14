package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.github.mczjuops.mczjugamecore.player.strategy.PlayerQuitReason;
import com.github.mczjuops.mczjugamecore.player.strategy.impl.DefaultPlayerQuitStrategy;
import io.mczju.mcgo.McGOPlugin;

/**
 * 退出/掉线统一清理：先摘掉 McGO 物品与会话状态，再决定是否交给 MGC 默认策略。
 *
 * <p>不清理会出现在"带枪出房间"的问题；只删自己的 PDC 物品，不碰大厅道具。
 *
 * <p>2026-12-13：MGC 的 {@code DefaultPlayerQuitStrategy} 就是 {@code abortGame}，
 * 旧代码只对 FFA 做“还有人就保留房间”，导致其它模式一人退出整房解散。
 * 现在所有模式统一：还有别的在线真人就不 abort；只有最后一人退出才释放房间。
 * 这也让 MGC 原生 {@code AutoReconnect} 有原局可回。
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
        if (plugin.locatorBar() != null) {
            // 先恢复定位栏；session 可能已被清空，不能在 onLeave 里才处理。
            plugin.locatorBar().restore(player.player());
        }
        MatchSession session = mcgoGame.session();
        if (player.player().isOnline()) {
            // 先删该玩家旧尸体，再处理“携带者掉线生成带包尸体”，避免刚生成的包尸被顺手删掉。
            if (plugin.corpseService() != null) {
                plugin.corpseService().cleanupForOwner(player.getUniqueId());
            }
            boolean hadBomb = plugin.bombService() != null
                    && plugin.bombService().isBomb(player.player().getInventory().getItem(4));
            if (plugin.bombService() != null) {
                plugin.bombService().onCarrierQuit(player.player());
            }
            if (!hadBomb && plugin.corpseService() != null) {
                // 非携带者退出也生成尸体；携带者已由 onCarrierQuit 处理。
                plugin.corpseService().spawnQuitCorpse(player.player(), session);
            }
            if (plugin.bombService() != null) {
                plugin.bombService().removeItems(player.player());
            }
            if (plugin.weaponService() != null) {
                plugin.weaponService().removeMcgoItems(player.player());
            }
            if (plugin.grenades() != null) {
                plugin.grenades().removeItems(player.player());
            }
            if (plugin.armorService() != null) {
                plugin.armorService().remove(player.player());
            }
            io.mczju.mcgo.ui.GameMenu.remove(player.player());
        }
        if (session != null) {
            session.onLeave(player);
        }
        // MGC 默认退出策略会 abortGame（整房关闭）。所有模式统一：只要还有别的在线真人，
        // 就不 abort，让房间继续；只有真的没人了才交给 MGC 释放房间。
        // 不只看 session：MGC 在调用策略前已经从 playerGameMap 移除玩家，session 可能已被清空。
        boolean hasOther = mcgoGame.getPlayers().stream()
                .anyMatch(p -> !p.getUniqueId().equals(player.getUniqueId()))
                || (session != null && session.players().stream()
                .anyMatch(p -> !p.getUniqueId().equals(player.getUniqueId())));
        if (plugin.config().debug()) {
            plugin.getLogger().info("McGO 退出：玩家=" + player.getName()
                    + " 原因=" + reason + " 剩余=" + hasOther
                    + " 保留房间=" + hasOther);
        }
        if (!hasOther) {
            super.onPlayerQuit(player, reason);
        }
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
