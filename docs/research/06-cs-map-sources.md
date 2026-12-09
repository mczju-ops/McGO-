# 06 · FPS/枪战地图的 Minecraft 可下载来源

> 调研日期：2026-12-09（复核并扩写；原稿只覆盖 Dust II / Nuke / Train）
> 问题：网上能下载到哪些「FPS 枪战」地图？有没有能直接当 McGO 的**爆破图**和**死斗图**？
> 结论：**能下载到很多，而且有一组几乎是照着我们的需求做的**——Point Blank 系列（Java 1.21+，
> 同时带 Bomb 与 Deathmatch，作者明确按「弩战 PvP」设计）。CS 复刻图（Dust II / Inferno / Nuke）
> 也齐全，但只有建筑、没有玩法，需要自己补点位。

---

## 0. 一句话选型

| 需求 | 首选 | 备选 |
|---|---|---|
| 爆破图（弩战手感、开箱即用） | **Point Blank LuxVille**（DM + Bomb） | LesRaisins Dust II / Inferno / de_nuke |
| 死斗图（团队/个人） | **Point Blank MStation** / **Cargo Ship** / **Supply Base** | Gun Game `.schem`、星球战争 |
| 一次拿到几十张图找灵感 | **MyGO!!!!!**（61 张，含爆破/个人竞技） | CS 复刻合集 |
| 只想要 CS 熟图 | **LesRaisins 三件套**（CurseForge，免费） | Minecraft Dust 2（CurseForge/PMC） |

---

## 1. A 档：Java + 枪战玩法 + 可直接改（Point Blank 系列）

Point Blank（韩国 FPS）的 MC 复刻，作者 **Arab13**，发布在 Planet Minecraft，全部 **Java 版**。
共同点：**无资源包、无 mod**，地图自带床（绑复活点）、食物、箱子里放弩/箭；**专为弩战 PvP 调过掩体与视线**。

| 地图 | 模式 | 版本 | 备注 |
|---|---|---|---|
| [Point Blank LuxVille](https://www.planetminecraft.com/project/point-blank-luxville/) | **Deathmatch + Bomb** | Java 1.21.4+ | 两个出生点各有食物/武器/床；炸弹由绿色压力板拆除；约 7.5 MB；地图紧凑，适合快节奏 |
| [Point Blank Cargo Ship](https://www.planetminecraft.com/project/point-blank-cargo-ship/) | **DM（团队/FFA）+ Bomb + 躲猫猫** | Java 1.21+ | 保留原图逻辑，改了走廊与集装箱；无直升机，新增甲板下房间与通风管；炸弹用命令方块；约 6.4 MB |
| [Point Blank MStation](https://www.planetminecraft.com/project/point-blank-mstation/) | 弩战 PvP（小图） | Java 1.21+ | 箱子直接给 **Quick Charge III 的弩 + 箭**；出生点有床、附近发射器给食物——最接近 McGO 的「枪 + 弹药 + 补给」结构 |
| [Point Blank Port Akaba](https://www.planetminecraft.com/project/point-blank-port-akaba/) | 两队弩战 | Java 1.21.4 | **明确无红石/无命令方块/无机制**，纯建筑 → 最省清理成本；集装箱堆 + 高架通道，快节奏双通道 |
| [Point Blank Supply Base](https://www.planetminecraft.com/project/point-blank-supply-base/) | 两队枪战 | Java 1.21.4 | 仓库图，两个出生点 + 两个远射阳台，中路集装箱可搜补给 |

**为什么这组最合适**

1. **玩法对得上**：Bomb 模式 = 爆破，DM = 死斗，正好覆盖我们要的两种模式。
2. **武器对得上**：作者就是按「crossbow PvP」设计的，掩体高度、通道宽度、视距都按弩的弹道调过，不用重做比例。
3. **免费、无 mod、Java 原生**，下载即是一个独立世界，方便 WorldEdit 抠出来。
4. **有俄文镜像**（minecraft-inside.ru）带直接下载，PMC 本体需要浏览器过 Cloudflare。

> 注意：Cargo Ship 的「炸弹」是命令方块实现，LuxVille 是压力板；搬进 McGO 前**必须拆掉这些机制**，
> 否则会和 `BombLedger` / 我们自己的下包拆包逻辑打架（见 §5）。

---

## 2. B 档：Java + CS 复刻（有建筑、无玩法）

### 2.1 LesRaisins 三件套（推荐度最高的 CS 复刻）

作者 `xjqshm / LesRaisinsStudio`，CurseForge 免费，**Java 1.16.5 ~ 1.21.1**，覆盖三十多个版本。
自述是「reductive map」——**简化重制，只含建筑，不含任何玩法**，正好适合当我们的底板。

| 地图 | 链接 | 体积 / 热度 |
|---|---|---|
| Dust II | [curseforge.com/minecraft/worlds/lesraisins-csgo-dust-ii](https://www.curseforge.com/minecraft/worlds/lesraisins-csgo-dust-ii) | 约 13k 下载 |
| Inferno | [curseforge.com/minecraft/worlds/lesraisins-csgo-inferno](https://www.curseforge.com/minecraft/worlds/lesraisins-csgo-inferno) | 约 44k 下载，553 KB |
| de_nuke | [curseforge.com/minecraft/worlds/lr-csgo-de-nuke](https://www.curseforge.com/minecraft/worlds/lr-csgo-de-nuke) | 约 34k 下载 |

优点：版本覆盖广、免费、无 mod、体积小；缺点：**没有 A/B 点标记、没有出生点、没有等待区**，且是整张独立世界。

### 2.2 Minecraft Dust 2（细节版）

| 来源 | 版本 | 形态 | 说明 |
|---|---|---|---|
| [CurseForge · Dust II - Game Map](https://www.curseforge.com/minecraft/worlds/dusttwo) | Java 1.20.1 | 世界 zip（4.6 MB） | 逐方块还原，含路径/A/B 点/战术角度；下载约 2.7k |
| [Planet Minecraft · Dust II（_Codre_ 系）](https://www.planetminecraft.com/collection/254358/valve-maps/) | 1.20.x | 世界 | Valve Maps 合集，还有 Inferno / Vertigo 等 |
| [minecraftmaps.com · #51983](https://www.minecraftmaps.com/51983-minecraft-dust-2) | 1.20.x | 世界 zip v1.2 | 同一张图的转载站 |

### 2.3 其他 CS 复刻

- [Planet Minecraft · Counter-Strike Maps 合集](https://www.planetminecraft.com/collection/54286/counter-strike-maps)（17 张：Inferno / Safehouse / Dust / Vertigo …，多年以前发布，版本需转换）
- [Project Counter-Offensive 2](https://legacy.curseforge.com/minecraft/modpacks/projectcs2)（1.20.1 整合包，内置 Nuke / Inferno / Dust II，可直接进图看布局）
- zzuf 的 PvP 地图仓库 [github.com/zzufx/zzuf-maps](https://github.com/zzufx/zzuf-maps)：免费、带 LICENSE、1.8 与 1.21 双版本，但面向 PGM 的弓/近战 PvP（含 `maps/gs/gs_last_frontier_ffa` 等 FFA 图），**只能当布局参考，不是枪战图**。

---

## 3. C 档：整合包（成体系，但绑定 mod）

### 3.1 MyGO!!!!!（61 张图的富矿）

- 版本：**1.20.1 Forge**，基于 **TacZ** 枪械 mod + 自制数据包；服务端 + 客户端整合包。
- 模式：**爆破、团队、生化、生化狂潮、个人竞技、特殊战**（正是我们要的三类都有）。
- 规模：**61 张地图**，含 72 街仓、运输船、杀戮小屋、核弹小镇、生化金字塔等。
- 获取：[MCBBS 纪念版发布帖](https://www.mcbbs.co/thread-3728-1-1.html)（度盘提取码 `MyGO`）；[星墨资源站转载](https://xingmoo.cn/index.php/2026/09/15/mygo%e6%9e%aa%e6%88%98%e5%9c%b0%e5%9b%be%e6%95%b4%e5%90%88%e5%8c%85/)；原帖 [xyebbs #1098](https://xyebbs.com/resources/1098)。
- 许可：**CC BY-NC 4.0**（署名-非商业性使用）——在本项目（私有服、非商业）里引用/改造最干净的一条。
- 用法：不建议整体接入（TacZ 与我们「弩为枪」冲突），但可以**把地图世界单独拿来**当布局参考或抠建筑。

### 3.2 其他

- [Tactical 5v5 - Complete Server Setup](https://builtbybit.com/resources/tactical-5v5-complete-server-setup.125102/)（BuiltByBit，**付费**）：3 张原创太空图 + 8 模式 + 10 特工，Paper 1.21.11/26.x——是「成品竞品」，可看它的地图尺度与模式设计。
- [6 PvP Duel Arenas](https://builtbybit.com/resources/6-pvp-duel-arenas.86114/)（BuiltByBit）：含 CSGO Dust 2 等 6 张，Java world，1.21.x。

---

## 4. D 档：死斗/FFA 专项 & 基岩版（参考用）

### 4.1 Java 死斗/FFA

| 地图 | 类型 | 版本 | 说明 |
|---|---|---|---|
| [Gun Game Map](https://www.mc-mod.net/schematics/gun-game-map/) | Gun Game 竞技场 | 1.16.5+ 可粘贴 | **`.schem` 直接下载（19 KB）**，108×43×78、73k 方块；含 646 个 Barrier（可当空气墙）；小图，适合做 M0 测试图 |
| [星球战争 Star Wars Galactic Combat](https://www.minecraftxz.com/StarWars/) | 4 个 FPS 竞技场 | Java 1.21 | 霍斯/塔图因/恩多/死星，12 角色，**死斗 + 自由对战 + PvE**；整张 minigame 地图，竞技场可单独抠 |
| Point Blank MStation / Cargo Ship | 死斗 | 1.21+ | 见 §1，弩战死斗首选 |

### 4.2 基岩版（不能直接用）

| 地图 | 说明 |
|---|---|
| [Counter-Strike: Bedrock Edition（FearCube）](https://www.mcshuo.com/user/1150) | 还原度最高的基岩 CS，含 Mirage / Dust2 / Train / Nuke / Vertigo / Ancient，自带下包拆包脚本 |
| [枪战地图-双生据点](https://klpbbs.com/thread-165703-1-1.html) | 基岩 1.21.x，2~6 人，**团队死斗 + 个人混战**，196 KB `.mcworld`，免费；不含枪械 mod |
| [BREACHED (gun game)](https://www.curseforge.com/minecraft-bedrock/maps/breached-gun-game) | 基岩 gun game，由 Java 小游戏移植 |
| [CS 1.6 Dust II / Assault](https://www.curseforge.com/minecraft-bedrock/maps/cs-1-6-dust-ii) | 由 Java 版反向移植的基岩 `.mcworld` |

> 基岩版结构（`.mcworld`）与 Java 世界格式不同，**不能直接进 Paper**；只能靠 Amulet/Chunky 转换或人工重建，性价比低。

---

## 5. 为什么下载的地图不能「直接用」

1. **世界形态**：McGO 的地图是 **lobby 世界内的一块 AABB 区域**（2026-12-08 裁定），下载的都是独立世界 → 必须 WorldEdit 抠图 + 粘贴。
2. **点位缺失**：没有等待区、准备区、10 个红/蓝出生点、20 个 FFA 点、A/B 包点、下包/拆包点。
3. **比例与手感**：CS 1:1 复刻按 CS 移动速度（≈250 u/s）设计，MC 走路只有 4.3 格/秒；1:1 会显得「路口太远、掩体太矮、狙位太强」。LesRaisins 的「reductive」和 Point Blank 的「紧凑版」反而更接近 MC 手感。
4. **自带机制要拆**：床（复活绑定）、命令方块炸弹、发射器补给、箱子里的弩/箭、Barrier、Rail —— 这些都会绕过 McGO 的物品归属与 `BombLedger`，**必须在入库前清空**（尤其是箱子/发射器，否则玩家能拿到非本局物品）。
5. **版本**：项目是 Paper `26.2`，地图多为 1.21.4–1.21.6；方块 ID / 数据包版本会变，需在对应版本打开后抠图，再粘贴到 26.2。
6. **版权**：Dust II / Nuke / Inferno 是 Valve IP，Point Blank 是 NCSoft 系 IP；**私服自用风险低，公开分发不建议**。MyGO 是 CC BY-NC 4.0，署名即可。

---

## 6. 落地流程（WorldEdit）

```
1. 用地图标注的版本开一个临时客户端/服务端，进入存档
2. 圈定要搬的区域：//pos1 → //pos2（或 //copy 半径）
3. //copy → //schem save mcgo_<name>      # 存成 schematic
4. 进 lobby 世界 → //schem load mcgo_<name> → //paste -a
5. 清场：拆床 / 命令方块 / 发射器 / 箱子；保留 Barrier 需确认子弹判定
6. 用 McGO 地图编辑器补：等待区、准备区、出生点、A/B 包点、FFA 点
7. 验收：区域不与其它地图重叠、光照正常、不刷怪、边界 64 格内无越界
```

---

## 7. 建议的取图顺序

| 阶段 | 动作 | 理由 |
|---|---|---|
| M0 开发期 | 用 **Gun Game `.schem`**（小、免费、直接粘）当测试图 | 先验证射击/回合，不阻塞在美术 |
| 首发爆破 | **Point Blank LuxVille** | 自带 Bomb 逻辑可对照，弩战比例现成 |
| 首发死斗 | **Point Blank MStation** + **Cargo Ship** | 小图快节奏，自带弩/箭补给，改造成本最低 |
| 第二张爆破 | **LesRaisins Dust II** | 玩家认知度高，先满足「像 CS」 |
| 图池扩充 | **MyGO** 里挑爆破/个人竞技图 | 61 张，布局成熟，许可干净 |
| 可选 | Nuke / Inferno（LesRaisins） | 立体图，适合做进阶图 |

---

## 8. 参考链接

**Point Blank 系列（Java，DM + Bomb）**
- [LuxVille](https://www.planetminecraft.com/project/point-blank-luxville/) · [Cargo Ship](https://www.planetminecraft.com/project/point-blank-cargo-ship/) · [MStation](https://www.planetminecraft.com/project/point-blank-mstation/) · [Port Akaba](https://www.planetminecraft.com/project/point-blank-port-akaba/) · [Supply Base](https://www.planetminecraft.com/project/point-blank-supply-base/)
- 俄文镜像（带直下）：[LuxVille](https://minecraft-inside.ru/maps/187824-point-blank-luxville-lyuksvil.html) · [Cargo Ship](https://minecraft-inside.ru/maps/187814-point-blank-cargo-ship-suhogruz.html) · [Supply Base](https://minecraft-inside.ru/maps/188227-point-blank-supply-base-baza-snabzheniya.html)

**CS 复刻（Java）**
- [LesRaisins Dust II](https://www.curseforge.com/minecraft/worlds/lesraisins-csgo-dust-ii) · [Inferno](https://www.curseforge.com/minecraft/worlds/lesraisins-csgo-inferno) · [de_nuke](https://www.curseforge.com/minecraft/worlds/lr-csgo-de-nuke)
- [Dust II - Game Map](https://www.curseforge.com/minecraft/worlds/dusttwo) · [PMC Valve Maps](https://www.planetminecraft.com/collection/254358/valve-maps/) · [PMC CS 合集](https://www.planetminecraft.com/collection/54286/counter-strike-maps) · [minecraftmaps #51983](https://www.minecraftmaps.com/51983-minecraft-dust-2)

**整合包 / 死斗 / 其他**
- [MyGO!!!!!（MCBBS 纪念版）](https://www.mcbbs.co/thread-3728-1-1.html) · [红石中继站](https://www.mczwlt.net/resource/ncdfs35v)
- [Gun Game `.schem`](https://www.mc-mod.net/schematics/gun-game-map/) · [星球战争](https://www.minecraftxz.com/StarWars/) · [zzuf-maps](https://github.com/zzufx/zzuf-maps)
- [Tactical 5v5（付费）](https://builtbybit.com/resources/tactical-5v5-complete-server-setup.125102/) · [6 PvP Duel Arenas](https://builtbybit.com/resources/6-pvp-duel-arenas.86114/)

**基岩版（参考）**
- [CS: Bedrock Edition](https://www.mcshuo.com/user/1150) · [双生据点](https://klpbbs.com/thread-165703-1-1.html) · [BREACHED](https://www.curseforge.com/minecraft-bedrock/maps/breached-gun-game) · [CS 1.6 Dust II](https://www.curseforge.com/minecraft-bedrock/maps/cs-1-6-dust-ii)
