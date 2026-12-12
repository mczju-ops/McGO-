package io.mczju.mcgo.economy;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.player.McGOPlayerData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 局外 Go 币唯一写入口：上限、负数保护、60s 结算去重、0 击杀连败、审计日志。
 *
 * <p>禁止在其它类里直接改 {@code McGOPlayerData.goCoins}。
 */
public final class GoCoinService implements Listener {

    private final McGOPlugin plugin;
    private final Map<UUID, Long> lastRewardAt = new HashMap<>();

    public GoCoinService(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    public McGOPlayerData data(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            try {
                McGOPlayerData data = new PlayerExt(online).getData(McGOPlayerData.class);
                if (data != null) {
                    data.ensureDefaults();
                    return data;
                }
            } catch (RuntimeException ignored) {
                // 档案还没加载完时退回 PlayerDataManager。
            }
        }
        try {
            var raw = MCZJUGameCore.getPlayerDataManager()
                    .getPlayerData(McGOGame.ID, uuid.toString());
            if (raw instanceof McGOPlayerData data) {
                data.ensureDefaults();
                return data;
            }
        } catch (RuntimeException e) {
            plugin.getLogger().warning("读取 Go 币档案失败 " + uuid + "：" + e.getMessage());
        }
        return null;
    }

    public void ensure(Player player) {
        McGOPlayerData data = data(player.getUniqueId());
        if (data != null) {
            data.ensureDefaults();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                ensure(player);
                McGOPlayerData data = data(player.getUniqueId());
                if (data != null && !player.getName().equals(data.lastKnownName)) {
                    data.lastKnownName = player.getName();
                    data.touch();
                }
            }
        });
    }

    public long balance(UUID uuid) {
        McGOPlayerData data = data(uuid);
        return data == null ? 0 : data.goCoins;
    }

    /** 通用加币（商店退款/管理命令）；不做 60s 结算去重。 */
    public boolean add(UUID uuid, long amount, String reason) {
        if (amount <= 0) {
            return false;
        }
        McGOPlayerData data = data(uuid);
        if (data == null) {
            return false;
        }
        long before = data.goCoins;
        data.goCoins = GoCoinRules.add(before, amount);
        data.touch();
        audit(uuid, amount, before, data.goCoins, reason);
        return data.goCoins > before;
    }

    /** 商店消费；余额不足返回 false。 */
    public boolean spend(UUID uuid, long amount, String reason) {
        if (amount <= 0) {
            return false;
        }
        McGOPlayerData data = data(uuid);
        if (data == null || data.goCoins < amount) {
            return false;
        }
        long before = data.goCoins;
        data.goCoins -= amount;
        data.touch();
        audit(uuid, -amount, before, data.goCoins, reason);
        return true;
    }

    /** TDM/爆破结算；同一玩家 60s 内只结算一次，连续 3 局 0 击杀不发。 */
    public long rewardMatch(UUID uuid, int kills, boolean win, String reason) {
        McGOPlayerData data = data(uuid);
        if (data == null) {
            return 0;
        }
        if (kills <= 0) {
            data.zeroKillStreak++;
        } else {
            data.zeroKillStreak = 0;
        }
        data.touch();
        if (GoCoinRules.zeroKillBlocks(data.zeroKillStreak)) {
            plugin.getLogger().info("Go 币跳过 " + nameOf(uuid) + "：连续 "
                    + data.zeroKillStreak + " 局 0 击杀");
            return 0;
        }
        long now = System.currentTimeMillis();
        Long last = lastRewardAt.get(uuid);
        if (last != null && now - last < GoCoinRules.SETTLE_COOLDOWN_MILLIS) {
            return 0;
        }
        long amount = GoCoinRules.matchReward(win);
        long before = data.goCoins;
        data.goCoins = GoCoinRules.add(before, amount);
        data.touch();
        lastRewardAt.put(uuid, now);
        audit(uuid, amount, before, data.goCoins, reason);
        return amount;
    }

    /**
     * 生化完成一局：固定 1000，不判 0 击杀连败（僵尸可能整局 0 击杀）。
     * 由 finishBioMatch 在正常结算时调用；中止/退出不发。
     */
    public long rewardBioMatch(UUID uuid, String reason) {
        McGOPlayerData data = data(uuid);
        if (data == null) {
            return 0;
        }
        long amount = GoCoinRules.BIO_MATCH_COMPLETE;
        long before = data.goCoins;
        data.goCoins = GoCoinRules.add(before, amount);
        data.touch();
        audit(uuid, amount, before, data.goCoins, reason);
        return amount;
    }

    /** FFA 每满 3 分钟发一次；离开时由调用方把剩余分钟补进来。 */
    public long rewardFfa(UUID uuid, long minutes, String reason) {
        if (minutes <= 0) {
            return 0;
        }
        long now = System.currentTimeMillis();
        Long last = lastRewardAt.get(uuid);
        if (last != null && now - last < GoCoinRules.SETTLE_COOLDOWN_MILLIS) {
            return 0;
        }
        McGOPlayerData data = data(uuid);
        if (data == null) {
            return 0;
        }
        long amount = GoCoinRules.ffaReward(minutes);
        long before = data.goCoins;
        data.goCoins = GoCoinRules.add(before, amount);
        data.touch();
        lastRewardAt.put(uuid, now);
        audit(uuid, amount, before, data.goCoins, reason);
        return amount;
    }

    /** 管理命令：正数加、负数扣。 */
    public boolean adminAdjust(UUID uuid, long amount, String actor) {
        if (amount == 0) {
            return false;
        }
        boolean ok = amount > 0
                ? add(uuid, amount, "管理命令 by " + actor)
                : spend(uuid, -amount, "管理命令 by " + actor);
        if (ok) {
            save(uuid);
        }
        return ok;
    }

    public void save(UUID uuid) {
        try {
            MCZJUGameCore.getPlayerDataManager().savePlayerDataAsync(uuid.toString());
        } catch (Throwable t) {
            plugin.getLogger().warning("保存 Go 币失败 " + uuid + "：" + t.getMessage());
        }
    }

    private void audit(UUID uuid, long delta, long before, long after, String reason) {
        plugin.getLogger().info("Go币 " + nameOf(uuid) + " " + (delta > 0 ? "+" : "")
                + delta + "（" + reason + "）：" + before + " -> " + after);
    }

    private String nameOf(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        return player == null ? uuid.toString().substring(0, 8) : player.getName();
    }
}
