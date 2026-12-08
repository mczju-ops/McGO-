# 05 · 开镜（Scope/FOV）、后坐力（Recoil）与 CS2 爆破规则基线

> 外部调研稿（网络优先），非定稿。定稿请回写 `docs/design/04-武器与射击系统.md`、`docs/design/02-模式与回合规则.md`。
>
> - 调研时间：**2026-12-08**
> - 目标运行时：**Paper 26.2**（项目 `pom.xml` 用 `26.2.build.121-stable`；本文引用的 Javadoc 为 `26.2.build.135-stable`）
> - Java 25；**禁止客户端模组**（`AGENTS.md` §1.2），所以"必须装客户端模组才能做到"的能力一律标红
> - 结论只在这台服务器上成立的最小集合；凡是 1.8~1.20 时代的答案都单独提示"在 26.2 上需复核"

## 证据等级（全文统一）

| 标记 | 含义 |
|---|---|
| ✅ 已验证 | 我直接读到**官方 Javadoc / 官方仓库源码 / 原版机制 Wiki / 官方游戏配置文件引用**，并注明版本 |
| ⚠️ 社区说法 | 论坛/第三方 wiki/第三方文档，多人一致但无官方背书；按"经验"对待 |
| ❓ 待实测 | 26.2 上没有实测过，落地前必须写一个 20 行测试插件验证 |

---

## 0. 结论先行（TL;DR）

| 问题 | 结论 | 一句话理由 |
|---|---|---|
| **开镜** | **推荐 A：望远镜（`SPYGLASS`）真开镜 + "松开右键开火"**；**备选 B：弩 + 潜行开镜 + 协议层改 FOV**；**C：只做视觉、不变焦** | A 零协议成本、观感最好，但"左键开火"在客户端层面**拿不到包**；B 能保住弩的右键开火和可调倍率，代价是引入 PacketEvents/NMS |
| **后坐力** | **推荐 ①：`Player#setRotation(Angle.relative(..), Angle.relative(..))` 逐 tick 平滑抬头**（26.2 原生 API，**不需要协议库**）；**备选 ②：`Player#sendHurtAnimation` 做受击/开火"镜头一歪"** | ① 是 WeaponMechanics 生产级做法的纯 API 等价物；② 便宜但会**红闪**、只能左右歪、不能抬枪口 |
| **C4 数值** | 回合 **2300t（1:55）**、购买 **400t（20s）**、冻结 300t（15s）、C4 **800t（40s）**、下包 **64t（3.2s）**、拆包 **200t / 100t（带包）**、包点提示用 title+sound、半场 12 回合 | 全部对齐 CS2 竞技 cfg，tick 按 20t/s 换算 |

**必须先接受的一条硬事实**：Paper 26.2 **没有任何 FOV API**（`index-all.html` 全文搜 `fov`/`FOV`/`fieldOfView` = **0 命中**，✅ 已验证，[Paper 26.2 Javadoc index](https://jd.papermc.io/paper/26.2/index-all.html)）。服务端想改视野只有三条路：原版望远镜、`Player Abilities` 包里的 `fovModifier` 字段、或改移动速度属性顺带改视野。**真正"任意倍率、开镜即缩放、无需发包"只有客户端模组能做到**（26.2 已有客户端模组，见 [Scope (Zoom) 3.0.0+26.2](https://modrinth.com/mod/scope/version/Xavp9aWZ)）。

---

## 1. 先钉死 26.2 的 API 事实（后面所有结论都建立在这上面）

| # | 事实 | 等级 | 来源 |
|---|---|---|---|
| 1.1 | Paper 26.2 发布 2026-06-12，需 Java 25 | ✅ | [papermc.io/news/26-2](https://papermc.io/news/26-2/) |
| 1.2 | 26.2 **没有** FOV/相机/FOV 修改 API；`camera` 相关只有 `Attribute.CAMERA_DISTANCE`（第三人称距离）、`EquippableComponent#cameraOverlay`（南瓜 blur 类贴图覆盖）、`Player#setSpectatorTarget` | ✅ | [index-all](https://jd.papermc.io/paper/26.2/index-all.html) |
| 1.3 | `Player#setRotation(float,float)`（绝对）与 **`Player#setRotation(Angle, Angle)`（可相对）** 存在；Javadoc 原文：*"When using relative angles, client will add corresponding value to its yaw/pitch client side, avoiding jitter while the player is actively moving their view"* | ✅ | [Player 26.2 Javadoc](https://jd.papermc.io/paper/26.2/org/bukkit/entity/Player.html)、[Angle API](https://jd.papermc.io/paper/26.2/io/papermc/paper/math/Angle.html) |
| 1.4 | `Player#sendHurtAnimation(float yaw)`（自己）/ `LivingEntity#playHurtAnimation(float yaw)` / `Entity#broadcastHurtAnimation(Collection)` 存在；`EntityEffect.HURT` 已标记 *deprecated for removal*，"use `LivingEntity.playHurtAnimation(float)`" | ✅ | [Player Javadoc](https://jd.papermc.io/paper/26.2/org/bukkit/entity/Player.html)、[LivingEntity Javadoc](https://jd.papermc.io/paper/26.2/org/bukkit/entity/LivingEntity.html)、[index-all](https://jd.papermc.io/paper/26.2/index-all.html) |
| 1.5 | 26.2 **没有** `Player#isScoping()` / `LivingEntity#isScoping()`（搜 `isScoping` = 0 命中）。开镜只能靠 `hasActiveItem()` + `getActiveItem()` 判断 | ✅ | [index-all](https://jd.papermc.io/paper/26.2/index-all.html) |
| 1.6 | 活跃物品 API 齐全：`hasActiveItem()` / `getActiveItem()` / `getActiveItemUsedTime()` / `getActiveItemRemainingTime()` / `getActiveItemHand()` / `clearActiveItem()` | ✅ | [LivingEntity Javadoc](https://jd.papermc.io/paper/26.2/org/bukkit/entity/LivingEntity.html) |
| 1.7 | `PlayerStopUsingItemEvent`（松手）、`PlayerSwapHandItemsEvent`（F 键）、`PlayerArmSwingEvent` 存在 | ✅ | [index-all](https://jd.papermc.io/paper/26.2/index-all.html) |
| 1.8 | `Player Abilities` 包最后一个 float **在协议层就叫 `fovModifier`**（默认 0.1） | ✅ | [PacketEvents WrapperPlayServerPlayerAbilities](https://github.com/retrooper/packetevents/blob/master/api/src/main/java/com/github/retrooper/packetevents/wrapper/play/server/WrapperPlayServerPlayerAbilities.java) |
| 1.9 | **反例**：`Attribute.SCALE` 改的是身体尺寸（碰撞箱/视高），**不是视野** | ⚠️→✅ | 原版属性语义，见 [Attribute](https://minecraft.wiki/w/Attribute)；26.2 API 里 scale 属于 `Attribute`，与 FOV 无关联（1.2） |

> ⚠️ 注意：1.3 的"相对角度"说明在 **26.2 的 Javadoc** 上已经存在（我直接在 26.2 的 `Player.html` 里读到了这段文字，不是只在 26.3/main 分支），可以放心用。

---

## 2. 问题一：狙击枪开镜（Scope / 拉近 FOV）

### 2.1 路线 1：原版望远镜（`Material.SPYGLASS` + 自定义模型）

#### 2.1.1 原版行为基线（✅ 已验证，Wiki 截至 26.3 仍如此）

| 属性 | 值 | 来源 |
|---|---|---|
| 变焦倍率 | **固定 1/10**（FOV 70° → 7°），**不受药水/状态影响** | [Spyglass](https://minecraft.wiki/w/Spyglass) |
| 使用中移动 | **自动减速**（原版自带，无需插件） | 同上 |
| 最长连续使用 | **1200 ticks（60s）后自动收镜** | 同上 |
| 镜片遮罩 | `assets/minecraft/textures/misc/spyglass_scope.png`，按 F1 隐藏 GUI 时**遮罩也消失**（MC-203575，WAI） | 同上 |
| 遮罩唯一性 | 全服**只有一张** `spyglass_scope.png`，改了就改了**所有**望远镜；**不支持动态贴图**（MC-260287） | [gaming.stackexchange 408984](https://gaming.stackexchange.com/questions/408984/how-do-i-change-the-spy-glass-scope-using-custom-model-data)、[MC-260287](https://bugs-legacy.mojang.com/browse/MC-260287) |
| 移动减速倍率 | 原版未公开具体系数，**需实测** | ❓ |

#### 2.1.2 关键问题：开镜时左键还能不能开火？——**不能，而且服务端收不到任何包**

这是本次调研最重要的一条，必须写进设计文档：

- ⚠️ 2026-02-17 的 Spigot 帖（**1.21.11**）原文：*"The client doesn't really send swing packets while it's in the 'using' state (right-click). It's a client-side limitation."*；另一位回复：*"the MC client stops sending animation packets when you're using the spyglass"*；提问者自己确认 *"The client does not send any packets if you press the left button when using spyglass."* → [LeftClick + Using Spyglass](https://www.spigotmc.org/threads/leftclick-using-spyglass.717561/)
- ⚠️ 2024-04 的 Spigot 帖（**1.20**）同样现象：*"When i press left while scoping it doesnt do anything"* → [how to check for left click spyglass](https://www.spigotmc.org/threads/how-to-check-for-left-click-spyglass.643166/)
- ⚠️ 同期唯一被提到的"绕过"是 ProtocolLib 监听 `ARM_ANIMATION`，但同一帖明说 *"even then it might be flaky"*，且**多条回复都建议不要用望远镜**：*"the usual workaround is 'fake a scope' (custom weapon item + zoom on sneak/right-click) instead of using the vanilla spyglass"*
- 侧面证据：Fabric 客户端模组 **Crossbow Scoping** 为了实现"装镜的弩 = 右键开镜、左键开火"，必须在**客户端**把 use 动作转交给 scope（[ekulxam/crossbow_scoping](https://github.com/ekulxam/crossbow_scoping)）——如果服务端能收到左键，就不需要做客户端模组。

**结论**：`PlayerInteractEvent` 的 `LEFT_CLICK_AIR/LEFT_CLICK_BLOCK` 在 `isUsingItem()` 为真时**根本不会触发**（客户端不发 `ServerboundSwingPacket`/`InteractPacket`），`ProtocolLib` 也**不可靠**。所以"右键开镜 + 左键开火"在纯服务端**不成立**。

#### 2.1.3 可行的开火方案（按推荐度排序）

| 方案 | 触发 | 优点 | 缺点 |
|---|---|---|---|
| **A1 松开右键开火**（推荐） | `PlayerStopUsingItemEvent` | 不占新键；开镜时长自由（可以架点），松手瞬间开火；快速点按=盲狙 | 松开才开火，手感与 CS 不同；1200t 自动收镜会**自动走火**，必须加 `usedTime >= 1190` 守卫 |
| A2 F 键开火 | `PlayerSwapHandItemsEvent`（取消事件+开火） | 一定能收到包；开镜中也能开火 | 与项目草案"F 换弹"**冲突**，需改键 |
| A3 潜行开火 | `PlayerToggleSneakEvent` | 一定能收到包 | 与"潜行开镜/潜行减速"语义打架 |
| A4 左键开火 | ❌ | —— | **服务端收不到包**，直接排除 |

#### 2.1.4 代码骨架（26.2，纯 Bukkit API，无 NMS）

```java
// 开镜状态：不需要自己记，原版就是"正在使用 SPYGLASS"
public boolean isScoping(Player p) {
    return p.hasActiveItem() && p.getActiveItem().getType() == Material.SPYGLASS;
}

// 开镜时长：getActiveItemUsedTime() 从 0 涨到 1200（原版上限）
int used   = p.getActiveItemUsedTime();
int remain = p.getActiveItemRemainingTime();   // 1200 - used

// 松镜 = 松手；注意 1200t 自动收镜也会触发，必须区分
@EventHandler
public void onStopUsing(PlayerStopUsingItemEvent e) {
    Player p = e.getPlayer();
    if (e.getItem().getType() != Material.SPYGLASS) return;
    if (p.getActiveItemUsedTime() >= 1190) return; // 自动收镜，别走火
    // 这里才是"松开右键 = 开火"
}

// 开镜期间减速：原版望远镜自带；若要更慢，用 Attribute.MOVEMENT_SPEED 临时负 modifier。
// 注意：它会顺带轻微压 FOV，但望远镜使用中 FOV 恒为 1/10（原版 Wiki），所以只影响"未开镜时"的手感。
// 不要用 Slowness：它同时压移速和 FOV，撤消时容易和"假开镜"方案叠加出错（见 2.3）。
```

> ✅ `PlayerStopUsingItemEvent` 在 26.2 存在（[index-all](https://jd.papermc.io/paper/26.2/index-all.html)）。
> ❓ `PlayerStopUsingItemEvent#getItem()` 的确切方法名/签名请在 IDE 里补全确认（包 `io.papermc.paper.event.player`）。

#### 2.1.5 战术/观感副作用（写进策划案，别让玩家自己发现）

1. **10x 太近**：FOV 7°，比 CS2 狙击镜（约 2~4x 感觉）激进得多；近战/中距离会难受。
2. **镜片只有一张**：4 把狙击枪（BridgeKeeper / Illusioner-700 / Fortune / A-Wither）会共用同一张镜片贴图，不能按枪区分。若要区分只能换 `Material`（例如用别的物品模拟），或者上资源包 HUD（见 2.3）。
3. **F1 玩家看不见镜框**（MC-203575 WAI）——竞技公平性上要接受。
4. **1200t 自动收镜**：架点超过 60s 会被强制打断，且如果 A1 直接开火会误触发。
5. **狙击枪将失去弩的整条管线**：`SPYGLASS` 不会发射箭，命中/弹道/衰减/换弹全部要自己走一套 hitscan（这对已有 `ProjectileLedger` 的项目是**新增一条代码路径**，不是零成本）。

---

### 2.2 路线 2：服务端改 FOV（协议层）

#### 2.2.1 有没有现成 API？——没有

- ✅ 26.2 `index-all.html` 搜 `fov` / `FOV` / `fieldOfView` = **0 命中**（[index-all](https://jd.papermc.io/paper/26.2/index-all.html)）。
- ✅ 协议层 `Game Event` 包里**没有 FOV 事件**（只有 gamemode/rain/thunder/pufferfish/guardian 等），[wiki 协议页 Game Event](https://minecraft.wiki/w/Java_Edition_protocol/Packets)。
- ✅ 所以只能在 `Player Abilities` 包上动手脚（1.8）或改 `MOVEMENT_SPEED` 属性。

#### 2.2.2 社区成熟做法（这是"现成方案"的核心）

**WeaponMechanics（WMC）用生产代码证明了这条路可行。** 我直接读了它 master 分支源码：

- `ScopeHandler.updateZoom()` 每次变焦都发 `WrapperPlayServerPlayerAbilities`；
- `OutAbilitiesListener`（PacketEvents 出站监听）在玩家开镜时**拦截所有** `PLAYER_ABILITIES` 包，调用 `wrapper.setFOVModifier(getScope(zoomAmount))` 改写 FOV 字段 —— 这一步很关键：**别的插件/原版每次同步 abilities 都会把 FOV 冲掉，必须持续拦截改写**；
- 倍率换算函数：
  ```java
  // level: 1~10（10 = 最大 10x）
  public static float getScope(double level) {
      return (float) (1.0 / (20.0 / level - 10.0)); // 10x 对应 -0.125
  }
  ```
- 源码位置：[ScopeHandler.java](https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/weapon/scope/ScopeHandler.java)、[OutAbilitiesListener.java](https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/packetlisteners/OutAbilitiesListener.java)、[Issue #103 公式讨论](https://github.com/WeaponMechanics/WeaponMechanics/issues/103)

⚠️ 同期社区结论汇总（2022，1.19；2023+ 仍被引用）：
> "3 种改 FOV 的方式：① `player.setWalkSpeed()` ② **改出站 abilities 包，可以放大到 10x 且不改移速、移动不 glitch** ③ 改属性（Speed 效果，速度 2 以上 FOV 不再变）"
> —— [FOV Change Insanity](https://www.spigotmc.org/threads/fov-change-insanity.621232/)；同帖与 [568974](https://www.spigotmc.org/threads/how-to-change-the-player%E2%80%99s-fov-w-out-changing-speed.568974/) 里 WMC 作者 CJCrafter1 明确说 "For WeaponMechanics, we used the PacketPlayOutAbilities"

#### 2.2.3 可行性与成本

| 项 | 评估 |
|---|---|
| 26.2 可行性 | ⚠️ 高（WMC 已有 `v26_1_R1` 平台适配，说明 26.1/26.2 上这套 still works，[平台目录](https://github.com/WeaponMechanics/WeaponMechanics/tree/master/weaponmechanics-platforms/paper)）；但**我没有在 26.2 实机验证**，❓ |
| 实现成本 | 中。要么加 **PacketEvents**（推荐，WMC 同款、跨版本稳），要么写 NMS（要 `paperweight-userdev` 或反射，26.x 重映射一变就崩） |
| 观感 | 好：倍率可调（1.5x ~ 10x），没有镜片遮罩（要自己上资源包 HUD） |
| 风险 1 | 客户端视频设置里 **"FOV 效果" 关掉 = 完全失效**（原版动态 FOV 可关）——这是硬伤，玩家可自行"反开镜" |
| 风险 2 | `fovModifier` 的**数值↔倍率映射必须实机标定**（WMC 的公式反推不出干净的线性关系，且 10x=-0.125 只说明量级） |
| 风险 3 | 协议字段变动、PacketEvents 版本要跟 26.2 对齐；被其他插件发 abilities 包冲掉必须做拦截 |

> **最小验证脚本（❓→✅ 的第一步）**：用 PacketEvents 发一次 `WrapperPlayServerPlayerAbilities(...).setFOVModifier(-0.125f)`，在 26.2 客户端看是否 10x；再测 `-0.02 / -0.05 / -0.1` 标定 2x/3x/5x。测完把映射表写回 `docs/design/04`。

---

### 2.3 路线 3：缩放替代方案盘点（哪些是"看着像、其实不是"）

| 方案 | 真的会拉近视野吗 | 结论 | 来源 |
|---|---|---|---|
| `Attribute.SCALE` | ❌ 改身体大小/视高/碰撞箱 | **别用**，会把玩家变成矮人/巨人，不是开镜 | 原版属性语义；26.2 无 FOV 关联（1.2） |
| `PotionEffectType.SLOWNESS` | ✅ 会（动态 FOV），**但同时减移速**，且倍率很小（远达不到 2x，具体幅度需实测） | **QualityArmory 就是这么做的**：`setZoomLevel` 文档原文 *"Applies a Slowness effect to simulate scope zoom … 1 = Slowness I, 2 = Slowness II"*（⚠️ 第三方文档，[Gun Configuration](https://wiki.lorenzo0111.me/qualityarmory/items/gun.md)、[1.1.84 更新日志](https://dev.curseforge.com/projects/qualityarmory/files/2555180)） | 可用但很弱；**和 2.2 的 abilities 方案叠加会二次放大**，不要混用 |
| `Attribute.MOVEMENT_SPEED` 临时减 | ✅（动态 FOV 由移速驱动） | 等价于 Slowness，**没有意义**（改视野必然改速度） | [FOV Change Insanity](https://www.spigotmc.org/threads/fov-change-insanity.621232/) |
| `Player#setSpectatorTarget` / 旁观者相机 | ❌ 只换"看谁"，不缩放；还要切 GameMode | **别用**（会破坏对局状态） | 26.2 API（1.2） |
| 资源包改 FOV | ❌ 资源包没有改 FOV 的能力；**能做的是全屏遮罩** | 遮罩可行（见下） | [Spyglass](https://minecraft.wiki/w/Spyglass) 只列了贴图；FOV 由客户端算 |
| `WorldBorder` | ❌ 完全无关 | 别用 | —— |
| **客户端模组** | ✅ 唯一能"任意倍率、无发包、无副作用"的路 | **项目明令禁止**；仅作对照：[Scope 3.0.0+26.2](https://modrinth.com/mod/scope/version/Xavp9aWZ) | —— |

**遮罩（全屏镜片）可行的两种服务端做法**：
1. **字体图 HUD**：ItemsAdder 的 `HUD type: FRAMES` 就是"用 `font_images` 在全屏画一张图"（✅ 官方文档，[Frames HUD](https://wiki.itemsadder.com/adding-content/font-images/huds/creating-huds/frames-hud)）。同理可手写资源包 + `Title`/`ActionBar` 塞自定义字形。
2. **`EquippableComponent#cameraOverlay`**：26.2 API 有 `cameraOverlay(Key)`（[index-all](https://jd.papermc.io/paper/26.2/index-all.html)），原版"雕刻南瓜 blur"就是它。给玩家**只对该玩家** `sendEquipmentChange` 一个带 `camera_overlay` 的头盔 → 全屏贴图覆盖。❓ 未实测，需验证 26.2 是否仍按 head slot 的 `camera_overlay` 渲染。

---

### 2.4 路线 4：现成枪战插件都怎么做的（能不能直接抄）

| 插件 | 开镜做法 | 证据/版本 | 对 26.2 可用性 |
|---|---|---|---|
| **WeaponMechanics** | **abilities 包 `fovModifier`**（`Scope.Zoom_Amount 1~10`、`Zoom_Stacking` 多级镜、`Unscope_After_Shot`、假夜视用 `EntityEffect` 包）；开后坐力见 §3 | ✅ 源码（master，含 `paper/v26_1_R1` 平台）；文档 [Scope/Recoil](https://plugins.8aka.org/WeaponMechanics/weapon-modules/shoot/recoil)（2025-08 更新） | **26.1/26.2 可用**，是最值得抄的实现；但它整体是"重框架"，不建议整包引入 |
| **QualityArmory** | **Slowness 模拟 zoom**（`setZoomLevel` → Slowness 等级）；`enableIronSights` | ⚠️ 第三方文档 + CurseForge 更新日志（1.1.84 "the slowness effect will now be applied to give a better zoom"） | ❓ 没检索到 26.2 适配证据（文档停在 1.20 时代）；只能抄"思路"，且思路很弱 |
| **CrackShot** | `Scope.Zoom_Amount: 1~5` + `Night_Vision` + `Zoom_Before_Shooting` | ⚠️ [官方 wiki](https://github.com/Shampaggon/CrackShot/wiki/The-Complete-Guide-to-CrackShot)（内容停在 1.8~1.16 时代，长期无更新） | **1.8~1.16 时代**，实现方式未公开，**26.2 上必须复核，不建议参考** |
| **MythicMobs** | 提供 `isusingspyglass` / 别名 `isScoping` 条件，配合技能写"望远镜开镜 + 触发技能" | ⚠️ [MythicMobs 条件文档](https://wiki.mythiccraft.io/mythicmobs/Skills/Conditions/IsUsingSpyglass) | 条件可用；但**没有解决左键拿不到包**的问题 |
| **ItemsAdder / Oraxen** | 本质是"资源包 + 物品 + 字体 HUD"框架：**不改 FOV**，但能画全屏遮罩/准星（ItemsAdder HUD） | ✅ ItemsAdder 官方 HUD 文档；Oraxen 同类（未逐页核对） | 遮罩层面可用；项目已用 MCZJUItemCreator，**无需引入** |
| GunSmith / ModernGuns | **没检索到可靠的一手资料** | ❓ | 不引用、不推荐（避免"听名字下结论"） |
| 社区通用结论 | "狙击插件大多不用望远镜，用胡萝卜钓竿/弓 + 资源包 + 减速/FOV 伪装" | ⚠️ [Spigot 717561](https://www.spigotmc.org/threads/leftclick-using-spyglass.717561/) | 与本文结论一致 |

---

### 2.5 问题一结论

**能不能做到？**
- "右键开镜 + 视野拉近"：**能**（望远镜 / abilities 包）。
- "右键开镜 + **左键**开火"：**纯服务端不能**。左键在 `using` 状态客户端**不发包**，`PlayerInteractEvent`/`ArmSwing` 都拿不到，ProtocolLib 也不稳。
- "开镜倍率可调（1.5~3x）+ 保持弩右键开火"：**能，但要引入协议层（PacketEvents 或 NMS）**。

**推荐（3 选 1 见 §5 决策表）**
1. **A（首选，零协议）**：狙击枪 = `SPYGLASS` + 自定义模型；按住右键开镜；**松开右键开火**；1200t 自动收镜 + `usedTime>=1190` 守卫；镜片用资源包覆盖 `spyglass_scope.png`（接受"全服一张"）；4 把狙击共用。
2. **B（备选，需协议层）**：狙击枪仍是弩；**潜行开镜**（天然减速、符合蹲狙习惯、不抢 F 键）；`Player Abilities.fovModifier` 做 1.5~3x；遮罩用字体 HUD / `camera_overlay`；右键开火不变。
3. **C（保底）**：只做"开镜状态"（准星/准星扩散/移速/音效/呼吸晃动），**不变焦**。

**明确标注（服务端做不到，只有客户端模组能做）**：
- 任意倍率、平滑变焦；
- 开镜时左键开火（原版 using 状态吞输入）；
- 按枪区分的镜片贴图（原版全服共用一张 `spyglass_scope.png`）；
- 自定义"镜头晃动/FOV 抖动"曲线（服务端只能逐 tick 发包近似）。

---

## 3. 问题二：后坐力 / 准星抖动（Recoil / Camera shake）

### 3.1 服务端可用手段盘点（26.2 实况）

| 手段 | 观感 | 成本 | 风险 | 证据 |
|---|---|---|---|---|
| **`Player#setRotation(Angle.relative(dy), Angle.relative(-dp))`** | ★★★★ 真·抬头/偏头，平滑可控 | 低（**纯 API**） | 每 tick 发包，频率过高会与客户端鼠标输入打架；需做 diff 限制 | ✅ [Player 26.2 Javadoc](https://jd.papermc.io/paper/26.2/org/bukkit/entity/Player.html)、[Angle](https://jd.papermc.io/paper/26.2/io/papermc/paper/math/Angle.html) |
| `ClientboundPlayerPositionPacket` 相对旋转（NMS） | ★★★★ 同上（WMC 生产用法） | 中（NMS） | 需要 `Relative.X_ROT/Y_ROT` 标志位；`absolute=true` 会 **glitchy** | ✅ [WMC v26_1_R1.java](https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-platforms/paper/v26_1_R1/src/main/java/me/deecaad/weaponmechanics/compatibility/v26_1_R1.java)、[协议 Teleport Flags](https://minecraft.wiki/w/Java_Edition_protocol/Packets) |
| **`Player#sendHurtAnimation(yaw)`**（自己）/`LivingEntity#playHurtAnimation` | ★★ 镜头一歪（roll），很短 | 极低（纯 API） | **会红闪**；只有左右歪、**没有抬枪口**；被客户端 HurtCam 类模组可关 | ✅ 26.2 API；⚠️ [Denizen 文档](https://meta.denizenscript.com/Docs/Mechanisms/EntityTag.play_hurt_animation)："makes the living entity **flash red**… when the entity is a player, you can change the direction the camera rotates (0 前/90 右/180 后/270 左)" |
| `PotionEffectType.NAUSEA` | ★ 屏幕扭曲（类似下界门） | 极低 | **强晕眩**（眩晕症玩家直接劝退）；等级**无效果**；客户端"失真效果"可关；关闭后变成绿色边框 | ✅ [Nausea](https://minecraft.wiki/w/Nausea) |
| 改 `velocity` | ✗ 不是镜头 | 低 | 会真的把人推走（PvP 里=送死） | 常识 |
| `sendTitle` 白闪 / 粒子糊脸 | ✗ 只是遮一下 | 极低 | 连发会瞎；**不要**当后坐力 | —— |
| 绝对 `teleport`（只改 pitch/yaw） | ★★ 瞬移感 | 低 | 回弹、卡顿、被反作弊误判；WMC 明确说 absolute 会 glitch | ✅ 同上 WMC javadoc 注释 |
| `Player#setPitch` / `setYaw` | —— | —— | **不存在这些方法**（只有 `getPitch/getYaw`），要改就走 `setRotation` | ✅ [Entity Javadoc](https://jd.papermc.io/paper/26.2/org/bukkit/entity/Entity.html) |

### 3.2 社区/成熟插件怎么模拟后坐力

**WeaponMechanics 的 `RecoilController`（生产级，2025-2026）——最值得抄的模型**：

- 每发子弹按 `Mean_X/Mean_Y ± Variance_X/Variance_Y` 掷一个角度增量（单位=度）；
- `Max_Accumulation` 限幅（防止全自动把视角顶到天上）；
- 每 tick 做：**Damping**（目标后坐力衰减）→ **Smoothing**（当前值 lerp 到目标）→ **Damping_Recovery**（向 `residual*(1-recoveryPercentage)` 回收）；
- 用 `当前值 - 上一tick值` 得到 `deltaYaw/deltaPitch`，乘以 `Speed`，再调用 `compat.modifyCameraRotation(player, deltaYaw, deltaPitch, false)`（**relative**）；
- 关键实现（26.x）：
  ```java
  // v26_1_R1#modifyCameraRotation（WMC 实际生产代码）
  pitch *= -1;                                   // 原版 pitch 正=向下，抬头要负
  var movement = new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, yaw, pitch);
  var packet = ClientboundPlayerPositionPacket.of(0, movement, RELATIVE_FLAGS); // 只带 X_ROT/Y_ROT 相对
  ((CraftPlayer) player).getHandle().connection.send(packet);
  ```
  来源：[RecoilController.java](https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/weapon/shoot/recoil/RecoilController.java)、[v26_1_R1.java](https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-platforms/paper/v26_1_R1/src/main/java/me/deecaad/weaponmechanics/compatibility/v26_1_R1.java)
- 参数文档（中文，2025-08）：[Recoil](https://plugins.8aka.org/WeaponMechanics/weapon-modules/shoot/recoil/)（Mean/Variance/Speed/Damping/Damping_Recovery/Smoothing/Max_Accumulation 的语义）

**更早的社区做法（1.8~1.20，⚠️ 26.2 需复核）**：
- 2018：[Change player's yaw/pitch for recoil effect](https://www.spigotmc.org/threads/change-players-yaw-pitch-for-recoil-effect.338132/) —— 用 `EntityEffect.HURT` 制造"被打一下"的抖动（**注意：`EntityEffect.HURT` 在 26.2 已 deprecated for removal**，见 1.4）
- 2024（1.20）：[Smooth player head rotation](https://www.spigotmc.org/threads/smooth-player-head-rotation.625927/) —— 用 `PacketPlayOutPosition` 改头旋转做后坐力；WMC 作者在帖里回 *"The easiest solution is to just use WeaponMechanics"*（自嘲式背书，但说明这也是他们当年的做法）

**反例（不要做）**：
- ❌ **Nausea 当后坐力**：一梭子下去玩家会晕；等级无效（I 和 IV 一样），客户端还能把失真关掉变成绿边（[Nausea](https://minecraft.wiki/w/Nausea)）。射击游戏里给玩家持续 nausea = 主动制造"眩晕症不适"。
- ❌ **绝对 teleport 抬头**：会回弹/卡顿，WMC 注释直接写 absolute 会 *"cause that player's movement glitches a bit"*。
- ❌ **velocity 后坐力**：PvP 里等于把人推出去。
- ❌ **title 白闪 + 满屏粒子**：连发会瞎，且不解决"枪口上跳"。

### 3.3 26.2 是否为 camera/fov/shake 新增 API？

- ✅ **没有 FOV / camera / shake 新 API**（`index-all` 0 命中）。
- ✅ 但 **26.2 的 `Player#setRotation(Angle, Angle)` 支持相对角度并明确写了"避免抖动"** —— 这就是官方给的"逐 tick 微调视角"的正规入口，**后坐力可以完全不用 NMS/PacketEvents**。
- ✅ `playHurtAnimation/sendHurtAnimation` 是 1.20.2 起就有的"镜头歪一下"，26.2 仍在（`EntityEffect.HURT` 被它取代）。

### 3.4 问题二结论（按观感/成本排序）

1. **主推：`setRotation` 相对角度 + 逐 tick 平滑模型**（照搬 WMC 的 Mean/Variance/Damping/Recovery/Smoothing）。成本低、无依赖、可控，只在开火后 ~6~10 tick 内发包。
2. **次推：`sendHurtAnimation` 做"被击中/爆头命中"的镜头一歪**（不要当主后坐力：红闪 + 只有 roll）。
3. **补充层（必须有，否则手感还是"MC 射箭"）**：开火音效 + 枪口粒子 + **准星扩散/散布**（视觉后坐力）+ 屏息/呼吸晃动（可选）。
4. **明确不做**：Nausea（晕眩/可关）、绝对 teleport（回弹）、velocity（推人）、title 白闪（瞎）、`EntityEffect.HURT`（已弃用）。

---

## 4. 问题三：CS2 爆破模式规则基线（带来源）

### 4.1 回合/计时（✅ 以 CS2 竞技 cfg 与游戏文件为准）

| 项 | CS2 值 | 20t/s 换算 | 来源 |
|---|---|---|---|
| 回合时长 | **1:55（115s）** | **2300 ticks** | [CS2 patch 记录（列 gamemode_competitive.cfg）](https://www.replaydojo.com/cs2/patches/2000938)、[csgo.info 计时器汇总（2026-11-27）](https://csgo.info/blog/cs2-round-bomb-and-defuse-timers-explained-and-when-they-changed) |
| 购买时间 | **20s** | 400 ticks | 同上（官方竞技 cfg 自 2014-09-02 起为 20s） |
| 冻结时间 | **15s**（wiki 默认值） | 300 ticks | [csgo.info](https://csgo.info/blog/cs2-round-bomb-and-defuse-timers-explained-and-when-they-changed)（⚠️ 与"20s 购买"是两套口径，落地前请在服上 `mp_freezetime` 实测） |
| C4 爆炸倒计时 | **40s** | **800 ticks** | [ReplayDojo](https://www.replaydojo.com/cs2/patches/2000938)、[BoostPirate](https://boostpirate.com/guides/cs2-clutch-guide) |
| 下包所需时间 | **3.2s**（区间 3.2~3.5，来源有分歧） | **64 ticks**（建议 60~70） | [Gamertag Mythras](https://gamertagmythras.com/blog/counter-strike-2/cs2-bomb-timer-defuse-blast-guide)（3.2s）；⚠️ cs.money 说 ~3.5s，[csgo.info 已列出分歧](https://csgo.info/blog/cs2-round-bomb-and-defuse-timers-explained-and-when-they-changed) |
| 拆包 | **10s**；有拆弹器 **5s** | **200t / 100t** | [ReplayDojo](https://www.replaydojo.com/cs2/patches/2000938)、[BoostPirate](https://boostpirate.com/guides/cs2-clutch-guide) |
| 拆弹器价格 | **$400**（仅 CT） | —— | [Gamertag Mythras](https://gamertagmythras.com/blog/counter-strike-2/cs2-bomb-timer-defuse-blast-guide) |

### 4.2 赛制

| 项 | CS2 | 来源 |
|---|---|---|
| 常规赛制 | **MR12**：每半场最多 12 回合，**先到 13 胜**；24 回合封顶 | [PandaScore 迁移说明](https://developers.pandascore.co/docs/counter-strike-2-migration)、[GINX](https://www.ginx.tv/en/mr12-max-12-rounds-half) |
| 半场交换 | 打完 **12 回合**换边 | 同上 |
| 平局 | **不再有平局**，12-12 进加时 | [BLAST](https://blast.tv/article/cs2-update-6001) |
| 加时 | **MR3**：每边 3 回合（共 6），先拿 **4** 分赢该加时；3-3 继续下一个加时 | [Game8](https://game8.co/articles/latest/899)、[r1gg](https://r1gg.com/cs2/guides/cs2-overtime-rules) |
| 加时起始钱 | 游戏默认 **$10,000**；多数赛事设 **$12,500** | [r1gg](https://r1gg.com/cs2/guides/cs2-overtime-rules) |
| CS:GO 对照 | MR15、先到 16、15-15 平局 | 同上 |

### 4.3 经济（✅ 引自 CS2 竞技 cfg 汇总，页面 2026-12-03 更新）

| 项 | 值 | 备注 |
|---|---|---|
| 起始钱 / 上限 | **$800 / $16,000** | —— |
| 回合胜（团灭 / 时间到，炸弹图） | **$3,250** | —— |
| T 靠炸弹获胜 | **$3,500** | —— |
| CT 靠拆包获胜 | **$3,500** | —— |
| 失败补偿（连败） | **$1,400** 起，每连败 +**$500**：1400 / 1900 / 2400 / 2900 / **3400** | 5 级封顶 |
| 下包者 | **+$300** | —— |
| 拆包者 | **+$300** | —— |
| T 下包但包被拆（输回合） | **$600**（⚠️ 另有 $800 说法，口径不一，见下） | —— |
| 击杀（默认） | **$300**；队友击杀 **-$300** | —— |
| 击杀（按武器） | 刀 **$1500**；SMG **$600**（P90 $300）；霰弹 **$900**（XM1014 $600）；手枪/步枪/狙击（除 AWP）**$300**；**AWP $100** | [CS2 Wiki 击杀奖励表](https://counterstrikewiki.com/index.php?title=Economy)、[GINX](https://www.ginx.tv/en/economy-cash-round-win-loss-kills) |

来源：[CS2 Wiki · Economy（引用 `gamemode_competitive.cfg` 与 `scripts/weapons.vdata`）](https://counterstrikewiki.com/index.php?title=Economy)

> ⚠️ **两个口径冲突，写进"待裁定"**：`下包但输掉回合` 的团队补偿，CS2 Wiki 按 cfg 写 **$600**，而多家 guide 沿用 CS:GO 时代的 **$800**。建议 McGO **取 $800 或直接不给**，并在 `docs/design/07-经济与商店.md` 里注明"与 CS2 有偏"。

### 4.4 常见武器价格（CS2，✅ 引自 `weapons.vdata` 汇总）

| 类别 | 例子与价格 |
|---|---|
| 护甲 | 凯夫拉 **$650**；凯夫拉+头盔 **$1,000**；拆弹器 **$400** |
| 手枪 | P250 $300；Tec-9 $500；USP-S/Glock 默认枪 $0 |
| 手雷 | 烟雾 **$300**；诱饵 **$50**（闪光/HE/燃烧弹约 $200~$600） |
| 步枪 | AK-47 **$2,700**；M4A4/M4A1-S **$2,900** |
| 狙击 | **AWP $4,750** |

来源同上（[CS2 Wiki · Economy](https://counterstrikewiki.com/index.php?title=Economy)）。

### 4.5 CS2 与 CS:GO 的规则差异（只列影响爆破玩法的）

| 项 | CS:GO | CS2 |
|---|---|---|
| 赛制 | MR15，先到 16 | **MR12，先到 13** |
| 平局 | 15-15 平局 | **无平局，进加时** |
| 加时 | MR3（沿用） | MR3，起始钱默认 $10,000 |
| 回合/炸弹计时 | 1:55 / 0:40（2015-12-08 起） | **不变** |
| 下包奖励口径 | 团队 $800（旧口径） | 官方 cfg 汇总为 **$600**（有争议） |
| 其它 | —— | 烟雾体积化、投掷物交互等（不影响本节数值基线） |

来源：[PandaScore](https://developers.pandascore.co/docs/counter-strike-2-migration)、[BLAST](https://blast.tv/article/cs2-update-6001)、[csgo.info 历史变更](https://csgo.info/blog/cs2-round-bomb-and-defuse-timers-explained-and-when-they-changed)

### 4.6 对 McGO 的落地建议（把 CS2 数字翻译成 tick / 金币）

**计时（直接采用）**

| 项 | 建议值 | tick |
|---|---|---|
| 回合 | 1:55 | 2300 |
| 购买/准备 | 20s（冻结与购买合一，简化） | 400 |
| C4 | 40s | 800 |
| 下包 | 3.2s | 64（可与动画对齐取 60 或 70） |
| 拆包（无工具/有工具） | 10s / 5s | 200 / 100 |
| 半场回合数 | 12 | —— |
| 加时 | MR3、每边 3 回合、先 4 分 | —— |

**经济（按项目现有量级缩放，不要 1:1 抄）**
- 草案：初始 1000、杀人 `100+50*回合`、胜 `1000+500*回合`、负 `500+250*回合`。CS2 的骨架是"胜 ~4×初始、负 0.6~1.7×初始、连败 5 级"。
- 建议：**保留草案的成长曲线**，但把"连败补偿分级"补上（现在草案是单一公式，没有连败递增），并把"下包/拆包个人奖励 + 团队下包补偿"补进 `07-经济与商店.md`：
  - 下包者 +300；拆包者 +300；T 下包但被拆，全队 +600（或按 4.3 的争议取 800）；
  - 连败补偿：`500 + 250*回合` → 改成 5 级封顶（例如 500/750/1000/1250/1500），否则滚雪球。
- **击杀按武器给钱**（CS2 的核心反经济机制）：狙击/AWP 类给最低（$100 档），SMG/霰弹给高（$600/$900 档）——这在 McGO 里正好可以抑制"4 把狙击"的滚雪球。

**包点提示（CS2 有、McGO 要自己造）**
- 下包成功：全服 `title`（"炸弹已安放"）+ 拆包者/守卫方显示包点字母（sidebar/actionbar）+ 40s 倒计时；
- 滴答音：随剩余时间加快（如 800t→0 之间按 `800/8` 递减间隔播放 `block.note_block.pling`）；
- 拆包进度：actionbar 进度条（`|` 数量）+ 失败音效；拆包被打断即重置（CS2 拆包进度不保留）。

---

## 5. 决策表（可直接抄进 `docs/design`）

### 5.1 开镜方案（3 选 1）

| 维度 | **A：望远镜真开镜（推荐）** | **B：弩 + 潜行开镜 + 协议 FOV** | **C：无变焦（保底）** |
|---|---|---|---|
| 物品 | `Material.SPYGLASS` + 自定义模型 | 仍为弩（保持现有管线） | 弩 |
| 开镜触发 | 按住右键（原版 using） | 潜行（或自定义键） | 无 |
| 开火 | **松开右键**（`PlayerStopUsingItemEvent`） | 右键（不变） | 右键（不变） |
| 变焦 | 固定 **10x**（原版 1/10，不可调） | **1.5x~10x 可调**（`fovModifier`） | 无 |
| 遮罩 | 原版镜片（全服共用一张，需资源包） | 字体 HUD / `camera_overlay`（需资源包） | 无 |
| 依赖 | **零**（纯 Bukkit API） | **PacketEvents 或 NMS** | 零 |
| 26.2 风险 | 低（原版机制，仍有效） | 中（字段映射要标定、FOV 效果可被客户端关） | 无 |
| 主要缺陷 | 左键不能开火；10x 太近；失去弩管线；60s 自动收镜 | 引入协议层依赖；被"FOV 效果"设置反制 | 没有"狙击感" |
| 适用 | 想最快出效果、能接受"松手开火" | 想保住 4 把狙击统一手感 + 右键开火 | 先上线再迭代 |

**建议**：先做 **A**（一把枪验证手感），同时把 **B** 作为 v2 的技术预研（先用 20 行 PacketEvents 测试标定 `fovModifier` 映射）。**C 只作为回退**。

### 5.2 后坐力方案（2 选 1，第 3 项是"不做"）

| 维度 | **① `setRotation` 相对角度（推荐）** | **② `sendHurtAnimation` 镜头一歪** |
|---|---|---|
| API | `Player#setRotation(Angle.relative(dy), Angle.relative(-dp))` | `Player#sendHurtAnimation(yaw)` |
| 观感 | 枪口真的上抬，可做"上抬 + 回落"曲线 | 只左右歪一下（roll），**没有上抬** |
| 副作用 | 无（相对角度就是为防抖设计的） | **红闪**；HUD 无变化；可被 HurtCam 类模组关掉 |
| 成本 | 低（纯 API + 一个 1tick 任务 + 模型参数） | 极低（一行） |
| 参数建议 | 参考 WMC：`Mean_Y 0.8~2.0°`、`Variance 0.2~0.4`、`Max_Accum 4~6°`、`Speed 2~6`、`Damping 0.1`、`Recovery 0.2~0.4`；**狙击单发 1.5~2.5°，冲锋枪 0.6~1°** | 仅用于"被命中/爆头命中"的反馈，`yaw = ±50~90` |
| 结论 | **主后坐力用它** | **只做命中反馈**（不作为后坐力） |

**不要做**：Nausea（晕眩 + 可关）、绝对 teleport（回弹）、velocity（推人）、title 白闪、`EntityEffect.HURT`（已 deprecated）。

### 5.3 C4 数值建议（直接可配置）

| 键 | 值 | 单位 |
|---|---|---|
| `round_time` | 2300 | ticks |
| `buy_time` | 400 | ticks |
| `c4_timer` | 800 | ticks |
| `plant_time` | 64（或 60） | ticks |
| `defuse_time` | 200 | ticks |
| `defuse_time_with_kit` | 100 | ticks |
| `kit_price` | 400 | 金币（对齐 CS2 的 $400 语义，数值可按项目经济缩放） |
| `plant_reward` / `defuse_reward` | 300 / 300 | 金币 |
| `team_plant_bonus_on_loss` | 600（或 800，待裁定） | 金币 |
| `loss_bonus_ladder` | 500/750/1000/1250/1500 | 金币（5 级封顶） |
| `halftime_rounds` | 12 | 回合 |
| `overtime` | MR3，先 4 分 | —— |

---

## 6. 落地前必须做的 5 个实测（❓ → ✅）

1. **望远镜左键**：26.2 客户端在 `hasActiveItem()` 时左键，`PlayerInteractEvent(LEFT_CLICK_AIR)` 是否真的 0 次触发（预期 0，用来给策划"签字画押"）。
2. **`PlayerStopUsingItemEvent`** 在 1200t 自动收镜时是否触发、`getActiveItemUsedTime()` 在事件里是否已归零（决定走火守卫怎么写）。
3. **`fovModifier` 标定**：`-0.125` 是否真的 10x；`-0.02/-0.05/-0.1` 各是多少倍；把映射表写回文档。
4. **`setRotation(Angle.relative)`**：连续 8~10 tick 发包，客户端视角是否平滑、快速甩枪时是否抢鼠标；与 `PlayerMoveEvent` 是否打架。
5. **`sendHurtAnimation`**：26.2 是否仍红闪（若红闪太明显，直接降级为"只在受击时用"）。

---

## 7. 参考链接（集中索引）

### 7.1 Paper / Minecraft 官方与半官方

- Paper 26.2 发布公告（2026-06-12）：https://papermc.io/news/26-2/
- Paper 26.2 `Player` Javadoc（`setRotation(Angle,Angle)` 相对角度、`sendHurtAnimation`）：https://jd.papermc.io/paper/26.2/org/bukkit/entity/Player.html
- Paper 26.2 `LivingEntity` Javadoc（`playHurtAnimation`、`getActiveItemUsedTime`）：https://jd.papermc.io/paper/26.2/org/bukkit/entity/LivingEntity.html
- Paper 26.2 `Entity` Javadoc（`setRotation`、`broadcastHurtAnimation`）：https://jd.papermc.io/paper/26.2/org/bukkit/entity/Entity.html
- Paper 26.2 全量索引（验证"无 FOV API"）：https://jd.papermc.io/paper/26.2/index-all.html
- Paper `Angle` API 源码：https://github.com/PaperMC/Paper/blob/main/paper-api/src/main/java/io/papermc/paper/math/Angle.java
- Paper `Player` API 源码（相对角度注释）：https://github.com/PaperMC/Paper/blob/main/paper-api/src/main/java/org/bukkit/entity/Player.java
- Minecraft Wiki · Spyglass（1/10 变焦、减速、1200t 自动收镜、F1）：https://minecraft.wiki/w/Spyglass
- Minecraft Wiki · Nausea（扭曲、等级无效、失真效果可关）：https://minecraft.wiki/w/Nausea
- Minecraft Wiki · Java 协议包（Game Event、Player Abilities、Teleport Flags）：https://minecraft.wiki/w/Java_Edition_protocol/Packets
- Mojira MC-260287（`spyglass_scope.png` 不支持动态贴图）：https://bugs-legacy.mojang.com/browse/MC-260287

### 7.2 社区讨论（开镜/左键/FOV）

- LeftClick + Using Spyglass（2026-02，1.21.11，"客户端不发包"）：https://www.spigotmc.org/threads/leftclick-using-spyglass.717561/
- how to check for left click spyglass（2024-04，1.20）：https://www.spigotmc.org/threads/how-to-check-for-left-click-spyglass.643166/
- Solved - How to change the player's FOV w/out changing speed（2022，WMC 作者出没，abilities 包做法）：https://www.spigotmc.org/threads/how-to-change-the-player%E2%80%99s-fov-w-out-changing-speed.568974/
- FOV Change Insanity（1.20，三种改 FOV 方式汇总）：https://www.spigotmc.org/threads/fov-change-insanity.621232/
- Smooth player head rotation（2024，1.20，PacketPlayOutPosition 做后坐力）：https://www.spigotmc.org/threads/smooth-player-head-rotation.625927/
- Change player's yaw/pitch for recoil effect（2018，`EntityEffect.HURT` 旧做法）：https://www.spigotmc.org/threads/change-players-yaw-pitch-for-recoil-effect.338132/
- 自定义望远镜镜片贴图（只有一张 `spyglass_scope.png`）：https://gaming.stackexchange.com/questions/408984/how-do-i-change-the-spy-glass-scope-using-custom-model-data
- Denizen `play_hurt_animation`（镜头旋转方向 + 红闪）：https://meta.denizenscript.com/Docs/Mechanisms/EntityTag.play_hurt_animation

### 7.3 现成插件（源码/文档）

- WeaponMechanics `ScopeHandler`（abilities 包 FOV）：https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/weapon/scope/ScopeHandler.java
- WeaponMechanics `OutAbilitiesListener`（拦截改写 FOV）：https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/packetlisteners/OutAbilitiesListener.java
- WeaponMechanics `RecoilController`（统计式后坐力）：https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-core/src/main/java/me/deecaad/weaponmechanics/weapon/shoot/recoil/RecoilController.java
- WeaponMechanics 26.x 平台实现（相对旋转包）：https://github.com/WeaponMechanics/WeaponMechanics/blob/master/weaponmechanics-platforms/paper/v26_1_R1/src/main/java/me/deecaad/weaponmechanics/compatibility/v26_1_R1.java
- WeaponMechanics 镜倍率公式 issue #103：https://github.com/WeaponMechanics/WeaponMechanics/issues/103
- WeaponMechanics 文档 · Recoil（参数语义，中文，2025-08）：https://plugins.8aka.org/WeaponMechanics/weapon-modules/shoot/recoil/
- WeaponMechanics 文档 · Shoot（"left_click 无效，请用 right_click"）：https://plugins.8aka.org/WeaponMechanics/weapon-modules/shoot/
- CrackShot 完整配置指南（`Scope.Zoom_Amount 1~5`，已停更）：https://github.com/Shampaggon/CrackShot/wiki/The-Complete-Guide-to-CrackShot
- QualityArmory Gun Configuration（`setZoomLevel` = Slowness 模拟 zoom）：https://wiki.lorenzo0111.me/qualityarmory/items/gun.md
- QualityArmory 1.1.84 更新日志（"slowness effect … better zoom"）：https://dev.curseforge.com/projects/qualityarmory/files/2555180
- MythicMobs `isusingspyglass` / `isScoping` 条件：https://wiki.mythiccraft.io/mythicmobs/Skills/Conditions/IsUsingSpyglass
- ItemsAdder · Frames HUD（字体图全屏遮罩）：https://wiki.itemsadder.com/adding-content/font-images/huds/creating-huds/frames-hud
- PacketEvents `WrapperPlayServerPlayerAbilities`（协议字段就叫 `fovModifier`）：https://github.com/retrooper/packetevents/blob/master/api/src/main/java/com/github/retrooper/packetevents/wrapper/play/server/WrapperPlayServerPlayerAbilities.java

### 7.4 客户端模组（仅作对照，项目禁用）

- Scope (Zoom) 3.0.0+26.2（客户端变焦）：https://modrinth.com/mod/scope/version/Xavp9aWZ
- Crossbow Scoping（客户端实现"装镜弩 = 右键开镜、左键开火"）：https://github.com/ekulxam/crossbow_scoping

### 7.5 CS2 / CS:GO 规则

- CS2 Wiki · Economy（引 `gamemode_competitive.cfg` 与 `scripts/weapons.vdata`，2026-12-03）：https://counterstrikewiki.com/index.php?title=Economy
- CS2 竞技规则数值（1:55 / 20s / 40s / 10-5s，2026-10-28 patch）：https://www.replaydojo.com/cs2/patches/2000938
- 全部计时器与历史变更（2026-11-27）：https://csgo.info/blog/cs2-round-bomb-and-defuse-timers-explained-and-when-they-changed
- 炸弹/拆包时间（3.2s 下包，2026-09-12）：https://gamertagmythras.com/blog/counter-strike-2/cs2-bomb-timer-defuse-blast-guide
- 拆包 10s/5s 与残局判断：https://boostpirate.com/guides/cs2-clutch-guide
- MR12 迁移说明（PandaScore 官方文档）：https://developers.pandascore.co/docs/counter-strike-2-migration
- MR12 / 无平局：https://blast.tv/article/cs2-update-6001
- 加时 MR3 与加时经济：https://r1gg.com/cs2/guides/cs2-overtime-rules
- 击杀奖励表：https://www.ginx.tv/en/economy-cash-round-win-loss-kills
