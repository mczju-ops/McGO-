# Paper 26.2 服务端能力核查（McGO：以弩为枪的 PvP 枪战）

> 任务：逐条确认「狙击开镜 / 望远镜方案 / 后坐力 / 伤害 / 命中判定 / 粒子音效 / 聊天隔离 / 侧边栏 / 容器 GUI / 26.2 破坏性变更」在 **Paper 26.2** 上到底能不能做、怎么做。
>
> 本文所有签名均从本地 jar 用 `javap` 实测抄出，不是凭记忆写的 1.21 结论。
> 结论标记：**✅ 有（可直接用） / ⚠️ 有限制（能用但有坑或需替代） / ❌ 没有（需 NMS/协议层或换方案）**。

## 结论速览（TL;DR）

| 问题 | 一句话结论 |
|---|---|
| 服务端改 FOV / 开镜？ | **❌ 没有任何 FOV API**（`setFov`/`setFieldOfView`/FOV 属性/FOV 组件全无）。真放大只能让玩家按住原版望远镜，而按住时左键被客户端忽略 → **开火必须换键**；否则只能做「服务端假开镜」 |
| 后坐力？ | ⚠️ `setRotation` 对本人**不可见**；正解是**相对旋转传送包**（`TeleportFlag.Relative.YAW/PITCH`）+ `sendHurtAnimation` + 粒子/音效 |
| 伤害事件还能用吗？ | ✅ `EntityDamageEvent#getDamage(DamageModifier)` **未废弃**，`DamageSource` 是并存的新 API；`INFINITE_DURATION = -1` 仍支持 |
| 命中/爆头？ | ✅ `World#spawnArrow(..., Class<T>)` 推荐；`ProjectileHitEvent` **没有** `getHitLocation()`；爆头用 `BoundingBox#rayTrace` 取命中高度 |
| 粒子/音效？ | ✅ `Particle` **仍是 enum**；`DUST`+`DustOptions`、`DUST_COLOR_TRANSITION`+`DustTransition` 做双色渐变；音效可听半径按 `16×volume`（待实机复核） |
| 聊天隔离？ | ✅ `AsyncChatEvent#viewers()` 返回**可变 Set**，`retainAll(同局同队)`；本项目 5 个现有插件里 0 处用过，需新写 |
| 侧边栏/Tab？ | ❌ 没有新 `Sidebar` API，仍 `Objective+Team+Score`（每局独立 Scoreboard）；Tab 用 `sendPlayerListHeaderAndFooter(Component,Component)` |
| 容器 UI？ | ✅ MGC `Menu` 基类 + `InventoryClickEvent`；26.2 的 `MenuType` **不是**自定义按钮 GUI 的替代品 |

---

## 0. 核查环境与证据等级

### 0.1 实际用的 jar（与任务给的不完全一致，先说清楚）

| 项 | 实际值 | 说明 |
|---|---|---|
| 任务指定 jar | `26.2.build.65-beta` | **未使用**：m2 里有更贴近项目的 stable 版 |
| 实际核查 jar | `C:\Users\Chalcanthite\.m2\repository\io\papermc\paper\paper-api\26.2.build.121-stable\paper-api-26.2.build.121-stable.jar` | 任务说 pom 声明 `26.2.build.121-stable`，而该版本 **m2 里确实存在**（2.76 MB，2529 个 class）→ 直接按 121 核查，比 65-beta 更可信 |
| m2 里 26.2 的全部 stable | `121 / 130 / 132 / 133 / 134 / 135-stable` | 最新 135；线上 26.2 javadoc 也是 `26.2.build.135-stable` |
| 线上 javadoc 交叉验证 | `https://jd.papermc.io/paper/26.2/...`（build.135-stable） | 只用于「语义/文档」类问题（如 `viewers()` 可变），签名仍以 121 jar 为准 |
| 反编译工具 | `E:\Intellij_Idea\plugins\tools\jdk25\jdk-25.0.5+8\bin\javap.exe` | JDK 25，与项目 Java 25 一致；`javap -p` / `-v` / `-constants` |
| 依赖版本（来自 paper-api pom） | Adventure **5.2.0**、guava 33.6、gson 2.14、snakeyaml 2.2 | `Audience#sendPlayerListHeaderAndFooter` 等按 Adventure 5.2.0 核 |

**关于 pom 的诚实说明**：当前工作区 `E:\Intellij_Idea\plugins\McGO` 里**还没有 `pom.xml`**（只有 `AGENTS.md`、`docs/`、`.agent/`、`策划草案.txt`）。所以「pom 声明 121-stable」无法从本地文件复核，本文按 `AGENTS.md` 的声明 + m2 实际存在的 121-stable 处理。

**121 vs 135 的差异风险**：两者都是 26.2 stable，121→135 是同一 minor 的 build 递增，主要风险是**新增** API（135 可能多出方法），不会让本文列出的方法消失。文中签名均已在 121 上 `javap` 验证；若将来上 26.3，需按附录 A 重跑。

### 0.2 证据等级（正文里用方括号标注）

| 标签 | 含义 |
|---|---|
| `[JAR]` | 直接从 121 jar `javap` 出来的签名/字段，最硬 |
| `[JAVADOC]` | jd.papermc.io/paper/26.2 的 javadoc 原文（仅语义） |
| `[项目]` | `MCZJUAnomaly` / `MCZJUMagicItems` / `Maggoteers-release` / `MCZJUClash` / `MCZJUCore` 里**已在 26.2 跑过**的真实写法（带 文件:行号） |
| `[社区]` | 网络检索到的 Paper 26.2 插件/论坛帖，只作补充，不当权威 |
| `[推断]` | 原版客户端行为或服务端实现细节，jar 里看不到，必须实机验证 |

---

## 1. 狙击开镜 / FOV

### 1.1 逐项结论

| 候选 API | 结论 | 证据 |
|---|---|---|
| `Player#setFov(float)` | ❌ 不存在 | `[JAR]` `org.bukkit.entity.Player` **全部方法**里无 `Fov`/`FieldOfView`（`javap` 输出逐行检索 `Fov` = 0 命中） |
| `Player#getFov()` | ❌ 不存在 | 同上 |
| `Player#setFieldOfView(...)` | ❌ 不存在 | 同上 |
| `Player#setCamera(Entity)` | ❌ 不存在 | 同上；全 jar 里只有 `setSpectatorTarget(Entity)` |
| `Player#spectate(...)` | ❌ 不存在 | 同上 |
| `Player#setSpectatorTarget(Entity)` | ⚠️ 有，但不是开镜 | `[JAR]` `void setSpectatorTarget(@Nullable Entity entity)` / `Entity getSpectatorTarget()`。只在**旁观者模式**下把摄像机挂到别的实体，玩家动不了、也不能开枪 |
| `Player#setClientViewDistance(int)` | ⚠️ 有，但与 FOV 无关 | `[JAR]` `int getClientViewDistance()`；另有 `getViewDistance()/setViewDistance(int)/getSendViewDistance()/setSendViewDistance(int)/setNoTickViewDistance(int)`。这些是**区块视距**，只影响加载/发送范围，不放大画面 |
| `EntityEffect` | ⚠️ 有，但只能抖实体模型 | `[JAR]` `org.bukkit.EntityEffect` 里确有 **`SHAKE`** 常量（另有 `WARDEN_TENDRIL_SHAKE/WOLF_SHAKE` 等）；`LivingEntity#playEffect(EntityEffect)` / `Player#sendEntityEffect(EntityEffect, Entity)`。它让**实体模型**抖，不是屏幕 FOV |
| `PotionEffectType` | ⚠️ 无一等 FOV 效果 | `[JAR]` 26.2 常量全表：SPEED/SLOWNESS/HASTE/MINING_FATIGUE/STRENGTH/INSTANT_HEALTH/INSTANT_DAMAGE/JUMP_BOOST/**NAUSEA**/REGENERATION/RESISTANCE/FIRE_RESISTANCE/WATER_BREATHING/INVISIBILITY/**BLINDNESS**/NIGHT_VISION/HUNGER/WEAKNESS/POISON/WITHER/HEALTH_BOOST/**ABSORPTION**/SATURATION/GLOWING/LEVITATION/LUCK/UNLUCK/SLOW_FALLING/CONDUIT_POWER/DOLPHINS_GRACE/BAD_OMEN/HERO_OF_THE_VILLAGE/**DARKNESS**/TRIAL_OMEN/RAID_OMEN/WIND_CHARGED/WEAVING/OOZING/INFESTED/BREATH_OF_THE_NAUTILUS。**没有 FOV/ZOOM/SCOPE 类效果** |
| `Attribute` 里有没有 FOV | ❌ 没有 | `[JAR]` 26.2 `Attribute` 全部常量：`MAX_HEALTH / FOLLOW_RANGE / KNOCKBACK_RESISTANCE / MOVEMENT_SPEED / FLYING_SPEED / ATTACK_DAMAGE / ATTACK_KNOCKBACK / ATTACK_SPEED / ARMOR / ARMOR_TOUGHNESS / FALL_DAMAGE_MULTIPLIER / LUCK / MAX_ABSORPTION / SAFE_FALL_DISTANCE / SCALE / STEP_HEIGHT / GRAVITY / JUMP_STRENGTH / BURNING_TIME / CAMERA_DISTANCE / EXPLOSION_KNOCKBACK_RESISTANCE / MOVEMENT_EFFICIENCY / OXYGEN_BONUS / WATER_MOVEMENT_EFFICIENCY / TEMPT_RANGE / BLOCK_INTERACTION_RANGE / ENTITY_INTERACTION_RANGE / BLOCK_BREAK_SPEED / MINING_EFFICIENCY / SNEAKING_SPEED / SUBMERGED_MINING_SPEED / SWEEPING_DAMAGE_RATIO / SPAWN_REINFORCEMENTS / WAYPOINT_TRANSMIT_RANGE / WAYPOINT_RECEIVE_RANGE / AIR_DRAG_MODIFIER / FRICTION_MODIFIER / BOUNCINESS / BELOW_NAME_DISTANCE / NAME_TAG_DISTANCE`。**`CAMERA_DISTANCE` 是第三人称镜头距离，不是 FOV**（名字像，别用错） |
| 物品数据组件里有没有 fov/scope | ❌ 没有 | `[JAR]` `io.papermc.paper.datacomponent.DataComponentTypes` 的 104 个常量（附录 B）里无任何 fov/scope/zoom。`ItemStack#getData/setData` + `DataComponentTypes` 是 26.2 正规的数据组件入口，但**没有「镜」组件** |
| `Material.SPYGLASS` | ✅ 有 | `[JAR]` `Material.SPYGLASS`、`ItemType.SPYGLASS`、`Registry.ITEM` 均已确认（`ItemType` 是 1.21.9+/26.x 的新物品注册表，与 `Material` 双轨） |
| `Player#isScoping()` | ❌ 不存在 | `[JAR]` Player 无此方法。原版 `isScoping()` 是**客户端** `LivingEntity#isScoping()`，服务端 API 没暴露 |
| `Player#getSpyglass(...)` | ❌ 不存在 | 同上，无任何 `getSpyglass` |

### 1.2 硬结论

**`[JAR]` 26.2 的 paper-api 完全没有「服务端设置单个玩家 FOV」的能力。**
全 jar（2529 个 class）常量池里搜 `fov|fieldofview|zoom|scoping` → **0 命中**（`spyglass` 只在 `Material`/`ItemType`/`Sound`/`ItemUseAnimation`/`RegistryKeys` 里出现）。所以：

- ❌ 不存在 `setFov` / `setFieldOfView` / `setCamera` / `spectate` / FOV 属性 / FOV 数据组件。
- **唯一能让客户端真放大的手段是「让玩家真的按住原版望远镜」**：FOV 缩放由**客户端** `AbstractClientPlayer#getFieldOfViewModifier()` 计算，只有原版认可的状态（疾跑、拉弓/拉弩、望远镜、部分药水）会改它 `[推断]`——服务端伪造不出来（发什么包都没用，客户端不看服务端这个字段）。
- 项目已踩过并写进注释：`[项目]` `MCZJUAnomaly/src/main/java/io/mczju/anomalycontainment/battle/skill/SnakeOilKit.java:290` —— **「服务端没有 FOV API，只能靠极高缓慢碰碰运气。」**

### 1.3 那「狙击开镜」到底怎么做

只有四条路，**没有第五条**：

| 方案 | 做法 | 能看到真实放大吗 | 代价 |
|---|---|---|---|
| **A. 真望远镜（唯一真 FOV）** | 给玩家 `Material.SPYGLASS`，要求真的**按住右键** | ✅ 有（原版镜框遮罩 + 固定倍率） | 开镜期间**左键被客户端忽略**（见 §2.2）→ 开火必须换键；镜框遮罩改不掉（不是 CS 全屏镜）；移速原版会降 |
| **B. 假开镜（服务端状态）** | 右键「点按」toggle，服务端记 `scoped` 布尔；表现用 HUD/粒子/音效/缓慢 | ❌ 画面不放大 | 无 FOV，但**射击手感完全可控**；`[项目]` MCZJUAnomaly 的 `SnakeOilKit` 就是这条路（`Q-058`：右键是点按开镜/收镜的开关，不再按住原版望远镜） |
| **C. 资源包** | 自定义模型/贴图/音效 | ❌ 资源包**不能**改 FOV（FOV 是代码里的常量） | 只适合做镜框 UI、准星、枪模型 |
| **D. 客户端 mod / 协议层** | — | ✅ 但违反 AGENTS.md §1.2「不做客户端模组」 | ❌ 不采纳 |

**建议**：McGO 的狙击走 **B 为主 + A 作为独立道具**：

- 默认「开镜」= 服务端 `scoped` 状态（右键点按切换），给：移速降低、`sendActionBar` 镜框提示、开火散布收紧、`Sound.ITEM_SPYGLASS_USE` 音效、`Particle` 镜片反光。
- 想要「看得远」的战术价值：给狙击手 `SPYGLASS` 作为**独立侦察道具**（不参与开火循环），玩家自己按住看；开镜期间本来也不该开枪，两者不冲突。

---

## 2. 望远镜（spyglass）方案可行性

### 2.1 「使用中」状态相关 API（全部实测）

| 用途 | 签名 | 结论 |
|---|---|---|
| 强制开始使用 | `LivingEntity#startUsingItem(EquipmentSlot slot)` | ✅ `[JAR]` |
| 结束使用 | `LivingEntity#completeUsingActiveItem()` / `clearActiveItem()` | ✅ `[JAR]` |
| 正在用的物品 | `LivingEntity#getActiveItem()` / `hasActiveItem()` | ✅ `[JAR]` |
| ~~`isUsingItem()`~~ | **❌ 不存在**（`LivingEntity`/`HumanEntity`/`Player` 全无此方法名） | 用 `hasActiveItem()`（正在用某物品）或 `isHandRaised()`（抬着手，含盾/弓/望远镜）替代 |
| 用了多久（tick） | `LivingEntity#getActiveItemUsedTime()` | ✅ `[JAR]`；`[项目]` `MCZJUMagicItems/.../item/handler/shoot/OverchargeBowHandler.java:19` 用它算拉弓蓄力 |
| 剩余使用时间 | `LivingEntity#getActiveItemRemainingTime()` / `setActiveItemRemainingTime(int)` | ✅ `[JAR]` |
| 用的哪只手 | `LivingEntity#getActiveItemHand()` | ✅ `[JAR]` |
| 抬手状态 | `LivingEntity#isHandRaised()` / `getHandRaised()` / `getHandRaisedTime()` / `getItemInUseRemainingTime()` | ✅ `[JAR]`；`[项目]` `MCZJUMagicItems/.../feature/artisan/ArtisanCrossbowFeature.java:553` 用 `isHandRaised()` |
| 旧式 API | `LivingEntity#getItemInUse()` / `getItemInUseTicks()` / `setItemInUseTicks(int)` | ⚠️ 仍在，但属老 API；新代码用上面的 `activeItem` 系列 |
| 使用时长 | `ItemStack#getMaxItemUseDuration()` / `getMaxItemUseDuration(LivingEntity)` | ✅ `[JAR]` —— **不要硬编码望远镜时长**，运行时读 |
| 消耗事件 | `org.bukkit.event.player.PlayerItemConsumeEvent`（`getItem()/getHand()/getReplacement()/setItem()/setReplacement()`） | ⚠️ 对望远镜**不会触发**（不是 consumable），只对食物/药水有效 |
| **松手事件** | `io.papermc.paper.event.player.PlayerStopUsingItemEvent`（`getItem()` / `getTicksHeldFor()`） | ✅ `[JAR]`，**感知「松开右键」的正解**；`[项目]` `MCZJUAnomaly/.../listener/GuardianInputListener.java:132` 已在 26.2 用它收盾墙 |
| 输入快照 | `Player#getCurrentInput()` → `org.bukkit.Input`（`isForward/Backward/Left/Right/Jump/Sneak/Sprint`）；事件 `org.bukkit.event.player.PlayerInputEvent#getInput()` | ✅ `[JAR]` 26.2 提供（1.21 教程里没有）；`[项目]` `GuardianInputListener.java:158` 用来判疾跑键按下边沿。**注意 `Input` 里没有「右键使用」位**，别指望它判开镜 |

> `getActiveItemUsedTime()` 语义：使用中的 tick 数（0 起）。`[JAR]` 无 javadoc 可读，但 `[项目]` 拿它做「超过 20 tick 算满蓄力」，语义可信。

### 2.2 开镜时能不能左键攻击 / 开枪？——本节最关键的坑

| 通道 | 开镜（using item）时是否触发 | 证据 |
|---|---|---|
| `PlayerInteractEvent`（`LEFT_CLICK_AIR`） | ⚠️ **经常不到**（不可靠） | `[项目]` `MCZJUAnomaly/.../listener/GuardianInputListener.java:105` 注释原文：**「左键挥臂兜底：使用望远镜/物品时 PlayerInteractEvent 可能不到，ArmSwing 仍会到。」** |
| `io.papermc.paper.event.player.PlayerArmSwingEvent`（`getHand()`，继承 `PlayerAnimationEvent`） | ✅ **兜底首选**（客户端挥臂包触发） | `[JAR]` 存在；`[项目]` 同上，已作左键兜底 |
| `PrePlayerAttackEntityEvent`（`getAttacked()` / `willAttack()` / 可取消） | ✅ 命中实体时先触发 | `[JAR]` 存在（Paper） |
| 原生左键「攻击」本身 | ❌ **客户端硬编码忽略** | `[社区]` SpigotMC「LeftClick + Using Spyglass」帖：*"the vanilla client simply hardcodes the 'using' state to ignore left-clicks"*（[链接](https://www.spigotmc.org/threads/leftclick-using-spyglass.717561/)）。即按住使用键时客户端不会把左键转成 attack。至于「连挥臂包都不发」还是「发了挥臂但不 attack」，社区与项目注释不一致 → **必须实测（§12 第 1 项）**；测出来之前把 ArmSwing 当「可能到、也可能不到」的通道，不要当唯一入口 |

**结论：**

- **「真望远镜开镜 + 左键开枪」= ❌ 做不到**（不是 API 问题，是客户端行为；服务端插件绕不过，除非改客户端）。
- **本项目族已有硬证据（比论坛更可信）**：`docs/research/04-anomaly-gun-system.md:590` 记录了 Anomaly 的最初实现——「右键用望远镜，按住右键 = 开镜」时**客户端按住右键用望远镜不发左键包/右键包 ⇒ 开镜后完全不能开火**，日志里「只有 `开镜 false` 的激光，没有一条 `开镜 true`」（原始记录 `docs/05-开放问题.md:221`、`docs/archive/handover/2026-11-18-第十九批开镜左键与Boss站定交接.md:12`）。→ 这条**同时说明 `PlayerArmSwingEvent` 大概率也收不到**（与我上面引的 `GuardianInputListener` 注释冲突，以日志证据为准；仍建议按 §12-1 自测 30 秒确认）。
- `[项目]` 的实战折中（可直接抄）：**开镜时用第二个键开火**。`MCZJUAnomaly` 的写法是「按住右键开镜 + 轻按 Shift 开火」（`GuardianInputListener.java:117-128`，`PlayerToggleSneakEvent` 里判 `snakeScoping(player)` 后 `castBasicAttack`）；也可换 `PlayerSwapHandItemsEvent`（Q/F）、`PlayerDropItemEvent`、`PlayerItemHeldEvent`（滚轮）。这些都是**客户端在 using 状态下仍会发**的输入。

### 2.3 推荐状态机（开镜—射击—出镜）

**方案 B（推荐，McGO 默认）——「假开镜 + 左键开火」**

```
状态：IDLE --右键点按--> SCOPED --右键再点/切枪/死亡/退出--> IDLE
事件源：
  右键按下：PlayerInteractEvent(RIGHT_CLICK_AIR|RIGHT_CLICK_BLOCK, hand=HAND) → toggle
            要 setUseInteractedBlock(Result.DENY) / setUseItemInHand(Result.DENY)，防止真用掉物品
  左键开火：PlayerArmSwingEvent（首选） + PlayerInteractEvent(LEFT_CLICK_AIR)（去重）
  兜底：每 tick 校验 ① 还在本局 ② 主手仍是狙击枪 ③ 未死亡 ④ 不在开镜冷却
        任一不满足 → 强制回 IDLE（防「卡在开镜态」）
  开镜期间：setWalkSpeed(原值*0.4)（记原值！）、actionBar 提示、可选 SLOWNESS(INFINITE, 1)
  出镜：还原 walkSpeed / 移除效果 / 清 HUD
```

**方案 A（可选，真 FOV）——「按住望远镜 + 第二键开火」**

```
按下右键：PlayerInteractEvent(RIGHT_CLICK_AIR) → 不取消（让原版进入 using）
进入开镜：轮询 getActiveItem().getType()==SPYGLASS（或 ItemStack#getMaxItemUseDuration 校验）
开火：PlayerToggleSneakEvent（Shift）或 PlayerSwapHandItemsEvent（Q）→ getEyeLocation().getDirection() 射箭
出镜：PlayerStopUsingItemEvent#getItem()==SPYGLASS（唯一可靠的「松右键」信号）
兜底轮询：每 5 tick 检查 hasActiveItem()==false 且状态仍 SCOPED → 强制结束（防事件丢失/切服/掉线）
```

> 松右键**没有** Bukkit 原生事件（`PlayerInteractEvent` 只有按下），26.2 靠 `PlayerStopUsingItemEvent`（Paper）+ 轮询双保险。`[JAR]` 已确认该事件存在，`[项目]` 已实测可用。
>
> ⚠️ **两个必须记住的实测结论（来自同族项目的踩坑记录 `docs/research/04-anomaly-gun-system.md:592,602`）**：
> 1. `startUsingItem(HAND)` **只改服务端 active-item 状态，客户端不会因此进入 scoping/FOV** → 别指望「服务端强行开始使用」来开镜；它只能骗服务端自己的判定。
> 2. 用 `SLOWNESS` 255 去「凑开镜感」会把移速压到接近 0（PvP 里等于不能玩），而且「缓慢是否真能让 FOV 变小」在同族项目里**至今未验证**。McGO 若要用减速，只用 `amplifier 0~1`（-15%~-30%），且不要把它当 FOV 替代。

---

## 3. 后坐力 / 镜头抖动

### 3.1 可用手段全表（含观感与副作用）

| 手段 | 签名 | 观感 | 副作用 / 结论 |
|---|---|---|---|
| **受伤动画（最像「镜头被顶一下」）** | `LivingEntity#playHurtAnimation(float yaw)`；`Player#sendHurtAnimation(float yaw)`；`Entity#broadcastHurtAnimation(Collection<Player>)` | 原版受伤：镜头侧倾 + 红色暗角闪一下 | ⚠️ 会让玩家以为掉血（红闪），且**不造成伤害**；只建议用于「被击中」反馈，别每发子弹都发 |
| **改服务端 rotation** | `Entity#setRotation(float yaw, float pitch)` / `Player#setRotation(float, float)`（另有 `setRotation(Angle, Angle)`）。**没有单独的 `setPitch(...)`/`setYaw(...)`**（`[JAR]` 均无）→ 只改 pitch 也要把 yaw 一起传 | **对开枪者自己看不到**：自身朝向是客户端权威，服务端改完会被下一帧移动包覆盖 `[推断]`；只影响别人眼里的你、以及服务端算弹道用的 `getLocation().getDirection()` | ❌ 不能单独做可见后坐力；`[项目]` 5 个插件里 `setRotation` **只用于实体/展示实体**（如 `MCZJUMagicItems/.../EnderPearlBowHandler.java:30`），**没有一处用在 Player 自己身上** |
| **只发旋转的传送包（社区标准做法）** | `Entity#teleport(Location, TeleportFlag...)`；`io.papermc.paper.entity.TeleportFlag$Relative` 有 **`YAW` / `PITCH` / `VELOCITY_ROTATION` / `X` / `Y` / `Z` / `VELOCITY_X/Y/Z`** | ✅ **真正能让镜头动**（客户端收到位置+朝向包并按相对量叠加） | ⚠️ 会触发 `PlayerTeleportEvent`（别的插件可取消）；**必须用相对增量**，绝对量会和鼠标输入打架。`[社区]` Paper 26.2 插件 Pewpew 26.1.0：*"Recoil no longer spins your camera while moving. Rotation is now sent as a relative delta, so it composes with your own mouse input instead of fighting the client's rotation over the network."*（[链接](https://modrinth.com/plugin/pewpew/version/26.1.0)）；老式 `PacketPlayOutPosition` 同理（[SpigotMC](https://www.spigotmc.org/threads/change-players-yaw-pitch-for-recoil-effect.338132/)） |
| **枪口上跳（每次开火）** | 同上：`teleport` 时 `Relative.YAW/PITCH` 各加随机小量，配合 `Sound` | ✅ CS 手感 | 每次开火 1 个包；连发 10 发/秒 → 10 包/秒/人，40 人局 400 包/秒，可接受 |
| 药水 NAUSEA | `PotionEffect(PotionEffectType.NAUSEA, ticks, amp)` | 屏幕扭曲（晃，不是位移） | ⚠️ 影响瞄准太狠、会恶心；只适合「被闪光/被震」 |
| 药水 DARKNESS | `PotionEffectType.DARKNESS` | 视野压暗 + 心跳 | ⚠️ 与受击反馈重复，慎用 |
| 标题/副标题闪 | `Player#showTitle(Title)` / `sendTitle(String,String)` / `sendActionBar` | 只改文字，不动镜头 | ⚠️ 挡视野；`sendTitle(String,String)` 已废弃（`[JAR]` `javap -v` 有 `Deprecated`），用 Adventure `showTitle` |
| 粒子 | `World#spawnParticle(...)`（见 §6） | 枪口焰/弹壳/命中火花 | ✅ 推荐，做「枪口上跳」的视觉补偿 |
| 音效 | `World#playSound(Location, Sound, SoundCategory, float volume, float pitch)`；`Player#playNote(Location, Instrument, Note)`（音符盒，可按半音调，适合枪机/命中短音） | 枪声/击中提示 | ✅ 推荐；见 §6.4 |
| 自击退 | `Entity#setVelocity(Vector)` | 真把玩家往后推 | ❌ 会改变位置、可能触发反作弊/回弹，枪战里不要用 |
| 实体抖动 | `EntityEffect.SHAKE` + `LivingEntity#playEffect(EntityEffect)` | 只抖**实体模型** | ⚠️ 适合「被打的人」模型抖，不适合开枪者自己 |
| 屏幕震动专用 API | 全 jar 搜 `Camera|Shake|Fov|View` | — | **❌ 没有**：26.2 没有 `CameraShake` / `ScreenShake` / `ClientCamera` 这类 API |

### 3.2 推荐组合（射击手感）

```
每发：
  1) 服务端权威弹道：不依赖客户端 rotation，自己维护 recoilOffset(yaw,pitch)
     弹道方向 = 玩家 eye 方向 旋转 recoilOffset（后坐力真实影响弹道）
  2) 视觉：player.teleport(当前loc, PlayerTeleportEvent.TeleportCause.PLUGIN,
                          TeleportFlag.Relative.YAW, TeleportFlag.Relative.PITCH)
           只改旋转、位置绝对不变；每次 +(随机水平 ±0.3°, 垂直 +0.8°)
  3) 音效 + 枪口粒子 +（可选）actionBar 显示「后坐力」条
  4) 恢复：停火 N tick 后按曲线把 recoilOffset 拉回 0，同样用相对包下发
风险：PlayerTeleportEvent 被别的插件取消 → 视觉不抖，但弹道仍然抖（可接受，服务端为准）
```

---

## 4. 伤害系统

### 4.1 事件与 API 现状（26.2 未被 `DamageSource` 取代）

| API | 结论 | 证据 |
|---|---|---|
| `EntityDamageEvent` | ✅ 仍是一等公民 | `[JAR]` `getCause()/getDamage()/getFinalDamage()/setDamage(double)/isCancelled()` 都在 |
| `EntityDamageEvent#getDamage(DamageModifier)` | ✅ **未废弃** | `[JAR]` `double getDamage(DamageModifier modifier) throws IllegalArgumentException`；`javap -v` 检查：该类里**只有 3 个构造器**带 `Deprecated: true`，`getDamage(DamageModifier)` / `setDamage(DamageModifier,double)` / `getOriginalDamage(...)` / `isApplicable(...)` **都没有** |
| `EntityDamageByEntityEvent#getDamager()` | ✅ 在 | `[JAR]`；另有 `isCritical()`（原版暴击判定）、`getDamageSource()` |
| `DamageSource` 新 API | ✅ 并存（推荐用于「来源/类型」判定） | `[JAR]` `EntityDamageEvent#getDamageSource()`；`DamageSource` 有 `getDamageType()/getCausingEntity()/getDirectEntity()/isIndirect()/getDamageLocation()/getSourceLocation()/getFoodExhaustion()/scalesWithDifficulty()/getDamageContext()`，`DamageSource.builder(DamageType)` 可自造 |
| `DamageType` 注册表 | ✅ 有 | `[JAR]` `Registry.DAMAGE_TYPE` + `org.bukkit.damage.DamageType`（约 60 个常量） |
| 总结 | **没有「DamageModifier 被取代」这回事**：26.2 是「DamageModifier（旧，仍可用）+ DamageSource（新，更细）」并存；只有 `EntityDamageEvent` 的**构造器**被标废弃 | `[JAR]` |

> 建议：**读**用 `getFinalDamage()` / `getDamage()`；**改**用 `setDamage(double)`（最省事）或 `setDamage(DamageModifier.BASE, x)`；**判来源**用 `getDamageSource().getDamageType()` / `getCausingEntity()` / `getDirectEntity()`。别用 `getCause()` 做精细判断（它粗粒度：`ENTITY_ATTACK / PROJECTILE / ...`）。

### 4.2 「20 点浮点生命 + 无护甲」

```java
// 1) 上限与当前值（玩家默认 20，但别假设——大厅/别的玩法可能改过）
AttributeInstance max = player.getAttribute(Attribute.MAX_HEALTH);   // Attributable#getAttribute
if (max != null) max.setBaseValue(20.0);                             // AttributeInstance#setBaseValue(double)
player.setHealth(20.0);                                              // Damageable#setHealth(double)
player.setAbsorptionAmount(0.0);                                     // 清吸收
// 2) 无护甲：清空装备（只清自己发的/本局装备，见 AGENTS.md §6.3）
player.getInventory().setArmorContents(null);
// 3) 无抗性：清药水 + 属性修饰符
player.clearActivePotionEffects();
// 4) PvP 开关不要碰 world.setPVP(...)：AGENTS.md §6.1 禁止改世界规则，
//    且正式局伤害全部由插件自己结算，不依赖原版 PvP 判定。
```

- `setHealth(double)` 边界：**必须落在 `0 <= h <= getMaxHealth()`**，越界抛 `IllegalArgumentException`（`Damageable` javadoc）；`getMaxHealth()` 读的是 `MAX_HEALTH` 属性 → **先设属性再设血**，否则会被夹到旧上限。
- 浮点生命没问题：`getHealth()/setHealth()` 都是 `double`，20.5 合法；但**界面显示**要自己格式化（`Player#sendHealthUpdate(double, int, float)` 可用，或干脆用 actionBar/侧边栏显示精确血量；原版血条只显示半格）。
- 无护甲时原版护甲减伤、韧性、附魔保护全部归零——但**抗性提升（RESISTANCE）** 与 **伤害吸收（ABSORPTION）** 仍会减伤，必须显式清掉（§4.3）。
- 以上是「对局开始时的状态基线」，每一步都要进 `PlayerState` 账本并在退出/掉线/关服还原（AGENTS.md §6.2）。

### 4.3 ABSORPTION 与「无限时长」

| 项 | 结论 | 证据 |
|---|---|---|
| `PotionEffect.INFINITE_DURATION` | ✅ 仍支持，**值 = `-1`** | `[JAR]` `javap -constants`：`public static final int INFINITE_DURATION = -1;`；实例方法 `boolean isInfinite()` |
| 写法 | `new PotionEffect(PotionEffectType.ABSORPTION, PotionEffect.INFINITE_DURATION, amplifier, ambient, particles, icon)` | `[JAR]` 6 参构造器 `(PotionEffectType,int,int,boolean,boolean,boolean)` 存在 |
| 语义 | `duration = -1` 表示无限：`getDuration() == -1`，`isInfinite() == true` | `[JAR]` |
| ABSORPTION 数值 | 原版每级 +4 点吸收（amp 0 → 4，1 → 8…），上限受 `MAX_ABSORPTION` 钳制 `[推断/原版]` | — |
| **26.2 实测坑（重要）** | **`setAbsorptionAmount(...)` 会被 `Attribute.MAX_ABSORPTION`（默认 0）夹成 0** → 必须先抬上限 | `[项目]` `MCZJUAnomaly/.../battle/PlayerStateService.java:152`：「临时伤害吸收：先抬高 MAX_ABSORPTION 上限，否则 26.2 会把吸收量夹成 0（D-004）」；`ThiefKit.java:279` 同结论 |
| 正确写法 | `player.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(n);` 再 `setAbsorptionAmount(n)` 或给 ABSORPTION 药水；结束**还原 base value** | `[JAR]` `Attribute.MAX_ABSORPTION` 存在；`[项目]` 已实测 |

> McGO 定位是「20 血、无甲、纯枪战」，**建议完全不用 ABSORPTION**（防弹衣用「伤害事件里按百分比减伤」实现更可控，也不受属性钳制影响）。若要做「临时护盾」，按上面顺序抬 `MAX_ABSORPTION` 并记账还原（AGENTS.md §6.2）。

---

## 5. 命中判定（箭矢）

### 5.1 生成方式

| 方式 | 结论 | 说明 |
|---|---|---|
| `World#spawnArrow(Location, Vector, float speed, float spread)` | ✅ | `[JAR]` |
| **`World#spawnArrow(Location, Vector, float speed, float spread, Class<T> clazz)`** | ✅ **推荐** | `[JAR]` `<T extends AbstractArrow> T spawnArrow(Location, Vector, float, float, Class<T>)`。`[项目]` `MCZJUAnomaly/.../battle/ArrowShots.java:71` 的实测结论：**不能** `world.spawn(Arrow.class) + setVelocity` ——「那样实体记录的 rotation 与速度方向不同步，箭会斜着飞」；`spawnArrow` 一次把位置、速度、朝向都写好 |
| `World#spawn(loc, Arrow.class)`（继承自 `RegionAccessor`） | ⚠️ 能用但不推荐 | `[JAR]` `RegionAccessor#spawn(Location, Class<T>)` / `spawn(Location, Class<T>, Consumer<T>)` / `spawn(..., SpawnReason)` / `spawn(..., Consumer, SpawnReason)` 都在；但朝向要自己 `setDirection` |
| `World#spawnEntity(loc, EntityType)` | ⚠️ | `[JAR]` 有，但类型不安全，不用 |

### 5.2 `AbstractArrow` 方法（逐项核过，26.2 全在）

| 需求 | 签名 | 结论 |
|---|---|---|
| 伤害 | `double getDamage()` / `void setDamage(double)` | ✅ |
| 击退 | `int getKnockbackStrength()` / `void setKnockbackStrength(int)` | ✅ |
| 穿透 | **`int getPierceLevel()` / `void setPierceLevel(int)`** | ✅ 注意方法名是 **`setPierceLevel`，不是 `setPiercing`**（任务里写的 `setPiercing` 不存在） |
| 拾取 | `PickupStatus getPickupStatus()` / `void setPickupStatus(PickupStatus)` | ✅ 枚举 `AbstractArrow.PickupStatus`：`ALLOWED / CREATIVE_ONLY / DISALLOWED`；另有 `PickupRule getPickupRule()/setPickupRule(PickupRule)` |
| 暴击 | `boolean isCritical()` / `void setCritical(boolean)` | ✅（原版暴击 = 伤害 ×1.5；自己结算伤害时要 `setCritical(false)`） |
| 重力 | `void setGravity(boolean)`（来自 `Entity`） | ✅ |
| 速度 | `void setVelocity(Vector)`（来自 `Entity`） | ✅（`spawnArrow` 已设，别重复设） |
| 发射者 | `void setShooter(ProjectileSource)` / `setShooter(ProjectileSource, boolean)` | ✅ |
| 生命周期 | `setLifetimeTicks(int)` / `getLifetimeTicks()` | ✅（防漏删的箭永久存在） |
| 命中音效 | `getHitSound()/setHitSound(Sound)` | ✅ |
| 箭的来源物品 | `getWeapon()/setWeapon(ItemStack)`、`getItem()/setItem(ItemStack)`、`getItemStack()/setItemStack(ItemStack)` | ✅ 可用于标记「这支箭是哪把枪」 |

### 5.3 `ProjectileHitEvent`

```java
[JAR] Entity getHitEntity();          // 命中实体（可能 null）
[JAR] Block  getHitBlock();           // 命中方块（可能 null）
[JAR] BlockFace getHitBlockFace();    // 命中面
[JAR] boolean isCancelled(); void setCancelled(boolean);
```

- **`getHitLocation()` ❌ 不存在**（任务里提到的这个方法在 26.2 也没有）。要命中点，三种办法：
  1. `event.getEntity().getLocation()`（箭停下的位置，够用）；
  2. `event.getHitBlock()` + `getHitBlockFace()` 推算方块面上的点；
  3. **最准**：自己用 `BoundingBox#rayTrace` 反算（`[项目]` `MCZJUMagicItems/.../feature/artisan/CrossbowImpactHandler.java:1119` 的 `resolveHitLocation(ProjectileHitEvent)`、`SunbirdBowFeature.java:229` 都自己实现了）。
- 穿透箭（`pierceLevel > 0`）可能**一次命中多个实体**，`ProjectileHitEvent` 只报其中一个（或先报方块）→ 多目标判定别只依赖这个事件。

### 5.4 爆头判定（包围盒）

```java
[JAR] Entity#getBoundingBox() -> org.bukkit.util.BoundingBox
[JAR] Entity#getHeight() / getWidth() / getEyeHeight()
[JAR] BoundingBox#rayTrace(Vector start, Vector direction, double maxDistance) -> RayTraceResult
[JAR] RayTraceResult#getHitPosition() / getHitEntity() / getHitBlock() / getHitBlockFace()
[JAR] BoundingBox#expand(double...) / contains(Vector) / overlaps(...) / getMin()/getMax()/getCenter()
```

项目里的两条成熟写法（**建议直接沿用**）：

```java
// 写法 1：箭命中后，用箭的位置对比眼睛高度（简单、够用）
boolean head = arrow.getLocation().getY() >= target.getEyeLocation().getY() - 0.2;

// 写法 2：服务端射线 + 包围盒，拿真实命中点（最准；穿透/无实体箭时唯一选择）
RayTraceResult hit = target.getBoundingBox().rayTrace(eye.toVector(), look, range);
boolean head = hit != null && hit.getHitPosition() != null
        && hit.getHitPosition().getY() >= target.getEyeLocation().getY() - 0.2;
```

`[项目]` `MCZJUAnomaly/.../battle/skill/gun/GunKit.java:422-425` 注释：「穿透水晶弹没有 ProjectileHitEvent 的 hitPosition，用包围盒射线拿真实命中高度判爆头」；`MCZJUMagicItems/.../set/capability/ArcherCombatService.java:157` 也走 `getBoundingBox()`。

**头部区域的三种定义（按可靠度排序，可并存做「多重判定取最宽松」）**：

1. **比例法（同族项目唯一实机跑过的）**：`headBottom = box.getMinY() + box.getHeight() * 0.65`（1.8 高玩家 ≈ 头顶下 0.63 格，接近「头 + 脖子」）。`[项目]` `docs/research/04-anomaly-gun-system.md:542` 推荐，`BeamHandler.java:190` 用的就是 0.65。
2. **固定高度法**：`headBottom = box.getMinY() + box.getHeight() - 0.35`（头高约 0.35 格），对蹲下/戴头盔的模型更稳。
3. **眼睛高度法**：`hitY >= target.getEyeLocation().getY() - 0.2`（我上面代码用的），最省事但对方低头/抬头时会偏。

> 建议：服务端射线命中点 `hitY` 同时判 1 和 2，命中任一即爆头；把 0.65/0.35/-0.2 三个常数放进 `weapons.yml` 或常量类，别散落在代码里（AGENTS.md §5）。

**建议架构（枪战必备）**：

1. **真实箭**只负责「视觉飞行 + 音效 + 命中特效」，原版伤害压到 `0.1`（`setDamage(0.1)`、`setCritical(false)`），避免和面板伤害双重结算（`[项目]` `ArrowShots.java:38` 同口径）。
2. **伤害结算**由服务端自己做：`rayTrace` 从 eye 沿方向 → 拿命中实体 + `getHitPosition()` → 判爆头 → `target.damage(面板伤害, player)` 或直接 `setHealth`。
3. 每支箭登记 `ProjectileLedger`（AGENTS.md §6.3），对局结束按 UUID 删，不用 `getNearbyEntities` 兜底。

---

## 6. 粒子与音效

### 6.1 `Particle` 在 26.2 仍是 enum（没改成 Registry/interface）

`[JAR]` `org.bukkit.Particle` 声明为 `public final class Particle extends java.lang.Enum<Particle> implements Keyed`，共 **125 个常量**（另有 2 个嵌套类 `DustOptions`/`DustTransition`）；同时 `Registry.PARTICLE_TYPE`（`Registry<Particle>`）可按 key 查找，两者并存。**所以 `switch (particle)`、`Particle.DUST` 这类写法继续有效**。

关键常量：`DUST`（红石粉，可带颜色）、`DUST_COLOR_TRANSITION`（双色渐变）、`TRAIL`（拖尾）、`FALLING_DUST`/`BLOCK`/`DUST_PILLAR`（**需要 `BlockData`，不带会抛异常**）、`CRIT`、`ENCHANTED_HIT`、`SMOKE`、`LARGE_SMOKE`、`FLAME`、`SOUL_FIRE_FLAME`、`END_ROD`、`EXPLOSION`/`EXPLOSION_EMITTER`、`FIREWORK`、`ELECTRIC_SPARK`、`ASH`。

### 6.2 `Particle.DUST` / 双色渐变

```java
[JAR] public static class Particle.DustOptions {
          public DustOptions(org.bukkit.Color color, float size);
          public Color getColor(); public float getSize();
      }
[JAR] public static class Particle.DustTransition extends DustOptions {
          public DustTransition(org.bukkit.Color from, org.bukkit.Color to, float size);
          public Color getToColor();
      }
```

- 单色：`new Particle.DustOptions(Color.fromRGB(0xFF4040), 1.2f)` + `Particle.DUST`
- **双色渐变**：`new Particle.DustTransition(Color.fromRGB(0xFF0000), Color.fromRGB(0x00FF00), 1.0f)` + `Particle.DUST_COLOR_TRANSITION`
- `[项目]` `MCZJUMagicItems/.../particle/spawn/ParticleStyle.java:89-106` 已封装 dust / dustTransition；`PocketMine/.../production/OverlayDraw.java:31` 也在用。

### 6.3 `spawnParticle` 语义

```java
[JAR] <T> void spawnParticle(Particle particle, double x, double y, double z,
                             int count, double offsetX, double offsetY, double offsetZ,
                             double extra, T data, boolean force);
[JAR] <T> void spawnParticle(Particle particle, List<Player> receivers, Player source,
                             double x, double y, double z, int count,
                             double offsetX, double offsetY, double offsetZ,
                             double extra, T data, boolean force);   // 定向发送
[JAR] void spawnParticle(Particle, Location, int count, double ox, double oy, double oz, double extra);
```

| 参数 | 语义 |
|---|---|
| `count` | 粒子数量。**`count == 0` + 带 data 会走「单粒子精确位置」路径**（`[项目]` `PocketMine/.../OverlayDraw.java:12`：「count=0 + DustOptions data 走单粒子精确路径(P4 R3 已实测)」）；也有写法 `count=1` + 全 0 offset |
| `offsetX/Y/Z` | **随机偏移半径**（每个粒子在 ±offset 内随机）。要「精确的点」必须给 0 |
| `extra` | 「速度/额外数据」；对 DUST 基本无用（颜色/大小在 `DustOptions` 里），传 `0` 或 `1` 均可；对部分粒子是速度/颜色参数 |
| `data` | 需要数据的粒子：`DustOptions` / `DustTransition` / `BlockData`（`BLOCK`、`FALLING_DUST`、`DUST_PILLAR`）/ `ItemStack`（`ITEM`）/ `Color`（`ENTITY_EFFECT`）/ `null`。**类型不对直接抛异常**（`[项目]` `InfernalGuess/.../affix/AffixFx.java:88-90` 记录过 `FALLING_DUST` 不带 `BlockData` 会抛） |
| `force` | `true` = 绕过客户端「32 格内才显示」的距离裁剪 |

**枪战用法建议**：

- 枪口焰：`spawnParticle(Particle.FLAME, eye + dir*1.2, 3, 0.05,0.05,0.05, 0.02)` + `Particle.SMOKE`
- 弹道曳光：沿 `eye → hit` 每 0.5 格一个 `Particle.DUST`（`count=0` 精确点，`size 0.6`，颜色按队伍）
- 命中血：`Particle.BLOCK` + `Material.REDSTONE_BLOCK.createBlockData()`；打墙：`Material.STONE` 的 `BlockData` + `Particle.BLOCK`
- **只发给同局玩家**：用带 `List<Player> receivers` 的重载（精确控制收件人）。`World#spawnParticle` 是「发给该位置附近约 32 格内所有玩家（`force=true` 时不受距离限制）」，同世界的大厅/旁观者只要在范围内也会看到 `[推断/原版]`，隔离性不够。

### 6.4 `playSound` 音量与可听半径

```java
[JAR] void playSound(Location location, Sound sound, SoundCategory category, float volume, float pitch);
[JAR] void playSound(Location location, String sound, SoundCategory category, float volume, float pitch);
[JAR] void playSound(Location location, Sound sound, SoundCategory category, float volume, float pitch, long seed);
[JAR] void playSound(Entity entity, Sound sound, SoundCategory category, float volume, float pitch);  // 跟随实体
```

- **可听距离规则（原版）**：`radius = volume > 1.0 ? 16.0 * volume : 16.0`（`ServerLevel#playSound` 里按 `volume * 16` 筛玩家）。所以 `volume = 1.0` ≈ 16 格，`volume = 3.0` ≈ 48 格；`volume < 1` **不会**缩小可听半径（只是变小声）`[推断/原版]`。
- **26.2 是否仍是这个规则**：⚠️ **无法从 jar 验证**（这是服务端实现常量，paper-api 只有签名）。javadoc 只写「volume - the volume of the sound」。**结论：按 16×volume 设计，实机用 `/playsound` 对比验证一次**（§12 第 4 项）。
- ⚠️ **`Sound` 是枚举（1968 个常量）+ `Registry.SOUND_EVENT`**；枚举值改名是跨版本常事，建议配置里存 `String` 音效 id，用 `Registry.SOUND_EVENT.get(NamespacedKey)` 解析，别把枚举名写死进 `weapons.yml`。
- `pitch` 安全区 0.5~2.0，超出会被原版夹。

---

## 7. 聊天隔离

### 7.1 26.2 的签名

```java
[JAR] public final class io.papermc.paper.event.player.AsyncChatEvent
          extends io.papermc.paper.event.player.AbstractChatEvent { ... }
[JAR] AbstractChatEvent (abstract, @NonExtendable, implements Cancellable):
      Set<Audience> viewers();                    // final，返回值是「可变集合」
      ChatRenderer renderer();  void renderer(ChatRenderer);
      Component message();      void message(Component);
      Component originalMessage();
      SignedMessage signedMessage();
      boolean isCancelled();    void setCancelled(boolean);
[JAR] io.papermc.paper.chat.ChatRenderer:
      Component render(Player source, Component sourceDisplayName, Component message, Audience viewer);
      static ChatRenderer defaultRenderer();
      static ChatRenderer viewerUnaware(ViewerUnaware);
```

- `[JAVADOC]` `viewers()` 原文：*"a mutable set of audiences who will receive the chat message"*（可变集合，可直接 `retainAll/clear/add`）。
- 事件**可能是异步的**（玩家发包触发异步；插件强制 `player.chat()` 触发同步）→ 监听器里**只能碰线程安全数据**：用 `UUID` 集合判归属，不要 `getWorld()/teleport/setHealth`。javadoc 明确要求检查 `isAsynchronous()`。

### 7.2 「只发给同局同队」

```java
@EventHandler(priority = EventPriority.NORMAL)   // 不要 LOWEST，让 MGC 先处理
public void onChat(AsyncChatEvent e) {
    Player p = e.getPlayer();
    Room room = rooms.roomOf(p.getUniqueId());   // 纯内存/并发安全查表
    if (room == null) return;                    // 非本局玩家：放行（MGC 大厅/全局聊天）
    if (e.originalMessage().toString().startsWith("/")) return;  // AGENTS.md §6.3：放行命令

    Set<Audience> allowed = room.audiencesFor(p); // 同队（团队模式）或全房间（死斗）
    e.viewers().retainAll(allowed);
    // 观战者/全局：若房间有 spectator 频道，另行 addAll(spectators)
}
```

### 7.3 保留原版格式 / 加队伍前缀

- **保留原版 `<玩家名> 消息`**：什么都不做（默认 `ChatRenderer.defaultRenderer()`）。
- **加前缀（如 `[红队] 名字: 消息`）**：`e.renderer((source, sourceDisplayName, message, viewer) -> Component.text("[红队] ", RED).append(sourceDisplayName).append(Component.text(": ")).append(message))`。
- **完全自定义（含点击/悬浮）**：`e.setCancelled(true)` + 自己 `audience.sendMessage(...)`。缺点：脱离原版签名链路（`signedMessage()` 不再生效）。
- **旁观者/全局区分**：给旁观者单独 `Audience`（`room.spectators()`），渲染时用不同前缀（`[观战] xxx: ...`），或把旁观者从 `viewers()` 剔除、另开 `spectator` 频道。
- **跨局隔离的关键**：`viewers()` 默认是「全服有权限的玩家」，**必须 retainAll**，否则本局聊天会泄漏到大厅。

---

## 8. 侧边栏 / Tab

### 8.1 有没有「现代 Sidebar API」？

**❌ 没有。** `[JAR]` 全 jar 类名搜 `Sidebar` = 0 命中；`io/papermc/paper/scoreboard/` 下只有 `numbers/`（`NumberFormat`/`FixedFormat`/`StyledFormat`/`BlankFormat`）。**26.2 仍只能 `Objective + Team + Score`。**

但 26.2 给这套老 API 补了几个实用的东西：

| 新能力 | 签名 | 用途 |
|---|---|---|
| 行文本直接改（不用 team 前缀） | `Score#customName(Component)` / `Component customName()` | 直接给某一行设文本 |
| 隐藏行尾红数字 | `Objective#numberFormat(NumberFormat)` / `Score#numberFormat(NumberFormat)`；`NumberFormat.blank()/fixed(ComponentLike)/noStyle()/styled(Style...)` | 侧边栏只有文字、没有 `12` 这类分数数字 |
| 自动刷新开关 | `Objective#setAutoUpdateDisplay(boolean)` / `willAutoUpdateDisplay()` | 手动控制刷新 |
| 颜色/前缀（Adventure） | `Team#prefix(Component)/suffix(Component)/color(NamedTextColor)` | 推荐 Adventure 版，String 版仍在但旧 |

> `Objective#setRenderType(RenderType)` / `getRenderType()` 仍可用，`[JAR]` `javap -v` 显示**未标废弃**（废弃的是 `getDisplayName()/setDisplayName(String)/getCriteria()`）。

### 8.2 26.2 仍支持的完整列表

```java
[JAR] Bukkit.getScoreboardManager() -> ScoreboardManager            // 未废弃
[JAR] ScoreboardManager#getNewScoreboard() / getMainScoreboard()
[JAR] Scoreboard#registerNewObjective(String name, Criteria criteria, Component displayName, RenderType renderType)
[JAR] Scoreboard#registerNewObjective(String, Criteria, Component)  // 默认 RenderType.INTEGER
[JAR] Objective#setDisplaySlot(DisplaySlot.SIDEBAR)                 // DisplaySlot：LIST/BELOW_NAME/SIDEBAR/TEAM_*
[JAR] Objective#getScore(String entry) / Score#setScore(int) / Score#resetScore()
[JAR] Scoreboard#registerNewTeam(String) / Team#addEntry(String) / Team#prefix(Component) / suffix / color
[JAR] Scoreboard#resetScores(String) / clearSlot(DisplaySlot)
[JAR] Player#setScoreboard(Scoreboard)                              // 会替换玩家当前计分板
[JAR] Player#setPlayerListName(String)  ❌ 已废弃  ->  playerListName(Component) ✅
[JAR] Player#playerListName(Component) / playerListHeader() / playerListFooter()
[JAR] Audience#sendPlayerListHeaderAndFooter(Component, Component)  // Adventure 5.2.0（Player 实现 Audience）
[JAR] Player#setPlayerListOrder(int) / getPlayerListOrder()          // 26.2 提供：Tab 列表排序
```

> `setPlayerListHeader/setPlayerListFooter/setPlayerListHeaderFooter(String...)` 全部标了 `Deprecated`（`[JAR]` `javap -v` 已确认）→ 用 Adventure 的 `sendPlayerListHeaderAndFooter(Component, Component)`。

### 8.3 推荐实现（队伍得分 / 回合数 / 金币）

项目里已有两套成熟做法，**照抄即可**：

1. **每局独立 Scoreboard（绝对不要改主计分板）**
   `[项目]` `MCZJUClash/src/main/java/io/mczju/infernalclash/ui/MatchHud.java:489-516`：`Bukkit.getScoreboardManager().getNewScoreboard()` → 建 `Objective("incl_hud", Criteria.DUMMY, 标题)` → `setDisplaySlot(SIDEBAR)` → `player.setScoreboard(sidebar)`；失败时 `catch (Throwable)` 降级（**绝不退化成改主计分板**）。
2. **每行 = 固定条目名 + team 前缀（防闪烁）**
   `[项目]` 同上 `:518-555`：条目名恒定（`line_0..line_14`），只改 `team.prefix(Component.text(文本, 颜色))`，分数用 `size - index` 控顺序；行数变少时 `resetScores` 清残留。
   > 26.2 可用 `Score#customName(Component)` 简化（`[JAR]` 已确认方法存在），但本项目**没有**它的实机先例；`MCZJUClash`/`MCZJUAnomaly`/`Maggoteers` 三处跑在 26.2 上的都是 team 前缀法。**建议先用 team 前缀法（有先例、可回退），customName 作为后续可选优化并单测刷新逻辑。**

行内容建议（死斗/团队/爆破通用 3~5 行）：

```
第 1 行：模式 + 回合（"第 3 回合 / 共 9 回合"）
第 2 行：比分（"红 4 : 2 蓝"）
第 3 行：个人（"击杀 12 / 死亡 5 / K/D 2.4"）
第 4 行：金币（"Go 币 3200"）
第 5 行：倒计时（"剩余 1:23"，每 20 tick 刷新一次即可，别每 tick 刷）
```

- 数字（比分/金币）走 `Score#setScore` 会显示成行尾红字 → 用 `numberFormat(NumberFormat.blank())` 隐藏，文本自己写进 prefix。
- **Tab**：`sendPlayerListHeaderAndFooter(回合信息, 金币/队伍)` + `playerListName(Component)`（队伍色 + 名字）；**不要**用 `setPlayerListName(String)`（已废弃，且不支持 MiniMessage）。

---

## 9. 容器 GUI

### 9.1 结论

| 方案 | 结论 | 说明 |
|---|---|---|
| **MGC `Menu` 基类** | ✅ **首选** | `[JAR]` `com.github.mczjuops.mczjugamecore.menu.Menu`（MGC 1.5.0）：`implements InventoryHolder`；`protected abstract void setup()`；`setSlot(int, ItemStack)` / `setSlot(int, ItemStack, SlotAction)`；`handleClick(InventoryClickEvent)` / `handleClose()`；`open()` / `openUnchecked()` / `refresh()` / `clearMenu()`；`SlotAction#execute(PlayerExt, InventoryClickEvent)`。`Maggoteers-release` 里 11 个菜单类继承它（`StatsMenu`/`PickMenu`/`ReviveMenu`/`ShopConfirmMenu`…） |
| `Bukkit.createInventory(holder, size, Component)` | ✅ 可用 | `[JAR]` 三个重载（`InventoryType` / `int size` / `Component` 标题）；`InventoryHolder` 只有 `getInventory()` |
| `InventoryClickEvent` / `InventoryDragEvent` | ✅ 可用 | 见 §9.2 |
| **`MenuType` / `MenuType.Typed`（26.2 提供的新 API）** | ⚠️ 有，但**不是**自定义 GUI 的替代品 | `[JAR]` `org.bukkit.inventory.MenuType`（`GENERIC_9X1..6`、`GENERIC_3X3`、`CRAFTING`、`ANVIL`…）+ `MenuType.Typed#create(HumanEntity, Component)` / `builder()` / `InventoryViewBuilder#title(Component).build(HumanEntity)`；`InventoryView#getMenuType()`、`InventoryType#getMenuType()`。这套是「打开**原版菜单**并拿到类型化 View」，做按钮 GUI 仍用 `createInventory` + `InventoryHolder` |
| 自定义 `Inventory` 实现 | ❌ 不推荐 | Bukkit 层没有「自定义 GUI 内容」抽象（`MenuType` 只描述原版菜单类型），自己实现 `Inventory` 会漏事件/漏槽位 |

### 9.2 「物品当按钮」最佳实践

```java
@EventHandler
public void onClick(InventoryClickEvent e) {
    InventoryHolder holder = e.getInventory().getHolder();      // 先认 holder（防误拦别家菜单）
    if (!(holder instanceof McgoMenu menu)) return;

    int raw = e.getRawSlot();
    if (raw < 0 || raw >= e.getInventory().getSize()) {          // 点到自己背包/外面
        e.setCancelled(true);                                    // 底栏只读 -> 全取消
        return;
    }
    e.setCancelled(true);                                        // 顶部按钮：一律取消，防拿走
    if (e.getClick() == ClickType.DOUBLE_CLICK) return;          // 双击会连带收物品
    if (e.getCursor() != null && !e.getCursor().getType().isAir()) return; // 手上有东西不响应
    menu.handleClick(e);                                         // 交给菜单逻辑（MGC 已封装）
}

@EventHandler
public void onDrag(InventoryDragEvent e) {
    if (!(e.getInventory().getHolder() instanceof McgoMenu)) return;
    for (int raw : e.getRawSlots()) {
        if (raw < e.getInventory().getSize()) { e.setCancelled(true); return; }  // 顶部任何拖拽都取消
    }
}
```

要点：

- **`e.getClickedInventory()` 可能为 `null`**（点界面外）→ 判空。
- `e.getRawSlot()` 是「整个 View 的槽位」，`e.getSlot()` 是「被点 Inventory 内的槽位」——判顶部/底部必须用 `rawSlot` 与 `getInventory().getSize()` 比。
- 取消点击但**不要**无条件 `setCancelled(true)` 拦一切：只拦 `holder instanceof 自己的菜单`（AGENTS.md §6.1）。
- `ClickType`：`LEFT/RIGHT/SHIFT_LEFT/SHIFT_RIGHT/NUMBER_KEY/DOUBLE_CLICK/DROP/SWAP_OFFHAND` 要分别处理；`InventoryAction`（`MOVE_TO_OTHER_INVENTORY`、`COLLECT_TO_CURSOR`…）可做二次防线。
- 关闭：`InventoryCloseEvent#getReason()`（26.2 有 `Reason` 枚举），MGC `handleClose()` 已封装。
- 标题用 `Component`（MiniMessage 解析），别用 `String` 标题（会字面显示 `<gold>`；项目踩过：`[项目]` `MCZJUClash/.../MatchHud.java:471-478` 记录了 `Component.text()` 不解析 MiniMessage 的坑）。

---

## 10. 26.2 相比 1.21 的破坏性变更（与本项目相关）

> 只列**会打到 McGO** 的；按「编译失败 / 运行期异常 / 行为不对」分级。

| # | 变更 | 影响 | 正确写法 | 证据 |
|---|---|---|---|---|
| 1 | **`Attribute` 变成接口**（`public interface Attribute extends OldEnum<Attribute>, Keyed`） | 反射 `Attribute.class.getField(...)` 仍可用；`Attribute.valueOf(String)` **已废弃** | 用 `Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"))` 或直接 `Attribute.MAX_HEALTH` | `[JAR]` + `[项目]` `Maggoteers-release/.../util/GameRegistries.java:65`「Paper 26：Attribute.MAX_HEALTH 等为接口静态字段」 |
| 2 | 属性 key **去掉 `generic.` 前缀**（`max_health`；旧 `generic.max_health` 仍可解析） | 配置里写 `generic.max_health` 可能取不到 | 双写兼容（项目已做：`GameRegistries.java:21`） | `[项目]` |
| 3 | **`PotionEffectType.getByName(String)` 已废弃**；新增 `Registry.EFFECT`（`MOB_EFFECT`、`POTION_EFFECT_TYPE` 为别名） | 旧的按名解析会告警/未来移除 | `Registry.EFFECT.get(NamespacedKey.minecraft("absorption"))` | `[JAR]` `javap -v` 标 `Deprecated since 1.20.3`；`[项目]` `GameRegistries.java:36-42` |
| 4 | **`Registry` 全面化**：`ATTRIBUTE / EFFECT / MOB_EFFECT / ITEM / MATERIAL / ENTITY_TYPE / PARTICLE_TYPE / SOUND_EVENT / MENU / DAMAGE_TYPE / DATA_COMPONENT_TYPE / GAME_EVENT / BIOME / ENCHANTMENT / POTION …` | 以前 `Xxx.valueOf()` 的写法要迁移 | 统一走 `Registry.*.get(NamespacedKey)` | `[JAR]` `org.bukkit.Registry` 字段全表 |
| 5 | **`ItemType` 新物品注册表**（与 `Material` 双轨） | `Material` 仍可用（`Material.SPYGLASS`/`CROSSBOW` 都在） | 物品判断继续用 `Material`；按 key 查用 `Registry.ITEM` | `[JAR]` `org.bukkit.inventory.ItemType`、`io/papermc/paper/registry/keys/ItemTypeKeys` |
| 6 | **`DamageSource`/`DamageType` 成为主伤害元数据**；`EntityDamageEvent` 的**构造器**全部废弃 | 只影响「自己 new 事件」；**监听/改伤害不受影响** | 读 `getDamageSource()`；`DamageSource.builder(DamageType)` 造 | `[JAR]` `javap -v` 只标了构造器 |
| 7 | **Adventure 5.2.0 + String 版 API 大规模废弃**（`setPlayerListHeader/Footer`、`sendTitle(String,String)`、`setDisplayName(String)`、`sendActionBar(String)`、`Player#getLocale()`…） | 老教程代码大量编译告警 | 一律用 `Component`/`Audience`：`playerListName(Component)`、`sendPlayerListHeaderAndFooter(Component,Component)`、`showTitle(Title)`、`displayName(Component)` | `[JAR]` Player 的 `Deprecated` 成员（70+ 条） |
| 8 | **数据组件 API**（`ItemStack#getData/setData/hasData/unsetData/resetData`、`DataComponentTypes` 104 个常量） | 自定义物品若用 NBT 式写法需知（`ItemMeta#getPersistentDataContainer` 仍可用） | 需要「原版字段」时用 DataComponent；**自定义标记继续用 PDC** | `[JAR]` `ItemStack` 签名 + `DataComponentTypes` |
| 9 | **`MAX_ABSORPTION` 钳制**（26.2 行为变化） | `setAbsorptionAmount` 被夹成 0 | 先 `Attribute.MAX_ABSORPTION.setBaseValue(n)` | `[项目]` `MCZJUAnomaly/.../PlayerStateService.java:152`（D-004） |
| 10 | **26.2 里存在、1.21 教程中没有的属性**：`CAMERA_DISTANCE / WAYPOINT_TRANSMIT_RANGE / WAYPOINT_RECEIVE_RANGE / AIR_DRAG_MODIFIER / FRICTION_MODIFIER / BOUNCINESS / BELOW_NAME_DISTANCE / NAME_TAG_DISTANCE` | 无需主动适配，但别把属性列表写死成 1.21 的 30 个 | 按需读取 | `[JAR]` Attribute 全表 |
| 11 | **新事件**：`PlayerArmSwingEvent`、`PlayerStopUsingItemEvent`、`PrePlayerAttackEntityEvent`、`PlayerInputEvent`（`org.bukkit.event.player`，带 `Input` 快照）、`PlayerCustomClickEvent` | 枪战输入处理**必须**用这些，老教程的 `PlayerInteractEvent` 一条路不够 | 见 §2.2 | `[JAR]` |
| 12 | **`MenuType` / `MenuType.Typed` / `InventoryViewBuilder`** 提供 | 可选，不影响老 GUI | 见 §9.1 | `[JAR]` |
| 13 | `World#getEntitiesByClass(Class...)`、`spawnFallingBlock`、`getPVP/setPVP`、`getAllowAnimals` 等一批成员标废弃 | 编译告警；`getPVP/setPVP` 仍可用但官方建议自定义伤害 | 少用世界级开关（AGENTS.md §6.1 也禁止改世界规则） | `[JAR]` World 60 个废弃成员 |
| 14 | `Objective#getDisplayName()/setDisplayName(String)/getCriteria()` 废弃；`Score#customName`、`numberFormat` 提供 | 侧边栏代码要改 | 用 `displayName(Component)` | `[JAR]` |

**没有变的（可以放心用）**：`Bukkit.getScoreboardManager()`、`Particle` 仍是 enum、`World#spawnParticle` / `World#playSound` / `World#spawnArrow` 签名不变、`EntityDamageEvent#getDamage(DamageModifier)`、`ItemStack#getItemMeta/editMeta`、`PersistentDataContainer`、`Player#setScoreboard`、`Player#openInventory(Inventory)`。

---

## 11. 能力决策表（McGO 用）

| 能力 | 推荐方案 | 关键 API（26.2 实测） | 风险等级 | 备选 / 备注 |
|---|---|---|---|---|
| **狙击开镜** | **服务端 `scoped` 状态（右键点按 toggle）**；望远镜只作独立侦察道具 | `PlayerInteractEvent(RIGHT_CLICK_AIR)` + `PlayerArmSwingEvent` + `PlayerStopUsingItemEvent`；`setWalkSpeed`（记原值）；`sendActionBar` | **中**：无真 FOV，玩家可能觉得「不像开镜」；需资源包做镜框 UI | 真 FOV 只能用原生望远镜按住，但按住时连左键包都不发（同族项目日志实证，`04-anomaly-gun-system.md:590`）→ 开火必须换 Shift/Q 键；`setFov`/FOV 属性/组件在 26.2 **不存在** |
| **后坐力** | 服务端权威 `recoilOffset` 影响弹道 + **相对旋转包**做视觉 | `Player#teleport(loc, cause, TeleportFlag.Relative.YAW, TeleportFlag.Relative.PITCH)`；`Player#sendHurtAnimation(float)`（受击）；`World#playSound` | **中高**：旋转包会触发 `PlayerTeleportEvent`（可能被别家插件取消）；绝对旋转会和鼠标打架（社区已踩） | 纯 `setRotation` ❌ 对本人不可见；`setVelocity` ❌ 会真移动；`NAUSEA` 太恶心；`EntityEffect.SHAKE` 只抖模型 |
| **爆头** | 服务端射线 + 包围盒命中点；真实箭只做视觉/音效（原版伤害压 0.1） | `BoundingBox#rayTrace(Vector,Vector,double)` -> `RayTraceResult#getHitPosition()`；`Entity#getEyeLocation()/getHeight()` | **低**：纯服务端计算，可单测 | `ProjectileHitEvent` 没有 `getHitLocation()`，只能自己反算；穿透箭要逐实体判定 |
| **聊天隔离** | `AsyncChatEvent` + `viewers().retainAll(同局同队)`；默认 renderer 保留原版格式；必要时 cancel + 自己发 | `AsyncChatEvent#viewers()/renderer()/message()/originalMessage()/setCancelled()`；`ChatRenderer.defaultRenderer()` | **中**：事件异步，归属判断必须线程安全；必须放行 `/` 命令与 MGC 大厅聊天 | 5 个现有插件里 **0 处**用过 `AsyncChatEvent` -> **无先例可抄，需新写并测** |
| **侧边栏** | 每局独立 `Scoreboard` + `Objective(SIDEBAR)` + 固定条目名 + `Team#prefix` 驱动文本；`numberFormat(blank())` 隐藏数字 | `Bukkit.getScoreboardManager().getNewScoreboard()`、`registerNewObjective(String,Criteria,Component,RenderType)`、`setDisplaySlot`、`registerNewTeam/addEntry/prefix(Component)`、`Score#setScore/resetScore` | **低**：`MCZJUClash`/`MCZJUAnomaly`/`Maggoteers` 三处都已跑到 26.2 | ❌ 没有新 `Sidebar` API；`Score#customName` 可简化但未实测；Tab 用 `sendPlayerListHeaderAndFooter` + `playerListName(Component)` |
| **容器 UI** | **MGC `Menu` 基类**（`setSlot + SlotAction`）；底层 `Bukkit.createInventory` + `InventoryHolder` + `InventoryClickEvent` | `Menu#setSlot(int,ItemStack,SlotAction)`、`handleClick(InventoryClickEvent)`、`handleClose()`；`Bukkit.createInventory(holder,size,Component)`；`InventoryClickEvent#getRawSlot()/getClick()/getCursor()/getClickedInventory()`；`InventoryDragEvent#getRawSlots()` | **低**：MGC 已封装且多插件在用 | `MenuType`/`InventoryViewBuilder`（26.2 提供）只用于原版菜单，不适合自定义按钮；**不要**自己实现 `Inventory` |

---

## 12. 未验证清单（落地前必须实机打勾）

> 按 AGENTS.md §7：不许声称「已验证」。下面这些本次只做到「jar + 项目 + 社区」三层证据，**没有真机**。

| # | 待验证 | 验证方法 | 影响 |
|---|---|---|---|
| 1 | 按住望远镜时左键是否**真的**连 `PlayerArmSwingEvent` 都不发（同族日志说不发，但 `MCZJUAnomaly` 注释说会到，两者冲突） | 30 秒小插件：开镜按左键，日志打两个事件 | 决定「真开镜 + 左键开火」是否 100% 死路；也决定 ArmSwing 能否当兜底 |
| 2 | `PlayerStopUsingItemEvent` 在「切枪/死亡/传送/掉线」时是否都触发 | 每种情况各测一次，看是否卡在 SCOPED | 决定是否需要 tick 轮询兜底（建议无论如何都加） |
| 3 | `teleport(...Relative.YAW/PITCH)` 的后坐力观感，以及是否被 MGC/其他插件取消 `PlayerTeleportEvent` | 连发 10 发看镜头是否顺滑、有无回弹 | 后坐力方案成立与否 |
| 4 | `World#playSound` 的 16×volume 半径在 26.2 是否仍成立 | `/playsound` 或小插件，在 16/32/48 格外听 | 枪声传播范围（是否全图可闻） |
| 5 | `Player#sendHurtAnimation` 具体观感（红闪是否过强） | 单发/连发各测 | 受击反馈是否可用 |
| 6 | `SPYGLASS` 的 `getMaxItemUseDuration()` 实际值（原版常量，不要硬编码） | 打印 `new ItemStack(Material.SPYGLASS).getMaxItemUseDuration()` | 开镜最长持续时间/自动收镜 |
| 7 | `Score#customName` 在 26.2 客户端是否闪烁 | 与 team 前缀法对比 | 侧边栏实现选型 |
| 8 | `MAX_ABSORPTION` 钳制在「纯 ABSORPTION 药水」下是否也生效 | 不给属性直接喝吸收药水看血量 | 若 McGO 不用吸收可跳过 |
| 9 | 121 -> 135 的 API 差异 | `javap` 对比两个 jar 的 `Player/Entity/World` | 升级 build 时是否要改代码 |
| 10 | `SLOWNESS` 不同等级是否真的会改变 FOV（同族项目 1.148「缓慢 20 级 FOV 明显变小」仍是 ⚪） | 开镜前后各截一张固定参照物的图，比较视场夹角 | 决定「减速开镜」是否值得保留 |

---

## 附录 A：本次核查用到的命令（可复现）

```powershell
$jar = 'C:\Users\Chalcanthite\.m2\repository\io\papermc\paper\paper-api\26.2.build.121-stable\paper-api-26.2.build.121-stable.jar'
$javap = 'E:\Intellij_Idea\plugins\tools\jdk25\jdk-25.0.5+8\bin\javap.exe'
Add-Type -AssemblyName System.IO.Compression.FileSystem
# 建议解到 %TEMP% 或 .work\（后者记得删，勿提交）
[System.IO.Compression.ZipFile]::ExtractToDirectory($jar, "$env:TEMP\paper-api-121")

# 关键类签名
& $javap -p -cp "$env:TEMP\paper-api-121" org.bukkit.entity.Player
& $javap -p -cp "$env:TEMP\paper-api-121" org.bukkit.entity.LivingEntity
& $javap -p -cp "$env:TEMP\paper-api-121" org.bukkit.World
& $javap -p -cp "$env:TEMP\paper-api-121" org.bukkit.attribute.Attribute
& $javap -p -cp "$env:TEMP\paper-api-121" io.papermc.paper.datacomponent.DataComponentTypes

# 废弃项
& $javap -v -p -cp "$env:TEMP\paper-api-121" org.bukkit.event.entity.EntityDamageEvent | Select-String 'Deprecated'
& $javap -constants -p -cp "$env:TEMP\paper-api-121" org.bukkit.potion.PotionEffect | Select-String 'INFINITE_DURATION'

# 全 jar 关键词扫描（FOV/相机/抖动；用 -Encoding 指定，避免 PS 5.1 用 ANSI 读 UTF-8）
Get-ChildItem "$env:TEMP\paper-api-121" -Recurse -Filter *.class | ForEach-Object {
  $b = [System.IO.File]::ReadAllBytes($_.FullName)
  $s = [System.Text.Encoding]::GetEncoding(28591).GetString($b)
  if ($s -match '(?i)fov|fieldofview|scoping|zoom|shake') { $_.Name }
}
```

## 附录 B：`DataComponentTypes` 26.2 全表（104 个，供查「有没有镜/瞄准组件」）

`ATTACK_RANGE, ATTRIBUTE_MODIFIERS, AXOLOTL_VARIANT, BANNER_PATTERNS, BASE_COLOR, BLOCK_DATA, BLOCKS_ATTACKS, BREAK_SOUND, BUNDLE_CONTENTS, CAN_BREAK, CAN_PLACE_ON, CAT_COLLAR, CAT_SOUND_VARIANT, CAT_VARIANT, CHARGED_PROJECTILES, CHICKEN_SOUND_VARIANT, CHICKEN_VARIANT, CONSUMABLE, CONTAINER, CONTAINER_LOOT, COW_SOUND_VARIANT, COW_VARIANT, CUSTOM_MODEL_DATA, CUSTOM_NAME, DAMAGE, DAMAGE_RESISTANT, DAMAGE_TYPE, DEATH_PROTECTION, DYE, DYED_COLOR, ENCHANTABLE, ENCHANTMENT_GLINT_OVERRIDE, ENCHANTMENTS, EQUIPPABLE, FIREWORK_EXPLOSION, FIREWORKS, FOOD, FOX_VARIANT, FROG_VARIANT, GLIDER, HORSE_VARIANT, INSTRUMENT, INTANGIBLE_PROJECTILE, ITEM_MODEL, ITEM_NAME, JUKEBOX_PLAYABLE, KINETIC_WEAPON, LLAMA_VARIANT, LODESTONE_TRACKER, LORE, MAP_COLOR, MAP_DECORATIONS, MAP_ID, MAP_POST_PROCESSING, MAX_DAMAGE, MAX_STACK_SIZE, MINIMUM_ATTACK_CHARGE, MOOSHROOM_VARIANT, NOTE_BLOCK_SOUND, OMINOUS_BOTTLE_AMPLIFIER, PAINTING_VARIANT, PARROT_VARIANT, PIERCING_WEAPON, PIG_SOUND_VARIANT, PIG_VARIANT, POT_DECORATIONS, POTION_CONTENTS, POTION_DURATION_SCALE, PROFILE, PROVIDES_BANNER_PATTERNS, PROVIDES_TRIM_MATERIAL, RABBIT_VARIANT, RARITY, RECIPES, REPAIR_COST, REPAIRABLE, SALMON_SIZE, SHEEP_COLOR, SHULKER_COLOR, STORED_ENCHANTMENTS, SULFUR_CUBE_CONTENT, SUSPICIOUS_STEW_EFFECTS, SWING_ANIMATION, TOOL, TOOLTIP_DISPLAY, TOOLTIP_STYLE, TRIM, TROPICAL_FISH_BASE_COLOR, TROPICAL_FISH_PATTERN, TROPICAL_FISH_PATTERN_COLOR, UNBREAKABLE, USE_COOLDOWN, USE_EFFECTS, USE_REMAINDER, VILLAGER_VARIANT, WEAPON, WOLF_COLLAR, WOLF_SOUND_VARIANT, WOLF_VARIANT, WRITABLE_BOOK_CONTENT, WRITTEN_BOOK_CONTENT, ZOMBIE_NAUTILUS_VARIANT`

> 与「枪」相关、**值得用**的几个：`MINIMUM_ATTACK_CHARGE`（设 0 可去 1.9 攻击冷却，弩/剑挥砍即时满蓄力）、`ATTACK_RANGE`、`WEAPON`、`KINETIC_WEAPON`/`PIERCING_WEAPON`、`USE_COOLDOWN`、`SWING_ANIMATION`、`ITEM_MODEL`/`CUSTOM_MODEL_DATA`（资源包换枪模型）、`CHARGED_PROJECTILES`（弩的预装填，配合 `CrossbowMeta#setChargedProjectiles`）。**没有** fov/scope/zoom 组件。

## 附录 C：项目内可直接参考的 26.2 真实代码位置

| 主题 | 文件:行 |
|---|---|
| 箭矢发射（唯一入口，含「不要 spawn+setVelocity」的原因） | `MCZJUAnomaly/src/main/java/io/mczju/anomalycontainment/battle/ArrowShots.java:15-80` |
| 爆头（包围盒射线拿命中高度） | `MCZJUAnomaly/.../battle/skill/gun/GunKit.java:421-427` |
| 左键兜底 + 松手事件 + 开镜时第二键开火 | `MCZJUAnomaly/.../listener/GuardianInputListener.java:105-141` |
| 「服务端没有 FOV API」的原话 | `MCZJUAnomaly/.../battle/skill/SnakeOilKit.java:290` |
| 侧边栏（独立 Scoreboard + team 前缀防闪烁） | `MCZJUClash/src/main/java/io/mczju/infernalclash/ui/MatchHud.java:489-555` |
| Attribute/Registry 兼容解析 | `Maggoteers-release/.../util/GameRegistries.java:16-92` |
| MAX_ABSORPTION 钳制（26.2 坑） | `MCZJUAnomaly/.../battle/PlayerStateService.java:152-160` |
| dust / dustTransition 封装 | `MCZJUMagicItems/.../particle/spawn/ParticleStyle.java:86-106` |
| `count=0` 精确粒子 | `PocketMine/.../production/OverlayDraw.java:12,31-38` |
| MGC Menu 用法 | `Maggoteers-release/.../menu/StatsMenu.java:1-60`（`extends Menu` + `setSlot`） |

> **姊妹调研（同仓库，避免重复造轮子）**：`docs/research/02-crossbow-and-ic.md` 是工匠弩 / IC 物品 API 的逆向（发射姿势、弹匣、装填、`EntityShootBowEvent` 替换弹射物）；`docs/research/04-anomaly-gun-system.md` 是 ACP 枪械系统逆向（连射节奏、开镜踩坑、爆头区域、投掷物角度），本文章节与它们冲突时，**API 签名以本文（jar）为准，实机行为以其日志证据为准**。
