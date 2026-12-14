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
import io.mczju.mcgo.economy.GoCoinService;
import io.mczju.mcgo.economy.LeaderboardService;
import io.mczju.mcgo.economy.ShopCatalog;
import io.mczju.mcgo.economy.ShopService;
import io.mczju.mcgo.game.ArmorService;
import io.mczju.mcgo.game.BombService;
import io.mczju.mcgo.game.CorpseService;
import io.mczju.mcgo.game.GrenadeService;
import io.mczju.mcgo.game.InventoryGuard;
import io.mczju.mcgo.game.LocatorBarService;
import io.mczju.mcgo.game.PlayerSurvivalListener;
import io.mczju.mcgo.game.LeaveReturnListener;
import io.mczju.mcgo.chat.ChatService;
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
import io.mczju.mcgo.ui.CodexMenu;
import io.mczju.mcgo.ui.GameMenuListener;
import io.mczju.mcgo.ui.GuiListener;
import io.mczju.mcgo.ui.RoomListMenu;
import io.mczju.mcgo.ui.RoomSettingsMenu;
import io.mczju.mcgo.ui.SettingsMenu;
import io.mczju.mcgo.ui.ShopMenu;
import io.mczju.mcgo.ui.TeamMenu;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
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
    private GoCoinService goCoinService;
    private LeaderboardService leaderboardService;
    private ShopCatalog shopCatalog;
    private ShopService shopService;
    private WeaponCatalog weaponCatalog;
    private WeaponService weaponService;
    private ArmorService armorService;
    private BombService bombService;
    private CorpseService corpseService;
    private MapService mapService;
    private GrenadeService grenadeService;
    private RoomBindingService roomBindings;
    private io.mczju.mcgo.game.supply.SupplyService supplyService;
    private io.mczju.mcgo.game.ghost.GhostService ghostService;
    private io.mczju.mcgo.game.bio.ZombieSkillService zombieSkillService;
    private LocatorBarService locatorBarService;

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

        this.locatorBarService = new LocatorBarService(this);

        try {
            this.goCoinService = new GoCoinService(this);
            this.leaderboardService = new LeaderboardService();
            getServer().getPluginManager().registerEvents(goCoinService, this);
            this.shopCatalog = new ShopCatalog(this);
            this.shopService = new ShopService(this, shopCatalog, goCoinService);
            getLogger().info("已加载 " + shopCatalog.size() + " 个商店商品");
        } catch (Throwable t) {
            getLogger().severe("加载商店数据失败，M5 商店不可用：" + t);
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
            this.supplyService = new io.mczju.mcgo.game.supply.SupplyService(this);
            this.supplyService.start();
            this.ghostService = new io.mczju.mcgo.game.ghost.GhostService(this);
            getServer().getPluginManager().registerEvents(ghostService, this);
            this.zombieSkillService = new io.mczju.mcgo.game.bio.ZombieSkillService(this);
            getServer().getPluginManager().registerEvents(new ChatService(this), this);
        getServer().getPluginManager().registerEvents(new io.mczju.mcgo.ui.GameIconListener(), this);
            getServer().getPluginManager().registerEvents(weaponService, this);
            getLogger().info("已加载 " + weaponCatalog.size() + " 把武器");
        } catch (Throwable t) {
            getLogger().severe("加载武器数据失败，射击不可用：" + t);
        }

        try {
            MCZJUGameCore.getGameManager().registerGame(McGOGame.class, McGORoom.class);
            MCZJUGameCore.getPlayerDataManager()
                    .registerPlayerData(McGOGame.ID, McGOPlayerData.class);
            // 不再自动创建默认房间：房间是运维数据，只在 /mcgoop room create 时生成。
            // （历史行为：重启后按 rooms.default-count 重建 mcgo-1..N，容易误删/覆盖现网房间）
        } catch (Throwable t) {
            getLogger().severe("注册到 MCZJUGameCore 失败，/mgc joinroom 不可用：" + t);
        }

        getServer().getPluginManager().registerEvents(new GuiListener(), this);
        getServer().getPluginManager().registerEvents(new GameMenuListener(), this);
        getServer().getPluginManager().registerEvents(new DeathService(this), this);
        getServer().getPluginManager().registerEvents(new InventoryGuard(this), this);
        getServer().getPluginManager().registerEvents(new PlayerSurvivalListener(this), this);
        getServer().getPluginManager().registerEvents(new io.mczju.mcgo.game.bio.BioListener(this), this);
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
            if (supplyService != null) {
                supplyService.stop();
            }
            if (ghostService != null) {
                ghostService.shutdown();
            }
            if (zombieSkillService != null) {
                zombieSkillService.shutdown();
            }
            if (locatorBarService != null) {
                locatorBarService.shutdown();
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
                            .then(Commands.literal("help").executes(context -> {
                                sendHelp(context.getSource().getSender());
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("join")
                                    .then(Commands.argument("room", StringArgumentType.word())
                                            .executes(context -> {
                                                Player player = player(context.getSource().getSender());
                                                if (player == null) {
                                                    return Command.SINGLE_SUCCESS;
                                                }
                                                String room = StringArgumentType.getString(context, "room");
                                                player.performCommand("mgc joinroom mcgo " + room);
                                                return Command.SINGLE_SUCCESS;
                                            })))
                            .then(Commands.literal("ready").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                McGOGame game = gameOf(player);
                                if (game == null || game.session() == null) {
                                    player.sendMessage(Component.text("你还没有加入房间。"));
                                } else {
                                    game.session().toggleReady(player.getUniqueId());
                                    player.sendMessage(Component.text("准备状态："
                                            + (game.session().isReady(player.getUniqueId()) ? "已准备" : "未准备"),
                                            NamedTextColor.GREEN));
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("top")
                                    .executes(context -> {
                                        showLeaderboard(context.getSource().getSender(), false);
                                        return Command.SINGLE_SUCCESS;
                                    })
                                    .then(Commands.literal("today").executes(context -> {
                                        showLeaderboard(context.getSource().getSender(), true);
                                        return Command.SINGLE_SUCCESS;
                                    })))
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
                                if (player != null) {
                                    SettingsMenu.open(player);
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("shop").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player != null) {
                                    ShopMenu.open(player);
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("codex").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player != null) {
                                    CodexMenu.open(player);
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("profile")
                                    .executes(context -> {
                                        Player player = player(context.getSource().getSender());
                                        if (player != null) {
                                            showProfile(context.getSource().getSender(), player.getUniqueId(),
                                                    player.getName());
                                        }
                                        return Command.SINGLE_SUCCESS;
                                    })
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .executes(context -> {
                                                String name = StringArgumentType.getString(context, "player");
                                                Player target = Bukkit.getPlayerExact(name);
                                                if (target != null) {
                                                    showProfile(context.getSource().getSender(),
                                                            target.getUniqueId(), target.getName());
                                                } else {
                                                    var offline = Bukkit.getOfflinePlayer(name);
                                                    showProfile(context.getSource().getSender(),
                                                            offline.getUniqueId(), name);
                                                }
                                                return Command.SINGLE_SUCCESS;
                                            })))
                            .then(Commands.literal("buy").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                McGOGame game = gameOf(player);
                                if (game == null || game.session() == null) {
                                    io.mczju.mcgo.ui.LoadoutMenu.openLobby(player);
                                } else if (game.session().isFfa() || game.session().isTdm()) {
                                    game.session().openLoadout(player);
                                } else {
                                    BuyMenu.open(player, game, "PISTOL");
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                            .then(Commands.literal("loadout").executes(context -> {
                                Player player = player(context.getSource().getSender());
                                if (player == null) {
                                    return Command.SINGLE_SUCCESS;
                                }
                                McGOGame game = gameOf(player);
                                if (game == null || game.session() == null) {
                                    io.mczju.mcgo.ui.LoadoutMenu.openLobby(player);
                                } else {
                                    game.session().openLoadout(player);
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
                            .then(Commands.literal("clearweapons")
                                    .executes(context -> {
                                        CommandSender sender = context.getSource().getSender();
                                        if (sender instanceof Player player) {
                                            clearWeapons(sender, player);
                                        } else {
                                            sender.sendMessage(Component.text("控制台请指定玩家：/mcgo clearweapons <玩家>"));
                                        }
                                        return Command.SINGLE_SUCCESS;
                                    })
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .requires(source -> source.getSender().hasPermission("mcgo.admin"))
                                            .executes(context -> {
                                                CommandSender sender = context.getSource().getSender();
                                                String name = StringArgumentType.getString(context, "player");
                                                Player target = Bukkit.getPlayerExact(name);
                                                if (target == null) {
                                                    sender.sendMessage(Component.text("找不到在线玩家：" + name));
                                                } else {
                                                    clearWeapons(sender, target);
                                                }
                                                return Command.SINGLE_SUCCESS;
                                            })))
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
                            .then(Commands.literal("supply")
                                    .then(Commands.literal("test")
                                            .executes(context -> supplyTest(context, null))
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> supplyTest(context,
                                                            StringArgumentType.getString(context, "room")))))
                                    .then(Commands.literal("clear")
                                            .executes(context -> supplyClear(context, null))
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> supplyClear(context,
                                                            StringArgumentType.getString(context, "room"))))))
                            .then(Commands.literal("coins")
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .then(Commands.argument("amount", IntegerArgumentType.integer(-999_999, 999_999))
                                                    .executes(context -> {
                                                        if (goCoinService == null) {
                                                            context.getSource().getSender().sendMessage(
                                                                    Component.text("Go 币服务未加载。"));
                                                            return Command.SINGLE_SUCCESS;
                                                        }
                                                        String name = StringArgumentType.getString(context, "player");
                                                        int amount = IntegerArgumentType.getInteger(context, "amount");
                                                        Player target = Bukkit.getPlayerExact(name);
                                                        java.util.UUID uuid = target != null
                                                                ? target.getUniqueId()
                                                                : Bukkit.getOfflinePlayer(name).getUniqueId();
                                                        boolean ok = goCoinService.adminAdjust(uuid, amount,
                                                                context.getSource().getSender().getName());
                                                        context.getSource().getSender().sendMessage(Component.text(
                                                                ok ? "已调整 " + name + " 的 Go 币：" + amount
                                                                        : "调整失败（玩家档案不存在/余额不足）"));
                                                        return Command.SINGLE_SUCCESS;
                                                    }))))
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
                                                            .then(Commands.literal("remove").executes(context -> {
                                                                Player player = player(context.getSource().getSender());
                                                                if (player != null) {
                                                                    BindingCommands.removeSpawn(player,
                                                                            StringArgumentType.getString(context, "room"),
                                                                            StringArgumentType.getString(context, "type"), -1);
                                                                }
                                                                return Command.SINGLE_SUCCESS;
                                                            }))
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
                                                                    })
                                                                    .then(Commands.literal("remove").executes(context -> {
                                                                        Player player = player(context.getSource().getSender());
                                                                        if (player != null) {
                                                                            BindingCommands.removeSpawn(player,
                                                                                    StringArgumentType.getString(context, "room"),
                                                                                    StringArgumentType.getString(context, "type"),
                                                                                    IntegerArgumentType.getInteger(context, "index"));
                                                                        }
                                                                        return Command.SINGLE_SUCCESS;
                                                                    }))))))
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
                            .then(Commands.literal("room")
                                    .then(Commands.literal("alias")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .then(Commands.literal("clear").executes(context -> {
                                                        Player player = player(context.getSource().getSender());
                                                        if (player != null) {
                                                            BindingCommands.setAlias(player,
                                                                    StringArgumentType.getString(context, "room"), "clear");
                                                        }
                                                        return Command.SINGLE_SUCCESS;
                                                    }))
                                                    .then(Commands.argument("display", StringArgumentType.greedyString())
                                                            .executes(context -> {
                                                                Player player = player(context.getSource().getSender());
                                                                if (player != null) {
                                                                    BindingCommands.setAlias(player,
                                                                            StringArgumentType.getString(context, "room"),
                                                                            StringArgumentType.getString(context, "display"));
                                                                }
                                                                return Command.SINGLE_SUCCESS;
                                                            }))))
                                    .then(Commands.literal("hide")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> {
                                                        Player player = player(context.getSource().getSender());
                                                        if (player != null) {
                                                            BindingCommands.setHidden(player,
                                                                    StringArgumentType.getString(context, "room"), true);
                                                        }
                                                        return Command.SINGLE_SUCCESS;
                                                    })))
                                    .then(Commands.literal("show")
                                            .then(Commands.argument("room", StringArgumentType.word())
                                                    .executes(context -> {
                                                        Player player = player(context.getSource().getSender());
                                                        if (player != null) {
                                                            BindingCommands.setHidden(player,
                                                                    StringArgumentType.getString(context, "room"), false);
                                                        }
                                                        return Command.SINGLE_SUCCESS;
                                                    }))))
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

    private void clearWeapons(CommandSender sender, Player target) {
        if (weaponService == null) {
            sender.sendMessage(Component.text("武器服务尚未加载。", NamedTextColor.RED));
            return;
        }
        int removed = weaponService.removeWeapons(target);
        sender.sendMessage(Component.text("已清除 " + target.getName() + " 背包中的 "
                + removed + " 把 McGO 枪械。", NamedTextColor.GREEN));
        if (!sender.equals(target)) {
            target.sendMessage(Component.text("你的 McGO 枪械已被管理员清除。", NamedTextColor.YELLOW));
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(Component.text("McGO 命令", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("/mcgo — 房间列表  ·  /mcgo join <房间> — 加入"));
        sender.sendMessage(Component.text("/mcgo ready — 准备  ·  /mcgo team — 队伍  ·  /mcgo leave — 离开"));
        sender.sendMessage(Component.text("/mcgo loadout — 死斗/TDM 选枪  ·  /mcgo buy — 爆破购买"));
        sender.sendMessage(Component.text("/mcgo shop — 商店  ·  /mcgo codex — 枪械图鉴"));
        sender.sendMessage(Component.text("/mcgo clearweapons [玩家] — 清除背包中的 McGO 枪械（指定玩家需 mcgo.admin）"));
        sender.sendMessage(Component.text("/mcgo settings — 个人设置"));
        sender.sendMessage(Component.text("/mcgo profile [玩家] — 档案  ·  /mcgo top [today] — 排行榜"));
    }

    private void showLeaderboard(CommandSender sender, boolean daily) {
        if (leaderboardService == null) {
            sender.sendMessage(Component.text("排行榜服务未加载。", NamedTextColor.RED));
            return;
        }
        var entries = leaderboardService.top(daily, 10);
        sender.sendMessage(Component.text("McGO · " + leaderboardService.label(daily) + " Top " + entries.size(),
                NamedTextColor.GOLD));
        if (entries.isEmpty()) {
            sender.sendMessage(Component.text("暂无数据。", NamedTextColor.GRAY));
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            sender.sendMessage(Component.text((i + 1) + ". " + entry.name(), NamedTextColor.WHITE)
                    .append(Component.text("  " + entry.value(), NamedTextColor.YELLOW)));
        }
    }

    private void showProfile(CommandSender sender, java.util.UUID uuid, String name) {
        if (goCoinService == null) {
            sender.sendMessage(Component.text("玩家数据服务未加载。"));
            return;
        }
        McGOPlayerData data = goCoinService.data(uuid);
        if (data == null) {
            sender.sendMessage(Component.text("找不到玩家档案：" + name));
            return;
        }
        double kd = data.deaths == 0 ? data.kills : (double) data.kills / data.deaths;
        sender.sendMessage(Component.text("McGO 档案 · " + name));
        sender.sendMessage(Component.text("Go 币 " + String.format("%,d", data.goCoins)
                + "  ·  场次 " + data.matches + "  ·  胜场 " + data.wins));
        sender.sendMessage(Component.text("击杀 " + data.kills + "  ·  死亡 " + data.deaths
                + "  ·  KD " + String.format("%.2f", kd)
                + "  ·  爆头 " + data.headshots));
        sender.sendMessage(Component.text("下包 " + data.plants + "  ·  拆包 " + data.defuses
                + "  ·  今日击杀 " + data.dailyKills));
        sender.sendMessage(Component.text("装备：拖尾 " + data.equippedTrail
                + " / 命中 " + data.equippedHitEffect
                + " / 小刀 " + data.equippedKnife));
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

    public GoCoinService goCoins() {
        return goCoinService;
    }

    public LeaderboardService leaderboard() {
        return leaderboardService;
    }

    public ShopCatalog shopCatalog() {
        return shopCatalog;
    }

    public ShopService shopService() {
        return shopService;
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

    public io.mczju.mcgo.game.supply.SupplyService supply() {
        return supplyService;
    }

    public io.mczju.mcgo.game.ghost.GhostService ghost() {
        return ghostService;
    }

    public io.mczju.mcgo.game.bio.ZombieSkillService zombieSkills() {
        return zombieSkillService;
    }

    public LocatorBarService locatorBar() {
        return locatorBarService;
    }

    /** /mcgoop supply test [room]：手动刷一批补给，用来验点位与拾取。 */
    private int supplyTest(com.mojang.brigadier.context.CommandContext<io.papermc.paper.command.brigadier.CommandSourceStack> context,
                           String roomArg) {
        if (supplyService == null) {
            context.getSource().getSender().sendMessage(Component.text("补给服务未加载。", NamedTextColor.RED));
            return Command.SINGLE_SUCCESS;
        }
        Player player = player(context.getSource().getSender());
        String room = roomArg != null ? roomArg : currentRoom(player);
        if (room == null) {
            context.getSource().getSender().sendMessage(
                    Component.text("请进房间后再执行，或指定房间名：/mcgoop supply test <房间>", NamedTextColor.RED));
            return Command.SINGLE_SUCCESS;
        }
        int spawned = supplyService.spawnWave(room, 5);
        context.getSource().getSender().sendMessage(Component.text(
                "房间 " + room + " 刷出 " + spawned + " 个补给（点位不足/区块未加载会被跳过）",
                spawned > 0 ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        return Command.SINGLE_SUCCESS;
    }

    /** /mcgoop supply clear [room]：立刻清掉该房间的补给箱。 */
    private int supplyClear(com.mojang.brigadier.context.CommandContext<io.papermc.paper.command.brigadier.CommandSourceStack> context,
                            String roomArg) {
        if (supplyService == null) {
            context.getSource().getSender().sendMessage(Component.text("补给服务未加载。", NamedTextColor.RED));
            return Command.SINGLE_SUCCESS;
        }
        Player player = player(context.getSource().getSender());
        String room = roomArg != null ? roomArg : currentRoom(player);
        if (room == null) {
            context.getSource().getSender().sendMessage(
                    Component.text("请指定房间名：/mcgoop supply clear <房间>", NamedTextColor.RED));
            return Command.SINGLE_SUCCESS;
        }
        int removed = supplyService.cleanup(room);
        context.getSource().getSender().sendMessage(Component.text(
                "房间 " + room + " 清理了 " + removed + " 个展示实体", NamedTextColor.GREEN));
        return Command.SINGLE_SUCCESS;
    }

    private String currentRoom(Player player) {
        if (player == null) {
            return null;
        }
        var game = new PlayerExt(player).getGame();
        if (game instanceof McGOGame mcgo && mcgo.getGameRoom() != null) {
            return mcgo.getGameRoom().getRoomName();
        }
        return null;
    }
}
