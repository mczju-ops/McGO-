package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.github.mczjuops.mczjugamecore.player.strategy.AbstractPlayerDeathStrategy;
import org.bukkit.event.entity.PlayerDeathEvent;

/**
 * McGO 的死亡策略：**不取消死亡事件**。
 *
 * <p>MGC 默认的 {@code DefaultPlayerDeathStrategy} 会 `setCancelled(true)` + `setNoDamageTicks(10)`，
 * 玩家根本不会真的死亡/进入复活流程；射击玩法必须放行，统计与复活由 {@link DeathService} 处理。
 */
public final class McgoDeathStrategy extends AbstractPlayerDeathStrategy {

    public McgoDeathStrategy(McGOGame game) {
        super(game);
    }

    @Override
    public void onPlayerDeath(PlayerExt player, PlayerDeathEvent event) {
        // 只负责放行；不掉落/统计/复活在 DeathService 中处理。
    }
}
