package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.game.McGOGame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** 右键 8 号槽的 McGO 菜单罗盘。 */
public final class GameMenuListener implements Listener {

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        if (!GameMenu.isMenuItem(event.getItem())) {
            return;
        }
        Player player = event.getPlayer();
        var game = new PlayerExt(player).getGame();
        if (game instanceof McGOGame mcgo && mcgo.session() != null) {
            event.setCancelled(true);
            // 8 号位罗盘直接进入队伍面板（所有玩家都可查看）。
            TeamMenu.open(player, mcgo);
        }
    }
}
