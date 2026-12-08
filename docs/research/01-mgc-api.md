# 01 · MCZJUGameCore 1.5.0 API 调研底稿

> **用途**：为 McGO（MGC 子插件、CS 风格 PvP）提供**准确到方法签名**的技术底稿。
> **调研对象**：`MCZJUGameCore-1.5.0.jar`
> （`C:\Users\Chalcanthite\.m2\repository\com\github\mczju-ops\MCZJUGameCore\1.5.0\MCZJUGameCore-1.5.0.jar`，948 311 字节；
> 内含 266 个 `com.github.mczjuops.mczjugamecore.*` 类 + 阴影打包的 Gson/annotations；class 文件 `major=69`，即 **Java 25** 目标）
> **调研日期**：2026-12-08　**工具**：JDK 25 `javap -p -v -c`；Fernflower（IntelliJ 2025.3.2 自带 `java-decompiler.jar`）
> **取证方式**：`javap -p` 逐类导出全部签名（266 类，4506 行），关键类再 `javap -c` 读指令、并对整包做 Fernflower 反编译逐行读语义。

---

## 0. 结论先行（10 条）

| # | 结论 | 详见 |
|---|---|---|
| 1 | 接入 = `plugin.yml` 里 `depend: [MCZJUGameCore]` + `GameManager.registerGame(GameClass, RoomClass)`；Game/Room 都**必须有无参构造器**（MGC 反射 new） | §2 |
| 2 | `GameMeta` 只有 `displayName/icon/author/description`；**人数上限在 `DefaultGameWaitStrategy`、分类在 `ConfigManager`、中途加入靠 `implements MidGameJoinable`、自选房间靠房间类上的 `@PlayerSelectable`** | §2.5 |
| 3 | 结束/中止对局**必须**走 `getGameManager().endGame/abortGame(game)`，否则房间停在 `IN_GAME`、`/mgc join` 永远报"没有空闲房间" | §3.4 |
| 4 | `gameStart()` = `STATING → onGameStart() → RUNNING`；`onGameStart` 抛异常会让对局**永久卡在 `STATING`** ⇒ 重活挪到下一 tick | §3.3 |
| 5 | MGC **没有**玩家加入/离开的 Game 钩子：加入挂 `GameWaitStrategy`、离开挂 `AbstractPlayerQuitStrategy`；**RUNNING 阶段人跑光 MGC 不会结束对局** | §3.5 |
| 6 | 房间字段必须 **public + 非 final/static/transient**（Gson `excludeFieldsWithModifiers(PRIVATE,PROTECTED,STATIC,TRANSIENT,FINAL)`），类型只支持 `Boolean/String/Location/Integer/Long/Float/Double`（+ 单层 `List` 同款元素） | §4.3 |
| 7 | `GameRoomState` 只有 `READY/IN_GAME` 且 **不落盘**；MGC **没有 arena/地图/出生点**概念，那全归子插件 | §4.6 |
| 8 | 队伍：`TeamSession` 给"分队 + 友伤保护 + Tab 前缀 + 语音组"，**没有队内聊天隔离、没有自动平衡** ⇒ 两者都要自己写 | §5 |
| 9 | UI 容器完全够用：`Menu` 支持 1~6 行（9~54 格）、点击由 `MenuFacade` 全局取消 ⇒ 队伍面板(27)/房间设置(54) 都只是 `Menu` 子类 | §6.2 |
| 10 | `WINS/LOSSES/DRAWS` 统计靠 `GameResultEvent`，而 **MGC 自己不 fire 它** ⇒ 结算时必须自己发（且要在 `endGame()` 之前，否则击杀/死亡统计记不上） | §3.7 / §9.2 |

**一句话给 McGO**：MGC 1.5.0 已经覆盖"注册/房间/玩家数据/统计/排行榜/大厅/菜单/队伍/观战/倒计时"这一层，
**射击、地图、回合阶段机、队内聊天、比分、经济全部要自己写**（清单见 §11）。

---

## 1. 怎么读这份文档

### 1.1 证据等级（每一节都会标）

| 标记 | 含义 | 可信度 |
|---|---|---|
| **【字节码】** | `javap -p/-v/-c` 直接读出的签名 / 指令 / 常量 | ★★★ 最权威（签名以它为准） |
| **【反编译】** | 1.5.0 jar 经 Fernflower 反编译出的 Java 源码 | ★★★ 语义可信（排版被重整、局部变量名丢失，逻辑与字节码一一对应） |
| **【范本】** | 真实子插件源码（InfernalGuess / Maggoteers / MCZJUClash） | ★★★ 实战验证过的用法 |
| **【推断】** | 依 Paper/Bukkit 语义推论，**未**在本 jar 内直接验证 | ★☆ 必须实机验证（见 §13） |

### 1.2 包名（极易记错）

```
com.github.mczjuops.mczjugamecore
```

不是 `com.mczju.gamecore`。`io.mczju.*` 是各子插件自己的包。
Maven 坐标：`com.github.mczju-ops:MCZJUGameCore:1.5.0`（`provided`）。

### 1.3 框架门面（**全部是静态方法**）

```java
public final class MCZJUGameCore extends JavaPlugin {
    public static MCZJUGameCore          getInstance();
    public static AbstractGameManager    getGameManager();
    public static AbstractPlayerManager  getPlayerManager();
    public static GameRoomManager        getGameRoomManager();
    public static PlayerDataManager      getPlayerDataManager();
    public static ProfileManager         getProfileManager();
    public static ProfileCapture         getProfileCapture();
    public static ProfileStorageManager  getProfileStorageManager();
    public static LeaderboardManager     getLeaderboardManager();
    public static GameStatisticsManager  getGameStatisticsManager();   // 1.5.0 新增
    public static AchievementManager     getAchievementManager();      // 1.5.0 新增
    public static AchievementStorage     getAchievementStorage();      // 1.5.0 新增
    public static ItemManager            getItemManager();
    public static MenuFacade             getMenuFacade();
    public static ConfigManager          getConfigManager();
    public static LobbyManager           getLobbyManager();
    public static TabManager             getTabManager();
    public static PartyManager           getPartymanager();   // 注意：小写 m
    public static GameWikiManager        getGameWikiManager();
    public static MentionManager         getMentionManager();
    public static ConsoleSender          getConsoleSender();
}
```

【字节码】`MCZJUGameCore`（`javap -p`）。注意 `getPartymanager()` 是 `party` + `manager`，小写 m —— 拼错就编译不过。

### 1.4 与 1.1.2 的差异（**老文档/老注释在这里会误导你**）

| # | 1.1.2 的结论 | 1.5.0 实测 | 影响 |
|---|---|---|---|
| 1 | `GameWaitStrategy(AbstractGame)` 是 package-private，跨包不能 `super(game)`，必须继承 `DefaultGameWaitStrategy` | **1.5.0 已是 `public`** 【字节码】 | 可以直接 `extends GameWaitStrategy` 写全新策略（但仍推荐继承 Default 以免重写 4 个抽象方法） |
| 2 | `@FieldDescription` 在房间编辑菜单里不起作用（Maggoteers 1.0.7 结论，被 InfernalGuess 抄进注释） | **1.5.0 生效**：`MGCSerializable.getFieldDescription()` 用 `@Retention(RUNTIME) @Target(FIELD)` 读取，`GameRoomSettingMenu` 把它当 lore 附加行显示 【字节码 + 反编译】 | McGO 房间字段可以写中文说明，直接显示在 `/mgcop room edit` 界面 |
| 3 | 1.1.2 没有 `game/kit/*`、`game/timer/*`、`statistics`、`achievement`、`mention`、`lobby`、`profile` 的大部分 | 1.5.0 全都有（见 §11 清单） | 大量"以前要自己写"的东西现在框架自带 |
| 4 | `endGame()` / `abortGame()` 只回调自己、不释放房间 | **未变**（§3.4） | 仍然必须走 `GameManager` |

---

## 2. A · 子插件如何接入 MGC

### 2.1 结论

1. `plugin.yml` 用 **`depend: [MCZJUGameCore]`**（硬依赖，保证 MGC 先 enable / 后 disable）。
2. 主类 `extends JavaPlugin`（**不要**继承 MGC 的任何类）。
3. 在 `onEnable()` 里调 **`MCZJUGameCore.getGameManager().registerGame(GameClass, RoomClass)`**；MGC 用**无参构造器**反射实例化 Game 来读 `getId()` / `getGameMeta()`，**同时**自动加载该 gameId 的房间 JSON。
4. `GameMeta` **只有 4 个字段**：`displayName / icon(Material) / author / description(List<String>)`。
   **没有**分类、没有最少/最多玩家、没有"支持中途加入"——这三件事分别在 `ConfigManager`、`GameWaitStrategy`、`implements MidGameJoinable`。
5. `registerGame` 只注册**类**；`/mgc join` 还需要至少一个 `READY` 的**房间实例**（自己建，见 §4.5）。

### 2.2 `plugin.yml`（照抄 InfernalGuess 的写法）

```yaml
name: McGO
main: io.mczju.mcgo.McGOPlugin
version: '${project.version}'
api-version: '26.2'
depend:
  - MCZJUGameCore
```

【范本】`InfernalGuess/src/main/resources/plugin.yml:7-8`。MGC 自己的 `plugin.yml` 声明了 `api-version: '26.2'` 与 `softdepend: [packetevents, Multiverse-Core, voicechat]`（【字节码】jar 内 `plugin.yml`），子插件若要更精细的 Tab 前缀可加 `softdepend: [packetevents]`。

### 2.3 `registerGame` 的真实行为（**逐条**）

```java
// AbstractGameManager 【字节码】
void registerGame(Class<? extends AbstractGame> gameClass,
                  Class<? extends AbstractGameRoom> roomClass);
```

【反编译】`DefaultGameManager.registerGame` 依次做：

1. `gameClass.getDeclaredConstructor().newInstance()` → 取 `getId()`、`getGameMeta()`；
2. 校验 gameId：非空、不能含 `\ / : * ? " < > |` 与控制字符（因为它要当**文件名**用），重复 ID 只 `error` 不抛；
3. `registerGameMap.put(gameClass, roomClass)`、`gameIdMap.put(id, gameClass)`、`gameMetaMap.put(id, meta)`；
4. **`MCZJUGameCore.getGameRoomManager().loadGameRoom(gameId, roomClass)`** —— 立刻扫描
   `plugins/MCZJUGameCore/rooms/<gameId>/*.json` 建房间实例。

⚠️ **推论级注意点**：`registerGame` 当场 new 一个 Game 并调 `getGameMeta()`，
所以 **Game 的无参构造器与 `getGameMeta()` 里不能依赖"还没加载完的东西"**。
范本做法：Game 内 `plugin()` 走静态单例，`getGameMeta()` 现读配置（`InfernalGuessGame.java:50-58`）。
**结论：`registerGame` 必须放在配置加载之后。**

### 2.4 `GameMeta`（record + builder）

```java
public final class GameMeta extends Record {                    // 【字节码】
    public GameMeta(String displayName, Material icon, String author, List<String> description);
    public static GameMeta.Builder builder();
    public GameMeta.Builder toBuilder();
    public String displayName();
    public Material icon();
    public String author();
    public List<String> description();
}

public final class GameMeta.Builder {                           // 【字节码】
    public GameMeta.Builder displayName(String);
    public GameMeta.Builder icon(Material);
    public GameMeta.Builder author(String);
    public GameMeta.Builder description(List<String>);
    public GameMeta build();
}
```

- `icon` 是 **`Material`**，但主菜单渲染走 `ItemBuilder#itemModel(meta.icon())`（【反编译】`MainMenu`），
  即**图标是"物品模型"而不是物品本身**；`Material.CLOCK` 是主菜单容器里的那个"游戏图标壳"。
- `description` 每行一条，主菜单/房间选择菜单/玩家 Tab 页脚都用它（`DefaultPlayerManager.joinGame` 会把
  `displayName` + 全部 description 拼成 Tab 页脚）。

### 2.5 分类 / 人数 / 中途加入 分别在哪里

| 想表达 | 该写在哪 | 证据 |
|---|---|---|
| 游戏 id | `getId()` 返回值（全小写、无非法文件名字符） | 【反编译】`DefaultGameManager.isValidGameId` |
| 显示名 / 图标 / 作者 / 描述 | `GameMeta` | 【字节码】 |
| 分类（决定主菜单分组） | MGC `config.yml` 的 `game-categories` + 每游戏归属 `game-categories.yml`；运行时 `ConfigManager#setGameCategory`，管理界面 `/mgcop category` | 【反编译】`ConfigManager`、`GameCategorySettingMenu` |
| 最少 / 最多玩家 | **`GameWaitStrategy`**：`new DefaultGameWaitStrategy(game, maxPlayers, minPlayers)` | 【字节码 + 反编译】 |
| 满员自动开局 | `DefaultGameWaitStrategy.onJoin` 里 `size == playerLimit` → 自动 `startGame()`（**绕过** `tryStart()`） | 【反编译】 |
| 最少人数门槛 | 只有 `tryStart()` 检查（`/mgc start`、房间菜单"开始"）；**满员自动开局不检查 minPlayer** | 【反编译】 |
| 支持中途加入 | `implements MidGameJoinable`（`boolean onPlayerMidJoin(PlayerExt)`）；断线重连用 `implements AutoReconnect`（空接口、extends MidGameJoinable） | 【字节码】 |
| 玩家能自选房间（`/mgc joinroom`、右键房间列表） | **房间类**上加 `@PlayerSelectable` | 【字节码 + 反编译】`DefaultGameManager.playerSelectable` |

### 2.6 最小接入骨架（可直接当 `McGOPlugin` 的雏形）

```java
package io.mczju.mcgo;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.room.GameRoomState;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import io.mczju.mcgo.game.McGOPlayerData;
import org.bukkit.plugin.java.JavaPlugin;

public final class McGOPlugin extends JavaPlugin {

    private static McGOPlugin instance;
    private McGOConfig config;          // 自己写的配置对象

    public static McGOPlugin getInstance() { return instance; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        // ★ 配置先校验：registerGame 会立刻 new McGOGame() 并调 getGameMeta() 读配置
        config = McGOConfig.load(getConfig());

        try {
            MCZJUGameCore.getGameManager().registerGame(McGOGame.class, McGORoom.class);
            MCZJUGameCore.getPlayerDataManager()
                    .registerPlayerData(McGOGame.ID, McGOPlayerData.class);
            ensureDefaultRoom();
        } catch (Throwable t) {
            getLogger().severe("注册到 MCZJUGameCore 失败，/mgc join 不可用：" + t);
        }

        getServer().getPluginManager().registerEvents(new McGOChatRouter(this), this);
        getServer().getPluginManager().registerEvents(new McGOCombatListener(this), this);
        // 自己的命令（Brigadier 或 plugin.yml 皆可）
    }

    /** registerGame 只注册"类"；/mgc join 还需要一个 READY 的房间实例。 */
    private void ensureDefaultRoom() {
        var mgr = MCZJUGameCore.getGameRoomManager();
        if (!mgr.getGameRooms(McGOGame.ID).isEmpty()) {
            long ready = mgr.getGameRooms(McGOGame.ID).stream()
                    .filter(r -> r.getState() == GameRoomState.READY).count();
            getLogger().info("已存在房间 " + mgr.getGameRooms(McGOGame.ID).size() + " 个，其中 READY " + ready + " 个");
            return;
        }
        mgr.createGameRoom(McGOGame.ID, "mcgo-1");   // 会 registerGameRoom + save()
        getLogger().info("已创建默认房间 mcgo-1");
    }

    public McGOConfig config() { return config; }
}
```

【范本】`InfernalGuessPlugin.java:134-190` 是同一套流程（含"注册失败不禁用插件，便于排查"的取舍）。
注意 `ensureDefaultRoom` 里"房间存在 ≠ 能加入"：MGC 判定空闲的条件是 **`room.getState() == READY`**（【反编译】`GameRoomManager.getRandomLeisureGameRoom`）。

---

## 3. B · `AbstractGame` 生命周期

### 3.1 结论

- **必须覆写 8 个方法**：3 个 getter（`getId` / `getGameMeta` / `getGameWaitStrategy`）+ 5 个钩子（`onGameInit` / `onGameStart` / `onGameCancel` / `onGameAbort` / `onGameEnd`）。
- **有默认实现、建议覆写 2 个**：`getPlayerQuitStrategy()`、`getPlayerDeathStrategy()`。
- **MGC 没有"玩家加入/离开"的 Game 级钩子**。加入只能挂在 `GameWaitStrategy.onPlayerJoin/onPartyJoin`，离开挂在
  `GameWaitStrategy.onPlayerLeave`（仅 `WAITING` 阶段）或 `AbstractPlayerQuitStrategy.onPlayerQuit`（其他阶段）。
- `gameStart()` 内部顺序是 `setState(STATING)` → `onGameStart()` → `setState(RUNNING)` ⇒
  **`onGameStart()` 抛异常会让对局永久卡在 `STATING`**（既不是 WAITING 也不是 RUNNING，`/mgc start` 与
  `/mgcop stop_game` 都会拒绝）。
- **结束/中止必须走 `GameManager`**，`AbstractGame.endGame()/abortGame()` 不释放房间。

### 3.2 完整签名（【字节码】`javap -p` 原文）

```java
public abstract class AbstractGame {
    private GameState state;                       // 构造器里初始化为 WAITING
    private AbstractGameRoom gameRoom;
    protected final Sender sender;                 // = new GameSender(this)
    protected final ConsoleSender logger;          // = new ConsoleSender("MGC: <SimpleName>")

    public AbstractGame();

    public abstract @NotNull String getId();
    public abstract @NotNull GameMeta getGameMeta();
    public abstract @NotNull GameWaitStrategy getGameWaitStrategy();

    public @NotNull AbstractPlayerQuitStrategy  getPlayerQuitStrategy();   // 默认 new DefaultPlayerQuitStrategy(this)
    public @NotNull AbstractPlayerDeathStrategy getPlayerDeathStrategy();  // 默认 new DefaultPlayerDeathStrategy(this)

    public @NotNull List<PlayerExt> getPlayers();  // 每次新建 LinkedList，只是快照

    public boolean  gameInit();     protected abstract boolean onGameInit();
    public void     gameStart();    protected abstract void    onGameStart();
    public void     cancelGame();   protected abstract void    onGameCancel();
    public void     abortGame();    protected abstract void    onGameAbort();
    public void     endGame();      protected abstract void    onGameEnd();

    public GameState getState();          public void setState(GameState);
    public AbstractGameRoom getGameRoom(); public void setGameRoom(AbstractGameRoom);
    public Sender sender();
}
```

### 3.3 每个钩子什么时候被调

| 钩子 | 触发者 | 时机 | 注意 |
|---|---|---|---|
| `onGameInit()` | `GameManager.createGame(...)` | 房间分配完、玩家还没进来 | 返回 `false` → MGC 立刻 `cancelGame(game)` 并释放房间 |
| `onGameStart()` | `GameManager.startGame` / `GameWaitStrategy.startGame()` / **满员自动开局** | `WAITING → STATING` | **同步、不得阻塞**；异常会让状态卡在 `STATING`。范本做法：`runTask(plugin, this::beginMatch)` 里做重活 |
| `onGameCancel()` | `GameManager.cancelGame` | 等待阶段人跑光 / 初始化失败 | 此时通常**没有**玩家（`solveGameEnd` 会 `removeAllPlayer`） |
| `onGameAbort()` | `GameManager.abortGame` / **`forceAbortGame`** / **MGC 自己的 `onDisable`** | 主动中止、`/mgcop stop_game`、删房间、关服 | 关服时会**在 McGO 已 disabled 之后**被调 → 第一句判 `plugin.isEnabled()` |
| `onGameEnd()` | `GameManager.endGame` | 正常结算 | 只做收尾，**不要再回调 `endGame()`**（会无限递归） |

【反编译】`AbstractGame.gameStart()`：
```java
setState(GameState.STATING);
onGameStart();
setState(GameState.RUNNING);
```

### 3.4 结束 / 中止对局的**唯一正确入口**（1.5.0 仍然如此）

```java
MCZJUGameCore.getGameManager().endGame(this);       // 正常结束
MCZJUGameCore.getGameManager().abortGame(this);     // 主动中止
MCZJUGameCore.getGameManager().forceAbortGame(this);// 中止并吞异常（管理命令/删房间/关服用）
```

【反编译】`DefaultGameManager`：
```java
public void endGame(AbstractGame game)   { try { game.endGame();   } finally { solveGameEnd(game); } }
public void abortGame(AbstractGame game) { try { game.abortGame(); } finally { solveGameEnd(game); } }
public void cancelGame(AbstractGame game){ try { game.cancelGame();} finally { solveGameEnd(game); } }

private void solveGameEnd(AbstractGame game) {
    game.setState(GameState.END);
    releaseGameKits(game);                                    // SpectatorSession.reset() + TeamSession.reset()
    MCZJUGameCore.getPlayerManager().removeAllPlayer(game);     // 玩家摘出对局 + profile 切回 lobby
    game.getGameRoom().setState(GameRoomState.READY);          // ★★ 释放房间
    this.gameList.remove(game);
}
```

调错的症状（不用再怀疑）：房间一直 `IN_GAME` → `/mgc join` 报"该游戏没有空闲的房间"；玩家仍在对局里、
profile 没切回 lobby。因为 `state` **不落盘**，重启即恢复 ⇒ 表现为"隔一阵子就没房间了"。
【范本】`InfernalGuessGame.java:437-497` 有完整注释与日志证据。

### 3.5 玩家加入 / 离开 / 死亡 / 重生

| 事件 | 挂钩点 | 证据 |
|---|---|---|
| 加入等待房间 | `GameWaitStrategy.onPlayerJoin(PlayerExt) : boolean` / `onPartyJoin(Party) : boolean` | 【字节码】 |
| 中途加入（仅 `implements MidGameJoinable`） | `boolean onPlayerMidJoin(PlayerExt)`；返回 `true` 才真的入局，`false` 会被 `leaveGame(JOIN_FAIL)` | 【反编译】`DefaultGameManager.tryMidJoin` |
| 等待阶段离开 | `GameWaitStrategy.onPlayerLeave(PlayerExt)`（**仅** `state == WAITING`） | 【反编译】`DefaultPlayerManager.leaveGame` |
| 对局阶段离开（`/mgc leave`、掉线） | `AbstractPlayerQuitStrategy.onPlayerQuit(PlayerExt, PlayerQuitReason)` | 【反编译】同上 |
| 死亡 | `AbstractPlayerDeathStrategy.onPlayerDeath(PlayerExt, PlayerDeathEvent)`；**MGC 先**发 `PlayerGameDeathEvent` 再回调策略 | 【反编译】`PlayerDeathListener` |
| 重生 | **MGC 无钩子**；用 `SpectatorSession`（§3.6）或自己监听 `PlayerRespawnEvent` | 【字节码】 |

**退出回调的三个硬事实**（【反编译】`DefaultPlayerManager.leaveGame`，顺序已逐条核对）：

1. 顺序是 `SpectatorSession.releaseFor(player)` → `TeamSession.forgetPlayer(player)` →
   `PlayerModeSwitch.forceRespawn` → **`playerGameMap.remove(player)`** → `TabManager.onPlayerLeave` →
   `WAITING ? wait.onPlayerLeave : quitStrategy.onPlayerQuit` → `switchProfile(null)`（回 lobby）。
2. 所以**回调里 `game.getPlayers()` 已经是剩下的名单**（走掉的人不在里面）。
3. **`removeAllPlayer(game)` 不回调任何策略** ⇒ 在退出回调里调 `GameManager.abortGame` 不会递归。

**RUNNING 阶段 MGC 不会替你结束对局**（只在 WAITING 时因"人跑光"调 `cancelGame`）⇒
子插件必须自己在退出回调里收尾，否则对局带着 0 个参与者跑完、房间一直 `IN_GAME`。
【范本】`InfernalGuessQuitStrategy.java:80-101`（判据抽成纯函数 `shouldAbortGame(remaining)`，
并显式打印"为什么没中止"的日志）。

**掉线（Alt+F4）也会走退出回调**（【反编译】`PlayerQuitListener`）：

```java
@EventHandler public void onPlayerInGameQuit(PlayerQuitEvent e) {
    PlayerExt p = new PlayerExt(e.getPlayer());
    if (!p.isInGame() && e.getPlayer().getGameMode() == GameMode.SPECTATOR) e.getPlayer().performCommand("lobby");
    MCZJUGameCore.getPlayerManager().leaveGame(p, PlayerQuitReason.DISCONNECT);   // ★ 无条件
}
```

⇒ 断线的 `reason` 是 `DISCONNECT`；此时 `leaveGame` 里 `keepSpectatorState = (game instanceof AutoReconnect
&& state == RUNNING)`，会保留旁观状态不清。

**断线重连**（只有 `implements AutoReconnect` 才有）：

```java
// 【反编译】PlayerReconnectListener
// PlayerQuitEvent(LOWEST)：AutoReconnect && RUNNING → pendingReconnects.put(uuid, WeakReference(game))
// PlayerProfileLoadedEvent(HIGHEST)：若仍未在局内 && 对局还在 gameList && RUNNING
//     → gameManager.joinGame(player, gameId, roomName)   ← 走的是 MidGameJoinable 那条路
//     失败 → switchProfile(null) + 传送主大厅
```

⚠️ 注意重连发生在 **`PlayerProfileLoadedEvent`**（profile 异步加载完之后），而不是 `PlayerJoinEvent`；
McGO 若要"重连回原位/恢复装备"，挂点也在这里。

```java
public abstract class AbstractPlayerQuitStrategy {          // 【字节码】
    protected final AbstractGame game;
    public AbstractPlayerQuitStrategy(AbstractGame game);
    public abstract void onPlayerQuit(PlayerExt player, PlayerQuitReason reason);
}

public enum PlayerQuitReason { DISCONNECT, COMMAND_QUIT, JOIN_FAIL }   // 【字节码】

public abstract class AbstractPlayerDeathStrategy {         // 【字节码】
    protected final AbstractGame game;
    public AbstractPlayerDeathStrategy(AbstractGame game);
    public abstract void onPlayerDeath(PlayerExt player, PlayerDeathEvent event);
}
```

⚠️ **`DefaultPlayerDeathStrategy` 会 `event.setCancelled(true)` + `setNoDamageTicks(10)`**（【反编译】），
即默认策略下玩家**根本不会真的死**。做射击游戏必须换成自己的策略（放行死亡 or 自己算击杀）。

### 3.6 死亡→观战→复活：`SpectatorSession`（1.5.0 自带，**最适合 CS 的复活/淘汰**）

```java
public final class SpectatorSession {                                    // 【字节码】
    public static final int DEFAULT_RESPAWN_SECONDS;

    public SpectatorSession(AbstractGame game);
    public static SpectatorSession of(AbstractGame game);                // 每 game 一个（IdentityHashMap）
    public static SpectatorSession ofPlayer(Player player);
    public static void releaseFor(PlayerExt player);

    public SpectatorSession respawnSeconds(int);          // > 0，否则抛
    public SpectatorSession reviveInvulnerableTicks(int);
    public SpectatorSession restoreHealthOnRevive(boolean);
    public SpectatorSession defaultAnchor(Location);
    public SpectatorSession notices(SpectatorNotices);
    public SpectatorSession onSpectate(Consumer<SpectatorTransition>);
    public SpectatorSession onRevive(Consumer<SpectatorTransition>);

    public void eliminate(PlayerExt player);                                    // 永久观战（爆破淘汰）
    public void eliminate(PlayerExt player, Location anchor, String message);
    public void awaitRespawn(PlayerExt player, Location watchLocation);          // 默认 respawnSeconds
    public void awaitRespawn(PlayerExt player, int seconds, Location watchLocation,
                             Function<Player, Location> respawnLocation,
                             Consumer<PlayerExt> onRevived);
    public boolean revive(PlayerExt player);
    public boolean cancelAwaitRespawn(PlayerExt player);

    public boolean isSpectating(UUID); public boolean isWaitingRespawn(UUID); public boolean isEliminated(UUID);
    public Location anchorFor(UUID);   public int secondsLeft(UUID);
    public List<PlayerExt> spectators(); public List<PlayerExt> waitingRespawn();
    public void reapply(PlayerExt); public void onPlayerQuit(PlayerExt);
    public boolean release(PlayerExt); public void reset();
}
```

【反编译】实现要点：
- 进入观战走 `PlayerModeSwitch.toSpectator(player, ...)`（**改 gamemode 为 SPECTATOR**），传送到 anchor；
- `awaitRespawn` 用 `CountDown.builder(MCZJUGameCore.getInstance(), seconds)` 每秒刷 actionbar + 音效，
  到点调 `respawnLocation` 函数取点、`PlayerModeSwitch.toMode(..., SURVIVAL/ADVENTURE...)` 回来；
- `reset()` 把所有人 `toMode(player, GameMode.ADVENTURE)` 并清空状态（`solveGameEnd` 会自动调）；
- 有 `SpectatorGuardListener`（已由 MGC 自动注册）处理死亡/重生/退出/profile 重新加载后的重放。

⚠️ **落盘状态提醒**（与 `docs/design/10` §安全设计、`mgc-subplugin-safety` §5.6 同一条）：
`setGameMode(SPECTATOR)` 会写进 playerdata。玩家中途 Alt+F4 时若没走 `reset/release`，
下次上线可能仍是旁观。`DefaultPlayerManager.leaveGame` 里有 `PlayerModeSwitch.forceRespawn`，
但**关服/崩溃**这条路要自己兜（`onEnable` 兜底见 §13）。

### 3.7 主动结束并判定胜负：顺序很重要

MGC **不会**替你 fire 任何"结果事件"（【反编译】全 jar 搜不到 `new GameResultEvent`）。
而 `StatisticsManager` 是靠这些事件记 WINS/LOSSES 的 ⇒ 想让排行榜/统计正确，必须自己发：

```java
// 1) 先在 RUNNING 状态下发击杀/死亡（统计只认 state == RUNNING 且在局玩家）
Bukkit.getPluginManager().callEvent(new PlayerGameDeathEvent(this, victimExt, killerUuid));

// 2) 判定完再发结果（WIN / LOSS / DRAW 三选一，逐玩家）
for (UUID winner : winners) Bukkit.getPluginManager().callEvent(new GameWinEvent(this, winner));
for (UUID loser  : losers ) Bukkit.getPluginManager().callEvent(new GameResultEvent(this, loser, GameResultEvent.Outcome.LOSS));

// 3) 最后才走 GameManager 结束（它会 removeAllPlayer + 释放房间）
MCZJUGameCore.getGameManager().endGame(this);
```

顺序证据（【反编译】`GameStatisticsManager`）：
- `reportDeath()` 要求 `game.getState() == GameState.RUNNING` 且玩家 `getGame() == game`；
  ⇒ **先 `endGame()` 再发死亡事件 = KILLS/DEATHS 永远记不上**。
- `onResult(GameResultEvent)` 是 MONITOR 监听，只要 gameId 已注册 + 玩家登录过就 +1，
  与"玩家是否还在局内"无关 ⇒ 放在 `endGame()` 之后发也能记账，但**放在之前更安全**（避免事件里读不到玩家）。

---

## 4. C · 房间（Room）机制

### 4.1 结论

1. **房间 = 一个 JSON 文件**：`plugins/MCZJUGameCore/rooms/<gameId>/<roomName>.json`。
2. `JsonGameRoom` 除 `getFilePath()/deleteRoom()` 外**一行序列化代码都不用写**：全部走
   `JsonMGCSerializable` 的 default 方法（Gson）。
3. **字段必须是 `public`、非 `final`、非 `static`、非 `transient`**——这一条比"字段类型"更致命，
   写错的表现是"JSON 里根本没有这个字段 / 重启后值丢了"（§4.2 有字节码级解释）。
4. 字段类型只支持 **`Boolean / String / Location / Integer / Long / Float / Double`**，
   以及**元素类型在上述范围内、声明为 `ArrayList`/`LinkedList` 的单层 `List<T>`**（§4.3）。
5. `GameRoomState` **只有两个值：`READY` / `IN_GAME`**，且 **`state` 不落盘**（重启必为 READY）。
   McGO 设计稿里的 `WAITING/COUNTDOWN/RUNNING/ENDED/CLOSED` 五态是**子插件自己的阶段**，
   要自己存在 Game 对象里，映射到 MGC 时只有"房间空闲/被占用"两种。
6. 多房间：`/mgcop room create <game> <room>` **或**代码里 `getGameRoomManager().createGameRoom(gameId, name)`。
7. **MGC 没有 arena（竞技场）概念**。房间只是一层 JSON 数据 + 占用状态；"这张图/这个场地"完全由子插件自己定义
   （InfernalGuess 用独立 `arenas.yml`；Maggoteers 用独立世界 `maggoteers_*`）。

### 4.2 `AbstractGameRoom` / `JsonGameRoom` 完整签名

```java
public abstract class AbstractGameRoom implements MGCSerializable {      // 【字节码】
    private String gameId;
    private String roomName;
    private GameRoomState state;          // 构造器里 = READY
    protected final ConsoleSender logger;
    private boolean modified;

    public AbstractGameRoom();
    public String getGameId();      public void setGameId(String);
    public String getRoomName();    public void setRoomName(String);
    public GameRoomState getState();public void setState(GameRoomState);
    public abstract boolean deleteRoom();
    public boolean isModified();    public void setModified(boolean);
    // 其余 getField/setField/getAllFields/save/deleteData 来自 MGCSerializable
}

public class JsonGameRoom extends AbstractGameRoom implements JsonMGCSerializable {  // 【字节码】
    public JsonGameRoom();
    public String getFilePath();     // <dataFolder>/rooms/<gameId>/<roomName>.json
    public boolean deleteRoom();     // = deleteData()
}

public enum GameRoomState { READY, IN_GAME }                            // 【字节码】
```

### 4.3 ★ 字段限制的**字节码级**根因（这一条最容易踩）

**(a) 落盘用的是 Gson，且把 private/protected/final 全排除了。**
【反编译】`LocationAdapter.getGsonBuilder()`：

```java
new GsonBuilder()
    .excludeFieldsWithModifiers(new int[]{2, 4, 8, 128, 16})
    .registerTypeAdapter(Location.class, new LocationAdapter())
    .setPrettyPrinting().create();
```

`2=PRIVATE, 4=PROTECTED, 8=STATIC, 128=TRANSIENT, 16=FINAL`，Gson 的语义是"字段带上其中**任意一个**修饰符就不序列化"。

⇒ **房间字段必须 `public`、不能 `final`、不能 `static`、不能 `transient`**。
这也顺便解释了为什么 `AbstractGameRoom` 的 `gameId/roomName/state` **不在 JSON 里**（都是 private）：
`state` 因此天生不落盘，加载时由 `JsonGameRoomLoader` 重新 `setGameId/setRoomName`。

**(b) 反射读写只认"本类声明的字段"。**
【反编译】`JsonMGCSerializable.getField/setField/getFieldType/getAllFields` 全部用
`this.getClass().getDeclaredField(name)` / `getDeclaredFields()` ⇒ **继承来的字段访问不到**
（所以字段必须声明在你的 `McGORoom` 里，不能塞到中间抽象类）。

**(c) 类型白名单**（房间编辑菜单能不能改，取决于它）。
【反编译】`RoomParameterEditor`：

```java
static final Map<Class<?>, Class<?>> BOXED = Map.of(
    boolean.class, Boolean.class, int.class, Integer.class, long.class, Long.class,
    float.class, Float.class, double.class, Double.class);
static final Map<Class<?>, Function<String, ?>> NUMBERS = Map.of(
    Integer.class, Integer::valueOf, Long.class, Long::valueOf,
    Float.class, Float::valueOf,  Double.class, Double::valueOf);

static boolean supports(Class<?> type) {
    return type == Boolean.class || type == String.class || type == Location.class
        || NUMBERS.containsKey(type);
}
```

⇒ **可编辑**：`boolean/Boolean`、`String`、`Location`、`int/Integer`、`long/Long`、`float/Float`、`double/Double`。
其余类型（`List`、`Map`、枚举、`ItemStack`…）在菜单里显示为 `BARRIER` + "此类型暂不支持编辑"，
但**仍然能被 Gson 落盘**（只是不能通过 GUI 改）。

**(d) `List<T>` 的额外条件**（【反编译】`GameRoomListSettingMenu.elementType`）：

- 字段声明类型必须是 `List` 且**能赋值 `ArrayList` 或 `LinkedList`**；
- 泛型必须是**具体的单层参数化类型**（`List<String>` ✅；`List<List<String>>` ❌；裸 `List` ❌）；
- 元素类型必须落在 (c) 的白名单里；
- 现有元素必须都能 `type.isInstance(...)`（混了别的类型 → 整个列表不可编辑）。

**(e) `Location` 落盘格式**（【反编译】`LocationAdapter`）：
`{world, x, y, z, yaw, pitch}`，读回时 `Bukkit.getWorld(world)`；**世界没加载 → `getWorld()` 为 null**，
传送会静默失败 ⇒ 传送前必须判 `loc.getWorld() != null`（范本：`InfernalGuessRoom.java:117-135`）。

### 4.4 字段命名约定（**游戏外的隐式契约**）

`GameRoomSelectMenu`（主菜单右键"选择房间"那个界面）会用**反射读房间类上的 public `String` 字段**：

```java
Field field = room.getClass().getField("displayName");   // String
Field field = room.getClass().getField("icon");          // String → Material.matchMaterial(icon)
Field field = room.getClass().getField("description");   // String
```

缺字段 → 显示 `<gray>未命名房间` + `REDSTONE_BLOCK` 图标（不报错，静默降级）。
【反编译】`GameRoomSelectMenu.setup()`。
⚠️ 同一方法里 `slotsFor(roomCount)` 在 `roomCount > 27` 时 **抛 `IllegalArgumentException`**
⇒ **单个游戏最多 27 个房间**，否则"选择房间"菜单直接打不开。

### 4.5 多房间怎么创建

| 方式 | 代码 / 命令 | 说明 |
|---|---|---|
| 管理命令 | `/mgcop room create <game> <room>`、`/mgcop room edit <game> <room>`、`/mgcop room delete <game> <room>`、`/mgcop room list <game>` | 需 `mgc.dev`；【反编译】`MGCOPCommand` |
| 代码创建 | `MCZJUGameCore.getGameRoomManager().createGameRoom(gameId, roomName)` | 内部 = `GameManager.createGameRoom` + `registerGameRoom` + `save()`（立即落盘） |
| 底层创建 | `MCZJUGameCore.getGameManager().createGameRoom(gameId, roomName)` | **不注册、不落盘**，一般别直接用 |

**不是"只能 /mgcop room create"** —— InfernalGuess 就在 `onEnable` 里自动建 `default` 房间（`InfernalGuessPlugin.java:155-190`）。
McGO 设计稿要求"默认 4 个房间 `mcgo-1`~`mcgo-4`"，照这个模式在 `ensureDefaultRoom()` 里循环建即可。

`GameRoomManager` 全签名（【字节码】）：

```java
public class GameRoomManager {
    public void loadGameRoom(String gameId, Class<? extends AbstractGameRoom> roomClass);
    public void reloadGameRooms(String gameId) throws Exception;      // 主线程、无活动对局、无未保存修改
    public void registerGameRoom(String gameId, AbstractGameRoom room);
    public void saveAllGameRoom();                                    // 异步
    public void saveGameRoom(String gameId);                          // 异步
    public void saveGameRoom(String gameId, String roomName);         // 异步
    public int  saveAllGameRoomDirectly();
    public int  saveGameRoomDirectly(String gameId);
    public boolean saveGameRoomDirectly(String gameId, String roomName);
    public AbstractGameRoom getRandomLeisureGameRoom(String gameId);   // 只挑 state == READY，随机
    public AbstractGameRoom createGameRoom(String gameId, String roomName);
    public boolean deleteGameRoom(String gameId, String roomName);     // 有活动对局会先 forceAbortGame
    public AbstractGameRoom getGameRoom(String gameId, String roomName);
    public List<AbstractGameRoom> getGameRooms(String gameId);
    public Set<String> getGameRoomNames(String gameId);
}
```

### 4.6 房间与 arena 的关系（**MGC 里没有 arena**）

| 概念 | MGC 有吗 | 由谁负责 |
|---|---|---|
| 房间（JSON + 占用状态） | ✅ `AbstractGameRoom` | MGC |
| 房间参数编辑界面 | ✅ `GameRoomSettingMenu`（`/mgcop room edit`，权限 `mgc.dev`） | MGC |
| 房间列表界面 | ✅ `GameRoomSelectMenu`（需 `@PlayerSelectable` + 主菜单右键） | MGC |
| 地图 / 竞技场 / 出生点 / 包点 | ❌ **完全没有** | **子插件** |
| 等待区 / 回程点 | ⚠️ 无专门概念，但房间字段可以放 `Location` | 子插件（范本就是在房间类里放 `waitLocation`/`returnLocation` 两个 `Location` 字段） |

范本的两条路：

- **InfernalGuess**：`arenas.yml` 存多竞技场（含 `spectate-spawn`/`world`），房间只存 `arenaName`（String）
  + `waitLocation`/`returnLocation`（Location）。
- **Maggoteers**：一张地图 = 一个独立世界 `maggoteers_*`，房间只存 `waitLocation`/`returnLocation`。

McGO 的设计稿（`docs/design/03` §7）要求地图独立世界 + 等待区/战斗区/包点/出生点。
**建议**：地图数据走 McGO 自己的 `maps/*.yml`（能力远超 MGC 房间字段），
房间只保留 `mapId`(String)、`mode`(String)、`teamCap`(int)、`roundsToWin`(int)、`roundSeconds`(int) 等标量，
以及 `displayName`/`icon`/`description` 三个隐式约定字段。

### 4.7 房间参数的管理员 GUI 编辑

`/mgcop room edit <game> <room>` → `new GameRoomSettingMenu(player, room).open()`（权限 **`mgc.dev`**）。

【反编译】`GameRoomSettingMenu` 的行为，写自研设置界面时要对齐：

- 6 行（54 格）；`4` 号格是标题；`45/51` 翻页；`53` 是"保存数据"（调 `saveGameRoom`）；
- 每页 **36 个参数**，按 `getAllFields()` 的声明顺序；
- 每个参数显示：类型、当前值（`Location` 会展开 world/x/y/z/pitch/yaw）、`@FieldDescription` 的附加说明行、
  是否可编辑；
- 可编辑类型的输入方式：`Boolean` → `DialogBuilder` 的开关；`String`/数字 → `DialogBuilder` 的文本框
  （150 tick 超时）；`Location` → **`player.selectLocation(callback)`**（走 `LocationSelector`，玩家点击方块取点）；
- 改完立刻 `setModified(true)`，**"保存"才写文件**；未保存时 `/mgcop reload game <id>` 会被拒绝。

⇒ McGO 自己的"房间设置 GUI"（设计稿 03 §6，房主可改）**不能**直接用 `GameRoomSettingMenu`（它锁 `mgc.dev`），
必须自己写 `Menu` 子类；但可以借用同一套 `getField/setField + setModified + saveGameRoom` 机制。

---

## 5. D · 队伍系统

### 5.1 结论

- `TeamSession` + `GameTeam` 提供：**分队、友伤保护、Tab 前缀、语音组**。
- **没有队内聊天隔离**。整个 1.5.0 jar 里唯一的聊天监听器是 `MentionChatListener`（@提及），
  `TeamSession` 的常量池里没有任何聊天相关的类 ⇒ **队内/全局聊天分流必须自己监听 `AsyncChatEvent`**（§5.6）。
- **没有自动平衡 / 换边 / 队伍人数上限**逻辑。只有 `assign / assignAll / unassign` 三个原语 ⇒ 平衡算法自己写。
- `TeamSession` 的生命周期由 MGC 托管：`solveGameEnd → releaseGameKits → TeamSession.reset()`；
  每局一个实例，同一个 `AbstractGame` 只能有一个（`IdentityHashMap`，旧实例会被 `reset()`）。

### 5.2 `GameTeam`（record，4 个字段）

```java
public final class GameTeam extends Record {                      // 【字节码】
    public GameTeam(String id, String displayName, NamedTextColor color, Material icon);
    public String id();  public String displayName();
    public NamedTextColor color();  public Material icon();
    public Component tabPrefix();          // 用 color + displayName 生成
    public Component colored(String text);
    public String plainName();
}
```

### 5.3 `TeamSession` 全签名

```java
public final class TeamSession {                                   // 【字节码】
    public TeamSession(AbstractGame game, Collection<GameTeam> teams);   // 主线程；teams 非空；id 不许重复
    public static TeamSession of(AbstractGame game);                     // 每 game 一个
    public static TeamSession ofPlayer(Player player);
    public static void forgetPlayer(PlayerExt player);

    public AbstractGame game();
    public List<GameTeam> teams();
    public GameTeam teamById(String id);

    public void assign(PlayerExt player, GameTeam team);       // 玩家必须在线 且 已在本局，否则抛 IllegalArgumentException
    public void assignAll(Collection<PlayerExt> players, GameTeam team);
    public void unassign(PlayerExt player);

    public GameTeam teamOf(UUID uuid);
    public GameTeam teamOf(Player player);
    public GameTeam teamOf(PlayerExt player);
    public boolean  hasTeam(UUID uuid);
    public Set<UUID> membersOf(GameTeam team);                 // 不可变快照
    public List<PlayerExt> onlineMembersOf(GameTeam team);
    public boolean isTeammate(Player a, Player b);
    public boolean isTeammate(UUID a, UUID b);
    public int size();

    public TeamSession friendlyFire(boolean protectSameTeam);  // 默认 true（保护），链式
    public boolean friendlyFireProtected();
    public TeamSession tabPrefixes(boolean);                   // 默认 true，链式
    public TeamSession voiceGroups(boolean);                   // 默认 true，链式
    public boolean voiceGroupsEnabled();

    public void applyTabPrefix(PlayerExt player);
    public void refreshTabPrefixes();
    public void resetTabPrefixes();
    public void syncVoiceGroups();
    public UUID voiceGroupOf(GameTeam team);
    public void cleanupVoiceGroups();

    public void onPlayerQuit(PlayerExt player);
    public void reset();                                       // 清分配 + 清 Tab 前缀 + 拆语音组 + 从 SESSIONS 移除
}
```

**全部写方法都 `requireMainThread()`**（`!Bukkit.isPrimaryThread()` → `IllegalStateException`）【反编译】。

友伤保护是**框架级监听器**，不用自己写（`TeamGuardListener` 已由 `ListenerInitializer` 自动注册）【反编译】：

```java
@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
public void onSameTeamDamage(EntityDamageByEntityEvent e) {
    // victim 是 Player → TeamSession.ofPlayer(victim) → friendlyFireProtected()
    // resolveAttacker(damager)：Player / Projectile(射手的) / TNTPrimed / AreaEffectCloud
    // 队友 → e.setCancelled(true)
}
```

⚠️ 它**只处理 `EntityDamageByEntityEvent`**。McGO 若走"自定义伤害/穿甲/爆炸"路径
（直接 `player.damage(n)` / `setHealth`），友伤保护就**不会**生效 ⇒ 自己的伤害结算里必须再判一次
`session.isTeammate(...)`。

### 5.4 队伍分配 / 换边 / 平衡：MGC 只给原语

| 需求 | MGC 支持 | 做法 |
|---|---|---|
| 分队 | ✅ `assign / assignAll` | 自己按"人少队优先"算 |
| 换边 | ⚠️ 只有 `unassign` + `assign` | 自己实现，并检查人数差（设计稿 03 §5："差 > 1 拒绝"） |
| 人数上限 | ❌ | 自己数 `membersOf(team).size()`，超了拒绝入队 |
| 自动平衡 | ❌ | 自己写（纯函数 + 单测，按 AGENTS.md §7） |
| 队伍锁定（倒计时最后 3s 禁止换边） | ❌ | 自己加标志位 |
| 友伤保护 | ✅ `friendlyFire(boolean)`（默认开） | 直接用 |
| 队伍 Tab 前缀 | ✅ `tabPrefixes(true)`，会调 `TabManager.setPrefix` | 直接用（`mgc.mgc` 玩家无 packetevents 时降级 warn） |
| 语音组（SimpleVoiceChat） | ✅ `voiceGroups(true)` + `syncVoiceGroups()` | 可选；`VoiceGroupUtil.isAvailable()` 为假时静默跳过 |
| 队内聊天 | ❌ **没有** | 自己写（§5.6） |

### 5.5 建议的用法骨架

```java
private static final GameTeam RED  = new GameTeam("red",  "<red>红队",  NamedTextColor.RED,  Material.RED_BANNER);
private static final GameTeam BLUE = new GameTeam("blue", "<blue>蓝队", NamedTextColor.BLUE, Material.BLUE_BANNER);

// onGameStart（主线程）里：
TeamSession teams = new TeamSession(this, List.of(RED, BLUE))
        .friendlyFire(true)
        .tabPrefixes(true)
        .voiceGroups(false);          // 语音组按需开；关掉最省事
for (PlayerExt p : getPlayers()) {
    teams.assign(p, chooseSide(p));   // 自己算"人少的那边"
}
```

### 5.6 队内聊天必须自己写（示例，**已按 Paper API 写，标注见 §13**）

```java
public final class McGOChatRouter implements Listener {

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        PlayerExt ext = new PlayerExt(player);
        AbstractGame game = ext.getGame();
        if (!(game instanceof McGOGame mcgo) || game.getState() != GameState.RUNNING) {
            return;                            // 不在本局 → 完全不干预
        }
        TeamSession teams = TeamSession.of(game);
        GameTeam team = teams == null ? null : teams.teamOf(player);
        if (team == null) {
            return;                            // 观战/未分队 → 交给别的通道（或不拦截）
        }

        // 取消原广播，自己发给"队友 + 控制台"
        event.setCancelled(true);
        Component msg = TextParser.parse("<gray>[队伍] ")
                .append(team.colored("<white>" + player.getName() + "<gray>: "))
                .append(event.message());
        for (PlayerExt mate : teams.onlineMembersOf(team)) {
            mate.player().sendMessage(msg);
        }
        Bukkit.getConsoleSender().sendMessage(msg);
    }
}
```

要点（都是踩坑点）：

1. **优先级 `LOWEST`**：MGC 的 `MentionChatListener` 是 `NORMAL` + `ignoreCancelled = true`，
   你 `LOWEST` 取消后它自然跳过，不会把 @ 播报漏到全服。
2. **必须放行不属于本局的玩家**（否则会把大厅/别的游戏聊天吃掉）—— AGENTS.md §6.3 的同一条要求。
3. 命令不走 `AsyncChatEvent`，无需额外过滤 `/`。
4. 若想保留原版渲染只筛观众，Paper 有 `event.viewers()`（可变 `Set<Audience>`）可过滤，
   但**这条在本环境未验证**（见 §13），先按"取消 + 手动发"这条最稳的路走。

---

## 6. E · UI（Sidebar / Menu / 容器 GUI）

### 6.1 Sidebar（1.5.0 自带）

```java
public final class Sidebar {                                        // 【字节码】
    public static final int MAX_LINES = 15;
    public Sidebar(String key, String title);       // 主线程；server 关闭时抛 IllegalStateException
    public void attach(Player player);              // player.setScoreboard(this.board)
    public void detach(Player player);              // 恢复 manager.getMainScoreboard()
    public void update(List<Component> lines);      // 超过 15 行截断
    public static Component divider();              // <dark_gray>----------------
}
```

【反编译】实现细节与限制：

- 构造时 `Bukkit.getScoreboardManager().getNewScoreboard()` + `registerNewObjective(key, DUMMY, title)` + `SIDEBAR` 槽
  ⇒ **每个 `Sidebar` 实例持有自己的一块计分板**，多玩家可共用同一实例（`attach` 多个人）。
- `update()` 把每行 `LegacyComponentSerializer.legacySection().serialize(...)` 成**字符串**，
  以该字符串作为 score entry；`numberFormat(NumberFormat.blank())` 隐藏分数。
- ⚠️ **两行文本完全相同会被合并成一行**（score entry 就是那行文本本身，Gson 无关，是记分板语义）。
  范本绕法：每行拼不同的 `<black>`/`<dark_gray>` 后缀或不同的隐藏字符；MGC 未做去重/唯一化。
- ⚠️ **会与其它侧边栏冲突**：`attach` 直接 `player.setScoreboard(...)` 覆盖；
  `detach` 直接换成主计分板（**不是**恢复"原来的那块"）⇒ 与别的插件抢侧边栏时后写者赢。
- **没有内置刷新频率**：`update` 是你自己调。要每秒刷新就自己 `runTaskTimer(plugin, this::refresh, 20, 20)`。
- 全仓 **没有任何真实子插件用 MGC 的 `Sidebar`**（Maggoteers 自己写了 `ui/RunScoreboard.java`）⇒ 见 §13。

**它适合 McGO 吗？** 适合，但要遵守一条：**只创建一个 objective（`mcgo_sidebar`）、只 attach 本局玩家、
对局结束 `detach` 回主计分板**（设计稿 03 §9 已经这么要求）。

### 6.2 `Menu` / `MenuFacade` / `SlotAction`

```java
public abstract class Menu implements InventoryHolder {             // 【字节码】
    protected final @NotNull PlayerExt player;
    protected @NotNull Inventory inventory;
    protected final Object[] args;

    public Menu(Player player, Object... args);
    protected Menu(Player player, Object[] args, @Nullable String title);

    protected abstract void setup();
    protected abstract String getTitle();
    protected abstract @Range(from = 1, to = 6) int getRows();      // ★ 1~6 行，即 9~54 格
    protected abstract String getPermission();

    public void open();                    // 有权限才 setup + openInventory
    public final void openUnchecked();     // 不检查权限
    public void handleClick(InventoryClickEvent event);   // 默认按 slot → SlotAction
    public void handleClose();
    public Object[] getArgs();
    public @NotNull Inventory getInventory();

    protected void setSlot(int slot, ItemStack item);
    protected void setSlot(int slot, ItemStack item, SlotAction action);
    protected void refresh();      // clearMenu() + setup() + updateInventory()
    protected void clearMenu();
}

@FunctionalInterface
public interface SlotAction {                                       // 【字节码】
    void execute(PlayerExt player, InventoryClickEvent event);
}

public class MenuFacade implements Listener {                       // 【字节码】
    public static void registerMenu(String menuId, Class<? extends Menu> menuClass);
    public static Set<String> getMenuIds();
    public static boolean open(String menuId, Player player, Object... args);
    @EventHandler public void onClick(InventoryClickEvent event);   // 全局：holder instanceof Menu → setCancelled(true)
    @EventHandler public void onClose(InventoryCloseEvent event);
}
```

关键事实：

1. **容器空间够用**：`getRows()` 支持 1~6（`@Range(from=1,to=6)`），即最大 **54 格大箱子**。
   ⇒ 设计稿 03 的"房间列表 54 格"✅、"房间设置 54 格"✅、"队伍面板 27 格（3 行）"✅ **全部可做**。
2. **点击取消是全局的**：`MenuFacade.onClick` 对"top inventory 的 holder `instanceof Menu`"一律
   `setCancelled(true)`，并只把落在 top inventory 内的 slot 转发给 `handleClick`。
   ⇒ **不必自己写 InventoryClickEvent 守卫**；但**别人插件的菜单**也走这个逻辑（只认 `Menu` 子类，不会误伤普通箱子）。
3. `registerMenu` 要求构造器签名 **`(Player, Object...)`（public）**，否则抛 `IllegalArgumentException`；
   menuId **全局唯一**且**大小写不敏感**（内部 `toLowerCase`），重复注册抛异常。
   ⇒ McGO 的 menuId 统一加前缀 `mcgo-`（范本 `infernalguess-codex`）。
4. `MenuFacade` 是**静态注册表**，MGC 重启/disable 不会清空你的注册（进程内静态）——注册一次即可，
   但热重载插件后重复注册会抛 "Menu already registered"，要 `try/catch`（范本 `InfernalGuessPlugin.java:214-226`）。
5. `/menu <menuId> <player> [args...]`（权限 `menu.op`）可由管理员远程打开你注册的菜单（【字节码】`MenuCommand`）。
6. ⚠️ **`open()` 会 `player.hasPermission(getPermission())`**。`getPermission()` 返回**空串**时，
   Bukkit 对未定义权限的默认值是 `PermissionDefault.OP`（【推断】见 §13），非 OP 会被**静默拒绝**（什么都不发生）。
   MGC 自己的 `KitMenu` 用 `""` + `show()`（= `openUnchecked()`）绕过。
   ⇒ McGO 想"所有人可开"，要么 `openUnchecked()`，要么在 `plugin.yml` 里声明 `default: true` 的权限节点。

### 6.3 三个可以直接抄的 MGC 原生容器界面

| 类 | 用途 | 能不能直接给 McGO 用 |
|---|---|---|
| `GameRoomSelectMenu` | "选择一个游戏房间"（5 行，最多 27 个房间） | ⚠️ 能用但风格是 MGC 的（图标壳 + `displayName/icon/description` 反射）；点击 = 先 TP 到游戏大厅再无条件入局 |
| `GameRoomSettingMenu` | 房间参数编辑（`mgc.dev`） | ❌ 权限锁死；但字段编辑机制可复用 |
| `GameRoomListSettingMenu` | 房间 `List<T>` 字段编辑 | ❌ 同上 |

【反编译】`GameRoomSelectMenu` 的点击动作（要对齐"入局语义"时很重要）：

```java
// lambda：点某个房间
if (lobbyManager.hasLobby(gameId)) { 若在局内则 warn 并 return；否则 teleport(getGameLobby(gameId)); }
gameManager.joinGame(player, gameId, roomName);      // ← 无论前面是否早退，都会入局
```

### 6.4 kit 菜单族（`SeatPickMenu` / `ChoiceMenu` / `NumberMenu` / `ItemPickMenu` / `ConfirmMenu`）

它们全部继承 `KitMenu`，并且**都要求一个 `Pending<T>`**（阻塞式等待玩家选择，配合 `Prompts` 使用）。
【字节码】

```java
public final class ChoiceMenu extends KitMenu {
    public ChoiceMenu(Player player, String title, List<ChoiceOption> options, String hint, Pending<String> pending);
}
public final class SeatPickMenu extends KitMenu {
    public SeatPickMenu(Player player, String title, List<Seat> candidates, Pending<Seat> pending);
}
public final class NumberMenu extends KitMenu {
    public NumberMenu(Player player, String title, int min, int max, String hint, Pending<Integer> pending);
}
public final class ConfirmMenu extends KitMenu {
    public ConfirmMenu(Player player, String title, String description, List<String> details,
                       String yesLabel, String noLabel, Pending<Boolean> pending);
}
public final class ItemPickMenu<T> extends KitMenu {
    public ItemPickMenu(Player player, String title, List<T> items, HandItemCodec<T> codec,
                        AskOptions options, Pending<T> pending);
}
```

**用途**：回合制/投票类交互——"请选择要攻击的座位"、"买几个"、"确认吗"、"从手牌里选一张"。
`Pending.await(seconds, fallback)` **会阻塞等待**（配合 `GameThread` 的虚拟线程跑游戏主循环）。

**对 McGO 的结论**：❌ **不要用这一套做射击游戏的主交互**。理由：
- 它把"玩家输入"变成**阻塞的同步调用**，而 CS 风格是每 tick 实时循环 + 事件驱动；
- 它的设计前提是 `GameThread`（虚拟线程）里 `await`，主线程只做 `call/run`；
- 这些类在本环境**零真实使用**（§13）。

McGO 需要的是：自己写 `Menu` 子类（队伍面板、房间设置、商店），用 `SlotAction` 直接改状态，
不要引入 `Pending`。

### 6.5 顺带：`Hand` / `HandLayout`（1.5.0 自带的手牌/热键栏布局）

```java
public final class HandLayout {                                     // 【字节码】
    public static final int OFFHAND_SLOT, MAIN_SIZE, ARMOR_FROM, ARMOR_TO;
    public static HandLayout.Builder builder();
    public static HandLayout contiguous(int size);
    public static HandLayout mainInventory(int... slots);
    public List<Integer> handSlots();
    public int capacity();
    public boolean isHandSlot(int slot);
    public boolean isReserved(int slot);
    public Map<Integer, ItemStack> reservedItems();
    public boolean lockOffhand();
    public void applyTo(PlayerInventory inv);
}

public final class HandGuardListener implements Listener {           // 【字节码】
    public HandGuardListener(HandLayout layout,
                             Predicate<ItemStack> owned,      // 哪些物品属于本玩法（保护）
                             Predicate<Player> inGame);       // 哪些玩家受保护
    // 监听 drop / swapHands / inventoryClick / drag / interact / blockPlace
}
```

对 McGO 有用：**枪械热键栏 = 固定槽位 + 预留槽 + 锁副手**，`HandGuardListener` 帮你看住"不许扔枪/不许换副手"。
⚠️ 它**不会自动注册**（不在 `ListenerInitializer` 里），要自己 `registerEvents`。
⚠️ 本环境零使用先例（§13）。

---

## 7. F · 计时 / 回合

### 7.1 结论

| 类 | 有没有自己的调度 | 适合什么 | 对 McGO 的建议 |
|---|---|---|---|
| `CountdownEngine` | ❌ 纯计数器，必须自己调 `tick()` | 回合剩余秒数、准备阶段 | ✅ 回合状态机用它（每 tick 里 `if (engine.tick()) ...`） |
| `TurnTimer` | ✅ 自己 `runTaskTimer(..., 20, 20)`，带 bossbar/actionbar/xp 显示 | 单回合倒计时（棋类） | ⚠️ 能用；**XP 模式会改 `setLevel/setExp`**（落盘状态） |
| `CountDown`（`utils`） | ✅ 自己 `runTaskTimer`，绑定 `JavaPlugin` | 通用秒级倒计时 | ✅ **最推荐**（可绑 McGO 自己的 plugin，MGC 停了也不炸） |
| `ActionClock` | ✅ 自己跑，单人 bossbar，主时间+加时 | "准备时间 15s + 加时" | ⚠️ 每玩家一个 bossbar，适合买枪倒计时 |
| `PromptTimer` | ✅ 依赖 `GameThread` + `Pending` | 回合制提问倒计时 | ❌ 射击游戏不要用 |

**"每 tick 射击循环"没有任何 MGC 类能帮你** —— 自己 `runTaskTimer(plugin, ..., 1L, 1L)`。
不要用 `CountdownEngine` 做 tick 循环（它按秒设计）。

### 7.2 `CountdownEngine`

```java
public final class CountdownEngine {                               // 【字节码】
    public CountdownEngine(int totalSeconds);        // 负数抛 IAE
    public int getTotalSeconds(); public int getSecondsLeft();
    public State getState();                          // IDLE/RUNNING/PAUSED/COMPLETED/CANCELLED
    public boolean isRunning(); public boolean isPaused();
    public int getSecondsElapsed(); public float getProgress();
    public void start();  public void pause(); public void resume();
    public void restart(); public void reset(); public void cancel();
    public boolean tick();                            // ★ 返 true = 刚刚归零
}
```

【反编译】语义：`tick()` 在非 RUNNING 时返 false；归零那一拍把状态置 `COMPLETED` 并返 true；
`start()` 在非 IDLE 状态抛 `IllegalStateException`（想重用要 `restart()`）。

### 7.3 `TurnTimer`（builder）

```java
public class TurnTimer {                                           // 【字节码】
    public static TurnTimer.Builder builder(int totalSeconds);
    public void start(); public void pause(); public void resume();
    public void restart(); public void reset(); public void cancel();
    public int getSecondsLeft(); public int getTotalSeconds(); public float getProgress();
    public boolean isRunning(); public boolean isPaused();
    public CountdownEngine.State getState();

    public static final class Builder {
        public Builder displayTo(Player player, DisplayMode mode);
        public Builder displayTo(PlayerExt player, DisplayMode mode);
        public Builder displayToAll(Collection<? extends Player> players, DisplayMode mode);
        public Builder displayToAll(List<PlayerExt> players, DisplayMode mode);
        public Builder onTick(TickCallback onTick);          // void onTick(int secondsLeft, TurnTimer self)
        public Builder onComplete(Runnable);
        public Builder onCancel(Runnable);
        public TurnTimer build(); public TurnTimer buildAndStart();
    }
    public enum DisplayMode { NONE, ACTION_BAR, BOSS_BAR, XP }
    @FunctionalInterface public interface TickCallback { void onTick(int s, TurnTimer t); }
}
```

【反编译】要点：
- 调度器用的是 **`MCZJUGameCore.getInstance()`**（不是你的 plugin）⇒ MGC 被 disable 时会抛
  `IllegalPluginAccessException`（关服链上要注意，见 §13）；
- `DisplayMode.XP` 会把玩家 `level` 设成剩余秒、`exp` 设成进度，并在 `cleanupDisplay()` 里用快照还原
  —— **快照只在内存**，关服/掉线就丢（`mgc-subplugin-safety` §5.6 的同一类风险）；
- `BOSS_BAR` 模式懒创建 `BossBar`，`displayToAll` 只影响开始时在线的人。

### 7.4 `CountDown`（`utils`，**推荐**）

```java
public class CountDown {                                           // 【字节码】
    public static CountDown.Builder builder(JavaPlugin plugin, int totalSeconds);
    public void start(); public void restart(); public void cancel();
    public int getSecondsLeft(); public int getTotalSeconds(); public int getSecondsElapsed();
    public float getProgress(); public boolean isRunning();

    public static final class Builder {
        public Builder onTick(TickCallback onTick);   // void onTick(int secondsLeft, CountDown self)
        public Builder onComplete(Runnable); public Builder onCancel(Runnable);
        public CountDown build(); public CountDown buildAndStart();
    }
    public enum CountDownState { IDLE, RUNNING, COMPLETED, CANCELLED }
    @FunctionalInterface public interface TickCallback { void onTick(int s, CountDown c); }
}
```

与 `TurnTimer` 的区别：**没有显示层**、**调度绑定你自己的 plugin**、API 更小。
`SpectatorSession` 的复活倒计时内部就是用 `CountDown.builder(MCZJUGameCore.getInstance(), seconds)`。

### 7.5 `ActionClock`（单人 bossbar 倒计时）

```java
public final class ActionClock {                                   // 【字节码】
    public ActionClock(Plugin plugin, Player owner, int mainSeconds, int extraSeconds);
    public int main(); public int extra(); public int total();
    public boolean isRunning();
    public void setOnExpire(Runnable);
    public void start(); public void pause(); public void resume(); public void stop();
    public void refreshExtra(int seconds);
    // 内部：每 20t 递减 1s，bossbar 显示，到 0 调 onExpire
}
```
适合"买枪阶段 15 秒，可加时"这种**单人**倒计时（每玩家一个实例）。

### 7.6 对"回合制（准备 / 进行 / 结算）"的建议

MGC 的 `GameState` 只有 `WAITING → STATING → RUNNING → END`，**不会**表达"第 3 回合 / 买枪阶段"。
所以 McGO 需要自己的阶段机（设计稿 `docs/design/02`），建议形状：

```java
enum MatchPhase { BUY, LIVE, ROUND_END, HALF_TIME, MATCH_END }   // 自己写
// 用 CountdownEngine 记剩余秒数；用 runTaskTimer(plugin, this::tick, 1L, 1L) 做唯一游戏循环
// 阶段判据用"电平"不用"边沿"（mgc-subplugin-safety §5.5）：
//   每 tick 都从状态推导"该不该结束这一回合"，而不是只在某个事件出现的那一拍判一次
```

【字节码】`GameState`：
```java
public enum GameState { WAITING, STATING, RUNNING, END }
```
`STATING` 是 `gameStart()` 里 `onGameStart()` 执行期间的瞬时状态（正常不会观察到）。

---

## 8. G · 玩家数据持久化

### 8.1 结论：MGC 有**两套**，名字很像、用途完全不同

| | ① profile（背包/经验） | ② player data（自定义 JSON 字段） |
|---|---|---|
| 类 | `ProfileManager` / `ProfileCapture` / `PlayerSnapshot` / `ProfileStorageManager` | `PlayerDataManager` / `JsonPlayerData` / `AbstractPlayerData` |
| 存什么 | **背包 36 格 + 护甲 4 + 副手 + 末影箱 27 + 经验等级/进度**（字节数组） | 你声明的 public 字段（任意 Gson 支持类型） |
| 键 | `UUID → profileId → PlayerSnapshot`；profileId **就是 gameId**（离开时 `"lobby"`） | `gameId → playerId(uuid) → 你的数据对象` |
| 落盘 | `plugins/MCZJUGameCore/profiles/<uuid>.yml` | `plugins/MCZJUGameCore/player_data/<gameId>/<uuid>.json` |
| 谁触发 | **MGC 自动**（join 时 `switchProfile(gameId)`，leave/结束回 `lobby`） | **你**：`registerPlayerData` 一次 + 用的时候 `getData(...)` |
| McGO 该用 | ✅ 用它（"局内清空背包、局外还原"正好是它的语义） | ✅ 用它存 Go 币/击杀数/胜利数 |

### 8.2 profile 的真实行为（**必须知道的副作用**）

```java
public class ProfileManager implements Listener {                  // 【字节码】
    public void switchProfile(Player player, String targetProfileId);
    public void startAutoSave(long intervalTicks);   // MGC 自己 startAutoSave(36000)
    public void stopAutoSave();
    public void shutdown();
}

public class ProfileCapture {                                       // 【字节码】
    public PlayerSnapshot capture(Player player);
    public void apply(Player player, PlayerSnapshot snapshot);
}

public final class PlayerSnapshot extends Record {                  // 【字节码】
    public PlayerSnapshot(byte[] mainContents, byte[] armorContents, byte[] offhand,
                          byte[] enderChest, int xpLevel, float xpProgress);
    public static PlayerSnapshot empty();
}
```

【反编译】`ProfileManager.switchProfile` 的顺序：
`capture(current)` → 存回 `fromProfileId` → `apply(target)` → `applyConfiguredProfileState(target)` → 落盘（异步）。

`applyConfiguredProfileState`（**只在 `profileId.equals("lobby")` 时**做这些）：
- `clearActivePotionEffects()`；`MAX_HEALTH` 基础值改回 20、移除全部 modifier；
- `health=20`、`absorption=0`、`food=20`、`saturation=20`、`exhaustion=0`、`fireTicks=0`、`freezeTicks=0`、
  `fallDistance=0`、空气回满；
- 若 `config.yml` 的 `lobby-profile-features` 开着：`setGameMode(ADVENTURE)` + 永久 `SATURATION` 效果；
- 非 lobby：移除 `SATURATION`；`LobbyMenuClock` 只在 lobby 强制塞进固定槽（第 9 格 = index 8）。

**关键副作用（这三条必须写进设计文档）**：
1. **进局 = 换到"该游戏专属 profile"**，第一次进是**空 profile** ⇒ `ProfileCapture.apply(player, null)` 会
   `setStorageContents(空36)` + 清护甲/副手 + **清空末影箱** + `setLevel(0)` + `setExp(0)`。
   ⇒ **玩家的经验条与末影箱在局内会被清空**（离开时还原）。McGO 若用 XP 条做 HUD 要记住这件事。
2. 玩家"在局内"时的存档身份 = `gameId`。**同一 gameId 的所有房间共用一个 profile**（不是每房间一个）。
3. `switchProfile` 里 `playerProfileCache.get(uuid)` 直接解引用（【反编译】没有 null 检查）⇒
   若玩家 profile 还没加载完就进游戏，会 NPE（见 §13）。

### 8.3 自定义玩家数据（推荐 McGO 用它存 Go 币/统计）

```java
public class PlayerDataManager {                                   // 【字节码】
    public void registerPlayerData(String gameId, Class<? extends AbstractPlayerData> dataClass);
    public void loadAllPlayerData(String gameId, Class<? extends AbstractPlayerData> dataClass);
    public void saveAllPlayerData();          public void saveAllPlayerDataAsync();
    public void savePlayerData(String playerId);
    public void savePlayerDataAsync(String playerId);
    public AbstractPlayerData getPlayerData(String gameId, String playerId);
    public <T extends AbstractPlayerData> T getPlayerData(String playerId, Class<T> dataClass);
    public <T extends AbstractPlayerData> List<T> getAllPlayerData(Class<T> dataClass);
    public List<AbstractPlayerData> getAllPlayerData(String gameId);
    public void startAutoSave(long intervalTicks);   // MGC 自己 startAutoSave(36000)
}

public abstract class AbstractPlayerData implements MGCSerializable {   // 【字节码】
    private String playerID;   private String gameID;   private boolean modified;
    public boolean isModified();   public void setModified(boolean);
    public String getPlayerID();
    void setPlayerID(String);      // ★ package-private：子插件设不了（由 MGC 加载器负责）
    String getGameID();            // ★ package-private
    void setGameID(String);
}

public class JsonPlayerData extends AbstractPlayerData implements JsonMGCSerializable {  // 【字节码】
    public JsonPlayerData();
    public String getFilePath();   // player_data/<gameId>/<playerId>.json
}
```

用法（【范本】`InfernalGuessPlayerData.java`）：

```java
public final class McGOPlayerData extends JsonPlayerData {
    public long goCoins;            // ★ public，非 final
    public int kills;   public int deaths;   public int wins;   public int matches;

    /** 唯一的写入口：一定要 setModified(true)，否则不落盘。 */
    public void addKill() { kills++; setModified(true); }
}
```

**字段规则与房间完全一致**（同一个 Gson builder、同一套 `getDeclaredField`）：
`public` + 非 `final` + 非 `static` + 非 `transient`；`private` 会**静默不落盘**（表现："重启后进度没了"）。

```java
// 取数据（registerPlayerData 之后才行；未注册会抛 RuntimeException）
McGOPlayerData data = new PlayerExt(player).getData(McGOPlayerData.class);
data.addKill();
```

`PlayerExt` 相关签名（【字节码】）：

```java
public final class PlayerExt extends Record {
    public PlayerExt(Player player);
    public Player player();
    public Sender sender();  public Sender actionBarSender();
    public String getName(); public UUID getUniqueId(); public String getDisplayName();
    public AbstractGame getGame();  public boolean isInGame();
    public boolean isInARunningGame();                 // state == RUNNING
    public boolean isInGame(Class<? extends AbstractGame> gameClass);
    public void switchProfile(String profileId);       // null → "lobby"
    public void selectLocation(Consumer<Location> cb); // 走 LocationSelector 取点
    public void giveItemIfDontHave(String itemId);
    public void giveItem(String itemId);  public void giveItem(String itemId, int amount);
    public void giveItem(ItemStack item);
    public void resetState();                          // 清火/冰/回满血/清药水（不动背包）
    public void quitGame(PlayerQuitReason reason);     // = PlayerManager.leaveGame
    public <T extends AbstractPlayerData> T getData(Class<T> dataClass);
    public AbstractPlayerData getData(String gameId);
}
```

⚠️ `PlayerExt.equals` 只比 UUID（record 被重写）⇒ 可以安全地当 Map 键，但**长生命周期**还是用 UUID。

### 8.4 "有没有现成的金币/统计字段"

**没有**。`PlayerExt` / `AbstractPlayerData` 里没有任何金币、击杀、等级字段。
- 全服统计（击杀/死亡/胜场）走 MGC 的 `GameStatistic`（§9），**只有 7 个固定维度**；
- 自定义数值（Go 币、爆头数、连杀）必须存进你自己的 `JsonPlayerData` 子类；
- 想让它在 `/mgc stats` 界面里显示，用 §9.4 的 `StatisticDisplay`（`Function<UUID,String>`）接到你的数据上。

---

## 9. H · 统计与排行榜

### 9.1 结论

- MGC 自带**七维统计**（`GameStatistic`），**自动采集**：击杀/死亡/场次/胜/负/平/在线时长。
- 采集有前提：**对局处于 `RUNNING`**、玩家**在局内**、**不是旁观者（GameMode.SPECTATOR）**。
- `WINS/LOSSES/DRAWS` 靠 **`GameResultEvent`**，而 MGC **自己不 fire 它** ⇒ 必须子插件发（§3.7）。
- 排行榜是**两套**：`AbstractLeaderboard`（自由实现）/ `PlayerDataLeaderboard`（直接读你的 `JsonPlayerData` 字段，最省事）。
- 全息展示实体由 `/mgcop leaderboard create|edit|delete` 管理，**代码里不生成实体**。

### 9.2 `GameStatistic` / `GameStatisticsManager`

```java
public enum GameStatistic {                                        // 【字节码】
    PLAY_TIME_SECONDS, KILLS, DEATHS, GAMES_PLAYED, WINS, LOSSES, DRAWS;
    public String displayName();  public Material icon();
}

public final class GameStatisticsManager implements Listener {      // 【字节码】
    public long get(UUID playerId, String gameId, GameStatistic stat);
    public long add(UUID playerId, String gameId, GameStatistic stat, long amount);
    public long set(UUID playerId, String gameId, GameStatistic stat, long value);   // 负数抛 IAE
    public boolean reportDeath(AbstractGame game, UUID victimId, UUID killerId);     // ★ 手报送一次击杀
    public void register(Plugin owner, Collection<StatisticDisplay> additions);       // 自定义统计展示
    public List<StatisticDisplay> getDisplays(String gameId);
    public void tick();     // MGC 主类每 tick 调（PLAY_TIME_SECONDS 靠它）
}
```

【反编译】`reportDeath` 的判据（解释为什么"统计没记上"）：

```java
if (game.getState() == GameState.RUNNING && eligible(game, victim)) { ... }
// eligible = Bukkit.getPlayer(id) 不为空 && ext.getGame() == game && 不是 SPECTATOR
// 同一 tick 内同一 victim 只记一次（DeathKey 去重）
```
并且它会 fire `GameDeathEvent` + `GameKillEvent`（`GameKillEvent` 可取消、可 `setKillerId` 改判），
只有 `!cancelled` 才 `+1`。

**自动采集清单**（【反编译】事件监听）：

| 统计 | 触发点 |
|---|---|
| `GAMES_PLAYED` | `GameStartEvent` / `PlayerGameJoinEvent`（RUNNING 且在局） |
| `KILLS` / `DEATHS` | `PlayerGameDeathEvent`（MGC 的 `PlayerDeathListener` 自动发）或 `reportDeath(...)` |
| `WINS` / `LOSSES` / `DRAWS` | `GameResultEvent`（**你发**） |
| `PLAY_TIME_SECONDS` | `tick()` 每 20 tick 给每个在局玩家 +1 |

### 9.3 事件签名（你要发的都在这里）

```java
public class GameResultEvent extends Event implements Cancellable {          // 【字节码】
    public GameResultEvent(AbstractGame game, UUID playerId, Outcome outcome);
    public GameResultEvent(String gameId, UUID playerId, Outcome outcome);
    public String getGameId();  public UUID getPlayerId();  public Outcome getOutcome();
    public enum Outcome { WIN, LOSS, DRAW }
}
public final class GameWinEvent extends GameResultEvent {                    // 【字节码】
    public GameWinEvent(AbstractGame game, UUID playerId);
    public GameWinEvent(String gameId, UUID playerId);
}
public final class GameDeathEvent extends Event implements Cancellable {     // 【字节码】
    public GameDeathEvent(AbstractGame game, UUID victimId);
}
public final class GameKillEvent extends Event implements Cancellable {      // 【字节码】
    public GameKillEvent(AbstractGame game, UUID victimId, UUID killerId);
    public UUID getKillerId();  public void setKillerId(UUID);
}
public final class PlayerGameDeathEvent extends Event {                      // 【字节码】
    public PlayerGameDeathEvent(AbstractGame game, PlayerExt player, UUID killerId);
}
public final class GameStartEvent extends Event {                            // 【字节码】
    public GameStartEvent(AbstractGame game);
    public List<PlayerExt> getPlayers();
}
public final class PlayerGameJoinEvent extends Event {                       // 【字节码】
    public PlayerGameJoinEvent(AbstractGame game, PlayerExt player);
}
public final class GameStatisticChangedEvent extends Event {                 // 【字节码】
    public enum Source { AUTOMATIC, REPORTED_DEATH, API }
}
public final class GameStatisticCollectEvent extends Event { /* Cancellable */ }
```

### 9.4 自定义统计展示（爆头数、连杀、Go 币都能进 `/mgc stats`）

```java
public final class StatisticKey extends Record {                    // 【字节码】
    public StatisticKey(String gameId, String statisticId);         // statisticId 需匹配 [a-z0-9_-]+
}
public final class StatisticDisplay extends Record {                // 【字节码】
    public StatisticDisplay(StatisticKey key, String name, Material icon, Function<UUID, String> value);
    public static StatisticDisplay of(StatisticKey, String, Material, Function<UUID, String>);
}
```

接法（【反编译】`AchievementMenu.statistics()` 会把这些排在 7 个内置项之后）：

```java
MCZJUGameCore.getGameStatisticsManager().register(McGOPlugin.getInstance(), List.of(
    StatisticDisplay.of(new StatisticKey("mcgo", "go_coins"), "Go 币", Material.GOLD_INGOT,
        uuid -> String.valueOf(yourData(uuid).goCoins)),
    StatisticDisplay.of(new StatisticKey("mcgo", "headshots"), "爆头数", Material.CROSSBOW,
        uuid -> String.valueOf(yourData(uuid).headshots))
));
```

⚠️ `register` 要求：主线程、owner 插件 enabled、gameId 已注册、key 不重复；`PluginDisableEvent` 时会自动摘掉你的展示项。

### 9.5 排行榜

```java
public class LeaderboardManager {                                  // 【字节码】
    public void registerLeaderboard(String id, Class<? extends AbstractLeaderboard> clazz);
    public void createTextDisplay(String leaderboardId, TextDisplayRecord record);
    public void refresh(String leaderboardId);
    public void refresh(Class<? extends AbstractLeaderboard> clazz);
    public void startAutoRefresh(long intervalTicks);   // MGC 自己 startAutoRefresh(12000)
    public void stopAutoRefresh();
    public Set<String> getAllLeaderboardIds();
    public Set<String> getAllDisplayIds(String leaderboardId);
    public TextDisplayRecord getDisplayRecord(String leaderboardId, String displayId);
    public boolean removeTextDisplay(String leaderboardId, String displayId);
    public ClearRecordResult clearPlayerRecord(String leaderboardId, String playerName);
    public void saveTextDisplay(String leaderboardId, String displayId);
    public void saveTextDisplayAsync(String leaderboardId, String displayId);
    public void shutdown();
}

public abstract class AbstractLeaderboard {                        // 【字节码】
    public abstract String getTitle();
    public abstract String getSubtitle();
    public abstract List<LeaderboardEntry> fetchEntries();
    public ClearRecordResult clearPlayerRecord(String playerName);   // 默认 UNSUPPORTED
    public SortOrder getSortOrder();                                 // 默认 DESC
    public int getDisplayCount();                                    // 默认 10
    public String renderLine(int rank, String name, double value);
    public String renderEmpty();
}

public abstract class PlayerDataLeaderboard extends AbstractLeaderboard {   // 【字节码】
    public List<LeaderboardEntry> fetchEntries();                    // 已实现（反射读字段）
    protected abstract Class<? extends AbstractPlayerData> getPlayerDataClass();
    protected abstract String getFieldName();                        // 你的 public 字段名
    protected double getResetValue();                                // 默认 0
    protected boolean hasRecord(double value);                       // 默认 > reset
    public ClearRecordResult clearPlayerRecord(String playerName);
}
```

**推荐做法（最省事）**：继承 `PlayerDataLeaderboard`，只实现 2 个方法：

```java
public final class McGOKillsLeaderboard extends PlayerDataLeaderboard {
    public static final String ID = "mcgo_kills";
    @Override protected String getTitle()    { return "<gold>击杀榜"; }
    @Override protected String getSubtitle() { return "<gray>McGO · Top 10"; }
    @Override protected Class<? extends AbstractPlayerData> getPlayerDataClass() { return McGOPlayerData.class; }
    @Override protected String getFieldName() { return "kills"; }
}

// onEnable：
MCZJUGameCore.getLeaderboardManager().registerLeaderboard(McGOKillsLeaderboard.ID, McGOKillsLeaderboard.class);
// 展示实体由管理员放：
//   /mgcop leaderboard create mcgo_kills <展示实体ID>
//   /mgcop leaderboard edit   mcgo_kills <展示实体ID>
```

【范本】`InfernalGuessPlugin.java:112-127`（注册榜单，且**用独立 try/catch**，不让榜单炸掉 `ensureDefaultRoom`）。
【反编译】`PlayerDataLeaderboard.fetchEntries()` 用反射读 `getFieldName()`，**字段必须是 public 且能被转成 double**。

---

## 10. I · 大厅与 `/mgc` 菜单

### 10.1 结论

- 大厅/房间是**两套东西**：
  - **大厅** = `LobbyManager`（世界 + 坐标，存 `lobbies.json` / `category-lobbies.json`），玩家进去**只是被传送**，不占房间、不改 profile；
  - **房间** = `GameRoomManager`（`rooms/<gameId>/*.json`），进去**会真的入局**。
- `/mgc`（=`MainMenu`）对每个已注册游戏有**四条分支**，由 `hasLobby(gameId)` 与 `playerSelectable(gameId)` 两个布尔决定。
- 大厅物品：MGC 自己注册了 **`mgc:lobby_menu_clock`**，**固定占第 9 格（index 8）**，右键开 `/mgc` 菜单。

### 10.2 `LobbyManager` / `LobbyCommand` / `MenuCommand`

```java
public class LobbyManager {                                        // 【字节码】
    public static final String MAIN_LOBBY_ID;      // "main"
    public Location getMainLobby();
    public Location getGameLobby(String gameId);
    public Location getCategoryLobby(String categoryId);
    public Location getLobby(String id);
    public boolean hasLobby(String id);
    public Set<String> getConfiguredLobbyIds();
    public void setLobby(String id, Location loc);
    public void setCategoryLobby(String categoryId, Location loc);
    public boolean removeLobby(String id);
    public boolean removeCategoryLobby(String categoryId);
    public void save();
    public void reload();
}
```

- 管理入口：**`/mgcop lobby`** → `LobbySettingMenu`（三种目标：MAIN / CATEGORY / GAME，写入**当前站位**）；
  `/mgcop category` → `GameCategorySettingMenu`（游戏分类）。
- 玩家入口：**`/lobby`**（别名 `/l`、`/hub`），权限 `mgc.lobby`，参数是 `lobby_id` 或者 `category:<id>`（【字节码】`LobbyCommand`）。
- **`/menu <menuId> <player> [args]`**（权限 `menu.op`）：远程打开任何注册在 `MenuFacade` 的菜单（【字节码】`MenuCommand`）。
  对 McGO 很有用：调试期直接 `/menu mcgo-team <玩家>` 打开队伍面板。

### 10.3 `/mgc` 主菜单的四条分支（**1.5.0 与 1.1.2 一致**）

【反编译】`MainMenu.setupGames` + 点击 lambda：

| `hasLobby` | `playerSelectable` | 图标 lore | 左键 | 右键 |
|---|---|---|---|---|
| ✅ | ✅ | 左键进大厅 / 右键选房间 | 传送到游戏大厅（纯传送） | `GameRoomSelectMenu` |
| ✅ | ❌ | 点击进入游戏大厅 | 纯传送 | 同左 |
| ❌ | ✅ | 左键加入 / 右键选房间 | `joinGame(player, gameId)` | `GameRoomSelectMenu` |
| ❌ | ❌ | 点击加入游戏 | `joinGame(player, gameId)` | 同左 |

⇒ **McGO 想做到"点图标 → 进大厅 → 自己选房间"，必须同时满足**：
① `@PlayerSelectable` 标在 `McGORoom` 上；② `lobbies.json` 里配了 `mcgo` 的大厅坐标。

> 设计稿 03 §1 的路径（主菜单 → 大厅 → 房间列表 GUI）与此**完全吻合**，只是"房间列表 GUI"McGO 要自己写
> （MGC 自带的 `GameRoomSelectMenu` 只有 5 行 27 格、点击语义是"传送 + 立即入局"，没有"选边/准备"）。

### 10.4 大厅物品 `MGCItem`

```java
public abstract class MGCItem {                                    // 【字节码】
    protected abstract ItemStack createRawItem();
    public abstract String getId();
    public final ItemStack getItem();          // 自动打 PDC 标记（NamespacedKey 由 ItemManager 提供）
    public final boolean isThis(ItemStack stack);
}

public class ItemManager {                                         // 【字节码】
    public void register(MGCItem item);
    public List<String> getAllRegisteredItemNames();
    public NamespacedKey getKey();
    public MGCItem get(String id);   public MGCItem get(ItemStack stack);
    public ItemStack getItem(String id);
    public String getItemId(ItemStack stack);
    public boolean is(ItemStack stack, String id);
}

public final class LobbyMenuClock extends MGCItem implements Listener {   // 【字节码】
    // 固定第 9 格（index 8）；右键/左键开 /mgc；会拦截 drop / swap / click / drag / creative click
    public void ensureInFixedSlot(Player player);
    public void ensureInFixedSlotIfPresent(Player player);
}
```

⚠️ **不要用第 9 格**（index 8）放自己的大厅物品 —— MGC 会把它顶掉（设计稿 03 §2.2 已记这条）。
McGO 的大厅入口建议用 0/4 号格（指南针/金锭），或干脆用告示牌点击。

`ItemManager` 的注册时机：`ItemInitializer.initialize()` 在 MGC `onEnable` 里跑（【反编译】），
子插件在自己的 `onEnable` 里 `register` 即可（MGC 已 enable）。

---

## 11. J · 可直接复用 vs 必须自己写

### 11.1 ✅ 直接复用（不要再造）

| 能力 | MGC 提供 | 备注 |
|---|---|---|
| 游戏注册 / 房间分配 / 生命周期 | `GameManager` + `AbstractGame` + `AbstractGameRoom` | 底座 |
| 房间 JSON 落盘 + 管理菜单 | `JsonGameRoom` + `GameRoomSettingMenu` + `/mgcop room` | 字段受限（§4.3） |
| 玩家背包/经验"进局清空、离局还原" | `ProfileManager`（自动，profileId = gameId） | 注意末影箱与 XP 会被清（§8.2） |
| 自定义持久化字段 | `PlayerDataManager` + `JsonPlayerData` | 要 `setModified(true)` |
| 七维统计（击杀/死亡/胜/负/平/场次/时长） | `GameStatisticsManager` | `WINS` 要你发 `GameResultEvent` |
| 自定义统计展示 | `StatisticDisplay` | 挂到 `/mgc stats` |
| 排行榜（含全息展示实体） | `LeaderboardManager` + `PlayerDataLeaderboard` + `/mgcop leaderboard` | 代码不生成实体 |
| 队伍（分配/友伤/Tab 前缀/语音组） | `TeamSession` + `GameTeam` + `TeamGuardListener` | 无聊天、无平衡 |
| 死亡→观战→复活/淘汰 | `SpectatorSession` + `PlayerModeSwitch` | 已含倒计时/标题/音效/无敌 |
| 侧边栏 | `Sidebar` | 自带 15 行上限、无自动刷新 |
| 容器菜单框架（9~54 格、点击取消、权限） | `Menu` + `MenuFacade` + `SlotAction` | 三级入口 `/menu` 现成 |
| 房间列表界面 | `GameRoomSelectMenu` | 5 行、≤27 房、点即入局 |
| 大厅（世界+坐标+分类） | `LobbyManager` + `/mgcop lobby` + `/lobby` | 只是传送 |
| `/mgc` 主菜单 / 分类 / 统计 / 成就 / wiki 入口 | `MainMenu` / `AchievementMenu` / `GameWikiManager` | 自动出现你的游戏 |
| 成就系统 | `AchievementManager` + `AchievementStorage` | 1.5.0 新增，本节未展开 |
| 队伍/全局 @提及 | `MentionManager` + `MentionChatListener` | 自动注册 |
| 组队（Party） | `PartyManager` + `/party` | 队长带全队入局 |
| Tab 前缀/后缀/隐藏玩家 | `TabManager` | 有 packetevents 才生效 |
| 会话/秒级倒计时 | `CountDown` / `CountdownEngine` / `TurnTimer` / `ActionClock` | §7 |
| 清点取点（管理员选坐标） | `PlayerExt#selectLocation` / `LocationSelector` | 对话框式交互 |
| MiniMessage 文本 / 物品构建 | `TextParser` / `ItemBuilder` | `ItemBuilder.of(m).customName("<red>x").lore(List.of(...)).glint(true).itemModel(m2).build()` |
| 分组对话（确认/输入） | `DialogBuilder` | 房间编辑器在用 |

### 11.2 ❌ 必须自己写（MGC 没有）

| 缺口 | 说明 | 证据 |
|---|---|---|
| **射击/伤害/弹道/换弹/爆头** | 完全没有 | 全包无相关类（见 `research/04`） |
| **队内聊天隔离** | 只有 @提及监听器 | 全包唯一 chat listener 是 `MentionChatListener` |
| **队伍自动平衡 / 换边 / 人数上限** | 只有 `assign/unassign` | §5.4 |
| **地图 / 竞技场 / 出生点 / 包点 / 购买区** | 无 arena 概念 | §4.6 |
| **回合阶段机（买枪/进行/结算/半场）** | `GameState` 只有 4 个值 | §7.6 |
| **比分与"先到 N 局获胜"** | 无 | — |
| **观战者 HUD / 复活点选择** | `SpectatorSession` 只管"变旁观+倒计时复活"，不管"看谁" | §3.6 |
| **金币经济 / 商店 / 局内购买** | 无 | 自己存 `JsonPlayerData` |
| **击杀播报 / 连杀播报 / 音效排队** | 无 | 自己写 |
| **比赛结算界面（比分板/胜负展示）** | 无 | 自己写 Menu 或 Title |
| **实体归属账本 / 清场（子弹、投掷物、炸弹）** | 无 | 必须按 `mgc-subplugin-safety` §5.5 三层清场 |
| **队内语音频道之外的语音路由** | 只有 `VoiceGroupUtil` 的队伍组 | 基本用不上 |
| **`/mgc join` 后的传送** | MGC 不传送 | 自己挂 `GameWaitStrategy.onPlayerJoin` |
| **比赛内"退出即判负"** | 无 | 自己写 `AbstractPlayerQuitStrategy` |

---

## 12. 最小可用代码骨架

> 三段骨架都用**真实存在的 API**。省略号 `…` 表示"你自己的业务"。
> 为了能编译，`McGOGame` 里用到的 `plugin()/config()/MatchSession` 等都当作"你已实现"。

### 12.1 主类 + `plugin.yml`

`src/main/resources/plugin.yml`

```yaml
name: McGO
main: io.mczju.mcgo.McGOPlugin
version: '${project.version}'
api-version: '26.2'
description: McGO！！！！！！！ — MGC 框架下的 CS 风格 PvP
author: MCZJU
depend:
  - MCZJUGameCore
commands:
  mcgo:
    description: McGO 玩家指令
    usage: "/mcgo <join|leave|team|stats>"
  mcgoop:
    description: McGO 管理员指令
    usage: "/mcgoop <room|map|debug>"
    permission: mcgo.admin
permissions:
  mcgo.play:
    default: true
  mcgo.admin:
    default: op
  # ★ 自写 Menu 若用 open()（会检查权限），必须在这里声明 default: true
  mcgo.menu.team:
    default: true
  mcgo.menu.room:
    default: true
```

`io/mczju/mcgo/McGOPlugin.java`

```java
public final class McGOPlugin extends JavaPlugin {

    private static McGOPlugin instance;
    private McGOConfig config;

    public static McGOPlugin getInstance() { return instance; }
    public McGOConfig config() { return config; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        config = McGOConfig.load(getConfig());         // 校验失败 → disablePlugin + return

        MCZJUGameCore.getGameManager().registerGame(McGOGame.class, McGORoom.class);
        MCZJUGameCore.getPlayerDataManager().registerPlayerData(McGOGame.ID, McGOPlayerData.class);
        ensureRooms();

        getServer().getPluginManager().registerEvents(new McGOChatRouter(), this);
        getServer().getPluginManager().registerEvents(new McGOCombatListener(this), this);
        // 自写菜单注册（menuId 全局唯一、小写）
        MenuFacade.registerMenu("mcgo-team", McGoTeamMenu.class);
        MenuFacade.registerMenu("mcgo-room", McGoRoomMenu.class);
    }

    private void ensureRooms() {
        var mgr = MCZJUGameCore.getGameRoomManager();
        if (!mgr.getGameRooms(McGOGame.ID).isEmpty()) {
            return;
        }
        for (int i = 1; i <= config.defaultRoomCount(); i++) {   // 默认 4 个
            mgr.createGameRoom(McGOGame.ID, "mcgo-" + i);
        }
    }

    @Override
    public void onDisable() {
        // MGC 会在它自己的 onDisable 里 forceAbortGame 我们的对局；那时本插件已 disabled。
        // 这里只做"本插件自己的"清理，且必须先判 isEnabled 语义（此处仍在 disable 流程里，
        // 任何 getScheduler() 都会抛 IllegalPluginAccessException）。
        getLogger().info("McGO 已禁用");
    }
}
```

### 12.2 Game 子类 + Room 子类

`io/mczju/mcgo/game/McGOGame.java`

```java
public final class McGOGame extends AbstractGame {

    public static final String ID = "mcgo";

    private final MatchSession match = new MatchSession();   // 自己的回合状态机
    private TeamSession teams;
    private Sidebar sidebar;
    private BukkitTask tickTask;

    @Override public String getId() { return ID; }

    @Override
    public GameMeta getGameMeta() {
        McGOConfig c = McGOPlugin.getInstance().config();
        return GameMeta.builder()
                .displayName("<gold>McGO！！！！！！！")
                .icon(Material.CROSSBOW)
                .author("MCZJU")
                .description(c.metaDescription())
                .build();
    }

    /** 加入等待房间的唯一挂钩点（AbstractGame 没有 onPlayerJoin）。 */
    @Override
    public GameWaitStrategy getGameWaitStrategy() {
        McGOConfig c = McGOPlugin.getInstance().config();
        return new DefaultGameWaitStrategy(this, c.maxPlayers(), c.minPlayers()) {
            @Override public boolean onPlayerJoin(PlayerExt p) {
                boolean ok = super.onPlayerJoin(p);
                if (ok) { McGORoom.teleportWait(McGOGame.this, p.player()); }
                return ok;
            }
            @Override public boolean onPartyJoin(Party party) {
                boolean ok = super.onPartyJoin(party);
                if (ok) { party.getAllPlayer().forEach(p -> McGORoom.teleportWait(McGOGame.this, p.player())); }
                return ok;
            }
            @Override public void tryStart() {
                if (getPlayers().size() < 2) {                 // 自己的人数门槛（只 warn，不清房间）
                    sender().warn("至少需要 2 人才能开始（当前 %d 人）".formatted(getPlayers().size()));
                    return;
                }
                super.tryStart();
            }
        };
    }

    @Override public AbstractPlayerQuitStrategy  getPlayerQuitStrategy()  { return new McGOQuitStrategy(this); }
    @Override public AbstractPlayerDeathStrategy getPlayerDeathStrategy() { return new McGODeathStrategy(this); }

    // ---- 生命周期 ----
    @Override protected boolean onGameInit() { return true; }

    @Override protected void onGameStart() {
        // ★ 不得阻塞；重活放下一 tick，失败可干净中止
        Bukkit.getScheduler().runTask(McGOPlugin.getInstance(), () -> {
            try {
                beginMatch();
            } catch (RuntimeException e) {
                logger.error("开局失败：" + e.getMessage());
                abortViaManager();                        // 必须走 GameManager
            }
        });
    }

    @Override protected void onGameCancel() { /* 等待阶段没人了，通常无玩家需清理 */ }

    @Override protected void onGameAbort() { teardown("abort"); }   // 内部第一句判 plugin.isEnabled()
    @Override protected void onGameEnd()   { teardown("end");   }

    // ---- 开局 ----
    private void beginMatch() {
        var room = getGameRoom() instanceof McGORoom r ? r : null;
        if (room == null) throw new IllegalStateException("房间类型不对");

        // 1) 队伍（主线程；本局唯一实例）
        teams = new TeamSession(this, List.of(McGOTeams.RED, McGOTeams.BLUE))
                .friendlyFire(true).tabPrefixes(true).voiceGroups(false);
        for (PlayerExt p : getPlayers()) teams.assign(p, McGOTeams.pickBalanced(teams));

        // 2) 侧边栏（只建一块，只 attach 本局玩家）
        sidebar = new Sidebar("mcgo_sidebar", "<gold><b>McGO！！！！！！！");
        for (PlayerExt p : getPlayers()) sidebar.attach(p.player());

        // 3) 唯一游戏循环（每 tick）
        tickTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), this::tick, 1L, 1L);

        // 4) 传送到地图出生点、发枪（自己的模块）
        match.start(room, getPlayers());
        sender().info("<green>对局开始！");
    }

    private void tick() {
        if (getState() != GameState.RUNNING) return;
        match.tick();                       // 回合阶段机（用"电平"判据，不用边沿）
        refreshSidebar();
    }

    private void refreshSidebar() {
        // 注意：不要出现两行完全相同的文本（会被记分板合并）
        sidebar.update(List.of(
                TextParser.parse("<gray>地图 <white>" + match.mapId()),
                Sidebar.divider(),
                TextParser.parse("<red>红 <white>" + teams.membersOf(McGOTeams.RED).size()
                        + "  <blue>蓝 <white>" + teams.membersOf(McGOTeams.BLUE).size()),
                TextParser.parse("<gray>比分 <white>" + match.scoreLine())));
    }

    // ---- 收尾 ----
    private void teardown(String reason) {
        McGOPlugin plug = McGOPlugin.getInstance();
        if (plug == null || !plug.isEnabled()) {
            // 关服链：MGC.onDisable → forceAbortGame → 本回调，此时插件已 disabled，
            // 任何 getScheduler() 都会抛 IllegalPluginAccessException → 直接跳过
            logger.warn("收到 " + reason + " 回调，但 McGO 已禁用 → 跳过收尾");
            return;
        }
        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
        match.stop(reason);                            // 停表、清子弹账本、清投掷物
        for (PlayerExt p : getPlayers()) {
            if (sidebar != null) sidebar.detach(p.player());
            McGORoom.teleportReturn(this, p.player()); // 回程（含回退链）
        }
        if (sidebar != null) { sidebar = null; }
        teams = null;                                  // solveGameEnd 会 TeamSession.reset()
    }

    /** 结束对局：判定胜负 → 发结果事件 → 走 GameManager。 */
    void finishMatch(List<UUID> winners, List<UUID> losers) {
        for (UUID w : winners) Bukkit.getPluginManager().callEvent(new GameWinEvent(this, w));
        for (UUID l : losers)  Bukkit.getPluginManager().callEvent(
                new GameResultEvent(this, l, GameResultEvent.Outcome.LOSS));
        MCZJUGameCore.getGameManager().endGame(this);   // ★ 会释放房间 + removeAllPlayer
    }

    void abortViaManager() {
        MCZJUGameCore.getGameManager().abortGame(this);
    }
}
```

`io/mczju/mcgo/game/McGORoom.java`

```java
/**
 * 房间数据 = plugins/MCZJUGameCore/rooms/mcgo/<roomName>.json。
 * 字段规则（1.5.0 字节码实测）：
 *   · 必须 public、非 final、非 static、非 transient —— 否则 Gson 不落盘；
 *   · 类型只支持 Boolean/String/Location/Integer/Long/Float/Double（房间编辑菜单才能改）；
 *   · displayName / icon / description 三个 public String 是 GameRoomSelectMenu 的隐式契约。
 */
public final class McGORoom extends JsonGameRoom {

    @FieldDescription({"房间显示名（房间列表里的标题）"})
    public String displayName = "<gray>未命名房间";

    @FieldDescription({"物品模型名，例如 WHITE_BANNER"})
    public String icon = "WHITE_BANNER";

    @FieldDescription({"房间列表里的一行说明"})
    public String description = "";

    public String mapId = "dust";              // McGO 自己的 maps/*.yml 里的 id
    public String mode  = "TDM";              // FFA / TDM / DEFUSE

    public int teamCap     = 5;
    public int roundsToWin = 7;                // 必须是奇数（校验在 McGO 侧）
    public int roundSeconds = 115;
    public boolean autoBalance = true;

    public Location waitLocation;              // 加入房间时的集合点
    public Location returnLocation;            // 局末回程点

    public static McGORoom of(AbstractGame game) {
        return game != null && game.getGameRoom() instanceof McGORoom r ? r : null;
    }

    public static void teleportWait(AbstractGame game, Player player) {
        McGORoom room = of(game);
        teleport(player, room == null ? null : room.waitLocation);
    }

    public static void teleportReturn(AbstractGame game, Player player) { /* 回退链见 InfernalGuessRoom */ }

    private static void teleport(Player player, Location loc) {
        if (player == null || !player.isOnline() || loc == null) return;
        if (loc.getWorld() == null) {          // Gson 反序列化出的世界可能没加载
            McGOPlugin.getInstance().getLogger().warning("房间传送目标世界未加载，跳过：" + loc);
            return;
        }
        player.teleport(loc);
    }
}
```

### 12.3 队伍面板（容器 GUI）+ 侧边栏 + 队内聊天

> 本节是**形态示意**（面板布局/交互留给设计稿 03 §5），重点是"用哪几个 API、怎么组合"。

```java
/** 队伍面板：27 格（3 行），设计稿 03 §5。 */
public final class McGoTeamMenu extends Menu {

    public McGoTeamMenu(Player player, Object... args) {   // ★ (Player, Object...) 构造器是 MenuFacade 的硬要求
        super(player, args);
    }

    @Override protected String getTitle() { return "红队 %d  vs  %d 蓝队".formatted(redSize(), blueSize()); }
    @Override protected int getRows() { return 3; }
    @Override protected String getPermission() { return "mcgo.menu.team"; }   // plugin.yml 里 default: true

    @Override
    protected void setup() {
        McGOGame game = currentGame();
        TeamSession teams = TeamSession.of(game);

        // 红队 0~4，蓝队 4~8（示意）
        renderSide(0, 9, McGOTeams.RED, teams);
        renderSide(8, 17, McGOTeams.BLUE, teams);

        setSlot(18, ItemBuilder.of(Material.LEVER).customName("<yellow>换边").build(),
                (p, e) -> { /* unassign + assign 对面；人数差 > 1 拒绝 */ });
        setSlot(19, ItemBuilder.of(Material.LIME_DYE).customName("<green>准备").build(),
                (p, e) -> { /* 自己的 ready 标志 */ });
        setSlot(26, ItemBuilder.of(Material.OAK_DOOR).customName("<red>离开房间").build(),
                (p, e) -> p.player().closeInventory());
    }

    private void renderSide(int fromSlot, int toSlot, GameTeam team, TeamSession teams) { /* … */ }

    private McGOGame currentGame() { /* player.getGame() instanceof McGOGame */ return null; }
}
```

```java
// 队内聊天（MGC 没有，必须自己写）——见 §5.6 的完整实现
// 侧边栏用法（§6.1）：new Sidebar("mcgo_sidebar", title) → attach → update(List<Component>) → detach
```

---

## 13. 不确定 / 需要实机验证

> 这一节是"我读不实"的部分，**动代码前逐条确认**。

### 13.1 完全没有真实使用先例的框架能力（★★ 最高优先级）

在本机 5 个 MGC 子插件（InfernalGuess / Maggoteers-release / MCPlugin / MCZJUAnomaly / NewPVEMinigame / MCZJUClash）
全仓 `grep` 的结果：**`TeamSession` / `SpectatorSession` / `Sidebar` / `CountdownEngine` / `TurnTimer` /
`SeatPickMenu` / `NumberMenu` / `Prompts` / `Hand` 一个都没被用过**（Maggoteers 自己写了 `ui/RunScoreboard.java`）。

⇒ 这些类的"行为"我只有**反编译代码 + 字节码**作证，**没有一份实机日志**。风险点举例：
- `TeamSession.assign` 的"只能给本局在线玩家分配"（抛 `IllegalArgumentException`）在真实退出时序下会不会误伤；
- `Sidebar` 与其它插件（MCZJUCore 的 Tab/计分板、TabManager）同时写 scoreboard 时谁赢；
- `SpectatorSession.awaitRespawn` 的 `PlayerModeSwitch` 时序（`runNextTick`）在低 TPS 时会不会错拍。

**建议**：先写一个"冒烟小游戏"（只做：分队 → 侧边栏 → 死亡复活 → 结束），实机跑一遍再堆业务。

### 13.2 依赖 Bukkit/Paper 语义、未在 jar 内验证

| # | 问题 | 影响 | 怎么验证 |
|---|---|---|---|
| 1 | `Menu.open()` 里 `hasPermission("")` 的返回值（`Permission.DEFAULT_PERMISSION` 是 OP） | 自写菜单对普通玩家"点了没反应" | 用普通账号点一次；或统一用 `openUnchecked()` |
| 2 | `AsyncChatEvent#viewers()` 能否安全过滤（不想"取消+手发"时） | 队内聊天实现方式 | 实机两人测试 |
| 3 | `PlayerDeathEvent#setCancelled(true)` 在当前 Paper 26.2 下是否真的"不死" | `DefaultPlayerDeathStrategy` 的语义 | 实机；或干脆不继承默认策略 |
| 4 | `GameRoomSelectMenu` 在 >27 房间时抛 `IllegalArgumentException` 的实际表现（菜单打不开 vs 报错刷屏） | 房间数上限 | 实机建 28 个房间点一次 |
| 5 | `ProfileManager.switchProfile` 在 `playerProfileCache` 未就绪时的 NPE（玩家 join 后立刻 `/mgc join`） | 进局报错 | 实机：重启后 0.5s 内连点加入 |

### 13.3 关服 / 掉线 / 重启链（**必须实机走一遍**）

1. `MCZJUGameCore.onDisable` 会遍历所有对局：`WAITING → cancelGame`，否则 `forceAbortGame`。
   【反编译】已确认。但**此时子插件已 disabled**（`depend` ⇒ 子插件先 disable）⇒
   我们的 `onGameAbort` 里任何 `Bukkit.getScheduler()` 都会抛
   `IllegalPluginAccessException: Plugin attempted to register task while disabled`。
   【范本】`InfernalGuessGame.java:338-359` 用 `!plugin.isEnabled()` 护栏挡住，并打印调用栈定位责任方。
2. `TurnTimer` / `SpectatorSession` 的 `CountDown` / `TeamSession.syncVoiceGroups` 都可能在这个时刻碰调度器或
   `Bukkit.getPlayer`。**关服冒烟**：开局 → 直接 `stop` → 看日志有没有 `IllegalPluginAccessException`。
3. **落盘状态还原**（`mgc-subplugin-safety` §5.6）：`SpectatorSession` 会改 gamemode、`TurnTimer(XP)` 会改
   level/exp、换 profile 会清末影箱。玩家 Alt+F4 / 关服 / 崩溃之后，**谁把它们还原**？
   MGC 的兜底只覆盖**它自己的**几种情况（`PlayerQuitListener` 的 `leaveGame(DISCONNECT)`、
   `SpectatorGuardListener` / `PlayerReconnectListener` 挂在 `PlayerProfileLoadedEvent` 上）——
   **不覆盖子插件自己加的标记**（无敌、`setAllowFlight`、无限药水、自己的 HUD 对象）⇒
   McGO 必须自己记账并准备四个还原入口（`PlayerQuit / PlayerJoin / PlayerProfileLoaded / onEnable`）。

### 13.4 统计 / 排行榜的时序细节

- `GameResultEvent` 必须在**玩家还在线**时发吗？`onResult` 只查 `storage.hasLoggedIn(playerId)` ⇒
  离线也能记（玩家名靠 uuid 反查）。但**`GameWinEvent` 的 `playerId` 必须是真人 uuid**，别传人机。
- `PLAY_TIME_SECONDS` 的 `tick()` 由**MGC 主类** `runTaskTimer(this, tick, 1, 1)` 驱动（【反编译】`MCZJUGameCore.onEnable`）
  ⇒ 不需要子插件做任何事；但 MGC 被 disable 后就不再累加。

### 13.5 未在本轮核对的东西（下一轮补）

- `AchievementManager` / `AchievementStorage` / `AchievementDefinition` 的完整接法（1.5.0 新增，体量大，本文只列存在性）。
- `score/ScoreManager` / `HistoryScoreManager` / `AbstractScoreStrategy`（1.5.0 里仍在，但与 `statistics` 的关系未理清）。
- `PartyManager` 的完整语义（队长带全队入局由 `DefaultGameManager.tryJoin` 处理，细节未读）。
- `MentionManager` 的 `mention.yml` 配置格式。
- `VoiceGroupUtil` 与 SimpleVoiceChat 的实际可用性（本服是否装了该插件未知）。

---

## 14. 附录 · 复现方式

### 14.1 我做过什么（可复现）

```powershell
# 1) 解压（266 个 MGC 类 + 阴影的 gson/annotations）
$jar='C:\Users\Chalcanthite\.m2\repository\com\github\mczju-ops\MCZJUGameCore\1.5.0\MCZJUGameCore-1.5.0.jar'
Expand-Archive ... # 或 jar xf
# → class 文件 major=69（Java 25），META-INF/maven/... 里有 pom

# 2) 逐类导出签名（266 类 / 4506 行）
& 'E:\Intellij_Idea\plugins\tools\jdk25\jdk-25.0.5+8\bin\javap.exe' -p -classpath <dir> <fqcn>

# 3) 关键类读字节码
& javap.exe -p -c -classpath <dir> com.github.mczjuops.mczjugamecore.game.manager.DefaultGameManager

# 4) 整包反编译（IntelliJ 自带的 Fernflower）
$d='E:\Intellij_Idea\IntelliJ IDEA 2025.3.2\plugins\java-decompiler\lib'
& java.exe -cp "$d\*" org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler `
    -dgs=true <只含 mczjuops 包的目录> <输出目录>
```

> ⚠️ `ConsoleDecompiler` 的输出**不要**用 `| Select-Object -First N` 截断 —— 管道提前关闭会**杀掉**
> 反编译进程、产出半截 jar。（我第一次就踩了，得到 24KB 的残缺 jar。）

### 14.2 本轮**没有**做的事

- 没有反编译/阅读 1.1.2 与 1.0.7 做三方 diff（只对照了 MCZJUClash / MCZJUGuess 的 `docs/06-MGC对接.md` 的 1.1.2 结论）。
- 没有跑 `mvn`，没有编译 McGO，没有连接服务器。
- 没有读 MGC 的 `config.yml` / `mention.yml` 全文（只读了 `plugin.yml` 的权限段）。
- 没有验证任何运行时行为（全部是静态证据）。

### 14.3 与其它文档的关系

| 文档 | 关系 |
|---|---|
| `docs/design/03-大厅-房间-地图.md` | 本文 §4/§6/§10 是它的**实现可行性依据**；两处冲突见下 |
| `docs/design/10-技术方案.md` §MGC 集成 | 本文是它的底稿，**采纳后应回写**（AGENTS.md §2） |
| `docs/research/04-anomaly-gun-system.md` | 互补：那边是"枪"，这边是"框架" |
| `E:\Intellij_Idea\plugins\MCZJUClash\docs\06-MGC对接.md` | 1.1.2 的实测底稿，**很多结论 1.5.0 仍成立**，但 §1.4 的 4 处差异必须替换 |

**两处与设计稿的冲突（已记入 `.agent/decisions/` 建议）**：

1. 设计稿 03 §3.2 的**房间五态**（WAITING/COUNTDOWN/RUNNING/ENDED/CLOSED）在 MGC 里只有
   `READY/IN_GAME` 两态 ⇒ 五态必须由 McGO 自己维护（建议放在 `McGOGame` 的阶段机里，
   房间 JSON 里只多存一个 `closed` 布尔给"维护中"用）。
2. 设计稿 03 §6 的"房主可改房间设置"**不能**用 MGC 的 `GameRoomSettingMenu`（锁 `mgc.dev`），
   必须自写 `Menu` 子类；但底层仍用 `getField/setField + setModified(true) + saveGameRoom(...)`。
