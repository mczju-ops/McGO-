package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.UUID;

/**
 * 死亡/复活（M3）：FFA/TDM 3s 后在等待点复活；爆破死亡先留在等待区，回合结束统一复活（M4 接）。
 */
public final class DeathService implements Listener {

    private final McGOPlugin plugin;

    public DeathService(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        McGOGame game = gameOf(victim);
        if (game == null || game.session() == null) {
            return;
        }
        MatchSession session = game.session();

        // 局内死亡不掉落；枪/刀由会话结束统一清理。
        event.setKeepInventory(true);
        event.setDroppedExp(0);
        event.getDrops().clear();

        session.markDead(victim.getUniqueId());
        UUID killer = plugin.weaponService() == null ? null : plugin.weaponService().lastDamager(victim);
        if (killer == null && victim.getKiller() != null) {
            killer = victim.getKiller().getUniqueId();
        }
        session.addKill(killer, victim.getUniqueId());
        if (plugin.weaponService() != null) {
            plugin.weaponService().clearDamager(victim);
        }

        if (session.isDefuse()) {
            // 爆破：死亡后不自动复活，等回合结束；先判是否全灭。
            session.onDefuseDeath(victim);
            return;
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (victim.isOnline()) {
                victim.spigot().respawn();
            }
        }, 60L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        McGOGame game = gameOf(player);
        if (game == null || game.session() == null) {
            return;
        }
        MatchSession session = game.session();
        event.setRespawnLocation(session.respawnLocation(player));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                session.prepareRespawn(player);
            }
        });
    }

    private McGOGame gameOf(Player player) {
        var game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo : null;
    }
}
