package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import io.papermc.paper.event.player.AsyncChatEvent;

/** 爆破/对局内观战者不能发言，但能看到所有聊天。 */
public final class SpectatorChatListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() != GameMode.SPECTATOR) {
            return;
        }
        var game = new PlayerExt(player).getGame();
        if (game instanceof McGOGame) {
            event.setCancelled(true);
        }
    }
}
