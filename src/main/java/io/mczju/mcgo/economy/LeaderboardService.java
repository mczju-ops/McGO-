package io.mczju.mcgo.economy;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import io.mczju.mcgo.player.McGOPlayerData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 只读排行榜：总击杀 Top10 + FFA 每日击杀 Top10（04:00 重置）。
 * 数据只来自 McGO 自己的 playerdata，不碰 MGC 的排行榜。
 */
public final class LeaderboardService {

    public record Entry(String name, int value) {
    }

    public List<Entry> top(boolean daily, int limit) {
        List<Entry> entries = new ArrayList<>();
        List<McGOPlayerData> all;
        try {
            all = MCZJUGameCore.getPlayerDataManager().getAllPlayerData(McGOPlayerData.class);
        } catch (RuntimeException e) {
            return entries;
        }
        if (all == null) {
            return entries;
        }
        String today = LocalDateTime.now().minusHours(4).toLocalDate().toString();
        for (McGOPlayerData data : all) {
            if (data == null) {
                continue;
            }
            int value = daily
                    ? (today.equals(data.dailyDate) ? data.dailyKills : 0)
                    : data.kills;
            if (value <= 0) {
                continue;
            }
            entries.add(new Entry(nameOf(data), value));
        }
        entries.sort(Comparator.comparingInt(Entry::value).reversed()
                .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return entries.size() > limit ? new ArrayList<>(entries.subList(0, limit)) : entries;
    }

    private String nameOf(McGOPlayerData data) {
        if (data.lastKnownName != null && !data.lastKnownName.isBlank()) {
            return data.lastKnownName;
        }
        try {
            UUID uuid = UUID.fromString(data.getPlayerID());
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                return online.getName();
            }
        } catch (RuntimeException ignored) {
            // 档案 id 不是 UUID 时退回短 id。
        }
        String id = data.getPlayerID();
        return id == null || id.isBlank() ? "未知" : id.substring(0, Math.min(8, id.length()));
    }

    public String label(boolean daily) {
        return daily ? "FFA 今日击杀" : "总击杀";
    }
}
