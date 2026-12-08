package io.mczju.mcgo;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.room.AbstractGameRoom;
import com.github.mczjuops.mczjugamecore.game.room.GameRoomManager;
import com.mojang.brigadier.Command;
import io.mczju.mcgo.config.ConfigManager;
import io.mczju.mcgo.config.Messages;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import io.mczju.mcgo.player.McGOPlayerData;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * McGO 插件入口（M0 骨架）。
 *
 * <p>启动顺序很重要：先加载配置，再 {@code registerGame}——MGC 会立刻反射 new
 * {@link McGOGame} 并读取 {@link McGOGame#getGameMeta()}。
 */
public final class McGOPlugin extends JavaPlugin {

    private static McGOPlugin instance;

    private ConfigManager configManager;
    private Messages messages;

    public static McGOPlugin getInstance() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        this.configManager = new ConfigManager(this);
        this.messages = new Messages(this);

        try {
            configManager.load();
            messages.load();
        } catch (Throwable t) {
            getLogger().severe("加载配置失败：" + t);
        }

        try {
            MCZJUGameCore.getGameManager().registerGame(McGOGame.class, McGORoom.class);
            MCZJUGameCore.getPlayerDataManager()
                    .registerPlayerData(McGOGame.ID, McGOPlayerData.class);
            ensureDefaultRooms();
        } catch (Throwable t) {
            getLogger().severe("注册到 MCZJUGameCore 失败，/mgc joinroom 不可用：" + t);
        }

        registerCommands();

        getLogger().info("McGO 已启用（游戏 ID=" + McGOGame.ID + "）");
    }

    @Override
    public void onDisable() {
        // onDisable 期间 isEnabled() 已经是 false，这里不能再用它做守卫；
        // 只做"保存数据"这种安全动作，清场放在对局回调里。
        try {
            MCZJUGameCore.getPlayerDataManager().saveAllPlayerData();
        } catch (Throwable t) {
            getLogger().warning("保存玩家数据失败：" + t);
        }
        getLogger().info("McGO 已停用");
    }

    /** 创建 mcgo-1..N；已存在的不动。 */
    private void ensureDefaultRooms() {
        GameRoomManager roomManager = MCZJUGameCore.getGameRoomManager();
        int count = configManager.defaultRoomCount();
        int created = 0;
        for (int i = 1; i <= count; i++) {
            String roomName = "mcgo-" + i;
            if (roomManager.getGameRoom(McGOGame.ID, roomName) == null) {
                roomManager.createGameRoom(McGOGame.ID, roomName);
                created++;
            }
        }
        if (created > 0) {
            getLogger().info("已创建 " + created + " 个默认房间（共 " + count + " 个槽位）");
        }
    }

    private void registerCommands() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands commands = event.registrar();

            commands.register(
                    Commands.literal("mcgo")
                            .executes(context -> {
                                reply(context.getSource().getSender(), "prefix", "game-name");
                                return Command.SINGLE_SUCCESS;
                            })
                            .then(Commands.literal("rooms").executes(context -> {
                                listRooms(context.getSource().getSender());
                                return Command.SINGLE_SUCCESS;
                            }))
                            .build(),
                    "McGO 玩家命令"
            );

            commands.register(
                    Commands.literal("mcgoop")
                            .requires(source -> source.getSender().hasPermission("mcgo.admin"))
                            .then(Commands.literal("reload").executes(context -> {
                                CommandSender sender = context.getSource().getSender();
                                try {
                                    getConfig().options().copyDefaults(true);
                                    saveConfig();
                                    configManager.load();
                                    messages.load();
                                    messages.send(sender, "reload-success");
                                } catch (Throwable t) {
                                    getLogger().severe("重载配置失败：" + t);
                                    messages.send(sender, "reload-failed");
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .build(),
                    "McGO 管理员命令"
            );
        });
    }

    private void listRooms(CommandSender sender) {
        List<AbstractGameRoom> rooms = MCZJUGameCore.getGameRoomManager().getGameRooms(McGOGame.ID);
        if (rooms.isEmpty()) {
            messages.send(sender, "rooms-empty");
            return;
        }
        messages.send(sender, "prefix");
        for (AbstractGameRoom room : rooms) {
            sender.sendMessage(Component.text(" - " + room.getRoomName() + "  [" + room.getState() + "]"));
        }
    }

    /** 简单地把 prefix + 一条文案发给玩家（M0 用）。 */
    private void reply(CommandSender sender, String prefixKey, String textKey) {
        sender.sendMessage(messages.get("prefix").append(messages.get(textKey)));
    }

    public ConfigManager config() {
        return configManager;
    }

    public Messages messages() {
        return messages;
    }
}
