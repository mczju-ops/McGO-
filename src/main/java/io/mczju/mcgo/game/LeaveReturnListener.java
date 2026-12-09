package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

/** 兼容 /mgc leave：指令执行后把玩家送到房间绑定的 return 点。 */
public final class LeaveReturnListener implements Listener {

    private final McGOPlugin plugin;

    public LeaveReturnListener(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage().toLowerCase();
        if (!message.equals("/mgc leave") && !message.startsWith("/mgc leave ")) {
            return;
        }
        Player player = event.getPlayer();
        var game = new PlayerExt(player).getGame();
        if (!(game instanceof McGOGame mcgo) || mcgo.getGameRoom() == null) {
            return;
        }
        String roomName = mcgo.getGameRoom().getRoomName();
        Location target = null;
        if (plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(roomName);
            if (binding != null) {
                target = binding.returnPoint;
            }
        }
        if (target == null && mcgo.getGameRoom() instanceof McGORoom room) {
            target = room.returnLocation;
        }
        if (target == null) {
            return;
        }
        Location finalTarget = target;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                player.teleport(finalTarget);
            }
        }, 2L);
    }
}
