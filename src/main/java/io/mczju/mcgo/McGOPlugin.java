package io.mczju.mcgo;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.AbstractGame;
import com.github.mczjuops.mczjugamecore.game.room.AbstractGameRoom;
import com.github.mczjuops.mczjugamecore.game.room.GameRoomManager;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.mczju.mcgo.config.ConfigManager;
import io.mczju.mcgo.config.Messages;
import io.mczju.mcgo.game.ArmorService;
import io.mczju.mcgo.game.BombService;
import io.mczju.mcgo.game.CorpseService;
import io.mczju.mcgo.game.GrenadeService;
import io.mczju.mcgo.game.LeaveReturnListener;
import io.mczju.mcgo.game.SpectatorChatListener;
import io.mczju.mcgo.map.BindingCommands;
import io.mczju.mcgo.map.BindingWandListener;
import io.mczju.mcgo.map.MapService;
import io.mczju.mcgo.map.RoomBindingService;
import io.mczju.mcgo.game.DeathService;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import io.mczju.mcgo.player.McGOPlayerData;
import io.mczju.mcgo.weapon.ItemFactory;
import io.mczju.mcgo.weapon.WeaponCatalog;
import io.mczju.mcgo.weapon.WeaponService;
import io.mczju.mcgo.weapon.WeaponSpec;
import io.mczju.mcgo.ui.BuyHotkeyListener;
import io.mczju.mcgo.ui.BuyMenu;
import io.mczju.mcgo.ui.GuiListener;
import io.mczju.mcgo.ui.RoomListMenu;
import io.mczju.mcgo.ui.RoomSettingsMenu;
import io.mczju.mcgo.ui.TeamMenu;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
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
    private WeaponCatalog weaponCatalog;
    private WeaponService weaponService;
    private ArmorService armorService;
    private BombService bombService;
    private CorpseService corpseService;
    private MapService mapService;
    private GrenadeService grenadeService;
    private RoomBindingService roomBindings;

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
            this.weaponCatalog = new WeaponCatalog(this);
            this.weaponService = new WeaponService(this, weaponCatalog, new ItemFactory(this));
            this.armorService = new ArmorService(this);
            getServer().getPluginManager().registerEvents(armorService, this);
            this.bombService = new BombService(this);
            getServer().getPluginManager().registerEvents(bombService, this);
            this.corpseService = new CorpseService(this);
            getServer().getPluginManager().registerEvents(corpseService, this);
            this.mapService = new MapService(this);
            mapService.reload();
            this.roomBindings = new RoomBindingService(this);
            roomBindings.reload();
            getServer().getPluginManager().registerEvents(new BindingWandListener(this), this);
            this.grenadeService = new GrenadeService(this);
            getServer().getPluginManager().registerEvents(grenadeService, this);
            getServer().getPluginManager().registerEvents(new SpectatorChatListener(), this);
            getServer().getPluginManager().registerEvents(weaponService, this);
            getLogger().info("已加载 " + weaponCatalog.size() + " 把武器");
        } catch (Throwable t) {
            getLogger().severe("加载武器数据失败，射击不可用：" + t);
        }

        try {
            MCZJUGameCore.getGameManager().registerGame(McGOGame.class, McGORoom.class);
            MCZJUGameCore.getPlayerDataManager()
                    .registerPlayerData(McGOGame.ID, McGOPlayerData.class);
            ensureDefaultRooms();
        } catch (Throwable t) {
            getLogger().severe("注册到 MCZJUGameCore 失败，/mgc joinroom 不可用：" + t);
        }

        getServer().getPluginManager().registerEvents(new GuiListener(), this);
        getServer().getPluginManager().registerEvents(new DeathService(this), this);
        getServer().getPluginManager().registerEvents(new BuyHotkeyListener(), this);
        getServer().getPluginManager().registerEvents(new LeaveReturnListener(this), this);
        registerCommands();

        getLogger().info("McGO 已启用（游戏 ID=" + McGOGame.ID + "）");
    }

    @Override
    public void onDisable() {
        // onDisable 期间 isEnabled() 已经是 false；这里只做不依赖调度器的清场与保存。
        // 先让 MGC 走 McGO 的 abort 回调（会调用 session.stop()），再做兜底清理。
        try {
            for (AbstractGame game : new java.util.ArrayList<>(MCZJUGameCore.getGameManager().getAllGames())) {
                if (game instanceof McGOGame) {
                    MCZJUGameCore.getGameManager().forceAbortGame(game);
                }
            }
        } catch (Throwable t) {
            getLogger().warning("关服中止 McGO 对局失败：" + t);
        }
        if (weaponService != null) {
            for (Player player : getServer().getOnlinePlayers()) {
                weaponService.removeMcgoItems(player);
                if (grenadeService != null) {
                    grenadeService.removeItems(player);
                }
                if (armorService != null) {
                    armorService.remove(player);
                }
            }
        }
        // 兜底：即使某个对局没走到 abort，也按 UUID 账单清掉本插件的实体。
        try {
            if (bombService != null) {
                bombService.cleanup(null);
            }
            if (corpseService != null) {
                corpseService.cleanup(null);
            }
            if (grenadeService != null) {
                grenadeService.cleanup(null);
            }
        } catch (Throwable t) {
            getLogger().warning("关服清理 McGO 实体失败：" + t);
        }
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
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                RoomListMenu.open(player);
                                return Command.SINGLE_SUCCESS;
                            })
                            .then(Commands.literal("rooms").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                RoomListMenu.open(player);
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("team").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                McGOGame game = gameOf(player);
                                if (game == null) {
                                    RoomListMenu.open(player);
                                } else {
                                    TeamMenu.open(player, game);
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("settings").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                McGOGame game = gameOf(player);
                                if (game == null) {
                                    player.sendMessage(Component.text("你还没有加入房间。"));
                                } else if (game.session() != null
                                        && (game.session().isOwner(player.getUniqueId())
                                        || player.hasPermission("mcgo.admin"))) {
                                    RoomSettingsMenu.open(player, game);
                                } else {
                                    player.sendMessage(Component.text("只有房主能改设置。"));
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("buy").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                McGOGame game = gameOf(player);
                                if (game == null) {
                                    player.sendMessage(Component.text("你还没有加入房间。"));
                                } else {
                                    BuyMenu.open(player, game, "PISTOL");
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("leave").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player != null) {
                                    player.performCommand("mgc leave");
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .build(),
                    "McGO 玩家命令"
            );

            commands.register(
                    Commands.literal("mcgoop")
                            .requires(source -> source.getSender().hasPermission("mcgo.admin"))
                            .then(Commands.literal("give")
                                    .then(Commands.argument("weapon", StringArgumentType.word())
                                            .suggests((context, builder) -> {
                                                if (weaponCatalog != null) {
                                                    for (WeaponSpec spec : weaponCatalog.weapons()) {
                                                        builder.suggest(spec.id());
                                                    }
                                                    for (var type : io.mczju.mcgo.game.GrenadeService.Type.values()) {
                                                        builder.suggest("grenade_" + type.name().toLowerCase());
                                                    }
                                                }
                                                return builder.buildFuture();
                                            })
                                            .executes(context -> {
                                                Player player = player(context.getSource().getSender());
                                                if (player == null) {
                                                    return Command.SINGLE_SUCCESS;
                                                }
                                                String id = StringArgumentType.getString(context, "weapon");
                                                if (id.startsWith("grenade_")) {
                                                    try {
                                                        var type = io.mczju.mcgo.game.GrenadeService.Type.valueOf(
                                                                id.substring("grenade_".length()).toUpperCase());
                                                        player.getInventory().addItem(grenadeService.item(type, 1));
                                                        player.sendMessage(Component.text("已获得 " + type.display));
                                                    } catch (IllegalArgumentException e) {
                                                        player.sendMessage(Component.text("未知投掷物：" + id));
                                                    }
                                                    return Command.SINGLE_SUCCESS;
                                                }
                                                WeaponSpec spec = weaponCatalog == null ? null : weaponCatalog.weapon(id);
                                                if (spec == null) {
                                                    player.sendMessage(Component.text("未知武器：" + id));
                                                    return Command.SINGLE_SUCCESS;
                                                }
                                                player.getInventory().addItem(
                                                        weaponService.items().createWeapon(spec, spec.magazine(), false));
                                                player.sendMessage(Component.text("已获得 " + spec.name()));
                                                return Command.SINGLE_SUCCESS;
                                            })))
                            .then(Commands.literal("bind")
                                    .then(Commands.literal("wand").executes(context -> {
                                        Player player = player(context.getSource().getSender());
                                        if (player != null) {
                                            BindingCommands.wand(player);
                                        }
                                        return Command.SINGLE_SUCCESS;
                                    }))
                                    .then(Commands.literal("pos1").executes(context -> {
                                        Player player = player(context.getSource().getSender());
                                        if (player != null) {
                                            BindingCommands.pos(player, 0);
                                        }
                                        return Command.SINGLE_SUCCESS;
                                    }))
                                    .then(Commands.literal("pos2").executes(context -> {
                                        Player player = player(context.getSource().getSender());
                                        if (player != null) {
                                            BindingCommands.pos(player, 1);
                                        }
                                        return Command.SINGLE_SUCCESS;
                                    }))
                                    .then(Commands.literal("map")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .then(Commands.argument("map", StringArgumentType.word())
                                                            .executes(context -> {
                                                                Player player = player(context.getSource().getSender());
                                                                if (player != null) {
                                                                    BindingCommands.setMap(player,
                                                                            StringArgumentType.getString(context, "room"),
                                                                            StringArgumentType.getString(context, "map"));
                                                                }
                                                                return Command.SINGLE_SUCCESS;
                                                            }))))
                                    .then(Commands.literal("spawn")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .then(Commands.argument("type", StringArgumentType.word())
                                                            .executes(context -> {
                                                                Player player = player(context.getSource().getSender());
                                                                if (player != null) {
                                                                    BindingCommands.setSpawn(player,
                                                                            StringArgumentType.getString(context, "room"),
                                                                            StringArgumentType.getString(context, "type"), -1);
                                                                }
                                                                return Command.SINGLE_SUCCESS;
                                                            })
                                                            .then(Commands.argument("index", IntegerArgumentType.integer(1, 20))
                                                                    .executes(context -> {
                                                                        Player player = player(context.getSource().getSender());
                                                                        if (player != null) {
                                                                            BindingCommands.setSpawn(player,
                                                                                    StringArgumentType.getString(context, "room"),
                                                                                    StringArgumentType.getString(context, "type"),
                                                                                    IntegerArgumentType.getInteger(context, "index"));
                                                                        }
                                                                        return Command.SINGLE_SUCCESS;
                                                                    })))))
                                    .then(Commands.literal("site")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .then(Commands.argument("site", StringArgumentType.word())
                                                            .executes(context -> {
                                                                Player player = player(context.getSource().getSender());
                                                                if (player != null) {
                                                                    BindingCommands.setSite(player,
                                                                            StringArgumentType.getString(context, "room"),
                                                                            StringArgumentType.getString(context, "site"));
                                                                }
                                                                return Command.SINGLE_SUCCESS;
                                                            }))))
                                    .then(Commands.literal("list")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> {
                                                        Player player = player(context.getSource().getSender());
                                                        if (player != null) {
                                                            BindingCommands.list(player,
                                                                    StringArgumentType.getString(context, "room"));
                                                        }
                                                        return Command.SINGLE_SUCCESS;
                                                    })))
                                    .then(Commands.literal("check")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> {
                                                        Player player = player(context.getSource().getSender());
                                                        if (player != null) {
                                                            BindingCommands.check(player,
                                                                    StringArgumentType.getString(context, "room"));
                                                        }
                                                        return Command.SINGLE_SUCCESS;
                                                    })))
                                    .then(Commands.literal("clear")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> {
                                                        Player player = player(context.getSource().getSender());
                                                        if (player != null) {
                                                            BindingCommands.clear(player,
                                                                    StringArgumentType.getString(context, "room"));
                                                        }
                                                        return Command.SINGLE_SUCCESS;
                                                    })))
                                    .then(Commands.literal("tp")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .then(Commands.argument("type", StringArgumentType.word())
                                                            .executes(context -> {
                                                                Player player = player(context.getSource().getSender());
                                                                if (player != null) {
                                                                    BindingCommands.teleport(player,
                                                                            StringArgumentType.getString(context, "room"),
                                                                            StringArgumentType.getString(context, "type"));
                                                                }
                                                                return Command.SINGLE_SUCCESS;
                                                            })))))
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

    private Player player(CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        sender.sendMessage(Component.text("该命令只能由玩家执行。"));
        return null;
    }

    private McGOGame gameOf(Player player) {
        AbstractGame game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgoGame ? mcgoGame : null;
    }

    public ConfigManager config() {
        return configManager;
    }

    public Messages messages() {
        return messages;
    }

    public WeaponCatalog weapons() {
        return weaponCatalog;
    }

    public WeaponService weaponService() {
        return weaponService;
    }

    public ArmorService armorService() {
        return armorService;
    }

    public BombService bombService() {
        return bombService;
    }

    public CorpseService corpseService() {
        return corpseService;
    }

    public MapService maps() {
        return mapService;
    }

    public GrenadeService grenades() {
        return grenadeService;
    }

    public RoomBindingService roomBindings() {
        return roomBindings;
    }
}
