package io.mczju.mcgo.chat;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.MatchPhase;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import io.papermc.paper.event.player.AsyncChatEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 局内聊天隔离（08 §8）：
 * TDM/爆破默认队内，`!` 全局；FFA 默认全局；观战者只看不说。
 * 只改本局玩家的 AsyncChatEvent，局外聊天放行。
 */
public final class ChatService implements Listener {

    private static final int RATE_LIMIT = 3;
    private static final long RATE_WINDOW_MS = 1000L;

    private final McGOPlugin plugin;
    private final Map<UUID, Deque<Long>> rate = new ConcurrentHashMap<>();

    public ChatService(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!(new PlayerExt(player).getGame() instanceof McGOGame game)
                || game.session() == null) {
            return;
        }
        MatchSession session = game.session();
        if (session.phase() == MatchPhase.ENDED) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (player.getGameMode() == GameMode.SPECTATOR || session.isSpectator(uuid)) {
            event.setCancelled(true);
            deny(player, "观战中不能发言");
            return;
        }
        if (!allowRate(uuid)) {
            event.setCancelled(true);
            deny(player, "发言过快，请稍后再试");
            return;
        }

        String plain = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (plain.isEmpty()) {
            event.setCancelled(true);
            return;
        }
        boolean globalPrefix = plain.startsWith("!");
        String text = globalPrefix ? plain.substring(1).trim() : plain;
        if (text.isEmpty()) {
            event.setCancelled(true);
            return;
        }
        if (text.startsWith("/")) {
            return;
        }

        McGOPlayerData data = plugin.goCoins() == null ? null
                : plugin.goCoins().data(uuid);
        boolean global = globalPrefix
                || session.isFfa()
                || (data != null && "GLOBAL".equalsIgnoreCase(data.chatChannelDefault));
        String label = global ? "[全局] " : "[队伍] ";
        NamedTextColor color = global ? NamedTextColor.GOLD : NamedTextColor.BLUE;
        Component prefix = Component.text(label, color);
        Component content = Component.text(text);

        var senderTeam = session.teamOf(uuid);
        event.viewers().clear();
        for (PlayerExt ext : session.players()) {
            Player target = ext.player();
            if (!target.isOnline()) {
                continue;
            }
            if (!global && !session.isSpectator(target.getUniqueId())
                    && (senderTeam == null || senderTeam != session.teamOf(target.getUniqueId()))) {
                continue;
            }
            event.viewers().add(target);
        }
        event.renderer((source, sourceDisplayName, message, viewer) -> prefix
                .append(sourceDisplayName)
                .append(Component.text(": ", NamedTextColor.GRAY))
                .append(content));
    }

    private boolean allowRate(UUID uuid) {
        Deque<Long> queue = rate.computeIfAbsent(uuid, ignored -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        synchronized (queue) {
            while (!queue.isEmpty() && now - queue.peekFirst() > RATE_WINDOW_MS) {
                queue.removeFirst();
            }
            if (queue.size() >= RATE_LIMIT) {
                return false;
            }
            queue.addLast(now);
            return true;
        }
    }

    private void deny(Player player, String message) {
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () ->
                player.sendActionBar(Component.text(message, NamedTextColor.RED)));
    }
}
