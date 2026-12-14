package io.mczju.mcgo.game.ghost;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.InvisibilityParticles;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.mode.Mode;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 幽灵模式的隐身（docs/design/13 §4.4）。
 *
 * <p>硬约束：**不用无限 INVISIBILITY 药水**（会写进 playerdata，restoreSnapshot 不清 → 永久隐身）。
 * 用 {@code player.setInvisible(true)} 的会话级状态，并在退出/死亡/回合结束/关服四条链显式还原。
 *
 * <p>破绽：疾跑显形、受伤显形（1 秒），停下/1 秒后自动恢复。
 */
public final class GhostService implements Listener {

    private final McGOPlugin plugin;
    /** 当前处于隐身的进攻方。 */
    private final Set<UUID> tracked = ConcurrentHashMap.newKeySet();
    /** 显形截止 tick（受伤/疾跑后 1 秒）。 */
    private final Map<UUID, Long> revealedUntil = new ConcurrentHashMap<>();
    /** 上次粒子判定位置：只有位移才生成粒子。 */
    private final Map<UUID, Location> lastPositions = new ConcurrentHashMap<>();
    /** 下次允许生成粒子的 tick（降低频率）。 */
    private final Map<UUID, Long> nextParticleTick = new ConcurrentHashMap<>();
    private BukkitTask task;

    public GhostService(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    /** 回合开始：进攻方隐身、防守方显形，并确保 tick 任务在跑。 */
    public void beginRound(MatchSession session) {
        if (session == null || session.modeType() != Mode.GHOST) {
            return;
        }
        for (var ext : session.players()) {
            Player player = ext.player();
            if (player == null || !player.isOnline()) {
                continue;
            }
            if (session.isAttacker(ext.getUniqueId())) {
                tracked.add(ext.getUniqueId());
                lastPositions.remove(ext.getUniqueId());
                nextParticleTick.remove(ext.getUniqueId());
                player.setInvisible(true);
                setSpeed(player, 3); // 幽灵 IV
            } else {
                tracked.remove(ext.getUniqueId());
                player.setInvisible(false);
                setSpeed(player, 1); // 防守方仍为速度 II
            }
        }
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 5L);
        }
    }

    /** 每回合装备：进攻方只发刀、防守方补拆弹器。 */
    public void prepare(Player player, MatchSession session) {
        if (player == null || session == null || session.modeType() != Mode.GHOST) {
            return;
        }
        if (session.isAttacker(player.getUniqueId())) {
            GhostKit.applyAttacker(plugin, player);
            player.setInvisible(true);
            tracked.add(player.getUniqueId());
            lastPositions.remove(player.getUniqueId());
            nextParticleTick.remove(player.getUniqueId());
            setSpeed(player, 3); // 幽灵 IV
        } else {
            GhostKit.applyDefender(plugin, session, player);
            player.setInvisible(false);
            tracked.remove(player.getUniqueId());
            setSpeed(player, 1); // 防守方仍为速度 II
        }
    }

    /** 幽灵进攻方速度 IV，防守方速度 II；先移除旧速度，避免 add 不降级。 */
    private void setSpeed(Player player, int amplifier) {
        player.removePotionEffect(PotionEffectType.SPEED);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, -1, amplifier,
                false, false, true));
    }

    public void onDeath(Player player) {
        if (player == null) {
            return;
        }
        revealedUntil.remove(player.getUniqueId());
        tracked.remove(player.getUniqueId());
        lastPositions.remove(player.getUniqueId());
        nextParticleTick.remove(player.getUniqueId());
        player.setInvisible(false);
    }

    public void forget(Player player) {
        if (player == null) {
            return;
        }
        revealedUntil.remove(player.getUniqueId());
        tracked.remove(player.getUniqueId());
        lastPositions.remove(player.getUniqueId());
        nextParticleTick.remove(player.getUniqueId());
        player.setInvisible(false);
    }

    /** 回合结束 / 对局结束：所有人显形并停任务。 */
    public void endRound(MatchSession session) {
        for (UUID uuid : tracked) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.setInvisible(false);
            }
        }
        tracked.clear();
        revealedUntil.clear();
        lastPositions.clear();
        nextParticleTick.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public void shutdown() {
        endRound(null);
    }

    private void tick() {
        if (tracked.isEmpty()) {
            return;
        }
        long now = Bukkit.getCurrentTick();
        for (UUID uuid : tracked) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                tracked.remove(uuid);
                continue;
            }
            boolean reveal = GhostReveal.shouldReveal(revealedUntil.getOrDefault(uuid, 0L), now);
            player.setInvisible(!reveal);
            Location current = player.getLocation();
            Location previous = lastPositions.put(uuid, current.clone());
            if (!reveal && InvisibilityParticles.moved(previous, current)
                    && now >= nextParticleTick.getOrDefault(uuid, 0L)) {
                InvisibilityParticles.ghost(player);
                int interval = InvisibilityParticles.intervalTicks(false, player.isSneaking());
                nextParticleTick.put(uuid, now + interval);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && tracked.contains(player.getUniqueId())) {
            // 受伤显形 1 秒，给防守方一个反馈窗口。
            revealedUntil.put(player.getUniqueId(), Bukkit.getCurrentTick() + 20L);
            player.setInvisible(false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        forget(event.getPlayer());
    }
}
