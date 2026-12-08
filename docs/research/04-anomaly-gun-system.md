# 04 · Anomaly Containment「工匠弩」枪械系统逆向

> **调研对象**：`E:\Intellij_Idea\plugins\MCZJUAnomaly`（PvE 射击玩法 Anomaly Containment，Paper 26.2 / Java 25）。
> **调研目的**：为 McGO（基于弩的 PvP 枪战小游戏）判断哪些能搬、哪些必须重写。
> **证据规则**：本文每条结论都要能落到 `文件:行号`；文档结论标 `docs/…:行`。
> **代码块约定**：为省篇幅，代码块是**节选**；凡出现 `...` 或 `…` 的行都是我删掉的行，其余逐字照抄。注释保持原文（含原文里已经过时的注释）。
> **能力边界**：没有跑 mvn、没有连服务器；所有"实测"都是**引用作者文档里他自己记的实测**，我本人未复测。

---

## 0. 结论先行

1. **可复用的核心只有 5 个文件、约 1100 行**：`battle/gun/GunSpec|GunAmmo|GunItem`（数据 + 物品）+ `battle/ArrowShots`（射箭唯一入口）+ `battle/skill/gun/GunKit`（弹夹/装填/连发/命中）。这 5 个是**机制层**，与 PvE 无关。
2. **PvE 专属、必须整体重写的是伤害归属层**：`MatchCombat` 的两个入口都以"受害者是不是本局怪物 PDC"为分岔（`battle/MatchCombat.java:164-173`）。**玩家打玩家这条路径在 Anomaly 里根本不存在**——`handleDamage()` 见到 `victim instanceof Player` 就进 `handleMonsterToPlayer()`，而该函数在"攻击者不是带 `monster_id` 的怪"时直接 `return`（`MatchCombat.java:194-198`）。PvP 没有可复用的一行伤害代码。
3. **目标过滤也是 PvE 专属**：所有弹道/锥形/光束命中都用 `isOurMonster()`（`GunKit.java:691-694`、`MatchCombat.java:169-171`）。搬到 PvP 要换成"队伍 + 存活 + 非自己"的过滤，且要防友伤。
4. **没有后坐力、没有散布、没有弹道下坠自定义**：`GunSpec` 的 9 个字段里**没有任何 recoil/spread 字段**（`battle/gun/GunSpec.java:12-14`），全仓库搜 `recoil|后坐力|spread` 只命中 `LichKit` 画粒子用的局部变量。CS 式手感（后坐力/首发精度/移动惩罚）**一行都没有**，McGO 必须自建。
5. **"按住右键连发"是可搬的关键 trick，但它是对客户端行为的逼近，不是真按住状态**：客户端按住右键约 **每 5 tick 才发一个 use 包**（4 发/秒），代码用 `holdMode/holdUntil/lastRightTick` 三个字段在两次包之间用 tick 任务补射到 2t（10 发/秒）。作者自己写明"这是服务端在不引入协议层监听时能达到的近似"（`docs/dev-log/2026-12-07-007-赫菲斯托斯第三轮修正.md:13-22`）。
6. **该 trick 有三个已确认/可推导的缺陷**：① 松开右键后最多再补 3 发（`007.md:19`）；② 快速点按（两次点击 ≤8t=0.4s）会被判成"按住"并自动扫射——CS 玩家的点射会变成连发；③ 装填完成后要等下一个 use 包（≤5t=250ms）才恢复开火。
7. **真实箭的发射姿势必须抄 `World#spawnArrow`，不能用 `spawn(Arrow.class)+setVelocity`**：后者 rotation 与速度不同步，箭会斜着飞。这是作者专门开了一条"铁律 15"记下来的（`battle/ArrowShots.java:10-31`、`docs/dev-log/2026-12-07-001-铁律15与八职业调整与文案统一.md:22`）。
8. **原版弩的"额外伤害/多重射击"不是靠事件拦的，是靠三件事一起堵住的**：① 物品无任何附魔（所以没有 Multishot/Piercing）；② 原版箭伤压到 **0.1** 占位、伤害全部由插件按面板重算（`ArrowShots.java:38,73`）；③ 右键 `PlayerInteractEvent` 被取消，客户端根本发不出原版那一发（`listener/GuardianInputListener.java:92-102`、`policy/InputRouter.java:108`）。**没有 `EntityShootBowEvent` 兜底**——这是漏洞，见 §4.2。
9. **爆头在 Anomaly 里存在，但是四套互不相同的阈值**：水晶弹 `hitY >= 眼睛Y`（`GunKit.java:395-396`）、穿透水晶弹 `hitY >= 眼睛Y-0.2`（`GunKit.java:423-425`）、真实箭走 `箭实体Y >= 受害者眼睛Y`（`MatchCombat.java:304`）、光束 `hitY >= minY+0.65*height`（`BeamHandler.java:190`）。**没有统一的"头部包围盒"**。
10. **Paper 26.2 的 `ProjectileHitEvent` 没有 `getHitLocation()`**（javap 实测，见 §5.3）。想拿真实命中点只能自己记账上一 tick 位置再求交，或者用 `Projectile#getLocation()`（此时箭可能已经穿进/穿过目标）。再叠加"箭速 3.15 格/tick"这个事实（一个 tick 走 3.15 格 > 玩家身宽 0.6 格），**用箭坐标做爆头判定的误差是量级级别的**。
11. **开镜纯粹是"假"的**：`SnakeOilKit` 用 `scoped` 集合 + 弩上膛 + `SLOWNESS amplifier 254`（等级 255）硬凑 FOV；服务端没有 FOV API，作者明确写"只能靠极高缓慢碰碰运气"（`battle/skill/SnakeOilKit.java:289-292`）。用户 2026-11-22 已实机确认过"弩上膛 + 缓慢 + 左键 100%/爆头 200%"能工作（`docs/12-实机冒烟清单.md:159`），但 **FOV 是否真的变小至今未验证**（`docs/12-实机冒烟清单.md:190` 仍是 ⚪ 待用户复测）。
12. **"已经实机验证过"这个前提要打折**：赫菲斯托斯 4 职业的枪械项在冒烟清单里 **1.192~1.196 全部是 `⚪ 待用户复测`**（`docs/12-实机冒烟清单.md:216-220`），作者自己在 `007.md:78-79` 也写了"未实机验证：按住右键 10/s 是否真的稳定"。整张清单里带 `✅ 用户` 标记的只有 **8 处**（`docs/12-实机冒烟清单.md:159-165`），且没有一条是工匠弩的连发/装填。

---

## 1. 代码地图

| 关注点 | 文件 | 关键行 |
|---|---|---|
| 枪械数据模型 | `src/main/java/io/mczju/anomalycontainment/battle/gun/GunSpec.java` | 12-14（record）、16-35（`from`） |
| 弹种枚举 | `battle/gun/GunAmmo.java` | 9-30、42-52 |
| 弩物品/PDC/上膛展示 | `battle/gun/GunItem.java` | 29-45、48-71、101-108 |
| 射箭唯一入口 | `battle/ArrowShots.java` | 35、38、53-80 |
| 枪械基类（连发/装填/弹种/命中） | `battle/skill/gun/GunKit.java` | 68-79、110-152、154-167、210-234、242-291、327-682 |
| 4 个职业差异 | `battle/skill/gun/{Thermite,Ash,Nightwatch,FeatherSerpent}Kit.java` | 各自的 `leftSkill/sprintSkill/ultimateSkill/tickCustom` |
| 左/右键输入 | `listener/GuardianInputListener.java` | 57-103、106-115、117-128 |
| 按键→动作决策表 | `policy/InputRouter.java` | 92-117 |
| 伤害结算（PvE 专属） | `battle/MatchCombat.java` | 164-173、176-266、269-376、385-452 |
| 每 tick 调度/弹射物账本 | `battle/MatchSkills.java` | 152-157、501-508、521-551、570-587、1022-1071 |
| 光束模板（含"眼睛高度"爆头） | `battle/BeamHandler.java` | 82-86、98-100、163-198 |
| 开镜实现 | `battle/skill/SnakeOilKit.java` | 61、72、263-308 |
| 快捷栏/冷却遮罩 | `battle/SkillItems.java` | 45-50、57-77、92-141 |
| PDC 键名 | `battle/MatchTags.java` | 59-66、85-90 |
| 4 职业数值 | `src/main/resources/classes/hephaestus_*.yml` | 全文 |
| 文本 | `src/main/resources/messages.yml` | 146-171（`gun.*`） |

---

## 2. GunSpec：数据模型

### 2.1 字段（9 个，没有后坐力）

```java
// battle/gun/GunSpec.java:12-14
public record GunSpec(GunAmmo ammo, int capacity, int reloadBatch, int reloadIntervalTicks,
                      int fireIntervalTicks, double coefficient, double headshotMultiplier,
                      boolean pierce, boolean noKnockback) {
```

| 字段 | 配置键（哪个 `skills.*`） | 缺省 | 夹取范围 | 含义 |
|---|---|---|---|---|
| `ammo` | `right.ammo` | `crystal` | 未知 id 也退 `CRYSTAL` | 弹种（枚举） |
| `capacity` | `right.capacity` | **30** | 1..1000 | 弹匣容量 |
| `reloadBatch` | `swap-hand.reload-batch` | **1** | 1..1000 | 每批装几发 |
| `reloadIntervalTicks` | `swap-hand.reload-interval-ticks` | **2** | 1..200 | 每批间隔 tick |
| `fireIntervalTicks` | `right.fire-interval-ticks` | **4** | 1..200 | 射击间隔 tick（= 射速唯一真值） |
| `coefficient` | `right.coefficient`（`ClassSkill.coefficient`） | **1.0** | ≤0 也当 1.0 | 相对面板攻击力的伤害系数 |
| `headshotMultiplier` | `right.headshot-multiplier` | **1.0** | 1.0..10.0 | 爆头倍率（1.0 = 不启用爆头） |
| `pierce` | `right.pierce` | `false` | — | 水晶弹是否穿透多目标 |
| `noKnockback` | `right.no-knockback` | `false` | — | 命中后还原目标速度（连发武器不击退） |

读入实现（`GunSpec.java:16-35`）要点：
- **枪械参数读 `skills.right`，装填参数读 `skills.swap-hand`**（`GunSpec.java:19-20`），因为 2026-12-07 当天做过一次"左右键互换"（`docs/dev-log/2026-12-07-006-赫菲斯托斯左右键互换.md:11-28`）。
- 所有读取走 `ClassSkill.fields()` 这个 `Map<String,Object>`（`config/ClassSkill.java:21-22`）。配置层**故意不为每种技能造 DTO**（`ClassSkill.java:11-13`），所以 `GunSpec` 是"从 map 里捡 key"的防御式读取：类型不对 → 用缺省；`Double.isFinite` 不过 → 用缺省（`GunSpec.java:46-57`）。
- ⚠️ **字段口径没有"弹药消耗数"**：一发永远消耗 1 发（`GunKit.java:227`），所以做不了霰弹枪"一发 8 弹丸、扣 1 发"的模型（Anomaly 的龙息是用锥形判定绕过这个限制的，见 §4.3）。

### 2.2 弹种枚举

`GunAmmo` 7 个值（`GunAmmo.java:9-30`），每种的发射/命中行为在 `GunKit#fireAmmo` 里 switch 分派（`GunKit.java:327-342`）：

| 枚举 | id | 有无实体 | 实现位置 | 现状 |
|---|---|---|---|---|
| `DRAGON_BREATH` | `dragon_breath` | 无（锥形） | `GunKit.java:344-380` | 铝热剂主武器 |
| `CRYSTAL` | `crystal` | 无（射线） | `GunKit.java:382-437` | 灰烬/守夜人/羽蛇主武器 |
| `PIERCING` | `piercing` | 真箭 | `GunKit.java:453-466` | **当前无人使用**（2026-12-07 改回水晶弹，`hephaestus_2_nightwatch.yml:18`） |
| `SONAR` | `sonar` | 无（锥形标记） | `GunKit.java:468-502` | 只由羽蛇 Q 调 `fireSpecial` |
| `WIND` | `wind` | `WindCharge` ×3 | `GunKit.java:504-520` | 只由铝热剂 Shift 调 |
| `FROST` | `frost` | `Snowball` | `GunKit.java:522-534` | 只由守夜人左键调 |
| `EXPLOSIVE` | `explosive` | `LargeFireball` | `GunKit.java:536-549` | 只由灰烬左键调 |

> 也就是说：**"主武器弹种"实际只有 3 种被用到**（龙息锥 / 水晶射线 / 穿透水晶射线），其余 4 种是"技能借枪发射"。McGO 若按"一把枪一条记录"设计，枚举分派这个结构可以留，但内容要换。

### 2.3 GunItem：CROSSBOW + 4 个 PDC 键

- 材质固定 **`Material.CROSSBOW`**（`GunItem.java:31`），`setUnbreakable(true)` + 隐藏 `HIDE_UNBREAKABLE/HIDE_ATTRIBUTES`（`GunItem.java:37-40`）。**不加任何附魔**（这就是"没有多重射击"的第一层保证）。
- PDC 标记（写在**物品**上，属于物品不属于玩家，`GunItem.java:101-108`）：

| PDC 键（`MatchTags` 里定义） | NamespacedKey | 类型 | 写入点 |
|---|---|---|---|
| `gunClass` | `anomalycontainment:gun_class` | STRING | `GunItem.java:103` |
| `gunAmmo` | `anomalycontainment:gun_ammo` | STRING | `GunItem.java:104` |
| `gunCapacity` | `anomalycontainment:gun_capacity` | INTEGER | `GunItem.java:105` |
| `gunLoaded` | `anomalycontainment:gun_loaded` | INTEGER | `GunItem.java:69-70`（每次开火/装填刷新） |

- **"已上膛"是视觉骗术**：`CrossbowMeta#setChargedProjectiles` 里放**一支带名字的展示箭**（`GunItem.java:62-66,110-119`）。`loaded > 0` 才放，`0` 时清空。注意：这支展示箭是**真的 ItemStack**，如果原版那一发被打出去，它会变成真箭（见 §4.2 的漏洞）。
- Lore 只有两行：`弹药：{ammo}` / `装填：{loaded}/{capacity}`（`messages.yml:147-153`、`GunItem.java:56-61`）。文案全在 `messages.yml` 的 `gun.*` 下（`messages.yml:146-171`），代码里没有硬编码中文玩家文本。

### 2.4 玩家怎么获得

没有任何 `/give` 或商店路径。**唯一来源是"选职业"这条链**：

```java
// battle/MatchSkills.java:166-182（选完职业后）
PlayerCombatState state = new PlayerCombatState(player.getUniqueId(), definition);
items.equip(player, definition, plugin.messages());          // ① 先铺快捷栏（0 号位放"主手武器"占位）
SkillKit kit = SkillKitRegistry.create(definition.id(), ...); // ② 造职业包（赫菲斯托斯 = GunKit 子类）
kits.put(player.getUniqueId(), kit);
kit.onApply(player);                                          // ③ GunKit#onApply 覆盖 0 号位为真枪
```

```java
// battle/skill/gun/GunKit.java:305-311
private void giveGun(Player player, PlayerCombatState state) {
    ItemStack gun = GunItem.create(plugin.matchTags(), plugin.messages(), state.definition, spec, 0);
    player.getInventory().setItem(0, gun);
    player.getInventory().setHeldItemSlot(0);
    setEffectiveAttackSpeed(player, 20.0);
}
```

> **顺序很关键**：`items.equip` 先把 0 号位写成通用"主手武器"（`SkillItems.java:64-65`），`GunKit.onApply` 再覆盖。反过来会被 `SkillItems` 盖掉。
> **也是坑**：手工 `/give` 一把普通弩不带 PDC ⇒ `GunItem.isGunOf` 为 false（`GunItem.java:88-95`），整把枪不工作。作者在交接里专门写了这条（`docs/handover/2026-12-07-赫菲斯托斯交接.md:61`）。

### 2.5 `setEffectiveAttackSpeed(player, 20.0)` 是干什么的（历史包袱）

`GunKit.java:782-795` 把玩家 `ATTACK_SPEED` 顶到 20（≈1 tick 一次），`cleanup` 时还原。这是**左右键互换之前**为了"按住左键连发"做的：攻速 20 + 挥臂包 → 每 tick 都能收到 `PlayerArmSwingEvent`。互换之后左键变成技能、右键开火，**这个补偿已经没有用处，但仍留着**（且它会污染任何依赖攻击冷却的逻辑，比如近战蓄力 `MatchCombat.java:321-332`）。搬到 PvP 应该直接删掉。

### 2.6 单测覆盖

只有 `src/test/java/io/mczju/anomalycontainment/battle/gun/GunSpecTest.java` 两个用例：
- `readsAmmoCapacityAndReloadFromClassYaml`（解析 7 个字段）
- `unknownAmmoAndMissingFieldsUseSafeDefaults`（未知弹种退水晶、缺字段用缺省）

**连发窗口、装填批次、爆头判定、击退还原全部没有单测**——McGO 若要搬，这几块恰恰是最该补纯函数测试的（窗口判定可以抽成 `policy/HoldWindow`）。

---

## 3. 连射：按住右键 = 10 发/秒

### 3.1 为什么是右键而不是左键（作者查过的根因）

- **左键不行**：客户端只在"目标处于自己的可攻击距离内"时才按攻速持续发 swing/attack 包。枪械职业打 10~30 格外的怪时客户端认为够不到，**按住左键根本不发包**。作者把 `panel.attack-range` 拉到 64 来骗客户端（`docs/dev-log/2026-12-07-005-赫菲斯托斯第二轮修正.md:25-39`），但**对着空气按住左键仍然不发包**（同一文档 `:38`）。
- **右键可以**：主手是 `CROSSBOW`（可蓄力物品），客户端按住右键会**持续发 use 包**。这条是从 Maggoteers 便携要塞抄来的（`docs/dev-log/2026-12-07-006-赫菲斯托斯左右键互换.md:30-38`）。
- 互换的代价：右键事件即使被 `setCancelled(true)`，客户端仍会继续发 use 包（`006.md:38`）。

### 3.2 三个字段怎么配合

```java
// battle/skill/gun/GunKit.java:74-79
private long lastFireTick = Long.MIN_VALUE;
/** 右键「按住」窗口：客户端按住右键时约每 5 tick 才发一次 use 包，窗口内由 tick 补齐到 2t。 */
private long holdUntil = Long.MIN_VALUE;
private long lastRightTick = Long.MIN_VALUE;
private boolean holdMode;
```

右键事件（`GunKit.java:126-140`，原文逐字）：

```java
case "right" -> {
    // 右键 = 开火。客户端按住右键时约每 5 tick 才发一次 use 包（实测 4 发/秒），
    // 单次点击只打一发；连续两次右键进入「按住模式」，在两次 use 包之间由 tick 补齐到 2t。
    beforeOtherSkill(player);
    long now = skills.nowTicks();
    if (lastRightTick != Long.MIN_VALUE && now - lastRightTick > 8) {
        holdMode = false;
    }
    if (!holdMode && lastRightTick != Long.MIN_VALUE && now - lastRightTick <= 8) {
        holdMode = true;
    }
    holdUntil = holdMode ? now + 6 : now;
    lastRightTick = now;
    yield tryFire(player, state);
}
```

> 读法：间隔 `> 8` ⇒ 上一次是"单击"，退出按住；间隔 `≤ 8` 且还没进按住 ⇒ 这是"第二击"，进入按住。`holdUntil = now + 6` 只在按住时给窗口；单击时 `holdUntil = now`，保证**一次点击只打一发**。

每 tick 补射（`GunKit.java:154-167`，原文逐字）：

```java
@Override
public void tick(Player player, PlayerCombatState state) {
    if (!player.isOnline() || spec == null
            || (combat != null && combat.isDead(player.getUniqueId()))) {
        return;
    }
    if (reloading) {
        tickReload(player);
    }
    if (skills.nowTicks() <= holdUntil) {
        tryFire(player, state);
    }
    tickCustom(player, state);
}
```

唯一开火闸门（`GunKit.java:210-234`，节选；原文 `actionBar` 占 4 行）：

```java
protected boolean tryFire(Player player, PlayerCombatState state) {
    if (spec == null || reloading || !holdsGun(player)) return false;
    long now = skills.nowTicks();
    if (lastFireTick != Long.MIN_VALUE && now - lastFireTick < spec.fireIntervalTicks()) return false; // 射速
    if (loaded <= 0) { startReload(player); return false; }   // 空匣 ⇒ 自动装填（再按 F 也行）
    if (!fireAmmo(player, state, spec.ammo(), spec.coefficient())) return false;
    lastFireTick = now; loaded--; refreshGun(player); actionBar(...);
    return true;
}
```

三者职责：

| 字段 | 谁写 | 谁读 | 作用 |
|---|---|---|---|
| `lastRightTick` | 只在右键事件里 | 右键事件 | 判"两次点击间隔是否 ≤8t"⇒ 是不是按住 |
| `holdMode` | 右键事件；`onRespawn`/`cleanup` 归零（`GunKit.java:169-176`、`178-186`） | 右键事件 | 记住"当前处于按住"，让后续每个 use 包都续窗口 |
| `holdUntil` | 右键事件 | `tick()` | 窗口右端（含）；窗口内由 tick 补射 |
| `lastFireTick` | `tryFire` | `tryFire` | 真正的射速闸门，与"按没按"无关 |

### 3.3 时序（2t 间隔、客户端每 5t 一个包）

| tick | 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 收到 use 包 `P` | P | | | | | P | | | | | P | | |
| 包到达后 `holdUntil` | 6 | | | | | 11 | | | | | 16 | | |
| `tryFire` 实际开火 `●` | ● | | ● | | ● | | ● | | ● | | ● | | ● |

- 只有包、没有 tick 补射 ⇒ 5t 一发 = **4 发/秒**（注释里"实测 4 发/秒"的来源：`GunKit.java:127`、`docs/dev-log/2026-12-07-007-…:13`）。
- 包 + tick 补射 ⇒ 2t 一发 = **10 发/秒**（灰烬/羽蛇）。注意 tick 5 那个包**不立即开火**（距上次 4 才 1t < 2），只把窗口续到 11。
- 窗口 6 ≥ 包间隔 5，所以按住期间不断流；这就是窗口取 6 的原因（`007.md:18,78`）。
- 松开后：最后一个包在 T，`holdUntil = T+6`，还能在 T+2 / T+4 / T+6 各打一发 ⇒ **多打 3 发**（`007.md:19`）。

### 3.4 射速上限与各职业口径

| 职业 | `fire-interval-ticks` | 名义射速 | 弹匣 | 打空用时 | 来源 |
|---|---|---|---|---|---|
| 铝热剂 | 10 | 2 发/秒 | 8 | 3.5 s | `hephaestus_0_thermite.yml:23-24` |
| 灰烬 | 2 | **10 发/秒** | 30 | 2.9 s | `hephaestus_1_ash.yml:20-22` |
| 守夜人 | 20 | 1 发/秒 | 5 | 4 s | `hephaestus_2_nightwatch.yml:20-21` |
| 羽蛇 | 2 | 10 发/秒 | 100 | 9.9 s | `hephaestus_3_feather_serpent.yml:18-19` |

- **硬上限 = 20 发/秒**：`fireIntervalTicks` 允许到 1（`GunSpec.java:28`），而窗口（6t）比包间隔（5t）长，所以 **1t 间隔也能被补射填满** ⇒ 20/s 是这套机制的天花板（受 20 TPS 限制）。
- 真正的约束是 `WINDOW ≥ 包间隔`（否则按住会周期性断流），不是"补射到不了 1t"。包间隔在别的客户端/网络下可能是 4~6t，所以窗口值应该做成配置而不是常量。

### 3.5 最小实现伪代码（可直接搬）

```java
// ── 状态：每个玩家一份（Anomaly 是每玩家一个 GunKit 实例，见 SkillKitRegistry）
long lastFireTick = MIN;    // 上次真的打出子弹
long holdUntil    = MIN;    // 窗口右端（含）
long lastRightTick= MIN;    // 上次收到右键 use 包
boolean holdMode  = false;

static final int PACKET_GAP = 8;  // 实测包间隔 ~5t，容差 8t
static final int WINDOW     = 6;  // 必须 ≥ 包间隔，否则按住会周期性断流

// ① 右键事件（客户端按住时约每 5t 一次）
void onRightClick(Player p) {
    long now = now();
    if (lastRightTick != MIN && now - lastRightTick > PACKET_GAP) holdMode = false;
    if (!holdMode && lastRightTick != MIN && now - lastRightTick <= PACKET_GAP) holdMode = true;
    holdUntil = holdMode ? now + WINDOW : now;   // 单击只打这一发
    lastRightTick = now;
    tryFire(p);
}

// ② 每 tick（挂在全局 1t 任务里，别每玩家起一个 task）
void tick(Player p) {
    if (reloading) tickReload(p);                 // 装填优先，装填中 tryFire 会被拦
    if (now() <= holdUntil) tryFire(p);            // 窗口内补射
}

// ③ 唯一闸门
boolean tryFire(Player p) {
    if (reloading || !holdsGun(p)) return false;
    long now = now();
    if (lastFireTick != MIN && now - lastFireTick < spec.fireIntervalTicks()) return false;
    if (loaded <= 0) { startReload(p); return false; }
    fireAmmo(p); loaded--; lastFireTick = now; refreshItem(p, loaded);
    return true;
}

// ④ 收尾：死亡/退出/切职业必须清（否则复活后凭空继续射）
void reset() { holdMode = false; holdUntil = MIN; lastRightTick = MIN; reloading = false; }
// Anomaly 对应 GunKit.java:169-186（onRespawn / cleanup 各清一遍）
```

> **PvP 改进方向（本文建议，未验证）**：Paper 有 `PlayerStopUsingItemEvent`（本仓库已用它做铁卫松手收盾，`GuardianInputListener.java:130-141`，且 `docs/12:161` 已被用户确认"松手即收"有效）。如果 `CROSSBOW` 在右键时进入 active-item 状态，就能用它把 "松开" 从"猜 6t 窗口"变成真事件，从而消掉"多打 3 发"和"点射误判"。**风险**：`GunItem` 一直把 `charged_projectiles` 填着（`GunItem.java:62-66`），已上膛的弩右键是"立即发射"而不是"蓄力"，可能压根不进 active-item 状态 ⇒ 需要实机验证（见 §13）。

### 3.6 已知缺陷（含我按代码推导的）

| # | 缺陷 | 证据 |
|---|---|---|
| 1 | **松开右键后最多再多打 3 发**（窗口 6t / 间隔 2t） | 文档自认：`docs/dev-log/2026-12-07-007-…:19`「松开后最多再补 ~3 发就停」 |
| 2 | **快速点按被误判为按住**：两击间隔 ≤8t（0.4 s）就进 `holdMode`，之后自动扫射——CS 式点射/急停点射会变成连发 | 代码：`GunKit.java:134-137`；文档未提 |
| 3 | **装填完成后有 0~5t 开火延迟**：窗口已过期，要等下一个 use 包 | 代码：`GunKit.java:137,163`；文档未提 |
| 4 | 网络抖动 >8t 会把"按住"打断成单击（丢连发）；反之松开后 8t 内再按会被当成同一个"按住" | 代码：`GunKit.java:131-136` |
| 5 | 一切"按住"语义都是**概率性**的，依赖客户端 use 包节奏；作者写明"若实机仍偏差，下一步只能上 ProtocolLib" | `007.md:22`、`006.md:57-58` |
| 6 | 死亡/旁观时 `cast` 有闸门（`GunKit.java:112-115`），但**窗口不会立刻清**（靠 `onRespawn`），死后 6t 内仍有 `tick` 尝试——只是 `tryFire` 被 `isDead` 拦在 `tick` 入口，实际无害 | `GunKit.java:156-158` |

---

## 4. 开火与命中

### 4.1 `ArrowShots`：射箭唯一入口

```java
// battle/ArrowShots.java:53-80（关键 6 行）
spawn.setDirection(aim);                                   // 先让生成点朝向 = 速度方向
Arrow arrow = world.spawnArrow(spawn, aim, (float) Math.max(0.05, speed), 0.0f, Arrow.class);
arrow.setShooter(shooter);
arrow.setDamage(Math.max(0.0, vanillaDamage));             // 插件算伤害时传 0.1
arrow.setGravity(true);
arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
if (pierceLevel > 0) arrow.setPierceLevel(pierceLevel);
```

| 参数 | 值 | 理由 / 出处 |
|---|---|---|
| 生成点 | `player.getEyeLocation().add(0, -0.25, 0)`（`GunKit.java:686-689`） | 直接用眼睛位置会"从头顶飞出"（D-015，`docs/05-开放问题.md:205`） |
| `spawnArrow` 的 speed | 3.15（`VANILLA_ARROW_SPEED`，`ArrowShots.java:35`）；穿甲弹用 15（`GunKit.java:456-457`），钩锁箭 2.2（`GunKit.java:675-676`），麻醉镖 2.2（`SnakeOilKit.java:160-161`） | 3.15 = 原版弩箭初速，与 MI `CrossbowShotService` 同值 |
| spread | **0.0f** | 没有散布（PvP 需求会要） |
| 重力 | `true` | 有下坠，但**没有**任何自定义弹道/风偏 |
| pickup | `CREATIVE_ONLY` | 技能箭不该被捡走 |
| 原版伤害 | 0.1（`PLACEHOLDER_DAMAGE`，`ArrowShots.java:38`） | 防双重结算（MI 同口径） |
| 穿透 | 由调用方给：穿甲弹 10（`GunKit.java:457`），钩锁 0，麻醉 0 | — |
| 击退 | **没有 API**，靠伤害事件本身（§4.4） | — |

> **为什么不能 `spawn(Arrow.class)+setVelocity`**：实体记录的 rotation 与速度方向不同步，箭会斜着飞。作者原话写在类注释里（`ArrowShots.java:15-18`），并对应用户的一句话需求"之前的完全是在重复造轮子还造的不好"（`docs/dev-log/2026-12-07-001-…:22`）。
> 这一条是**McGO 必须照抄**的：`docs/dev-log/2026-12-07-001-…:113` 还留了个尾巴——"箭速从 5.75 改为 3.15 后的手感待实机"。

### 4.2 怎么防原版弩"多打一发 / 多重射击"

按"三层防线"读代码，**只有前两层是有意的**：

| 层 | 手段 | 位置 | 有效性 |
|---|---|---|---|
| ① 无附魔 | `GunItem` 从不 `addEnchantment` ⇒ 没有 `MULTISHOT` / `PIERCING` | `GunItem.java:29-45` | 稳 |
| ② 伤害占位 | 真实箭 `setDamage(0.1)`，伤害由插件重算 | `ArrowShots.java:38,73`；`MatchCombat.java:299-309` | 稳（但只对"玩家→怪"生效） |
| ③ 取消右键 | `PlayerInteractEvent` 一律 `setCancelled(true)`（RIGHT_CLICK 决策就是 cancel） | `InputRouter.java:108`；`GuardianInputListener.java:86-102` | **有条件**：闸门状态（菜单/旁观/死亡/**创造模式**）下 `InputRouter` 返回 `IGNORE, cancel=false`（`InputRouter.java:100-102`），此时原版弩会真的把"展示箭"射出去 |

**没有 `EntityShootBowEvent` 监听**（全仓库 grep 无命中）。也就是说：
- 原版那一发唯一的屏障是"右键事件被取消"；
- 一旦有人（别的插件）把取消解掉，或玩家在创造模式里用插件发的弩，就会射出一支**普通箭**（展示箭是货真价实的 `ItemStack(Material.ARROW)`，`GunItem.java:111`）；
- 同 tick 里 `GunKit` 自己也算了一发 ⇒ 双发 + 一支真箭。

> **McGO 必做**：加 `EntityShootBowEvent`（或 `ProjectileLaunchEvent`）检查"射手手持的弩带 gun PDC ⇒ `event.setCancelled(true)`"，作为最后一道闸。这是我从代码推出来的结论，Anomaly 里**没有**这一层。

### 4.3 两条命中结算路径（结构差异很大）

**路径 A：无实体（水晶 / 龙息 / 声呐）—— 立即结算**

`crystalShot`（`GunKit.java:382-437`）：

```java
// 1) 先算墙：命中点之前的部分才允许穿
RayTraceResult block = player.getWorld().rayTraceBlocks(eye, look, range);   // range 硬编码 64
double wall = block != null ? eye.toVector().distance(block.getHitPosition()) : range;

// 2a) 不穿透：单目标射线（半径 0.5 的容错）
RayTraceResult hit = world.rayTraceEntities(eye, look, wall, 0.5, e -> e instanceof LivingEntity l
        && l != player && isOurMonster(l));
boolean head = hit.getHitPosition().getY() >= mob.getEyeLocation().getY();    // 爆头判定
damageCrystal(...);

// 2b) 穿透：自己收集"墙前的所有敌人"，按视线投影距离排序，±0.65 格容错
for (Entity e : player.getNearbyEntities(range, range, range)) { ... }
// 命中高度用包围盒射线重算（注释解释：穿透没有 ProjectileHitEvent 的 hitPosition）
var boxHit = mob.getBoundingBox().rayTrace(eye.toVector(), look, range);
```

- 优点：不生成实体、不吃原版箭伤、不吃其它插件的弹射物逻辑、延迟 0。
- 缺点：**没有真正的飞行时间**（瞬时命中，狙击没手感）；`range` 硬编码 64 而不是配置；`rayTraceEntities` 的 0.5 半径是"准星辅助"，PvP 会被骂。
- 龙息是"锥形 + 逐实体判定 + 点燃 + 击退"（`GunKit.java:344-380`），`getNearbyEntities(8,8,8)` + 点积判半角。

**路径 B：真实箭（穿甲/钩锁/麻醉镖）—— 事件结算**

`piercingShot`（`GunKit.java:453-466`）把**伤害参数写进箭的 PDC**，不写 `skillProjectile`：

```java
Arrow arrow = ArrowShots.fire(projectileOrigin(player), look, 15.0, player,
        ArrowShots.PLACEHOLDER_DAMAGE, 10);
arrow.getPersistentDataContainer().set(tags.gunCoefficient, DOUBLE, coefficient);
arrow.getPersistentDataContainer().set(tags.gunHeadshot,    DOUBLE, headshot);
```

由 `MatchCombat.handlePlayerToMonster` 消费（`MatchCombat.java:296-309`）：

```java
// 赫菲斯托斯的箭：系数/倍率在弹射物 PDC 上，不走 trackProjectile
if (event.getDamager() instanceof Projectile p
        && p.getPersistentDataContainer().has(tags.gunCoefficient, DOUBLE)) {
    gunArrow = true;
    coefficient = p.getPersistentDataContainer().getOrDefault(tags.gunCoefficient, DOUBLE, coefficient);
    gunHeadshot = p.getLocation().getY() >= victim.getEyeLocation().getY();   // ← 有问题的爆头判定
    if (gunHeadshot) flatMultiplier = p.getPersistentDataContainer()
            .getOrDefault(tags.gunHeadshot, DOUBLE, 1.0);
}
```

> **两条路径的 `skillProjectile` 语义完全不同，别混**：
> - 走 `trackProjectile`（`MatchSkills.java:501-508`）的弹射物会被 `handleProjectileHit` 在**第一次命中时 remove**（`MatchSkills.java:530,548-550`），并且 `isNonDamagingSkillProjectile` 会**取消它的一切原版伤害**（`MatchSkills.java:484-487`、`MatchCombat.java:271-275`）。所以它天生"只能命中一个目标、且不造成箭伤"。
> - 走 `gunCoefficient` 的箭**必须不登记**，否则穿甲/穿透多目标就没了（代码注释明写这一点，`MatchCombat.java:297-298`）。
> - McGO 若做"穿透多人的狙击"，照 B 方案；若要"命中即消失的麻醉镖"，照 A 的登记方案。

### 4.4 击退：只有无实体路径能取消

```java
// GunKit.java:439-451
private void damageCrystal(Player player, LivingEntity mob, double coefficient, double headshot, boolean head) {
    boolean headshotHit = head && headshot > 1.0;
    Vector before = spec.noKnockback() ? mob.getVelocity() : null;     // ① 打之前存速度
    combat.applySkillDamage(player, mob, coefficient * (headshotHit ? headshot : 1.0));
    if (before != null && mob.isValid() && !mob.isDead()) {
        mob.setVelocity(before);                                        // ② 打之后写回去
    }
    playCritHit(player, mob);
    if (headshotHit) playHeadshot(player, mob);
}
```

- 为什么必须"先存后还原"：`applySkillDamage` 走的是 `victim.damage(damage, player)`（`MatchCombat.java:429`），**故意走原版**以获得红闪/击退/死亡归因（D-012，`docs/05-开放问题.md:202`）；击退是原版伤害的副作用，只能在之后覆盖。
- 同一手法用于 DoT：`applyDotDamage` 前后存/还速度（`MatchCombat.java:482-491`）。
- **真实箭的击退没有取消手段**（没有 `no-knockback` 分支）。McGO 若要让"连发枪不推人"，只能在 `EntityDamageByEntityEvent` 里把受害者速度记账后下一 tick 还原——比 Anomaly 的"同一 tick 内还原"更脏，注意别把玩家的自主位移抹掉。

### 4.5 伤害公式（这条链是 PvE 专属）

`MatchCombat.applySkillDamage`（`MatchCombat.java:399-452`）：

```
damage = DamageMath.baseDamage(panel.attack() + skills.attackBonus(player),
                               coefficient * skills.attackMultiplier(player), 0.0)
         × skills.damageMultiplier(player, victim, spell)      // 职业被动（灰烬：眩晕 ×2）
         × skills.damageTakenMultiplier(victim)                // 声呐 +100%
```

真实箭那条（`MatchCombat.java:310-316`）：

```
damage = baseDamage(panel.attack() + attackBonus, attackMultiplier × coefficient, 0.0)
         × damageMultiplier(player, victim, false)
         × flatMultiplier        // ← 爆头倍率（来自箭 PDC）
         × damageTakenMultiplier(victim)
```

- **`flatMultiplier` 只对真实箭生效**；水晶弹的爆头倍率是直接乘进 `coefficient` 的（`GunKit.java:443`）。两条路径的爆头实现不一致。
- 近战蓄力乘区（`0.2 + f²×0.8`）**只对 `damager instanceof Player` 生效**（`MatchCombat.java:321-332`），箭和技能不吃——这条对 PvP 是重要的正例（枪不该吃攻击冷却）。
- 每次技能伤害都会 `victim.setNoDamageTicks(0)`（`MatchCombat.java:426`）——**这是连发能打出伤害的前提**，否则原版 10t 受伤无敌会把 10 发/秒砍成 2 发/秒（`docs/dev-log/2026-12-07-004-…:38`）。它同时也是"清怪物受伤冷却"这个越权动作，PvP 里会给玩家 0 无敌帧，需要考虑 TTK 与手感。

---

## 5. 爆头

### 5.1 代码里一共 4 套判定，阈值互不相同

| # | 场景 | 判定式 | 位置 |
|---|---|---|---|
| 1 | 水晶弹（不穿透） | `hitPosition.getY() >= mob.getEyeLocation().getY()` | `GunKit.java:395-396` |
| 2 | 水晶弹（穿透） | `boxHit.getHitPosition().getY() >= mob.getEyeLocation().getY() - 0.2` | `GunKit.java:423-425` |
| 3 | 真实箭 | `arrow.getLocation().getY() >= victim.getEyeLocation().getY()` | `MatchCombat.java:304` |
| 4 | 光束（蛇药激光等） | `hitY >= box.getMinY() + box.getHeight() * 0.65` | `BeamHandler.java:190` |

- 1/2 的差异（`-0.2` 容差）作者解释过：穿透路径拿不到 `ProjectileHitEvent` 的 hitPosition，只能用包围盒射线重算（`GunKit.java:422`、`docs/dev-log/2026-12-07-007-…:42-43`）。
- 3 是最脆的：用的是**箭实体在事件那一刻的坐标**，不是命中点。箭在命中 tick 可能已经进入目标体内或穿过去。
- 4 是唯一"用包围盒比例"的写法，也是唯一在 PvP 语境下合理的写法（与实体高度解耦，且对蹲下自动生效）。
- **`headshotMultiplier: 1.0` 时 `damageCrystal` 不判爆头**（`headshotHit = head && headshot > 1.0`，`GunKit.java:441`）——羽蛇就是靠这个"关掉爆头"的（`hephaestus_3_feather_serpent.yml:21`）。

### 5.2 蛇药激光的"眼睛高度"（任务里提到的那段）

真正在做"开镜 → 爆头"的是 `BeamHandler`，不是 `GunKit`：

```java
// battle/BeamHandler.java:189-191
double hitY = hit.getHitPosition().getY();
boolean headshot = hitY >= rawBox.getMinY() + rawBox.getHeight() * 0.65;
hits.add(new Hit(living, hit.getHitPosition().toLocation(world), distance, headshot, ally));
```

```java
// battle/BeamHandler.java:205-206（结算）
double coefficient = hit.headshot() ? damage.headshotCoefficient() : damage.enemyCoefficient();
// BeamHandler.java:98-100：开镜 1.0 / 爆头 2.0；未开镜 0.75 / 0.75
public static BeamDamage snake(boolean scoped) {
    return new BeamDamage(scoped ? 1.0 : 0.75, scoped ? 2.0 : 0.75, 1.0, false);
}
```

```java
// battle/BeamHandler.java:82-86：开镜同时把光束"变细"（radius 0.8 → 0.35）并改成穿透
public static BeamSpec snake(double range, boolean scoped) {
    return new BeamSpec(range, scoped ? 0.8 : 0.35, scoped, 0.35, 0.5, 0.3,
            Palette.amethyst(), Sound.ENTITY_ARROW_HIT,
            scoped ? Sound.ENTITY_ARROW_HIT_PLAYER : null, 0.9f, 1.2f);
}
```

> 注意：`scoped ? 0.8 : 0.35` 是 **radius**，不是角度；开镜时反而更粗（0.8 格容错）但可穿透。写反了也不会崩——这是个容易误读的地方。

### 5.3 PvP 里用 `ProjectileHitEvent#getHitLocation` + 包围盒做爆头，可行吗？

**先说硬事实：这个方法在 Paper 26.2 不存在。** javap 实测（`paper-api-26.2.build.121-stable.jar`，即 `AGENTS.md` §1 声明的目标 API 版本；McGO 目前还没有 `pom.xml`，版本以 AGENTS.md 为准）：

```text
public class org.bukkit.event.entity.ProjectileHitEvent extends EntityEvent implements Cancellable {
  public Entity getHitEntity();
  public Block getHitBlock();
  public BlockFace getHitBlockFace();
  public boolean isCancelled();  public void setCancelled(boolean);
  // 没有 getHitLocation()
}
```

可用替代（按精度排序）：

| 方案 | 做法 | 精度 | 代价 |
|---|---|---|---|
| A | 自己记账"上一 tick 的箭位置"，命中时对 `victim.getBoundingBox()` 做 `rayTrace(prev, dir, len)` | 高（段-盒解析交，`BoundingBox#rayTrace` 存在，`GunKit.java:423` 已在用） | 每支箭每 tick 一次存位置（一个 `Map<UUID, Location>`），需要清理账本 |
| B | `projectile.getLocation()` 与受害者盒做 `contains` / 取 Y | 低（见下） | 零 |
| C | 不用实体箭，走 Anomaly 的"路径 A"即时射线 | 最高（`rayTraceEntities` 直接给 hitPosition） | 没有飞行时间，狙击没手感 |

**误差量化（这是关键结论）**：`ArrowShots.VANILLA_ARROW_SPEED = 3.15` 格/tick。
- 玩家身宽 **0.6** 格、高 1.8 格、站立眼高 1.62 格；
- 一 tick 箭走 **3.15 格 ≈ 5.25 个身宽**；
- ⇒ **任何"用箭当前坐标判 Y"的方法，其空间粒度都是 3 格量级**，比整个头（约 0.5 格）大 6 倍。方案 B 在数学上就不可能准，实际表现是"有时莫名其妙爆头/有时打头不爆"。
- 再加上 20 TPS 服务端 + 客户端插值（~100 ms），对手在服务端记录的位置与你屏幕上看到的位置差 0.1~0.5 格（走路 0.2 格/tick 量级），**方案 A 的真实误差主要来自延迟而不是几何**。
- 结论：**PvP 想做"打头才算爆头"，只有方案 A（段-盒求交）或方案 C（即时射线）两条路**；方案 B（现在 Anomaly 真实箭用的那条，`MatchCombat.java:304`）不要抄。
- 另一个坑：`ProjectileHitEvent` 与 `EntityDamageByEntityEvent` 的**顺序**。Anomaly 在伤害事件里判爆头（`MatchCombat.java:304`），而命中事件在 `SkillProjectileListener`（`listener/SkillProjectileListener.java:26-33`）里也会到——两者顺序不保证，所以"在 hit 事件里打标记、在 damage 事件里读标记"这种写法有竞态风险。McGO 应在**一个**入口里定爆头，另一个只做特效。

**爆头区域怎么定（建议）**：别用 `eyeY`。用 `box.getMinY() + box.getHeight() - 0.35`（≈ 头高 0.35 格）作为下界，或直接 `BeamHandler` 的 `0.65` 比例（`BeamHandler.java:190`）。0.65 这个比例对 1.8 高玩家 = 头上 0.63 格，接近"头 + 脖子"，是四个方案里唯一被实机跑过的（蛇药开镜爆头，`docs/12:159` 用户已确认）。

---

## 6. 开镜（scope）

### 6.1 现在的实现（Q-063 定稿版）

```java
// battle/skill/SnakeOilKit.java:273-295
public boolean toggleScope(Player player) {
    UUID uuid = player.getUniqueId();
    if (scoped.remove(uuid)) {                          // 已开镜 ⇒ 收镜
        setCrossbowCharged(player, false);              // 卸膛（清 charged_projectiles）
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.playSound(..., Sound.ITEM_CROSSBOW_LOADING_MIDDLE, 0.8f, 0.8f);
        return false;
    }
    if (player.getInventory().getItemInMainHand().getType() != Material.CROSSBOW) return false;  // 必须手持弩
    scoped.add(uuid);
    setCrossbowCharged(player, true);                   // 上膛（放一支展示箭）
    // Q-074/Q-082（2026-11-23）：用户要求 20 级 → 改为 255 级（amplifier 254），
    // 服务端没有 FOV API，只能靠极高缓慢碰碰运气。
    player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
            PotionEffect.INFINITE_DURATION, 254, false, false));
    player.playSound(..., Sound.ITEM_CROSSBOW_LOADING_END, 1.0f, 1.0f);
    return true;
}
```

配套：

| 元素 | 实现 | 位置 |
|---|---|---|
| 开镜状态 | `Set<UUID> scoped`（内存，不落盘） | `SnakeOilKit.java:72` |
| 状态查询 | `isScoping()` 额外要求"主手仍是 CROSSBOW" | `SnakeOilKit.java:263-266` |
| 上膛视觉 | `CrossbowMeta#setChargedProjectiles(List.of(new ItemStack(Material.ARROW)))` | `SnakeOilKit.java:297-308` |
| 右键入口 | `GuardianInputListener` 特判蛇药：`toggleSnakeScope` + **`event.setCancelled(true)` 阻止原版弩上膛/射击** | `listener/GuardianInputListener.java:92-101` |
| 备用开火键 | **按住右键 + 轻按 Shift**（`PlayerToggleSneakEvent`）→ `castBasicAttack` | `GuardianInputListener.java:117-128` |
| 开镜收益 | 光束 0.75→**1.0**、爆头 0.75→**2.0**、可穿透、命中音换成 `ARROW_HIT_PLAYER` | `BeamHandler.java:82-100` |
| 死亡/收尾 | `onRespawn`/`cleanup` 里摘缓慢 + 卸膛 | `SnakeOilKit.java:385-405` |

**"缓慢等级"到底填多少**：`amplifier 254` = 显示"缓慢 255"。历史上依次是 **V（4）→ 20（19）→ 255（254）**，见 §6.2。

### 6.2 演进史（这条线是本项目最有价值的"踩坑链"）

| 版本 | 做法 | 结果 | 来源 |
|---|---|---|---|
| 最初 | 右键用**望远镜**（SPYGLASS），按住右键 = 开镜 | 客户端按住右键用望远镜时**不发左键包/右键包** ⇒ 开镜后完全不能开火 | `docs/05-开放问题.md:221`；日志证据 `docs/archive/handover/2026-11-18-第十九批开镜左键与Boss站定交接.md:12`（"只有 `开镜 false` 的激光，没有一条 `开镜 true`"） |
| 第十九批 | 补救：**按住右键 + 轻按 Shift** 开火；左键路径全保留；`RANGE 16→128` | 可用但反人类 | 同上 `:12`；`listener/GuardianInputListener.java:117-128` 就是这段遗留 |
| 第二十批 | 改"点按开镜"：`startUsingItem(HAND)` / `clearActiveItem()`，判定不再依赖 `hasActiveItem` | 右键松开后左键能到了；但 `startUsingItem` 只是服务端 active-item 状态，**客户端 FOV 是否保持待确认** | `docs/dev-log/2026-11-22-047-点按开镜与终极BossBar.md:20,36-37` |
| Q-063（第二十一批） | **彻底抛弃望远镜**：主手换弩，右键切换"上膛/卸膛" + 缓慢 V，左键 100%/爆头 200% | 用户 2026-11-22 **实机确认通过** | `docs/05-开放问题.md:226`；`docs/12-实机冒烟清单.md:159`（1.135 ✅） |
| Q-074 | 缓慢 V 不够，用户要求"20 级" | `amplifier 19` | `docs/05-开放问题.md:245` |
| Q-082 | 用户选方案 A：「改缓慢 255 也许有些许作用」 | `amplifier 254`；**不引入 ProtocolLib** | `docs/05-开放问题.md:258`；`docs/dev-log/2026-11-23-004-…:7` |
| 收尾 | 仍列为已知缺陷 | 「服务端无真 FOV API；按用户选 A，只有缓慢 255」 | `docs/dev-log/2026-11-27-001-验收收尾.md:44`；`docs/handover/2026-11-27-第三十批验收收尾交接.md:45` |

### 6.3 观感与限制（能确定的部分）

**能确定：**
- **没有真 FOV**。Paper 26.2 没有改客户端 FOV 的 API（`docs/dev-log/2026-11-23-003-第二批修正与新地图.md:41-43`），作者给的三条路是：A 保持缓慢 / B 开镜换真望远镜（真 FOV 但左键失效）/ C 加 ProtocolLib 类依赖（需用户批准）。
- `SLOWNESS 255` 除 FOV 外**还会把移动速度压到接近 0**——这是开镜的隐性代价（`toggleScope` 没做任何速度补偿，`SnakeOilKit.java:291-292`）。Anomaly 是 PvE 蹲点打靶所以能接受；**PvP 里开镜不能移动基本等于不能玩**，这条必须重做。
- 开镜状态是**纯服务端 flag**，客户端看不到"我在开镜"的任何 UI（除了缓慢带来的视角抖动/畸变和弩的上膛贴图）。
- `isScoping` 要求主手仍是弩（`SnakeOilKit.java:263-266`），所以切物品会自动"逻辑收镜"，但**缓慢效果不会被摘**——只有 `toggleScope`/`onRespawn`/`cleanup` 才摘（`SnakeOilKit.java:278-282,385-405`）。这是个可复现的状态泄漏：开镜 → 切到别的物品 → 缓慢永久挂到死亡/退出。

**不能确定（作者也没验）：**
- 缓慢 255 到底能不能让 FOV 变小、观感是否可接受（`docs/12:190` 仍是 ⚪；`docs/dev-log/2026-11-23-004-…:29`「蛇药 255 级缓慢是否真的改善 FOV 需实机看」）。
- 开镜时"上膛的弩"是否会让客户端播放弩的充能动画/音效。

### 6.4 文档里的实测记录（只有一条真机确认）

- ✅ **唯一确认**：1.135「蛇药右键 → 弩上膛 + 缓慢 + 再右键卸膛 + 左键 100%/爆头 200%」= 用户 2026-11-22 确认（`docs/12-实机冒烟清单.md:159`）。
- ⚪ **未确认**：1.166「缓慢 255 能否让 FOV 变小」（`docs/12:190`）、1.148「缓慢 20 级 FOV 明显变小」（`docs/12:172`）。
- 另外 1.127「开镜后左键/Shift 备用开火」也是 ⚪（`docs/12:151`）。

> 也就是说：**"开镜后能打、伤害对"是验过的；"开镜看起来像开镜"从来没验过。**

---

### 6.5 与 `research/02`（MI 侧）的对照：两条"发射"路线

同目录 `02-crossbow-and-ic.md` 摸的是 MCZJUMagicItems 原版工匠弩，结论和我这份互补，**两条路线必须二选一，别混**：

| 维度 | MI 路线（`02` §2/§4） | Anomaly 路线（本文 §4） |
|---|---|---|
| 扳机 | **放行原版**：`PlayerInteractEvent` 不取消 → 原版弩真的射出一发 → `EntityShootBowEvent` 里 `ProjectileHandle.replace()` 换成自己的弹射物（`02:36,61,106`） | **掐死原版**：右键 `setCancelled(true)` → 自己 `spawnArrow`（`ArrowShots`） |
| 客户端表现 | 保留原版弩的抬手/射击动画与音效 | 只剩 `charged_projectiles` 的静态"已上膛"外观 |
| 按住重复包 | 按"同一次按住"**吞掉**（`HOLD_REPEAT_TICKS≈4`），用来"临时卸膛 + 补膛"，所以是点射（`02:402-439`） | 当**心跳**用，用来续 `holdUntil` 窗口 → 连发（本文 §3） |
| 多发风险 | 必须靠 `EntityShootBowEvent` 兜底，否则一次按下多一支箭 | 只要右键被取消就没有原版箭；但**没有** `EntityShootBowEvent` 兜底（本文 §4.2 的洞） |
| 爆头 | 有现成 `ArcherCombatService`，但用的是 `getLocation()+height/2`，"不能拿它做爆头"（`02:556,623`） | 自己写了 4 套阈值（本文 §5.1），真实箭那条同样不可靠 |

> **给 McGO 的取舍**：要"最像原版弩"（动画/音效/`Multishot` 之类未来扩展）就走 MI 路线；要"完全可控的连发节奏"就走 Anomaly 路线。**Anomaly 路线 + 补一个 `EntityShootBowEvent` 兜底** 是我推荐的组合（成本 20 行，把 §4.2 的洞堵死）。

---

## 7. 换弹 / 装填

### 7.1 入口

| 触发 | 路径 | 位置 |
|---|---|---|
| **F 键** | `PlayerSwapHandItemsEvent` → `InputRouter.SWAP_HAND`（cancel=true 防真换手）→ `castSkill("swap-hand")` → `GunKit.cast` 的 `swap-hand` 分支 → `startReload` | `GuardianInputListener.java:176-179`；`InputRouter.java:112`；`GunKit.java:142-145` |
| **右键（空匣）** | `tryFire` 发现 `loaded <= 0` 直接 `startReload` | `GunKit.java:218-222` |
| 技能借道 | 无 | — |

### 7.2 逐发/分批装填（泵动式）

```java
// GunKit.java:242-291
protected boolean startReload(Player player) {
    if (spec == null || reloading || loaded >= spec.capacity()) {
        if (loaded >= spec.capacity()) actionBar(player, "gun.full");
        return false;
    }
    reloading = true; reloadStartTick = skills.nowTicks(); reloadBase = loaded;
    playReloadSound(player);                       // ITEM_CROSSBOW_LOADING_MIDDLE
    actionBar(player, "gun.reload-start", ...);
    return true;
}

private void tickReload(Player player) {
    if (!holdsGun(player)) { reloading = false; actionBar(player, "gun.reload-cancelled"); return; }  // 切物品取消
    int batch = Math.max(1, spec.reloadBatch());
    int interval = Math.max(1, spec.reloadIntervalTicks());
    long elapsed = skills.nowTicks() - reloadStartTick;
    int batches = (int) (elapsed / interval);
    int target = Math.min(spec.capacity(), reloadBase + batches * batch);   // ★ 幂等式推进，不累加
    if (target > loaded) {
        loaded = target;
        playReloadSound(player);                   // 每批一声
        refreshGun(player);                        // 刷 Lore + 上膛展示
        actionBar(player, "gun.reload-progress", ...);
    }
    int remainingUnits = Math.max(0, spec.capacity() - reloadBase);
    int fullTicks = Math.max(interval, (int) Math.ceil(remainingUnits / (double) batch) * interval);
    if (loaded >= spec.capacity() || (elapsed >= fullTicks && reloadBase < spec.capacity())) {
        loaded = spec.capacity(); reloading = false; refreshGun(player);
        player.playSound(..., Sound.ITEM_CROSSBOW_LOADING_END, 1.0f, 1.0f);
        actionBar(player, "gun.reload-done", ...);
    }
}
```

设计要点（值得抄）：
- **用"elapsed / interval × batch"算目标值，而不是每 tick `loaded++`**。这样掉 tick / 卡顿不会丢装填进度，且天然幂等。
- `reloadBase` 记"开始装填时已有几发"，所以**打断后再次装填不会清零**。
- 每批一声 `ITEM_CROSSBOW_LOADING_MIDDLE` → 天然做出"咔、咔、咔"的泵动节奏；完成一声 `ITEM_CROSSBOW_LOADING_END`。
- 装填中受伤减伤是**职业被动**，不在 GunKit 里：铝热剂 `incomingDamageMultiplier() = isReloading() ? 0.2 : 1.0`（`ThermiteKit.java:116-119`）+ `passive: reload-guard`（`hephaestus_0_thermite.yml:48-50`）。

各职业装填参数：

| 职业 | batch / interval | 满弹耗时 | 来源 |
|---|---|---|---|
| 铝热剂 | 1 发 / 3t，共 8 发 | 24 t | `hephaestus_0_thermite.yml:33-35` |
| 灰烬 | 3 发 / 2t，共 30 发 | 20 t | `hephaestus_1_ash.yml:28-30` |
| 守夜人 | 1 发 / 4t，共 5 发 | 20 t | `hephaestus_2_nightwatch.yml:27-29` |
| 羽蛇 | 25 发 / 6t，共 100 发 | 24 t | `hephaestus_3_feather_serpent.yml:26-28` |

> 有意思的是：**所有职业都故意把满弹时间做成 ~20-24 t（1~1.2 秒）**，靠"批量 × 间隔"而不是"逐发"。真正"逐发泵动"只有铝热剂（1 发 / 3t）。

### 7.3 "装填动画"其实没有

- **没有** `player.startUsingItem()`、没有 `setActiveItem`、没有弩的充能动画（那是 `SnakeOilKit` 开镜才用的手法，`SnakeOilKit.java:297-308` 也只改物品 meta，不是 active-item）。
- 唯一的"视觉装填"是两处：
  1. `CrossbowMeta#setChargedProjectiles` —— 每装满一批就把 Lore 的 `n/cap` 和"弩看起来上膛了"刷新一次（`GunItem.java:48-71`）；
  2. **音效**节奏（每批 `LOADING_MIDDLE`，完成 `LOADING_END`）。
- actionbar 三段文案：`gun.reload-start` / `gun.reload-progress` / `gun.reload-done`（`messages.yml:158-163`）。
- 灰烬/羽蛇把装填音覆盖成 `BLOCK_STONE_BUTTON_CLICK_ON`（`AshKit.java:92-95`），更像"上弹匣"。

> **McGO 若要做换弹动画**，这里是空白：Anomaly 的"动画"= Lore 刷新 + 音效。PvP 需要至少"屏幕下方进度条 + 换弹时不能开火 + 移速惩罚"，全部要新写。

---

## 8. 弹道表现（拖尾 / 命中 / 音效）

### 8.1 拖尾

| 弹种 | 拖尾 | 代码 |
|---|---|---|
| 水晶弹 | **一次性画完整条射线**：从眼睛到命中点，每 0.6 格一颗 `Particle.DUST`（紫 `0xB57BFF`，size 1.2） | `GunKit.java:430-433` + `drawBeam` `GunKit.java:757-771` |
| 龙息 | 沿视线 10 个采样点，每点 4 颗 `DRAGON_BREATH` | `GunKit.java:373-377` |
| 声呐 | 每 0.8 格 `SCULK_SOUL` 1 颗，每 8 格补一个 `SONIC_BOOM` | `GunKit.java:493-499` |
| 冰霜（雪球） | 无拖尾，只有命中爆开 | `GunKit.java:597-626` |
| 钩锁箭 | **每 tick** 在箭位置撒 2 颗金色 `DUST`（`0xFFD700`）—— 唯一"真·持续拖尾" | `NightwatchKit.java:112-124` |
| 蛇药激光 | `BeamHandler` 模板：每 0.35 格 `DUST` 双色 + `END_ROD`，可选 `DRAGON_BREATH` | `BeamHandler.java:214-237` |

> 值得抄的是 `BeamHandler` 的"模板化"：颜色/步长/音效/是否穿透/是否加 END_ROD 全在 `BeamSpec` 里，`Palette` 给主/副色（`BeamHandler.java:44-87`）。McGO 若有多把"能量枪"，这个抽象可以直接用。
> **26.2 的坑**：`DRAGON_BREATH` 的数据类型是 `Float`，7 参重载会抛 `IllegalArgumentException: missing required data class java.lang.Float`，必须传 `1.0f` 作为 data（`BeamHandler.java:229-233`，`docs/dev-log/2026-11-26-003-DRAGON_BREATH-Float.md`）。

### 8.2 命中爆开

| 场景 | 粒子 | 音效 | 代码 |
|---|---|---|---|
| 水晶弹命中（含打墙） | `Particle.BLOCK` ×18，`AMETHYST_BLOCK` 数据 | `BLOCK_AMETHYST_BLOCK_BREAK` 1.0/1.4 | `GunKit.java:434-436` |
| 打中敌人 | 无额外粒子（只有音效） | `ENTITY_PLAYER_ATTACK_CRIT` **射手 + 受击者各一次** | `GunKit.java:746-750` |
| 爆头 | 无粒子 | `ENTITY_ARROW_HIT_PLAYER` 1.0/1.4（只给射手） | `GunKit.java:752-755` |
| 冰霜爆开 | 64 点**黄金螺旋**球面 `SNOWFLAKE` + 每 3 点一块 `ICE` 的 `BLOCK` | `ENTITY_CREAKING_DEATH`（点 + 射手）+ `BLOCK_GLASS_BREAK` | `GunKit.java:610-625` |
| 榴弹爆炸 | `EXPLOSION` 1 + `FLAME` 30 | `ENTITY_GENERIC_EXPLODE` 1.0/0.8 | `GunKit.java:578-580` |
| 闪光弹 | `END_ROD` 30 | `ITEM_TRIDENT_RETURN` 1.0/1.6 | `GunKit.java:649-650` |
| 钩锁命中 | 无 | `FISHING_BOBBER_RETRIEVE` | `NightwatchKit.java:127-132` |

> **黄金螺旋球面**（`GunKit.java:610-622`）是抄 MI `frost_ammo` 的 `frostBurst`，做球形范围特效可以直接搬，比自己 `for θ,φ` 双循环均匀得多。

### 8.3 音效：那条"低音量爆炸声替代原版弩音"

```java
// GunKit.java:729-740
protected void playFireSound(Player player, GunAmmo ammo) {
    switch (ammo) {
        case PIERCING -> player.playSound(..., Sound.ENTITY_ARROW_SHOOT, 1.0f, 1.0f);
        case FROST    -> player.playSound(..., Sound.ENTITY_SNOWBALL_THROW, 1.0f, 1.0f);
        case EXPLOSIVE-> player.playSound(..., Sound.ENTITY_GHAST_SHOOT, 1.0f, 1.2f);
        case WIND     -> player.playSound(..., Sound.ENTITY_BREEZE_CHARGE, 1.0f, 1.0f);
        // 灰烬/羽蛇/守夜人：低音量爆炸声，替代原版弩音（2026-12-07）。
        case CRYSTAL  -> player.playSound(player.getLocation(),
                Sound.ENTITY_GENERIC_EXPLODE, 0.35f, 1.6f);
        default -> player.playSound(..., Sound.ITEM_CROSSBOW_SHOOT, 0.9f, 1.1f);
    }
}
```

- **"低音量"= volume 0.35、"高音调" = pitch 1.6**：把爆炸声压成"短促的噗"，避开原版 `ITEM_CROSSBOW_SHOOT` 的"嘣"。
- 出处是用户第 5 条需求（发射音），落地记录在 `docs/dev-log/2026-12-07-007-…:51-53`：「灰烬 / 羽蛇 / 守夜人的水晶弹发射音：`entity.generic.explode`，音量 **0.35**」。
- 同一文档 `:54-59` 记了"所有爆头音统一 `entity.arrow.hit_player`"，涉及 4 处（`GunKit`、`BeamHandler`、`LichKit`、`MatchCombat`）。
- 演进过程中翻过一次车：第二轮先改成"木质压力板 `block.wooden_pressure_plate.click_on`"（`docs/dev-log/2026-12-07-005-…:49`），第三轮才换成低音量爆炸（`007.md:53`）。`005` 里写的"爆头补 `entity.player.levelup`"也在第三轮被改成 `arrow.hit_player`。
- **所有音效都只对本人/范围内玩家播放**，没有 `playSound` 广播给全服（符合 Q-067 的口径：世界音效 + 释放者本人各播一遍）。

---

## 9. 投掷物

### 9.1 清单（没有烟雾弹）

| 投掷物 | 实体 | PDC kind | 结算 | 代码 |
|---|---|---|---|---|
| **闪光弹**（灰烬 Q） | `ThrownPotion`（白染色） | `gun_flash` | `PotionSplashEvent` → 8 格内怪物 `stunMonster(200)` | `GunKit.java:654-670`、`636-652` |
| **生化手雷**（蛇药 F） | `ThrownPotion`（绿染色） | `grenade` | `PotionSplashEvent` → 4 格敌人 75% + 虚弱 + 禁疗；友军治疗 + 生命恢复 II | `SnakeOilKit.java:171-195`、`212-240` |
| **冰霜弹**（守夜人左键） | `Snowball` | `gun_frost` | `ProjectileHitEvent` → 球面缓慢 II 8s + 冻结 + 发光 | `GunKit.java:522-534`、`597-626` |
| **爆破弹**（灰烬左键） | `LargeFireball` | `gun_grenade` | `ProjectileHitEvent` → 4 格 600% | `GunKit.java:536-549`、`567-583` |
| **钩锁箭** | `Arrow`（速度 2.2） | `gun_grapple` | `ProjectileHitEvent` → 拉拽 20t | `GunKit.java:672-682`、`NightwatchKit.java:126-132` |
| **烟雾弹** | — | — | **不存在**（全仓库 `smoke/烟雾` 只命中怪盗抹除的 `Particle.SMOKE` 与文档里的日志文件名） | — |

### 9.2 闪光弹 = 眩晕，不是失明

```java
// GunKit.java:636-652
public void onPotionSplash(Player shooter, ThrownPotion potion, PotionSplashEvent event) {
    String kind = potion.getPersistentDataContainer().get(tags.skillProjectile, STRING);
    if (!"gun_flash".equals(kind)) return;
    Location center = potion.getLocation();
    for (Entity e : center.getWorld().getNearbyEntities(center, 8, 8, 8)) {
        if (e instanceof LivingEntity mob && isOurMonster(mob)) skills.stunMonster(mob, 200);
    }
    center.getWorld().spawnParticle(Particle.END_ROD, center, 30, 1, 1, 1, 0.05);
    center.getWorld().playSound(center, Sound.ITEM_TRIDENT_RETURN, 1.0f, 1.6f);
    plugin.debug("灰烬闪光弹：" + shooter.getName() + " 致盲 8 格");
}
```

- **"致盲"是日志里的措辞，实际效果是 `stunMonster`**（AI 关闭 + 头顶 3 个 ★ 绕圈，`MatchSkills.java:1178+`、`StunVisualEffect`）。**全程没有 `PotionEffectType.BLINDNESS`**（全仓库只有 `MatchCombat.java:563` 读别的怪的 `blind-hunter` 被动时才判断失明）。
- 为什么 PvE 能这么干：怪不需要"看不见"，只要"不打人"就等价于闪光。**PvP 里这招完全不可用**——玩家必须被真致盲（`BLINDNESS` 药水 / 客户端 title 遮挡 / 资源包），而 `BLINDNESS` 在 MC 里只是黑屏+不能疾跑，做不出"白屏 1.5 秒"。
- 投掷物**没有自定义反弹物理**：`ThrownPotion` / `Snowball` 全用原版重力与碰撞（`setVelocity(dir × 0.85~0.9)`，不再 `setY` 抬升）。Q-059 明确要求"投掷物抛射角随视角，全套逻辑模仿 MI 工匠弩"，做法是"删掉 `setY(0.28/0.22)`"（`docs/05-开放问题.md:222`、`docs/dev-log/2026-11-22-047-…:22`）。
- **一个必须知道的顺序坑**：`handleProjectileHit` 必须把 `ThrownPotion` **放过去**，否则它永远不落地、不爆：

```java
// MatchSkills.java:521-529
public void handleProjectileHit(ProjectileHitEvent event) {
    Projectile projectile = event.getEntity();
    if (!skillProjectiles.containsKey(projectile.getUniqueId())) return;
    // 喷溅药水必须留给 PotionSplashEvent 结算：这里先移除会让它永远不落地/不爆炸
    if (projectile instanceof ThrownPotion) return;
    skillProjectiles.remove(...); ...
}
```

- 药水的原版效果要**显式取消**：`handlePotionSplash` 里 `event.setCancelled(true)` 再走职业包（`MatchSkills.java:560`），否则会连原版药水效果一起生效。

---

## 10. 性能

### 10.1 任务组织

- **全局只有一个 1-tick 任务**：`MatchSkills.start()` → `runTaskTimer(plugin, this::tick, 1L, 1L)`（`MatchSkills.java:152-157`）。
- `tick()` 每 tick 做：`nowTicks++` → `tickSkillProjectiles()` → 终极 BossBar → 眩晕星星 → 每 20t 加充能 → 遍历所有 `PlayerCombatState` 推进冷却、调 `kit.tick()`（`MatchSkills.java:1022-1071`）。
- 开枪的"补射"就挂在 `kit.tick()` 里（`GunKit.java:163-165`），**没有 per-player 的 `runTaskTimer`**。这点是对的：40 人局也只有 1 个 task。
- 次级任务：只有复活（`runTaskLater`）、眩晕恢复、UI 等一次性 `runTaskLater`，且都登记了句柄以便 `stop()` 取消（铁律 14，`MatchCombat.java:918-940`）。

### 10.2 弹道追踪的数据结构

| 结构 | 类型 | 内容 | 位置 |
|---|---|---|---|
| `skillProjectiles` | `Map<UUID, Long>` | 弹射物 UUID → 到期 tick；每 tick 复制一份遍历（`List.copyOf`），过期或实体失效就 `remove()` | `MatchSkills.java:507,570-587` |
| 真实箭（枪） | **不登记** | 靠箭 PDC + 原版 despawn（~60s）+ `CREATIVE_ONLY` 拾取 | `GunKit.java:453-466` |
| 钩锁箭 | 单个 `UUID` 字段 | 只追一支，`grappleUntil` 限时 | `NightwatchKit.java:32-34` |
| 连发窗口/装填 | 4 个 `long` + 1 个 `boolean`，**每玩家一份**（kit 实例） | — | `GunKit.java:70-79` |

### 10.3 已知/可推的卡顿点

| # | 风险 | 量级 | 位置 |
|---|---|---|---|
| 1 | **拖尾粒子**：每发水晶弹画 `distance/0.6` 颗 DUST，射程上限 64 ⇒ 最多 ~107 颗/发；10 发/秒 ⇒ **~1000 颗/秒·人**。40 人局全员开火 ≈ 4 万颗/秒 | 高 | `GunKit.java:757-771`、`430-433` |
| 2 | **穿透水晶弹的实体扫描**：`getNearbyEntities(64,64,64)` = 128³ AABB，**每发一次**。守夜人 20t 一发还能接受；若 PvP 的 SMG 用穿透，10 发/秒就是 10 次/秒·人 | 高 | `GunKit.java:403` |
| 3 | `tickSkillProjectiles` 每 tick `List.copyOf(map)`：小 n 无所谓，但会持续产生垃圾 | 低 | `MatchSkills.java:571` |
| 4 | `Particle.BLOCK` ×18 / 冰霜 64 点球面 / 龙息 10×4 —— 单次爆发的尖峰 | 中 | `GunKit.java:434,610,373` |
| 5 | 每 tick 遍历**所有**玩家做冷却推进 + `kit.tick`，即使没开枪（`GunKit.tick` 里只有 `reloading`/窗口判断，本身很轻） | 低 | `MatchSkills.java:1038-1052` |
| 6 | 真实箭**没有账本**，靠原版 despawn；卡的箭（穿甲 10 插在墙上）会积累到 60s | 低-中 | — |

> 文档里**没有**任何 TPS/性能实测记录（`docs/` 全库没有 "TPS/timings/spark" 相关结论）。上表是我按代码推的量级，**不是实测**，用在 McGO 上要自己压测。

---

## 11. 可复用清单

### 11.1 直接搬（机制层，与 PvE 无耦合）

| 类/模式 | 路径 | 搬什么 | 改动量 |
|---|---|---|---|
| `ArrowShots` | `battle/ArrowShots.java`（81 行） | 整个文件。`spawnArrow` + 0.1 占位伤 + `CREATIVE_ONLY` + pierce 参数 | 0（改 `VANILLA_ARROW_SPEED` 看手感） |
| `GunAmmo` 枚举骨架 | `battle/gun/GunAmmo.java` | "弹种 id ↔ 行为"的分派结构 | 换枚举值 |
| `GunItem` | `battle/gun/GunItem.java`（120 行） | PDC 记账（class/ammo/capacity/loaded）+ `charged_projectiles` 上膛展示 + Lore 刷新 | 改 PDC 键名，加"武器 id"字段 |
| `GunSpec` | `battle/gun/GunSpec.java`（63 行） | record + 防御式 `from()` 解析 + 夹取 | **必须加字段**：伤害/弹丸数/爆头倍率/后坐力/散布/持枪移速 |
| **连发窗口** | `GunKit.java:74-79,126-140,154-167,210-234` | `holdMode/holdUntil/lastRightTick` + tick 补射 + 单一 `tryFire` 闸门 | 建议抽成 `policy/HoldWindow` 纯函数 + 单测 |
| **分批装填** | `GunKit.java:242-291` | "elapsed/interval×batch" 幂等推进 + 每批音效 + 切物品取消 | 可原样搬 |
| **速度存还式免击退** | `GunKit.java:439-451` | `Vector before = getVelocity(); damage; setVelocity(before)` | 可原样搬（对真实箭无效） |
| **黄金螺旋球形粒子** | `GunKit.java:610-622` | 球形范围特效的均匀采样 | 可原样搬 |
| `BeamHandler` 模板 | `battle/BeamHandler.java`（254 行） | 光束=方块截断+实体穿透+粒子+音效+伤害模板 | 去掉 `skill.healPlayer` 那半边即可 |
| `InputRouter` 决策表 | `policy/InputRouter.java`（118 行） | "事件→Key→Decision(action, cancel)" 的纯函数路由 | 改键位表 |
| `GunSpecTest` 的思路 | `src/test/.../GunSpecTest.java` | "未知值退缺省 / 缺字段用默认"的断言 | 照写 |

### 11.2 必须改写（机制能用，语义不对）

| 项 | 原实现 | PvP 要改什么 |
|---|---|---|
| 目标过滤 | `isOurMonster()`（`GunKit.java:691-694`） | 换成 `isEnemy(shooter, target)`：本局玩家 + 不同队 + 存活 + 非旁观；**必须**再叠一层友伤开关 |
| 伤害结算 | `MatchCombat.handleDamage`（`MatchCombat.java:164-173`） | 整段重写：`victim instanceof Player` 的 PvP 分支 Anomaly 里没有 |
| 爆头判定 | 4 套阈值（§5.1） | 统一成 1 套："段-盒求交 + 头部 AABB" 或 "即时射线 + `minY+0.65h`" |
| 击退 | 无实体路径 `setVelocity(before)`；真实箭无解 | PvP 要"枪不推人"必须自己在 `EntityDamageByEntityEvent` 里管，注意别抹掉玩家位移 |
| 连发窗口 | 6t 窗口 + 8t 间隔判定 | 至少把 `WINDOW/PACKET_GAP` 提成配置；理想做法是接 `PlayerStopUsingItemEvent` 拿真松手（待验证） |
| 开镜 | 缓慢 255 + 弩上膛 | **整套重做**：PvP 不能靠缓慢压移速；只能做"准星/灵敏度由客户端决定 + 服务端给精度/散布收益"或加 ProtocolLib |
| 换弹表现 | Lore 刷新 + 音效 | 要真动画/进度条 + 换弹期间禁开火 + 移速惩罚 |
| 投掷物 | 闪光=眩晕 | **整套重做**：PvP 闪光必须真致盲（`BLINDNESS` + title + 白屏资源包） |
| `setEffectiveAttackSpeed(20)` | `GunKit.java:782-795` | 删掉（左右键互换后已无用，还会污染近战蓄力） |
| `victim.setNoDamageTicks(0)` | `MatchCombat.java:426` | PvP 慎用：等于取消无敌帧，TTK 会崩 |

### 11.3 完全不可用（PvE 专属，不要看）

| 项 | 为什么 |
|---|---|
| `battle/MatchCombat.java` 全部 | 怪物面板、人数缩放 `mobDamageMultiplier`、复活次数、队伍共享复活池、`skillDamageUntil` 200ms 标记（按 victim UUID 记账，PvP 多射手会串味） |
| `Gold`/`Silver`/`Reward`/`WaveEngine`/`SpawnLedger`/`BossAbilities` | 纯 PvE 玩法层 |
| 4 个职业包（`Thermite/Ash/Nightwatch/FeatherSerpentKit`） | 技能内容（眩晕、点燃、钩锁、声呐 +100%、治疗队友）与枪无关；只有 `tickCustom` 的写法值得参考 |
| `SkillItems` 的"层数 = 冷却白条" | 是"技能栏"模型，不是"弹药 HUD"；且踩过"每 10t 重设 `setCooldown` 导致 CD 每秒跳回满值"的坑（`docs/dev-log/2026-12-07-008-…:4,20-22`） |
| `MatchSkills` 的 `stunMonster/freezeMonster/amplifyDamageTaken` | 怪物专用状态 |

### 11.4 映射到 McGO 的目录（按 `AGENTS.md` §4 约定）

```
weapon/
  WeaponSpec.java      ← GunSpec（加 后坐力/散布/弹丸数/持枪移速/射程预设）
  WeaponAmmo.java      ← GunAmmo（PvP 只需 CRYSTAL/箭/霰弹锥 三种起步）
  WeaponItem.java      ← GunItem（PDC 换 mcgo:weapon_id / mcgo:ammo）
  ArrowLauncher.java   ← ArrowShots（原样搬）
  HoldFire.java        ← GunKit 的连发窗口（抽成纯函数 + 单测）
  Reload.java          ← GunKit 的分批装填（抽成纯函数 + 单测）
combat/
  Ballistics.java      ← 新写（Anomaly 没有）
  Hitbox.java          ← 新写（段-盒求交 + 头部 AABB；参考 BeamHandler.java:190 的 0.65 比例）
```

---

## 12. 实测结论汇总（作者踩过的坑，逐条）

> 「强度」列：**用户确认** = `docs/12` 里标 ✅ 且写明"用户 20xx 确认"；**作者实测** = 文档写"实测/日志/复现"；**作者自述未验证** = 文档自己写"待实机"。

| # | 结论 / 坑 | 来源 | 强度 |
|---|---|---|---|
| 1 | 客户端**按住右键**时约每 **5 tick** 才发一个 use 包，等于 4 发/秒；只靠事件永远到不了 2t 一发 ⇒ 必须有 tick 补射窗口 | `docs/dev-log/2026-12-07-007-…:13` | 作者实测 |
| 2 | `WINDOW=6t` 是**按实测 ~5t 包间隔**定的；松开后最多多打 ~3 发 | `007.md:18-19,78` | 作者实测 + 自述 |
| 3 | "按住右键 10/s 是否真的稳定"**至今未实机验证**，下一步只能上 ProtocolLib | `007.md:22,78` | 作者自述未验证 |
| 4 | **按住左键不能连发**的根因不是射速，是"客户端只对可攻击距离内的目标持续发 swing 包"；把 `panel.attack-range` 拉到 64 才骗到 | `docs/dev-log/2026-12-07-005-…:25-39` | 作者实测 |
| 5 | **对着空气**按住左键，客户端仍不发包（服务端无法修） | `005.md:38` | 作者自述 |
| 6 | Maggoteers 便携要塞的"连发"是**右键 + CROSSBOW**，不是左键；原判断"每 tick 收到包"被第 2 条推翻 | `docs/dev-log/2026-12-07-006-…:30-38` → `007.md:13` | 作者实测（改口） |
| 7 | **不能** `world.spawn(Arrow.class)+setVelocity`：rotation 与速度不同步，箭斜着飞；必须 `World#spawnArrow` | `docs/dev-log/2026-12-07-001-…:21-22`；`ArrowShots.java:10-31` | 作者实测 |
| 8 | 插件自己算伤害时原版箭伤要压到 **0.1**，否则双重结算 | `ArrowShots.java:22-24,38`（MI 同口径） | 作者移植 |
| 9 | 玩家箭速从 **5.75 → 3.15**（MI 基准），手感**待实机** | `docs/dev-log/2026-12-07-001-…:113` | 作者自述未验证 |
| 10 | 原版弩的"上膛"可以**只用 `charged_projectiles` 放一支展示箭**来伪造，不需要真弹药 | `GunItem.java:20-23,62-66` | 作者移植 |
| 11 | **手工 `/give` 的普通弩不能用**：弹夹状态在物品 PDC，必须插件发 | `docs/handover/2026-12-07-赫菲斯托斯交接.md:61` | 作者自述 |
| 12 | 连发武器**不击退**只能用"伤害前后存/还速度"实现（因为伤害必须走 `victim.damage()` 才有红闪） | `GunKit.java:439-451`；D-012 `docs/05-开放问题.md:202` | 作者实测 |
| 13 | 技能伤害**必须走 `victim.damage(damage, player)`**，否则"只有伤害没有击退/红闪"；为防被面板重算要写一次性 `skillDamageUntil` 标记 | `docs/05-开放问题.md:202`（D-012） | 用户实测反馈 |
| 14 | 穿透水晶弹**拿不到** `ProjectileHitEvent` 的 hitPosition ⇒ 爆头只能用 `BoundingBox#rayTrace` 重算，且要 `-0.2` 容差 | `GunKit.java:422-425`；`007.md:42-43` | 作者实测 |
| 15 | 水晶弹发射音用 `entity.generic.explode` **volume 0.35 / pitch 1.6** 替代原版弩音（第二轮曾误改成木质压力板） | `007.md:51-53`；`005.md:49`；`GunKit.java:736-737` | 用户需求驱动 |
| 16 | 所有爆头音统一 `entity.arrow.hit_player`（含 `GunKit`/`BeamHandler`/`LichKit`/`MatchCombat` 四处） | `007.md:54-59` | 用户需求驱动 |
| 17 | 命中音要**射手 + 受击者各播一遍**（`ENTITY_PLAYER_ATTACK_CRIT`） | `GunKit.java:746-750`；`007.md:56-58` | 用户需求驱动 |
| 18 | **开镜最初用望远镜**：客户端按住右键用望远镜时**不发左键包/右键包**，日志里只有 `开镜 false`，没有一条 `开镜 true` | `docs/archive/handover/2026-11-18-第十九批…:12`；`docs/dev-log/2026-11-18-046-…:10,17` | 作者从日志实测 |
| 19 | `startUsingItem` 只改服务端 active-item 状态，**客户端 FOV 是否保持需实机确认** | `docs/dev-log/2026-11-22-047-…:36-37` | 作者自述未验证 |
| 20 | 服务端**没有 FOV API**；缓慢 V→20→255 是"碰碰运气"；255 是否有效**至今未验** | `SnakeOilKit.java:289-292`；`docs/05:258`；`docs/12:190` | 用户已选方案，效果未验 |
| 21 | 开镜（Q-063 弩上膛 + 缓慢 V + 左键 100%/爆头 200%）**用户 2026-11-22 确认可用** | `docs/12-实机冒烟清单.md:159` | **用户确认** |
| 22 | 投掷物抛射角必须**完全沿 `eye.getDirection`**，删掉 `setY(0.28/0.22)`；并 `setDirection` + `setRotation` 同步 | `docs/05:222`；`docs/dev-log/2026-11-22-047-…:22` | 用户需求 + 实现 |
| 23 | `handleProjectileHit` **先移除 `ThrownPotion` 会让药水永远不落地/不爆炸** | `MatchSkills.java:526-529`；D-016 `docs/05:206` | 作者实测 |
| 24 | 技能伤害事件可能被自己的监听器取消（`GuardianInputListener#onHitEntity` 优先级要从 LOW 提到 **LOWEST**） | D-017 `docs/05:207` | 作者实测 |
| 25 | `applySkillDamage` 要 `setNoDamageTicks(0)`，否则原版 10t 受伤无敌把 10 发/秒砍成 2 发/秒 | `MatchCombat.java:426`；`docs/dev-log/2026-12-07-004-…:38` | 作者实测 |
| 26 | 26.2 的 `DRAGON_BREATH` 数据类型是 **Float**，7 参重载抛 `missing required data class java.lang.Float` | `BeamHandler.java:229-233`；`docs/dev-log/2026-11-26-003-DRAGON_BREATH-Float.md` | 作者实测 |
| 27 | 冷却白条**不能每 10t `setCooldown` 重设**，否则所有 CD 每秒跳回满值；真正清白条的是"替换物品栈" | `docs/dev-log/2026-12-07-008-…:4,20-22` | **用户实测反馈** |
| 28 | `PlayerInteractEvent` 在**打空气**时构造器就把 `useClickedBlock` 设成 DENY ⇒ `isCancelled()` 初始为 true，`ignoreCancelled=true` 会把左/右键空气全跳过（D-005） | `listener/GuardianInputListener.java:38-43` | 作者实测 |
| 29 | `PlayerAttackEntityCooldownResetEvent` 在 26.2 被标 Deprecated（启动一条 WARN），但要拿"清零前的蓄力值"只能用它 | `MatchCombat.java:134-148`；`docs/dev-log/2026-12-07-004-…:76` | 作者实测 |
| 30 | 服务端**看不到**松手右键的 Bukkit 事件（包里有 `RELEASE_USE_ITEM`，但没有对应 Event）⇒ 巫妖右键只能做"再按一次关闭"，"按住"做不了 | `docs/dev-log/2026-11-17-007-可用按键面调查.md:31`；`docs/dev-log/2026-11-23-003-…:9` | 作者 javap 实测 |

---

## 13. 不确定 / 需实机验证

| # | 问题 | 为什么不确定 | 建议怎么验 |
|---|---|---|---|
| 1 | **按住右键 10 发/秒 是否稳定** | 作者自己列在"未实机验证"（`007.md:78`）；`docs/12` 1.193/1.195 仍是 ⚪ | 装车后打 30 发计时；再看 `debug` 日志的 `lastFireTick` 间隔分布 |
| 2 | **快速点按会不会被误判成按住** | 代码上会（`GunKit.java:134-136`），但没人测过"点射"手感 | 0.2s 间隔连点 5 次，看是否变成自动扫射 |
| 3 | **松开后多打 3 发**在 PvP 里是否致命 | 文档承认现象，没评估影响 | 对着墙开枪→松手→数剩余弹匣 |
| 4 | **`PlayerStopUsingItemEvent` 能否用于检测"松开右键"**（替代 6t 窗口） | 已上膛的弩右键是"立即发射"，可能不进 active-item 状态；铁卫盾牌能收到不代表弩能 | 写个临时 listener 打日志，按住/松开各 10 次 |
| 5 | **缓慢 255 的 FOV 效果与移速代价** | 从未验证；且 `SLOWNESS 255` 必然把移速压到近 0 | 开镜后看视场夹角变化 + 记录 `getWalkSpeed` |
| 6 | **创造模式/菜单打开时右键会不会射出"展示箭"** | 我按 `InputRouter.java:100-102` 的闸门推的：cancel=false ⇒ 原版会发射。未实测 | 创造模式拿工匠弩右键，看是否多一支箭 |
| 7 | **`charged_projectiles` 里的展示箭被打出去后是什么伤害** | 展示箭是普通 `ARROW` ItemStack（`GunItem.java:111`），会按原版弩箭口径结算（约 6~11 点，随距离/暴击浮动）。未实测 | 同上 |
| 8 | **四套爆头阈值（`eyeY` / `eyeY-0.2` / `箭Y` / `0.65h`）的实际命中率差异** | 没有对比数据 | 用固定靶（盔甲架/猪）打 100 发统计 |
| 9 | **`Particle.DUST` 拖尾在 40 人局的 TPS 影响** | 文档零性能记录，§10.3 全是我推的 | spark/timings 压测 |
| 10 | **`ArrowShots` 3.15 速度下的手感** | 作者也标"待实机"（`001.md:113`） | 打远处目标看下坠与提前量 |
| 11 | **羽蛇 Q 充能值 300 是否合意** | 用户没给（🟡 Q-090，`docs/05:271`） | 问策划 |
| 12 | **`SLOWNESS` 与 `charged_projectiles` 在 26.2 客户端的具体表现**（是否播放弩的上膛动作） | 只改服务端 meta，客户端行为未记录 | 录屏 |
| 13 | **`scoped` 状态泄漏（切物品后缓慢不摘）**是否真的能复现 | 我从 `isScoping()` 与摘除路径推的（§6.3），没人报过 | 开镜→切槽→看是否还在缓慢 |

---

## 14. 附：注释与实现的"漂移"清单（读代码时别被误导）

这三处注释/配置说明都停留在"左右键互换"之前的版本，照着注释写会写反：

| 位置 | 注释写的 | 实际 |
|---|---|---|
| `battle/gun/GunSpec.java:7-8` | 参数在 `skills.left` + `skills.swap-hand` | 读的是 **`skills.right`**（`GunSpec.java:19`） |
| `battle/skill/gun/GunKit.java:53` | 「开火是**左键**，不是右键；射速由 `skills.left.fire-interval-ticks` 控制」 | 开火在 **`case "right"`**（`GunKit.java:126`） |
| `classes/hephaestus_*.yml:9` | 「**左键**是枪：把原版可攻击距离拉长」 | 左键已是技能；`attack-range: 64` 现在是给左键技能的（`docs/dev-log/2026-12-07-006-…:56`） |

正确口径只有一处是最新的：`docs/07-职业表.md:184-190`（右键 = 开火、左键 = 原右键技能、F = 装填）。
