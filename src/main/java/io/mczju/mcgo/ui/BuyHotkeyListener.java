package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.game.MatchPhase;
import io.mczju.mcgo.game.McGOGame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;

/** 爆破准备阶段按 Q（丢弃键）直接打开购买，不真的丢东西。 */
public final class BuyHotkeyListener implements Listener {

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        var game = new PlayerExt(player).getGame();
        if (!(game instanceof McGOGame mcgo) || mcgo.session() == null) {
            return;
        }
        var session = mcgo.session();
        if (!session.isDefuse() || session.phase() != MatchPhase.PREP) {
            return;
        }
        event.setCancelled(true);
        BuyMenu.open(player, mcgo, "PISTOL");
    }
}
