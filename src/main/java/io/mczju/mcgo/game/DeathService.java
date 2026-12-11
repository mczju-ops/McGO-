package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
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

        // 局内使用自定义击杀播报，屏蔽原版 "XX died"。
        event.deathMessage(null);
        // 局内死亡不掉落；枪/刀由会话结束统一清理。
        event.setKeepInventory(true);
        event.setDroppedExp(0);
        event.getDrops().clear();

        // 生化里已经永久出局的僵尸再吃到伤害时，不要再播击杀、不要再走一遍出局流程。
        if (session.isBio() && session.isBioEliminated(victim.getUniqueId())) {
            return;
        }

        session.markDead(victim.getUniqueId());
        UUID killer = plugin.weaponService() == null ? null : plugin.weaponService().lastDamager(victim);
        if (killer == null && victim.getKiller() != null) {
            killer = victim.getKiller().getUniqueId();
        }
        session.addKill(killer, victim.getUniqueId());
        String weapon = session.weaponOf(victim.getUniqueId());
        boolean headshot = session.consumeHeadshot(victim.getUniqueId());
        session.broadcastKill(killer, victim.getUniqueId(), weapon, headshot);

        if (session.isBio()) {
            // 生化：必须先判「最后一击来源」再清，否则刀杀会被当成普通死亡而复活。
            session.onBioDeath(victim);
            if (plugin.weaponService() != null) {
                plugin.weaponService().clearDamager(victim);
            }
            return;
        }
        if (plugin.weaponService() != null) {
            plugin.weaponService().clearDamager(victim);
        }

        if (session.isDefuse()) {
            // 爆破：先判全灭，再立刻回等待区复活（02 §5.6：死亡自动复活在等待区）。
            session.onDefuseDeath(victim);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (victim.isOnline() && session.phase() != MatchPhase.ENDED) {
                    victim.spigot().respawn();
                }
            }, 1L);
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
        // 爆破：本回合死亡后变旁观者（不再 TP 到等待区走来走去），下一回合准备再复活。
        if (session.isDefuse() && session.isDead(player.getUniqueId())) {
            Location spectator = session.spectatorPoint(player);
            event.setRespawnLocation(spectator != null ? spectator : session.respawnLocation(player));
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && session.phase() != MatchPhase.ENDED) {
                    player.setGameMode(GameMode.SPECTATOR);
                }
            });
            return;
        }
        event.setRespawnLocation(session.respawnLocation(player));
        if (!session.isDefuse()) {
            // 死斗/TDM 复活后恢复可被命中；爆破的 dead 要留到下一回合准备。
            session.clearDead(player.getUniqueId());
        }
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
