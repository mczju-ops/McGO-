# 02 · 工匠弩射击机制 与 MCZJUItemCreator 物品 API — 技术底稿

> 调研对象：`MCZJUMagicItems`（工匠弩 / 游侠弩）、`MCZJUItemCreator 1.1.0`（下称 IC）。
> 目的：为 McGO「以弩为枪」的射击系统提供可落地的实现依据。
> 本文只记录**源码与 jar 能证实的结论**；推断处标「推断」，测不出的标「需实机验证」。
> 调研日期：2026-12-08。调研方式：纯源码阅读 + `javap` 反编译 API，**未编译、未上服**（遵守 AGENTS.md §7）。

---

## 0. 路径约定

| 简写 | 实际路径 |
| --- | --- |
| `MAGIC\` | `E:\Intellij_Idea\plugins\MCZJUMagicItems\src\main\java\io\mczju\mczjumagicitems\` |
| `MAGIC-RES\` | `E:\Intellij_Idea\plugins\MCZJUMagicItems\src\main\resources\` |
| `MAGIC-DOC\` | `E:\Intellij_Idea\plugins\MCZJUMagicItems\docs\` |
| `IC-JAR` | `C:\Users\Chalcanthite\.m2\repository\io\mczju\MCZJUItemCreator\1.1.0\MCZJUItemCreator-1.1.0.jar` |
| `IC-UNPACK` | `E:\Intellij_Idea\plugins\tools\ic\`（IC 1.1.0 的 class 解包目录，用于 javap） |
| `PAPER-API` | `C:\Users\Chalcanthite\.m2\repository\io\papermc\paper\paper-api\26.2.build.121-stable\paper-api-26.2.build.121-stable.jar` |

命令示例（本文所有 API 结论都可用这两条复现）：

```powershell
javap -classpath $PAPER-API org.bukkit.entity.AbstractArrow
javap -p -classpath "E:\Intellij_Idea\plugins\tools\ic" io.mczju.mczjuitemcreator.builder.ItemBuilder
```

IC 1.1.0 的 `plugin.yml` 声明 `api-version: '26.2'`，与 McGO 目标版本一致（`IC-UNPACK\plugin.yml`）。

**相关调研（平行文档，不重复内容）**：`docs/research/04-anomaly-gun-system.md` 逆向的是 ACP「灰烬」那套枪械系统（连射节奏、开镜、后坐力）；本文只负责**工匠弩（MCZJUMagicItems）** 与 **IC 物品 API**。§4.3 的"按住连射"建议请与 04 的实测结论交叉验证。

---

## 1. 结论速览

| 问题 | 结论（一句话） | 关键证据 |
| --- | --- | --- |
| **A 怎么发射** | **混合式**：装填借用原版弩的"蓄力→松手"动作；发射**真的让原版弩射出一发**（`EntityShootBowEvent`），插件在事件里用 `ProjectileHandle.replace()` 把箭换成弹药对应的弹射物。**没有** `Player#shoot()`，**没有**自建弹道 tick 循环。瞄准实体时原版不进入射击流程，走 `fireDirect()` 自己 `world.spawnArrow`。 | `ArtisanCrossbowFeature.java:142-149`、`BowShootListener.java:24-38`、`CrossbowShotService.java:198-211/666-717` |
| **B 弹药** | 弹匣状态全部存在**弩物品的 PDC**（4 个键）；原版 `charged_projectiles` 组件只塞一个"展示用箭"，用于让客户端认为已上膛；**备弹是副手实物**；扣弹在 `consumeAmmo()`；换弹=右键自动装填 + F 强制装填（F 键事件被取消）；容量 = `ammo.maxLoad` + 套装修正，扩容词条可翻倍/超容。 | `CrossbowPdc.java:22-131`、`MAGIC\support\pdc\Keys.java:24-46`、`ArtisanCrossbowFeature.java:284-295`、`CrossbowShotService.java:891-938` |
| **C 输入** | `PlayerInteractEvent`（主路径）+ `PlayerInteractEntityEvent` + `EntityShootBowEvent` + `PlayerSwapHandItemsEvent`(F) + `PlayerItemHeldEvent` + `EntityLoadCrossbowEvent`(拦原版装填) + 退/死/点击物品栏。**没有**"按住连射"：按住期间客户端重复使用包被按「≤4 tick = 同一次按住」吞掉。装填进度靠**全局 1 tick 任务**轮询。 | `ArtisanCrossbowFeature.java:58-59/174-202/490-558/560-593/719-727` |
| **D 弹道/命中** | 箭用 `world.spawnArrow(...)`（初速可绝对可倍率、重力可关、穿透=`setPierceLevel`）；命中判定 `ProjectileHitEvent`；伤害两条路：①原版箭伤（可乘倍率）②插件直伤 `target.damage(amount, DamageSource)` 并在结算后恢复速度抵消击退。**爆头有现成实现，但不在弩里**，在套装 `ARCHER_COMBAT` 的 `ArcherCombatService`。 | `CrossbowShotService.java:340-382/566-617`、`CrossbowImpactHandler.java:286-412/1119-1129/1732-1750`、`set\capability\ArcherCombatService.java:119-187` |
| **E 粒子** | 自研 `ParticleEngine`（插件级 1 tick 任务）+ `ParticleSpec/ParticleStyle/ParticleEmission/Viewers`。拖尾=每 tick 沿"上一帧位置→当前位置"线段补点；命中爆开=一次性 `emit`。**任意 `Particle` + 对应 data 都能换**，双色用 `DUST_COLOR_TRANSITION`。 | `particle\ParticleEngine.java:88-100`、`particle\spawn\Particles.java:23-52`、`CrossbowImpactHandler.java:886-971/1716-1730` |
| **F 音效** | `Sounds` 工具类，`player.playSound`（只给本人）与 `world.playSound`（附近广播，配置项 `broadcast`）两条路。**没有**自定义"距离衰减"逻辑，只能靠 `volume` 间接控制可听半径。 | `support\sound\Sounds.java:22-71/106-155` |
| **G IC API** | 公开 API 只有 `ItemCreatorApi`（5 个方法）；物品靠 `items/*.yml`（26 个字段）声明；`ItemBuilder` 是公开类但属内部实现（无 `custom_model_data` 入口）；IC **不做音效**（只有 `consumable` 的进食音）。 | `javap io.mczju.mczjuitemcreator.api.ItemCreatorApi`、`IC-UNPACK\io\mczju\mczjuitemcreator\builder\ItemBuilder.class` |
| **H 不能照搬** | 词条/锻造/耐久/动作栏/弹药白名单/"危险实体"过滤/InfernalMobs/套装倍率/25 tick 蓄力上限/副手实物弹药 —— 全部与 PvE 法器绑定，PvP 枪械要么去掉，要么换语义。 | 见 §9 |

**一句话给架构**：工匠弩证明了两件事——(1) "弩 + `charged_projectiles` + `EntityShootBowEvent` 替换弹射物"这条路在 Paper 26.2 可用且手感接近原版；(2) 它的节奏控制（弹匣、装填、连发间隔）**全部是插件自己的状态机**，跟原版几乎没有耦合，可以整段借鉴。但它**没有**按住连射、**没有**爆头、**没有**消音距离、**没有**后坐力，这四样都要 McGO 自研。

---

## 2. A — 工匠弩到底怎么"发射"

### 2.1 调用链（一次完整开火）

```
玩家右键（弩已装填）
  └─ PlayerInteractEvent                     MAGIC\item\trigger\InteractListener.java:29
       └─ MagicRouter.dispatch               MAGIC\item\routing\MagicRouter.java:48
            └─ ArtisanCrossbowFeature.onUse  ArtisanCrossbowFeature.java:142
                 └─ onInteract               ArtisanCrossbowFeature.java:153
                      └─ return UseResult.of(false,false,null)   ← 不取消，放行给原版
  └─ 原版弩因为 charged_projectiles 存在，真的射出一发箭
       └─ EntityShootBowEvent                MAGIC\item\trigger\BowShootListener.java:24
            └─ SHOOT 触发器 → CrossbowShotService.shoot      CrossbowShotService.java:115
                 ├─ 读弩 PDC 的弹匣      CrossbowPdc.read
                 ├─ 取 event.getProjectile()
                 ├─ 按弹药类型 replace / remove / 直接结算
                 ├─ 多重射击额外弹丸     CrossbowShotService.java:214-222
                 └─ finishShot → consumeAmmo → 动作栏 + Lore + 回写 charged
```

关键点：**"发射"这个动作是原版做的**（客户端有抬手/射击动画、箭真的在那一 tick 生成），插件只做两件事：
1. 事先把 `charged_projectiles` 组件塞好，让客户端认为"已上膛"（否则右键不会射）；
2. 在 `EntityShootBowEvent` 里替换/移除那支箭。

### 2.2 "放行给原版"的那一行

```java
// MAGIC\item\feature\artisan\ArtisanCrossbowFeature.java:191-201
CrossbowPdc.Loaded loaded = CrossbowPdc.read(crossbow);
CrossbowAmmoConfig.Ammo ammo = ammoService.ammo(loaded.ammoId());
if (ammo != null && shots.onCooldown(playerId, slot, ammo.fireIntervalTicks())) {
    return UseResult.handledAndCancel();      // 还在两发最短间隔内：吃掉这次点击
}
if (ammo != null && useType == UseType.RIGHT_CLICK_ENTITY) {
    // 瞄准实体时客户端只发交互包，原版不会进入射击流程，这里直接由插件发射。
    shots.fireDirect(player, crossbowId, loaded, ammo);
    return UseResult.handledAndCancel();
}
return UseResult.of(false, false, null);      // ← 不取消：交给原版去射
```

`UseResult.of(false, false, null)` = `Outcome.HANDLED` + `EventDecision.DEFAULT`（`MAGIC\item\api\UseResult.java:91-97`），Router 不取消事件（`MagicRouter.java:135`），于是原版继续跑。

### 2.3 替换弹射物

```java
// MAGIC\item\feature\artisan\CrossbowShotService.java:198-211
} else if (ammo.projectile().arrow()) {
    if (!(projectile instanceof AbstractArrow arrow)) return UseResult.pass();
    applyArrow(arrow, player, ammo, affixes, vanillaSample);
    CrossbowProjectileData.tag(projectile, ammo, damage, explosionDamage, affixes);
    impact.trackCritTrail(projectile);
    ...
} else {
    Entity spawned = spawnSpecial(player, projectile, ammo);
    if (spawned == null) return UseResult.pass();
    shootInfo.projectileHandle().replace(spawned);   // ← EntityShootBowEvent#setProjectile
    CrossbowProjectileData.tag(spawned, ammo, damage, explosionDamage, affixes);
}
```

`ProjectileHandle` 只有两个方法，把事件的可写面收窄到最小（`MAGIC\item\api\ProjectileHandle.java:9-28`）：

```java
public interface ProjectileHandle {
    Entity projectile();
    void replace(Entity replacement);   // 内部 = event.setProjectile(...)
}
```

> **注意**：替换后事件里那支原版箭**仍然会被世界生成**吗？——不会。`setProjectile` 之后服务端用新实体，旧实体不进入世界（这是 Paper 既有语义）。但 `fireDirect` 是另一条完全独立的路径（见 2.5）。

### 2.4 纯脚本弹射物也走 `spawnArrow`

多重射击的额外弹丸（原版事件只给一支箭）由插件自己生成，注释明确写了为什么用 `spawnArrow`：

```java
// MAGIC\item\feature\artisan\CrossbowShotService.java:577-599
if (ammo.projectile().arrow()) {
    Location spawn = origin.clone();
    spawn.setDirection(velocity.clone());
    Vector direction = velocity.clone();
    double length = direction.length();
    float speed = (float) Math.max(0.05, length);
    if (length > 1.0E-6) direction.normalize();
    // 用原版 spawnArrow 生成：它内部走与弓/弩相同的 shoot 路径，
    // 速度和朝向（含上一 tick 的旋转值）一起写入，箭矢不会斜着飞。
    boolean spectral = ...;
    if (spectral) {
        SpectralArrow arrow = player.getWorld().spawnArrow(spawn, direction, speed, 0.0f, SpectralArrow.class);
        ...
    } else {
        Arrow arrow = player.getWorld().spawnArrow(spawn, direction, speed, 0.0f, Arrow.class);
        ...
    }
}
```

也就是说：**"手动生成"用的还是原版箭实体**，不是自研弹道；`spawnArrow(loc, dir, speed, spread)` 的第 4 个参数（spread）这里固定 0。

### 2.5 瞄准实体时的直发

```java
// MAGIC\item\feature\artisan\CrossbowShotService.java:666-717（节选）
public void fireDirect(Player player, String crossbowId, CrossbowPdc.Loaded loaded, CrossbowAmmoConfig.Ammo ammo) {
    ...
    Location eye = player.getEyeLocation().clone();
    Vector direction = eye.getDirection().normalize();
    ...
    Vector velocity = direction.clone().multiply(projectileSpeed(player, ammo));
    spawnAmmoProjectile(player, eye, velocity, ammo, damage, explosionDamage, affixes, vanillaSample);
    for (int i = 1; i < volley; i++) {
        spawnAngledShot(player, eye, direction, multiShotAngle(i, volley), ...);
    }
    finishShot(player, EquipmentSlot.HAND, crossbowId, loaded, ammo, affixes);
    playFireSound(player, ammo, configManager.getItemConfigOrEmpty(crossbowId));
}
```

**这就是 McGO 全自动连射可以直接复用的那条路**：完全不依赖原版射击流程，从眼睛位置按视线生成弹射物 + 扣弹 + 播声。

### 2.6 结论

| 说法 | 判定 |
| --- | --- |
| 用 `Player#shoot()` / `launchProjectile` | ❌ 全仓库搜不到（只有 `launchProjectile` 用于恶魂火球/龙息法球，与弩无关） |
| 用原版弩机制（`Crossbow` + `EntityShootBowEvent`） | ✅ 主路径，单发触发靠它 |
| 手动 `world.spawnArrow` / 自定义 projectile | ✅ 多重射击、重奏补射、瞄准实体、`fireDirect` 都走这条 |

所以答案是**两者都用**：单发"扳机"交给原版，弹道与命中交给插件。

---

## 3. B — 弹药系统

### 3.1 数据存在哪

**全部在弩物品自己的 PDC 上**（不是玩家数据、不是 NBT 字符串、不是背包里的实物）：

```java
// MAGIC\support\pdc\Keys.java:23-46
// 工匠弩：装填状态跟着弩本身走，不写玩家数据
public static final NamespacedKey CROSSBOW_LOADED_AMMO     = key("crossbow_loaded_ammo");      // 弹药 ID，String
public static final NamespacedKey CROSSBOW_LOADED_COUNT    = key("crossbow_loaded_count");     // 当前装填数量，int
public static final NamespacedKey CROSSBOW_LOADED_CAPACITY = key("crossbow_loaded_capacity");  // 容量快照，int
public static final NamespacedKey CROSSBOW_LOADED_ITEM     = key("crossbow_loaded_item");      // 原版弹药原始物品，byte[]
public static final NamespacedKey CROSSBOW_EFFECTS         = key("crossbow_effects");          // 词条 List<String>
public static final NamespacedKey CROSSBOW_AFFIX_LEVELS    = key("crossbow_affix_levels");     // 词条等级 id=level
public static final NamespacedKey CROSSBOW_FORGE_COUNT     = key("crossbow_forge_count");      // 锻造次数
// 弹射物上的标记
public static final NamespacedKey CROSSBOW_AMMO            = key("crossbow_ammo");
public static final NamespacedKey CROSSBOW_DAMAGE          = key("crossbow_damage");
public static final NamespacedKey CROSSBOW_EXPLOSION_DAMAGE= key("crossbow_explosion_damage");
public static final NamespacedKey CROSSBOW_SHOT_EFFECTS    = key("crossbow_shot_effects");
public static final NamespacedKey CROSSBOW_SHOT_LEVELS     = key("crossbow_shot_levels");
```

读写封装在 `CrossbowPdc`（`MAGIC\item\feature\artisan\CrossbowPdc.java`）：

```java
// CrossbowPdc.java:22-41
public static Loaded read(ItemStack item) {
    String ammoId = item.getPersistentDataContainer().get(Keys.CROSSBOW_LOADED_AMMO, STRING);
    int count     = ...getOrDefault(Keys.CROSSBOW_LOADED_COUNT, INTEGER, 0);
    int capacity  = ...getOrDefault(Keys.CROSSBOW_LOADED_CAPACITY, INTEGER, 0);
    if (ammoId == null || ammoId.isBlank()) return EMPTY;
    return new Loaded(ammoId, Math.max(0, count), Math.max(1, capacity));
}
```

### 3.2 原版 `charged_projectiles` 只是个"壳"

这是整套设计里最巧的一步：**原版组件里只放一支"展示用箭"**，真实弹药是 PDC 里的 ID + 序列化字节。

```java
// MAGIC\item\feature\artisan\CrossbowPdc.java:110-131
/**
 * 用当前装填的弹药物品驱动原版的"已上膛"模型和"弹射物：[…]"工具提示。
 * 真正的发射仍由 {@link ArtisanCrossbowFeature} 接管。
 */
public static void setCharged(ItemStack item, boolean charged) {
    if (charged) {
        ItemStack projectile = readLoadedItem(item);
        ItemStack display = projectile == null ? new ItemStack(Material.ARROW) : displayItem(projectile);
        item.setData(DataComponentTypes.CHARGED_PROJECTILES,
                ChargedProjectiles.chargedProjectiles(List.of(display)));
    } else {
        item.unsetData(DataComponentTypes.CHARGED_PROJECTILES);
    }
}
```

```java
// CrossbowPdc.java:133-152：展示用物品只保留名称，避免把弹药 lore/稀有度塞进弩的 tooltip
private static ItemStack displayItem(ItemStack source) {
    ItemStack display = new ItemStack(source.getType());
    ItemMeta sourceMeta = source.getItemMeta();
    if (sourceMeta == null || sourceMeta.customName() == null) return display;
    ItemMeta meta = display.getItemMeta();
    if (meta != null) { meta.customName(sourceMeta.customName()); display.setItemMeta(meta); }
    return display;
}
```

⚠️ 文档里也写死了这条边界（`MAGIC-DOC\item-effects\shooting-and-block-tools.md:184`）：
> `charged_projectiles` 只保存展示用弹药物品，真实弹药数据在弩 PDC 中；不要依赖前者的 Lore 或 PDC 判断弹药类型。

### 3.3 备弹从哪来、怎么扣

- **备弹 = 副手实物**（`player.getInventory().getItemInOffHand()`），一种弩只能装一种弹药（`CrossbowAmmoConfig.Crossbow.allowedAmmo`）。
- 装填完成时才真正扣副手数量并写弹匣：

```java
// MAGIC\item\feature\artisan\ArtisanCrossbowFeature.java:668-687（节选）
ItemStack sample = offhand.clone();
sample.setAmount(1);
byte[] ammoItem = sample.serializeAsBytes();          // 存原始弹药物品（药水箭/烟花要还原）

int left = offhand.getAmount() - loadedNew;
if (left <= 0) player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
else offhand.setAmount(left);

CrossbowPdc.write(crossbow, new CrossbowPdc.Loaded(state.ammoId, loaded, state.capacity), ammoItem);
CrossbowPdc.setCharged(crossbow, true);
applyLoadDurability(crossbow, ammo.durabilityCost() * loadedNew);
lore.updateLore(crossbow, loaded, state.capacity);
```

- 发射时扣 1（多重射击**只扣 1 发**，因为是同一发的散射）：

```java
// MAGIC\item\feature\artisan\CrossbowShotService.java:315-321
// 多重射击只消耗一发弹药：额外弹体是同一发弹药的散射，不再逐发扣弹。
int remaining = consumeAmmo(player, slot, crossbowId, loaded, ammo, affixes, 1);
```

```java
// CrossbowShotService.java:891-938（节选）
public int consumeAmmo(...) {
    ItemStack actual = player.getInventory().getItem(slot);
    if (actual == null || !Objects.equals(MagicItemPdc.readId(actual), crossbowId)) return -1;
    // 节弹/套装保留概率：命中则不扣
    boolean frugal = ...; boolean preserved = ...;
    if (frugal || preserved) { Sounds.play(player, "minecraft:entity.arrow.hit_player"); return loaded.count(); }
    int count = Math.max(1, Math.min(consumeCount, loaded.count()));
    int remaining = Math.max(0, loaded.count() - count);
    if (remaining <= 0) {
        CrossbowPdc.write(actual, new CrossbowPdc.Loaded(loaded.ammoId(), 0, loaded.capacity()));
        CrossbowPdc.setCharged(actual, false);        // 打空 → 卸掉 charged，客户端不再"已上膛"
        lore.updateLore(actual, 0, loaded.capacity());
    } else {
        CrossbowPdc.write(actual, new CrossbowPdc.Loaded(loaded.ammoId(), remaining, loaded.capacity()));
        CrossbowPdc.setCharged(actual, true);
        lore.updateLore(actual, remaining, loaded.capacity());
    }
    return remaining;
}
```

**关键副作用**：每发之后 `charged` 要在下一 tick 重新写回，否则客户端会一直显示未上膛 —— 见 `schedulePostShotRefresh`（`CrossbowShotService.java:940-955`）。

### 3.4 弹匣容量怎么算

三层叠加（`ArtisanCrossbowFeature.java:222-234`）：

```java
CrossbowAffixData affixes = CrossbowAffixData.resolve(crossbow, definition.defaultEffects());
int capacity  = Math.max(1, ammo.maxLoad() + modifiers.capacityBonus(playerId, crossbowId)); // ② 套装/外部加成
int batchSize = ammo.batchSize() > 0 ? ammo.batchSize() : 1;
int expandedLevel = affixes.level(CrossbowEffect.EXPANDED_MAGAZINE);                          // ③ 扩容词条
if (expandedLevel >= 3) { capacity *= 2; batchSize *= 2; }
else if (expandedLevel > 0) { expandedBonus = RandUtils.hit(expandedLevel == 1 ? 0.25 : 0.50); }
```

① 基础容量来自 `crossbow_ammo.yml` 的 `ammo.<id>.maxLoad`（`MAGIC-RES\crossbow_ammo.yml:8` 注释；解析见 `CrossbowAmmoConfig.java:284-289`）。

### 3.5 换弹的三种入口

| 入口 | 事件 | 行为 | 代码 |
| --- | --- | --- | --- |
| 右键（空仓） | `PlayerInteractEvent` → `INTERACT` | **点一下即开始自动装填**，松手不中断（除非切手持物） | `ArtisanCrossbowFeature.java:206-277`、`tickLoading` `:490-558` |
| 右键（有弹） | 同上 | 视为开火；若按住产生的重复包则临时卸膛，避免模型抖动 | `:182-189` |
| **F 键** | `PlayerSwapHandItemsEvent`（`HIGHEST`，直接 `setCancelled(true)`） | 用副手弹药强制装填；副手空=清空弹匣 | `:284-295`、`forceReload` `:297-412` |

```java
// MAGIC\item\feature\artisan\ArtisanCrossbowFeature.java:284-295
@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
public void onSwapHands(PlayerSwapHandItemsEvent event) {
    Player player = event.getPlayer();
    // 注意：event#getMainHandItem() 是"将要换到主手的物品"（当前副手），
    // 不是当前主手；这里必须按玩家当前手持状态判断是否拿着工匠弩。
    ItemStack crossbow = player.getInventory().getItemInMainHand();
    String crossbowId = MagicItemPdc.readId(crossbow);
    if (crossbowId == null) return;
    if (configManager.getCrossbowAmmoConfig().crossbow(crossbowId) == null) return;
    event.setCancelled(true);
    forceReload(player, crossbow, crossbowId);
}
```

> 注意 `PlayerSwapHandItemsEvent#getMainHandItem()` 的语义坑：它是"将要换到主手的物品"，即**当前副手**。源码里专门留了注释，McGO 抄这段时别踩。

### 3.6 装填节奏：靠 `PlayerInteractEvent` + 1 tick 轮询，不靠原版蓄力时长

- 开始装填时把参数写进 `Loading` 记录（`ArtisanCrossbowFeature.java:247-263`），之后**每 tick** 由全局任务推进：

```java
// MAGIC\item\feature\artisan\ArtisanCrossbowFeature.java:475-488
private int completedBatches(int elapsedTicks, int batchTicks, @Nullable ItemStack crossbow) {
    if (elapsedTicks <= 0 || batchTicks <= 0) return 0;
    int quickCharge = crossbow == null ? 0 : crossbow.getEnchantmentLevel(Enchantment.QUICK_CHARGE);
    double multiplier = quickCharge <= 0 ? 1.0 : Math.max(0.25, 1.0 - 0.25 * quickCharge);
    double compressedTicks = batchTicks * multiplier;   // 快速装填压缩节奏
    return (int) Math.floor(elapsedTicks / Math.max(0.05, compressedTicks));
}
```

- 装满/装不下去时**主动收杆**：

```java
// ArtisanCrossbowFeature.java:550-556
if (maxUnits <= 0 || unitsByTime >= maxUnits || units >= state.maxCapacity) {
    iterator.remove();
    settle(player, state, units, state.durabilityLimited && units > state.baseCount);
    if (player.isHandRaised()) {
        player.completeUsingActiveItem();     // ← Paper 26.2 的 LivingEntity API
    }
}
```

- 原版蓄力窗口只有 25 tick，超了会告警并压缩（`CrossbowAmmoConfig.java:330-337`）。这条对 McGO 是**必须扔掉**的约束（见 §9）。

---

## 4. C — 右键/左键输入检测（核心）

### 4.1 这个插件注册了哪些相关事件

| 事件 | 优先级 | 用途 | 代码 |
| --- | --- | --- | --- |
| `PlayerInteractEvent` | 默认（`NORMAL`） | 一切交互主入口；`Action.PHYSICAL` 直接 return；右键可交互方块且非潜行时**不接管**（放行给原版方块） | `MAGIC\item\trigger\InteractListener.java:28-73` |
| `PlayerInteractEntityEvent` | 默认 | 右键实体；跳过船/矿车/展示框/`Interaction` | `InteractListener.java:86-110` |
| `EntityShootBowEvent` | `ignoreCancelled=true` | **真正的"发射"入口**（弓和弩共用） | `MAGIC\item\trigger\BowShootListener.java:23-39` |
| `EntityLoadCrossbowEvent` | `HIGHEST` | 取消原版"从背包拿箭装填" | `ArtisanCrossbowFeature.java:719-727` |
| `PlayerSwapHandItemsEvent` | `HIGHEST` | F 键换弹 | `ArtisanCrossbowFeature.java:284-295` |
| `PlayerItemHeldEvent` | 默认 | 切手持时刷新 Lore | `:730-734` |
| `InventoryClickEvent` | `MONITOR` | 刷新 Lore | `:736-741` |
| `PlayerQuitEvent` / `PlayerDeathEvent` | 默认 | 清玩家状态 | `:743-753` |
| 全局 `runTaskTimer(1,1)` | — | 装填进度、延时补射、命中侧的 TNT/铁砧/尾迹/黑洞推进 | `:106-132` |

灯下黑的两条：`PlayerInteractEvent` 里对"可交互方块"的放行，以及 `PlayerInteractEntityEvent` 的白名单跳过 —— 都是为了避免抢别的插件的交互。

### 4.2 **没有**"按住右键连射" —— 证据与机制

这是本文最重要的结论，请务必看完再动手。

**(1) 按住时客户端会不会重复发使用包？会。** 源码注释直接给了间隔：

```java
// MAGIC\item\feature\artisan\ArtisanCrossbowFeature.java:57-59
public final class ArtisanCrossbowFeature implements ItemHandler, Listener, AutoCloseable {
    /** 客户端按住右键时的重复使用包间隔（tick）；用于区分同一次按住与重新按下。 */
    private static final int HOLD_REPEAT_TICKS = 4;
```

**(2) 但这些重复包被"吞掉"了**，不会变成第二发：

```java
// ArtisanCrossbowFeature.java:172-189
Integer previousUse = rightClick ? lastUseTick.put(useKey, now) : lastUseTick.get(useKey);

if (CrossbowPdc.isLoaded(crossbow)) {
    // 自愈：PDC 说已装填但 charged_projectiles 丢了 → 先补组件，本次点击只用于修复
    if (!CrossbowPdc.hasCharged(crossbow)) {
        CrossbowPdc.setCharged(crossbow, true);
        return UseResult.handledAndCancel();
    }

    int gap = previousUse == null ? Integer.MAX_VALUE : now - previousUse;
    if (gap <= HOLD_REPEAT_TICKS) {
        // 同一次按住产生的重复使用包：临时卸掉上膛状态，让原版平滑进入蓄力，
        // 避免客户端反复"抬手—放下"造成模型抖动；停手后由 tick 任务补回。
        CrossbowPdc.setCharged(crossbow, false);
        pendingRecharge.add(new PendingRecharge(playerId, slot, crossbowId));
        return UseResult.of(false, false, null);
    }
    ...
```

也就是说：**同一个按住周期内，只有第一下会射，之后每 ~4 tick 的重复包都被用来"临时卸膛 + 登记补膛"**，等松手（`!player.isHandRaised()` 且距上次使用 > 4 tick）才把 `charged` 补回去（`tickPendingRecharge`，`:560-593`）。所以工匠弩是**点射**武器，节奏由 `fireIntervalTicks` 限制。

**(3) `isHandRaised()` 只用于"装填窗口"和"收杆"，不是连发驱动：**

```java
// ArtisanCrossbowFeature.java:579-591（补膛时判断是否还按着）
UseKey useKey = new UseKey(pending.playerId(), pending.slot());
if (player.isHandRaised()) { lastUseTick.put(useKey, now); continue; }
Integer lastUse = lastUseTick.get(useKey);
if (lastUse != null && now - lastUse <= HOLD_REPEAT_TICKS) continue;
if (!CrossbowPdc.read(item).empty() && !CrossbowPdc.hasCharged(item)) {
    CrossbowPdc.setCharged(item, true);
}
```

全仓库只有两处 `isHandRaised()`（`:553`、`:580`）与一处 `completeUsingActiveItem()`（`:554`）。没有 `isUsingItem()`。

### 4.3 McGO 要"按住连射"必须自己补什么

**推荐做法（与工匠弩同构，但把"点射"改成"持续开火"）**：

1. **扳机按下/松开用 `PlayerInteractEvent` 判**：
   - `RIGHT_CLICK_AIR` / `RIGHT_CLICK_BLOCK` + 主手是本局的枪 → `holding = true; lastPacketTick = now`；
   - 同一玩家后续的重复包只刷新 `lastPacketTick`（**不射**）；
   - 一个 1 tick 任务里：`now - lastPacketTick > 6` → 认为已松手。
2. **真正的射击时钟放在 tick 任务里**（不要指望交互事件能 1 tick 一发）：

```java
// McGO 伪代码（不是现有代码）
void tick() {
    int now = Bukkit.getCurrentTick();
    for (UUID id : 本局玩家UUID()) {                 // 禁止 Bukkit.getOnlinePlayers()（AGENTS.md §6.1）
        Player p = Bukkit.getPlayer(id);
        if (p == null || !p.isOnline()) { triggers.remove(id); continue; }
        Trigger t = triggers.get(id);
        if (t == null || !t.holding) continue;
        GunDef gun = t.gun;                            // 切枪/换手要能识别并中止
        if (!isHolding(p, gun) || now - t.lastPacketTick > 6) { t.holding = false; continue; }
        if (now - t.lastShotTick < gun.fireIntervalTicks()) continue;   // 射速唯一真值 = tick 间隔
        if (magazine(p, gun) <= 0) { t.holding = false; startReload(p, gun); continue; }
        fireOnce(p, gun);                              // 见 §5：spawnArrow 同款
        t.lastShotTick = now;
    }
}
```

3. **原版那一发必须压掉**，否则每次按下会多射一支原版箭：`EntityShootBowEvent` 里对本局的枪一律 `event.setCancelled(true)` 并走自己的 `fireOnce`；或者保留 `charged_projectiles` 让原版射、在事件里 `replace`（工匠弩做法）。**全自动场景建议前者**：把"扳机"完全收进 tick 任务，原版只负责模型（`charged_projectiles` 常驻）。

> 也可考虑 `player.isHandRaised()`：它只在物品"处于使用状态"时为真（弓拉弦、吃东西）。弩在 `charged` 状态下右键是"立即发射"而不是"进入使用"（**推断**，见 §11 V2/V4），所以**不能**拿它当连射开关。工匠弩自己也没这么用（只用来判断装填窗口）。

4. **30 秒内不要做的一件事**：不要靠"每 tick 调 `player.startUsingItem(HAND)`"去伪造 holding，会与原版动作/动画打架（推断）。

### 4.4 与连射相关的其它坑（源码里已经踩过）

| 坑 | 现象 | 源码里的处理 |
| --- | --- | --- |
| 客户端模型抖动 | 已上膛时按住右键，客户端反复抬手—放下 | 临时 `setCharged(false)` + `pendingRecharge` 停手补回（`:182-189`/`:560-593`） |
| 打空后仍显示已上膛 | 客户端不发新状态 | 打空时 `setCharged(false)`；有弹时下一 tick 重写 `setCharged(true)`（`:920-936`/`:940-955`） |
| PDC 说装了、组件丢了 | 既不能射也不能装 | 首次点击"自愈"，本次只修组件（`:177-180`） |
| F 键被别的插件/原版抢 | 换手成功但没换弹 | `HIGHEST` 优先级 + `setCancelled(true)`（`:284-295`） |
| 瞄准实体右键 | 原版不进入射击流程 | `RIGHT_CLICK_ENTITY` 走 `fireDirect`（`:196-200`） |

---

## 5. D — 弹道与命中判定

### 5.1 弹道参数

| 参数 | 来源 | 代码 |
| --- | --- | --- |
| 初速 | `speed`（绝对，blocks/tick）优先，否则 `3.15 × speedMultiplier`；箭再乘套装 `arrowSpeedMultiplier` | `CrossbowShotService.java:642-663`，常量 `VANILLA_ARROW_SPEED = 3.15`（`:69`） |
| 重力 | `arrow.setGravity(ammo.gravity())` | `:357` |
| 穿透 | `max(弹药 pierceLevel, 弩的 PIERCING 附魔等级)` → `setPierceLevel((byte)…)` | `:369-382` |
| 拾取 | `PickupStatus.CREATIVE_ONLY`（谁都捡不到） | `:358` |
| 原版伤害压制 | 插件直伤的弹药把 `arrow.setDamage(0.1)`，避免原版按速度放大 | `:354-356` |
| 药水箭还原 | 装填时存的原始物品 → `setBasePotionType/clearCustomEffects/addCustomEffect/setColor` | `:385-397` |

**原版箭伤公式**（配置注释给出，未在 26.2 实测）：
> 原版公式：伤害 = ceil(命中速度 × baseDamage)，`baseDamage` 默认 2.0。命中速度 15.0 时约 30 伤害。
> —— `MAGIC-RES\crossbow_ammo.yml:67-68`、`:221-222`

### 5.2 命中判定：`ProjectileHitEvent`

```java
// MAGIC\item\feature\artisan\CrossbowImpactHandler.java:286-304
@EventHandler
public void onProjectileHit(ProjectileHitEvent event) {
    Projectile projectile = event.getEntity();
    String ammoId = projectile.getPersistentDataContainer().get(Keys.CROSSBOW_AMMO, STRING);
    if (ammoId == null) return;                      // 只认自己打了标记的弹射物
    CrossbowAmmoConfig.Ammo ammo = ammoService.ammo(ammoId);
    if (ammo == null) return;
    ashTrails.remove(projectile.getUniqueId());
    critTrails.remove(projectile.getUniqueId());
    Player shooter = projectile.getShooter() instanceof Player player ? player : null;
    Location hit = resolveHitLocation(event);
    if (hit == null) return;
    ...
```

命中点解析（**没有**用 `event.getHitBlock().getLocation()` 的方块角点，而是取命中面的外侧块中心 / 实体中心）：

```java
// CrossbowImpactHandler.java:1119-1129
private @Nullable Location resolveHitLocation(ProjectileHitEvent event) {
    Block block = event.getHitBlock();
    if (block != null) {
        BlockFace face = event.getHitBlockFace();
        Block target = face == null ? block : block.getRelative(face);
        return target.getLocation().add(0.5, 0.5, 0.5);
    }
    Entity hitEntity = event.getHitEntity();
    if (hitEntity != null) return hitEntity.getLocation().add(0, hitEntity.getHeight() / 2, 0);
    return event.getEntity().getLocation();
}
```

⚠️ 注意这里实体命中用的是 `getLocation() + height/2`（**躯体中心**），不是精确命中点 —— 所以**不能**拿它做爆头。

**并且 Paper 26.2 的 `ProjectileHitEvent` 根本没有"精确命中点"这个 API**（已 `javap` 确认，只有 `getEntity / getHitEntity / getHitBlock / getHitBlockFace / isCancelled`）：

```
javap org.bukkit.event.entity.ProjectileHitEvent   # paper-api 26.2.build.121-stable
  public org.bukkit.entity.Projectile getEntity();
  public org.bukkit.entity.Entity getHitEntity();
  public org.bukkit.block.Block getHitBlock();
  public org.bukkit.block.BlockFace getHitBlockFace();
  public boolean isCancelled();  public void setCancelled(boolean);
```

→ 想拿"箭到底扎在目标的哪个高度"，只能自己做**包围盒求交**，见 §5.5。

### 5.3 伤害：两条路，别混着用

**路 A：原版箭伤（`damage == 0` 的弹药）**
只做"生成时乘一次倍率"，命中时交给原版：

```java
// CrossbowShotService.java:360-366
// 原版箭伤在生成时结算"神准"，等价于命中时乘倍率。
if (ammo.vanillaDamage()) {
    double precision = affixes.precisionMultiplier();
    if (precision > 1.0) arrow.setDamage(arrow.getDamage() * precision);
}
```

配套的全局增伤在 `ArtisanArrowDamageFeature`（`EntityDamageByEntityEvent`, `HIGH`, 仅 `PROJECTILE`）：

```java
// MAGIC\item\feature\ArtisanArrowDamageFeature.java:28-41
if (event.getCause() != EntityDamageEvent.DamageCause.PROJECTILE) return;
if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
if (!(arrow.getShooter() instanceof Player player)) return;
ItemStack weapon = arrow.getWeapon();                       // ← 箭上记录的"发射武器"
String weaponId = MagicItemPdc.readId(weapon);
double multiplier = modifiers.damageMultiplier(player.getUniqueId(), weaponId);
double bonus = modifiers.arrowBonusDamage(player.getUniqueId(), weaponId);
if (multiplier <= 1.0 && bonus <= 0.0) return;
event.setDamage(event.getDamage() * multiplier + bonus);
```

**路 B：插件直伤**（`damage > 0` 的弹药 + 龙息/水晶/爆炸）

```java
// CrossbowImpactHandler.java:1732-1750
private void damage(LivingEntity target, double amount, @Nullable Player source, Entity direct, DamageType type) {
    if (amount <= 0) return;
    // 魔法伤害在原版 no_knockback 标签里；改成非魔法类型后原版会施加击退，
    // 这里记录伤害前速度，结算后恢复，保持原来的无击退手感。
    Vector velocityBefore = target.isValid() ? target.getVelocity() : null;
    DamageSource.Builder builder = DamageSource.builder(type).withDirectEntity(direct);
    if (source != null) builder.withCausingEntity(source);
    target.damage(amount, builder.build());
    if (velocityBefore != null && target.isValid() && !target.isDead()) {
        target.setVelocity(velocityBefore);          // ← 这是"取消击退"的实际手法
    }
}
```

> **这条就是 McGO 要的"无法击退敌人"的现成解法**：`target.damage(...)` 之后立刻把速度写回去。注意它恢复的是**水平+垂直全速度**，对正在下落的目标会短暂"悬空一 tick"（可接受，但 PvP 里要观察）。

### 5.4 取消击退的三种手段（按可靠性排序）

| 手段 | 适用 | 说明 | 证据 |
| --- | --- | --- | --- |
| ① 自己结算伤害 + `setVelocity(旧值)` | 插件直伤（推荐给枪械） | 最可靠；对所有伤害类型都生效 | `CrossbowImpactHandler.java:1742-1749` |
| ② `arrow.setKnockbackStrength(0)` | 走原版箭伤时 | **Paper 26.2 确实有该 API**（`javap` 可见，未标 deprecated） | `javap org.bukkit.entity.AbstractArrow` → `public abstract void setKnockbackStrength(int)` |
| ③ 换掉箭的"发射武器"（去掉 PUNCH） | 需要原版命中流程时 | 游侠弩反向利用了这条：把 PUNCH 写到**复制的武器**上让箭有冲击，而不动玩家手里的弩 | `MAGIC\item\feature\hawkeye\HawkeyeCrossbowFeature.java:106-111` |

```java
// HawkeyeCrossbowFeature.java:106-111
ItemStack firingWeapon = context.item().clone();
firingWeapon.removeEnchantment(Enchantment.PUNCH);
if (knockbackStrength > 0) firingWeapon.addUnsafeEnchantment(Enchantment.PUNCH, knockbackStrength);
arrow.setWeapon(firingWeapon);        // ← Paper：箭的冲击/伤害"由发射武器决定"
```

### 5.5 爆头：有现成代码，但不在弩里

全仓库只有射手套装的 `ARCHER_COMBAT` 做了"命中部位"判定。**它是 `EntityDamageByEntityEvent` 阶段的，不是 `ProjectileHitEvent`**，用 `arrow.getLocation()` 当命中点：

```java
// MAGIC\set\capability\ArcherCombatService.java:34-38（类注释就写了这是首版近似）
/**
 * 保存射手套装贡献，并在箭造成伤害时进行首版命中部位判定。
 * 当前故意使用箭实体当前位置，后续可替换为轨迹线段与碰撞箱求交。
 */
```

```java
// ArcherCombatService.java:119-141（爆头分支）
@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
public void onArrowDamage(EntityDamageByEntityEvent event) {
    if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
    if (!(arrow.getShooter() instanceof Player player)) return;
    if (!(event.getEntity() instanceof LivingEntity target)) return;
    ...
    HitClassification classification = classify(arrow.getLocation(), target, settings);
    if (classification.part() == HitPart.NONE) return;
    if (classification.part() == HitPart.HEAD) {
        if (settings.headDamageMultiplier() != 1.0) {
            event.setDamage(event.getDamage() * settings.headDamageMultiplier());   // ← 直接改事件伤害
        }
        Sounds.spellSound(player, settings.headshotSound());
        particleEngine.emit(Particles.simple(Particle.RAID_OMEN), 12 颗, arrow.getLocation(), Viewers.nearby(48));
    } else if (... LEGS ...) { 断腿：缓慢 + 封锁炒鸡怪 ender }
}
```

判定算法（`ArcherCombatService.java:156-187`）—— **可以直接抄**：

```java
private HitClassification classify(Location hit, LivingEntity target, Settings settings) {
    BoundingBox box = target.getBoundingBox();
    double ratio = heightRatio(hit, box);                       // (hitY - minY) / height，夹到 [0,1]
    if (settings.frontHeadEntityTypes().contains(target.getType().name())) {
        // 头在前面的生物（猪牛羊驼鸟…）：用"前沿切片"判定
        Vector horizontal = hit.toVector().subtract(box.getCenter()); horizontal.setY(0);
        Vector forward = forward(target.getLocation().getYaw());  // (-sin(yaw), 0, cos(yaw))
        double halfDepth = Math.abs(forward.getX()) * box.getWidthX() / 2.0
                         + Math.abs(forward.getZ()) * box.getWidthZ() / 2.0;
        double frontness = horizontal.dot(forward);
        double frontProgress = halfDepth <= 1.0E-8 ? 0.5 : (frontness + halfDepth) / (2.0 * halfDepth);
        if (frontProgress >= 1.0 - settings.frontHeadRatio()) return HEAD;
        if (ratio <= settings.legBottomRatio()) return LEGS;
        return NONE;
    } else if (ratio >= 1.0 - settings.headTopRatio()) {
        return HEAD;                                             // 默认：碰撞箱顶部 25~30% 算头
    }
    return ratio <= settings.legBottomRatio() ? LEGS : NONE;
}
```

配置项（`MAGIC\set\config\SetConfigParse.java:106-119`，默认值也在里面）：

| 参数 | 默认 | 含义 |
| --- | --- | --- |
| `headDamageMultiplier` | 1.5 | 爆头伤害倍率 |
| `headTopRatio` | 0.25 | 碰撞箱顶部这个比例算头 |
| `legBottomRatio` | 0.25 | 底部这个比例算腿 |
| `frontHeadRatio` | 0.5 | 头在前方的生物：前沿占深度比例 |
| `frontHeadEntityTypes` | 空 | 走"前沿切片"的实体类型名（`MAGIC-RES\sets.yml:59-77` 给了一串：ARMADILLO / CAMEL / CHICKEN / COW / PIG / SHEEP …） |
| `headshotSound` | `entity.zombie.break_wooden_door` 0.5/2.0 | 爆头音 |
| `legshotSound` | `entity.wither_skeleton.hurt` 1.0/2.0 | 断腿音 |

**给 McGO 的迁移建议**：

1. 玩家目标（`Player`）**不要**走"前沿切片"，走 `headTopRatio` 分支即可 —— 玩家头部在碰撞箱顶部（1.8 高，眼睛在 1.62），`headTopRatio: 0.17~0.22` 大概是"头"；实测标定（见 §11）。
2. 判定位置**别用** `arrow.getLocation()`：那是箭的实体原点（飞行中会插进方块/身体前），而且 `ProjectileHitEvent` 没有精确命中点（§5.2 已确认）。**推荐用包围盒求交**，仓库里就有现成写法（水晶弹的射线判定）：

```java
// MAGIC\item\feature\artisan\CrossbowImpactHandler.java:1655-1665（节选）
RayTraceResult entityHit = living.getBoundingBox().rayTrace(eye.toVector(), direction, hitDistance);
if (entityHit == null) continue;
double distance = eye.toVector().distance(entityHit.getHitPosition());
if (distance < hitDistance) { hitDistance = distance; hitEntity = living; }
```

   McGO 版本：用 `上一 tick 箭位置` → `当前箭位置` 作为线段，对目标 `BoundingBox` 求交，得到 `RayTraceResult#getHitPosition()`，再拿它的 `Y` 去算 `(y - box.getMinY()) / box.getHeight()`。退路（更省事）：`event.getEntity().getLocation()` 直接当命中点（工匠弩/射手套装的做法），精度差但零成本。
3. 爆头音效需求（策划草案 §爆头）：非爆头 `entity.breeze.jump`，爆头再叠 `entity.arrow.hit_player` —— 正好对应 `Sounds.playHitAccents` 现有的"叠层"写法（`Sounds.java:171-190`）。

### 5.6 爆炸（霰弹/龙息/爆炸弹会用到）

- 插件自己算范围爆炸，**不调 `world.createExplosion`**：`CustomExplosion`（`MAGIC\support\combat\CustomExplosion.java`，271 行），可配半径/伤害/击退/衰减/目标过滤：

```java
// CrossbowImpactHandler.java:1148-1179（节选）
CustomExplosion explosion = new CustomExplosion(center, ammo.explosionRadius(), damage, 0, 0)
        .source(projectile)
        .damageFalloff(CustomExplosion.DamageFalloff.CONSTANT);
explosion.targetFilter(onlyDamageEnemies ? ammoTargets : EntityFilters.ANY_LIVING);
explosion.explode();

if (ammo.explosionKnockback() > 0) {                     // 击退单独一次，0 伤害
    new CustomExplosion(center, ammo.explosionRadius(), 0, ammo.explosionKnockback(), 0.35)
            .source(projectile).targetFilter(e -> e instanceof LivingEntity).explode();
}
```

> 霰弹枪要"带击退"时，这是现成的写法：伤害与击退拆成两次 `CustomExplosion`（伤害 0 = 只推不伤）。

### 5.7 非 `Projectile` 弹体的命中（投掷物/铁砧/TNT 用得上）

`TNTPrimed`、`FallingBlock` 收不到 `ProjectileHitEvent`，插件自己每 tick 判：

```java
// CrossbowImpactHandler.java:731-758（TNT：地面/贴墙/射线段扫掠）
private boolean shouldDetonate(TNTPrimed shell) {
    if (shell.isOnGround()) return true;
    if (shell.getLocation().getBlock().isSolid()) return true;
    Vector velocity = shell.getVelocity();
    double distance = velocity.length();
    if (distance < 1.0E-4) return false;
    Vector direction = velocity.clone().normalize();
    double reach = distance + 0.5;
    RayTraceResult entityHit = world.rayTraceEntities(from, direction, reach, 0.5,
            entity -> entity instanceof LivingEntity && !entity.equals(shell.getSource()));
    if (entityHit != null) return true;
    return world.rayTraceBlocks(from, direction, reach, FluidCollisionMode.NEVER, true) != null;
}
```

铁砧更狠：连"上一帧位置 → 当前帧位置"的线段扫掠都做了，注释解释了为什么（矮目标/斜角会漏判）—— `CrossbowImpactHandler.java:839-882`。

**对 McGO 投掷物的直接价值**：手雷/闪光/烟雾都要"反弹 + 定时引爆"，这段"每 tick 自己判 + 射线扫掠"就是模板；但**不需要**铁砧那套，因为手雷是 `Projectile`（`SNOWBALL`/`EGG` 载体），能收到 `ProjectileHitEvent` 并自己反弹。

---

## 6. E — 粒子表现

### 6.1 引擎结构

`ParticleEngine`（`MAGIC\particle\ParticleEngine.java`）是**插件级单例 + 一个 1 tick 任务**：

```java
// ParticleEngine.java:44-53
public void start() {
    tick = 0L;
    task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::onTick, 1L, 1L);
}
```

两条用法：

| 用法 | 方法 | 是否逐 tick 维护 | 适用 |
| --- | --- | --- | --- |
| 一次性 | `emit(ParticleSpec, ParticleEmission, Location, ViewerProvider)`（`:88-100`） | 否 | 命中爆开、拖尾补点 |
| 持续效果 | `play(ParticleEffect, EffectContext)`（`:73-86`） | 是，返回 `EffectHandle` 可取消 | 法阵、光束、黑洞 |

真正发包只有一个地方（每个观众单独 `spawnParticle`，所以天然"只发给看得见的人"）：

```java
// MAGIC\particle\spawn\ParticleSpawner.java:96-113
if (spec.data() != null) {
    viewer.spawnParticle(spec.particle(), loc, count, offsetX, offsetY, offsetZ, extra, spec.data());
} else {
    viewer.spawnParticle(spec.particle(), loc, count, offsetX, offsetY, offsetZ, extra);
}
```

### 6.2 拖尾：每 tick 沿线段补点（**不是**每 tick 只在箭位置放一颗）

```java
// MAGIC\item\feature\artisan\CrossbowImpactHandler.java:937-971（暴击拖尾）
private void tickCritTrails() {
    while (iterator.hasNext()) {
        Entity entity = Bukkit.getEntity(entry.getKey());
        if (!(entity instanceof AbstractArrow arrow) || !arrow.isValid() || arrow.isInBlock()) { iterator.remove(); continue; }
        Location previous = entry.getValue();
        Location current = arrow.getLocation().clone();
        Vector delta = current.toVector().subtract(previous.toVector());
        double distance = delta.length();
        if (distance > 1.0E-4) {
            Vector direction = delta.clone().normalize();
            int steps = Math.max(1, (int) Math.ceil(distance / 0.35));   // 每 0.35 格一个点
            for (int i = 1; i <= steps; i++) {
                Location point = previous.clone().add(direction.clone().multiply(distance * i / steps));
                particles.emit(Particles.simple(Particle.CRIT),
                        ParticleEmission.randomized(1, new Vec3(0.03, 0.03, 0.03), 0),
                        point, Viewers.nearby(32));
            }
        }
        entry.setValue(current);
    }
}
```

- 登记：`trackCritTrail(Entity)`（`:932-935`）、`trackAshTrail(Entity)`（`:887-890`，用 `Particle.ASH`）。
- 终止条件：`!isValid() || isInBlock()` 或 `ProjectileHitEvent` 里 remove（`:299-300`）。
- 游侠弩有另一套（支持"按发射武器 × 是否潜行"选粒子）：

```java
// MAGIC\item\feature\hawkeye\HawkeyeArrowTrailService.java:42-55
visuals.put(TrailType.BOW_NORMAL,        new TrailVisual(Particles.simple(Particle.SMALL_FLAME),
                                            ParticleEmission.randomized(3, new Vec3(0.05,0.05,0.05), 0.0)));
visuals.put(TrailType.BOW_SNEAKING,      new TrailVisual(Particles.simple(Particle.WITCH), ParticleEmission.atPoint()));
visuals.put(TrailType.CROSSBOW_NORMAL,   new TrailVisual(Particles.simple(Particle.FIREWORK), ParticleEmission.atPoint()));
visuals.put(TrailType.CROSSBOW_SNEAKING, new TrailVisual(Particles.simple(Particle.SMALL_GUST), ParticleEmission.atPoint()));
```

```java
// HawkeyeArrowTrailService.java:65-83（tick）
if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock() || !trail.worldId().equals(arrow.getWorld().getUID())) {
    criticalParticleHider.unregister(arrow); iterator.remove(); continue;
}
particleEngine.emit(visual.particle(), visual.emission(), arrow.getLocation(), Viewers.nearby(VIEWER_RADIUS));
```

⚠️ 游侠弩的拖尾是**在箭位置上放粒子**（每 tick 一颗），不是补线段 —— 高速弹（我们的枪，速度 3~15）会看到"断点"。**McGO 必须用 §6.2 的线段补点版**。

### 6.3 "紫水晶弹 / 龙息弹"的具体实现

| 弹药 | 有没有实体弹射物 | 命中怎么判 | 粒子 | 代码 |
| --- | --- | --- | --- | --- |
| 水晶弹 `AMETHYST_SHARD` | **没有**（`projectile.remove()`） | `rayTraceBlocks` + 逐实体 `BoundingBox.rayTrace` 取**最近** | 射线束 `DUST` 紫色 + 落点 `BLOCK(AMETHYST_CLUSTER)` 40 颗 + `ITEM(AMETHYST_SHARD)` 16 颗 | `CrossbowShotService.java:171-178`、`CrossbowImpactHandler.java:1620-1730` |
| 龙息弹 `DRAGON_BREATH` | **没有** | 锥形（`coneRange`/`coneAngleDegrees`）逐实体点积判定 | 按下瞬间把整条锥体铺满 250 颗 `DRAGON_BREATH`，再 7 tick 推 30 颗/tick 的"波前" | `CrossbowShotService.java:162-169`、`CrossbowImpactHandler.java:1439-1501/1789-1830` |

```java
// CrossbowImpactHandler.java:1716-1730：命中"爆开"就是一次性 emit 两组粒子
private void amethystBurst(Location at) {
    particles.emit(Particles.block(Particle.BLOCK, Material.AMETHYST_CLUSTER),
            ParticleEmission.randomized(40, new Vec3(0.5, 0.6, 0.5), 0.02), at, Viewers.nearby(32));
    particles.emit(Particles.item(new ItemStack(Material.AMETHYST_SHARD)),
            ParticleEmission.randomized(16, new Vec3(0.4, 0.5, 0.4), 0.1), at, Viewers.nearby(32));
}
```

```java
// CrossbowImpactHandler.java:1481-1501：龙息"铺满锥体"的关键三行
double spreadTan = Math.tan(Math.acos(cos));
Vector right = perpendicular(look);
Vector up = look.clone().crossProduct(right).normalize();
...
double distance = 0.6 + Math.random() * Math.max(0.1, range - 0.6);
double radius = Math.sqrt(Math.random()) * distance * spreadTan;   // sqrt 保证面密度均匀
double angle = Math.random() * Math.PI * 2;
Vector offset = look.clone().multiply(distance)
        .add(right.clone().multiply(radius * Math.cos(angle)))
        .add(up.clone().multiply(radius * Math.sin(angle)));
particles.emit(Particles.withData(Particle.DRAGON_BREATH, 1.0f), ParticleEmission.atPoint(1),
        eye.clone().add(offset), Viewers.nearby(32));
```

### 6.4 能不能换成"任意粒子 + 双色组合"？**能**

粒子 = `ParticleSpec(particle, data)`，**data 直接透传给 `spawnParticle`**，所以原版所有带数据的粒子都能用：

```java
// MAGIC\particle\spawn\Particles.java:15-52
public static ParticleSpec simple(Particle particle);                                  // 无 data
public static ParticleSpec withData(Particle particle, Object data);
public static ParticleSpec dust(Color color, float size);                              // DUST + DustOptions
public static ParticleSpec dustTransition(Color from, Color to, float size);           // DUST_COLOR_TRANSITION
public static ParticleSpec entityEffect(Color color);                                  // ENTITY_EFFECT + Color
public static ParticleSpec spell(Particle particle, Color color, float power);         // EFFECT/INSTANT_EFFECT
public static ParticleSpec block(Particle particle, Material material);                // BLOCK/BLOCK_CRUMBLE…
public static ParticleSpec item(ItemStack item);                                       // ITEM
```

`ParticleStyle` 还多一层"数量 + 偏移 + extra"（`MAGIC\particle\spawn\ParticleStyle.java:88-107`）：

```java
public static ParticleStyle dust(Color color, float size, int count) { ... }
public static ParticleStyle dustTransition(Color colorFrom, Color to, float size1, ...) {
    return new ParticleStyle(Particle.DUST_COLOR_TRANSITION, count, ox, oy, oz, extra,
            new Particle.DustTransition(colorFrom, colorTo, size));
}
```

**对照策划草案的外观需求**（`策划草案.txt:113-127`）：

| 需求 | 能否直接实现 | 写法 |
| --- | --- | --- |
| 16 色烟花粒子 | ✅ | `Particles.simple(Particle.FIREWORK)`（注意：原版 FIREWORK 粒子自带随机运动，不吃 data） |
| 涂蜡 | ✅ | `Particle.WAX_ON` |
| 女巫 + 符文 | ⚠️ 两种粒子拼 | `WITCH` + `ENCHANT`，一次 `emit` 两次（同位置） |
| 灰烬 + 火焰 | ✅ | `ASH` + `SMALL_FLAME` |
| 灵魂 + 监守者声波 | ✅ | `SOUL` + `SONIC_BOOM` |
| 蛋壳 / 水晶 / 泥土 / 海晶灯 / 金块 碎裂 | ✅ | `Particles.block(Particle.BLOCK, Material.XXX)` |
| 水花 | ✅ | `Particle.SPLASH` / `Particle.DRIPPING_WATER` |
| **双色组合**（黄+紫 / 红+绿 …） | ✅ | `Particles.dustTransition(c1, c2, size)`；或同一位置交替 emit 两种 `dust` |

⚠️ 唯一硬约束：**data 类型必须和粒子匹配**，否则 `spawnParticle` 会抛 `IllegalArgumentException`（`ParticleSpawner` 不做校验）。所以配置化"任意粒子名"时必须配一张 `粒子名 → data 类型` 的白名单表，不能盲信玩家输入（这也是安全考量：防止配错导致每 tick 抛异常）。

---

## 7. F — 音效与"消音"

### 7.1 三条播放路径

```java
// MAGIC\support\sound\Sounds.java:22-33   只给本人（客户端在玩家位置播）
public static void play(Player player, String soundKey, float volume, float pitch) {
    if (!ok(player)) return;
    Sound sound = resolve(soundKey, volume, pitch);
    if (sound != null) player.playSound(sound);
}

// Sounds.java:46-57   指定位置只给该玩家听
public static void playAt(Player player, Location loc, String soundKey, float volume, float pitch) {
    ...
    player.playSound(sound, loc.getX(), loc.getY(), loc.getZ());
}

// Sounds.java:67-71   在位置广播（附近所有玩家按距离衰减）
public static void broadcast(Location loc, String soundKey, float volume, float pitch) {
    if (!okLoc(loc)) return;
    Sound sound = resolve(soundKey, volume, pitch);
    if (sound != null) loc.getWorld().playSound(sound, loc.getX(), loc.getY(), loc.getZ());
}
```

配置驱动的开关是 `SoundEntry.broadcast`：

```java
// Sounds.java:122-144（带位置版；命中音就走这里）
public static void spellSound(@Nullable Player player, MagicItemConfig.SoundEntry soundEntry, @Nullable Location location) {
    ...
    if (soundEntry.broadcast()) {
        location.getWorld().playSound(soundEntry.sound(), location.getX(), location.getY(), location.getZ());  // 附近都听
        return;
    }
    if (player == null || !player.isOnline()) return;
    player.playSound(soundEntry.sound(), location.getX(), location.getY(), location.getZ());   // 只有射手听
}
```

### 7.2 有没有"距离衰减 / 仅附近可听"的现成实现

**没有专门实现**。整个仓库只有"广播 / 只给本人"两个二值开关（`broadcast: true|false`，`CrossbowAmmoConfig.java:368/401`）。

不过 `world.playSound(loc, key, volume, pitch)` 的 `volume` 在 MC 里天然决定可听半径（业界通用换算是 `半径 ≈ 16 × volume`，**需实机验证**）。所以策划草案的"消音=8 格 / 其余=32 格"可以这样落地：

| 需求 | 实现 | 备注 |
| --- | --- | --- |
| 普通枪 32 格 | `world.playSound(loc, key, 2.0f, pitch)`（volume 2.0） | 或者 `volume 1.0` + 只发给 32 格内玩家 |
| 消音枪 8 格 | `world.playSound(loc, key, 0.5f, pitch)`（volume 0.5） | 听觉上还会更"闷"，符合消音听感 |
| 精确控制（推荐） | 遍历本局玩家、距离 ≤ R 的人 `player.playSound(sound, x, y, z)` | 完全可控，且不依赖 volume 语义 |

```java
// 推荐写法（McGO 自研，示意）
for (UUID id : 本局玩家UUID()) {
    Player p = Bukkit.getPlayer(id);
    if (p == null || !p.isOnline() || p.getWorld() != loc.getWorld()) continue;
    if (p.getLocation().distanceSquared(loc) > radius * radius) continue;
    p.playSound(sound, loc.x(), loc.y(), loc.z());     // 带位置 → 有方向感
}
```

⚠️ 安全红线：**不要** `world.playSound` 直接广播给"全世界"（虽然 MC 天然按 volume 衰减，但 AGENTS.md §6.1 明确禁止以 `Bukkit.getOnlinePlayers()` 为范围做播报）—— 用"本局玩家 UUID 账本 + 距离"双过滤。

### 7.3 弹种 × 音效的组织方式（可抄）

| 音效 | 配置键 | 默认（未配置时） |
| --- | --- | --- |
| 装填 | `loadSound` | 按弹种表（`CrossbowAmmoConfig.java:433-456`） |
| 发射 | `fireSound` / `fireSoundExtra` | 按弹种硬编码（`CrossbowShotService.java:282-304`） |
| 命中 | `hitSound` | 按弹种表（`CrossbowAmmoConfig.java:458-477`） |
| 命中固定叠层 | 无配置 | 冰霜受伤音 + （穿甲）暴击音，射手本人也听一份 `Sounds.java:171-213` |

```java
// CrossbowShotService.java:282-304（发射音的优先级链，值得抄结构）
if (ammo.fireSound() != null) { Sounds.spellSound(player, ammo.fireSound()); }
else if (kind == ARROW || kind == TIPPED_ARROW || kind == PIERCING_ARROW) Sounds.play(player, "minecraft:entity.arrow.shoot", 1f, 1f);
else if (kind == FIREWORK) Sounds.play(player, "minecraft:entity.firework_rocket.launch", 1f, 1f);
...
else Sounds.spellSound(player, config.spellSound());
if (ammo.fireSoundExtra() != null) Sounds.spellSound(player, ammo.fireSoundExtra());
```

> 策划草案要求机枪/步枪用"爆炸音效"、霰弹用"末影龙受伤"、手枪用"烈焰人受伤" —— 这份优先级链（弹药级覆盖 → 武器级兜底）刚好够用，把 `kind` 换成 `gun.category` 即可。

---

## 8. G — MCZJUItemCreator 完整 API 清单

### 8.1 运行时接入（唯一官方入口）

```java
// javap io.mczju.mczjuitemcreator.api.ItemCreatorApi
public interface ItemCreatorApi {
    boolean hasItem(String id);
    Optional<ItemStack> createItem(String id);
    Optional<ItemStack> createItem(String id, int amount);
    Set<String> getAllIds();
    Map<String, ItemStack> parseYamlToItems(YamlConfiguration yaml);   // ← 最有用：解析自己的 items/*.yml
}
```

注册方式是 `ServicesManager`（IC 在自己的 `onEnable` 里注册；其他插件全都这么取）：

```java
// MAGIC\integration\itemcreator\MCZJUItemCreatorAdapter.java:27-34
RegisteredServiceProvider<ItemCreatorApi> registration = plugin.getServer()
        .getServicesManager().getRegistration(ItemCreatorApi.class);
if (registration == null) { plugin.getLogger().warning("检测到 MCZJUItemCreator，但未找到 ItemCreator API 服务；物品创建功能已禁用"); return null; }
return new MCZJUItemCreatorAdapter(registration.getProvider(), plugin.getLogger());
```

真实调用示例（Maggoteers，注意它是**先本地缓存、再问 IC**）：

```java
// E:\Intellij_Idea\plugins\Maggoteers-release\src\main\java\io\mczju\maggoteers\item\ItemService.java:51
api = Bukkit.getServicesManager().load(ItemCreatorApi.class);

// :60-69   把插件自带的 items/*.yml 交给 IC 解析，结果缓存成 ItemStack 模板
ItemYaml.forEachYaml(dir, yaml -> {
    Map<String, ItemStack> parsed = api.parseYamlToItems(yaml);
    for (var e : parsed.entrySet()) if (!CACHE.containsKey(e.getKey())) CACHE.put(e.getKey(), e.getValue());
});

// :170-190  发放时优先缓存，再回落 IC 注册表
ItemStack base = CACHE.get(id);
if (base == null && api != null) base = api.createItem(id).orElse(null);
...
ItemStack stack = base.clone();            // ★ 必须 clone：模板会被玩家改
stack.setAmount(Math.max(1, amount));
```

`ItemCreatorApi` 有三条**必须记住**的语义：
1. `createItem` 返回的是**每调用一次新构建**的 ItemStack（`ItemRegistry.createItem` → `ItemDefinition.build()`），但仍然建议 clone 后再改；
2. 返回 `Optional.empty()` 表示 ID 未注册（`InfernalVaults\config\loot\LootTableLoader.java:194` 就是这么判的）；
3. `parseYamlToItems` 让**子插件不必把自己的物品注册进 IC**，可以有自己的 `items/*.yml`（Maggoteers 的做法），这是 McGO 最省事的路。

### 8.2 items YAML 全字段（`ItemParser.parseDefinition` 的 key 集合）

字段名来自 `javap -c io.mczju.mczjuitemcreator.builder.ItemParser` 的字符串常量（`IC-UNPACK`），语义来自对应 record 的字段与校验逻辑。

| 字段 | 类型 | 说明 | 由谁消费 |
| --- | --- | --- | --- |
| `material` | Material | 基础材质（必填） | `ItemBuilder.of(Material)` |
| `customName` | MiniMessage 字符串 | 名称；IC 自动去掉斜体 | `parseName` → `Component` |
| `itemModel` | Material | **`item_model` 组件**（1.21.4+ 的"材质伪装"） | `ItemBuilder.itemModel(Material)` |
| `amount` | int | 默认数量 | `ItemBuilder.amount` |
| `lore` | List\<String\> | MiniMessage，逐行；空串=空行 | `parseLore` |
| `glint` | boolean | 附魔光效覆盖（`enchantment_glint_override`） | `ItemBuilder.enchantmentGlintOverride` |
| `enchantments` | List\<Map\> | 形如 `- minecraft:unbreaking: 10`（列表元素是"单个键值对"）；附魔书自动走 `EnchantmentStorageMeta` | `parseEnchantments` |
| `maxStackSize` | int | 堆叠上限组件 | `maxStackSize` |
| `maxDurability` | int | 最大耐久组件 | `maxDurability` |
| `remainingDurability` | int | 剩余耐久（需先有 maxDurability） | `remainingDurability` |
| `unbreakable` | boolean | 不可破坏 | `unbreakable` |
| `repairCost` | int | 铁砧累计惩罚值（配合 `customData.noGrinder` 封铁砧） | `repairCost` |
| `attributeModifiers` | List | 每项 `id / attribute / amount / operation / slot` | `attributeModified` |
| `dyedColor` | `#RRGGBB` | 皮革染色 | `dyedColor` |
| `shieldData` | 段 | `baseColor` + `patterns[{type,color}]` | `shieldData` |
| `headProfile` | 段 | `name` / `id`（4 个 int）/ `textures`(base64)，仅 PLAYER_HEAD | `headProfile` |
| `tooltipDisplay` | 段 | `hideTooltip: bool` + `hiddenComponents: [dyed_color, enchantments, attribute_modifiers, unbreakable, trim]`（IC 自带示例写的是小写 `dyed_color`；解析会 `normalize`，报错信息里列的是大写枚举名） | `tooltipDisplay` → `TooltipDisplay` |
| `food` | 段 | `nutrition` / `saturation` / `canAlwaysEat` | `food` |
| `consumable` | 段 | `animation` / `consumeSeconds` / `hasConsumeParticles` / `applyEffects[]` / `applyEffectsProbability` / `clearAllEffects` / `onConsumeSound` / `consumedSound` | `consumable` |
| `useCooldown` | 段 | `cooldownGroup`(NamespacedKey) + `seconds` | `useCooldown` |
| `pdc` | List | 每项 `key`（`ns:path`）/ `type`（STRING/INTEGER/LONG/DOUBLE/FLOAT/BOOLEAN）/ `value` | `pdc` |
| `customData` | 段 | `rarity` / `thiefResistance` / `magicItemId` / `version` / `uses` / `cooldownMillis` / `noPlacement` / `noGrinder` | `customData` |
| `commands` | List\<String\> | 发放时控制台执行（`{player}` 占位） | IC 自己 |

> **`custom_model_data` 不在这张表里** —— IC 1.1.0 只暴露 `itemModel`（`ITEM_MODEL` 组件）。
> 需要 `custom_model_data` 时只能自己补（见 §8.5）。

### 8.3 `ItemBuilder`（公开类，可编程构建，但属内部实现）

```java
// javap io.mczju.mczjuitemcreator.builder.ItemBuilder
public static ItemBuilder of(Material);                 public static ItemBuilder of(ItemStack);
public ItemBuilder customName(Component);               public ItemBuilder itemModel(Material);
public ItemBuilder lore(List<Component>);               public ItemBuilder lore(Component...);
public ItemBuilder addLore(Component);                  public ItemBuilder amount(Integer);
public ItemBuilder unbreakable(Boolean);                public ItemBuilder enchantmentGlintOverride(Boolean);
public ItemBuilder enchantments(Map<Enchantment,Integer>);
public ItemBuilder maxStackSize(Integer);               public ItemBuilder maxDurability(Integer);
public ItemBuilder remainingDurability(Integer);        public ItemBuilder repairCost(Integer);
public ItemBuilder dyedColor(Color);                    public ItemBuilder attributeModified(AttributeModifiersEntry);
public ItemBuilder tooltipDisplay(ToolDisplayEntry);    public ItemBuilder pdc(List<PdcEntry>);
public ItemBuilder customData(CustomData);              public ItemBuilder useCooldown(UseCooldownEntry);
public ItemBuilder shieldData(ShieldStyleEntry);        public ItemBuilder headProfile(HeadProfileEntry);
public ItemBuilder food(FoodEntry);                     public ItemBuilder consumable(ConsumableEntry);
public ItemStack build();
```

用法（推断的等价写法，与 `ItemDefinition.toBuilder()` 一致）：

```java
ItemStack knife = ItemBuilder.of(Material.IRON_SWORD)
        .customName(MiniMessage.miniMessage().deserialize("<gray>战术小刀"))
        .lore(List.of(Component.text("…")))
        .itemModel(Material.IRON_SWORD)
        .maxStackSize(1)
        .unbreakable(true)
        .enchantmentGlintOverride(true)
        .pdc(List.of(new PdcEntry(new NamespacedKey("mcgo", "knife_skin"), SupportedPdcType.STRING, "iron")))
        .customData(new CustomData(null, null, "mcgo:knife_iron", 1, null, null, true, true))
        .build();
```

⚠️ **风险**：`ItemBuilder` 不在 `api` 包里，IC 升级可能改签名；`ItemBuilder.init(Logger)` / `ItemParser.init(MainConfig, Logger)` 需要先初始化（IC 自己 `onEnable` 里做）。所以**优先走 YAML + `ItemCreatorApi`**，编程构建只用于运行时动态改（例如给刀换皮肤）。

### 8.4 PDC 命名空间与 `mi_id`（魔法物品的"身份证"）

IC 的 `Keys` 全部由 `config.yml` 的 `namespace` 生成（默认 `mczju`）：

```yaml
# IC-UNPACK\config.yml:1-11
namespace: "mczju"
keys:
  infernalMobsItemRarity: "im_rarity"
  magicItemsId: "mi_id"
  magicItemsVersion: "mi_version"
  magicItemsCooldown: "mi_cd"
  magicItemsUses: "mi_uses"
  noPlacement: "no_placement"
  noGrinder: "no_grinder"
```

所以 `customData.magicItemId: "xxx"` 会写成 `mczju:mi_id = "xxx"` —— 这就是 MagicItems 识别物品的唯一依据：

```java
// MAGIC\support\pdc\MagicItemPdc.java:62-76
/** 所有 ItemCreator/本插件物品都会写入 mczju:mi_id，可作为通用的"是否本插件物品"判断。 */
public static boolean hasId(ItemStack item) { ... pdc.has(Keys.MI_ID, STRING); }
public static @Nullable String readId(ItemStack item) { ... pdc.get(Keys.MI_ID, STRING); }
```

**McGO 用法**：给枪/刀/投掷物都写 `customData.magicItemId: "mcgo:xxx"`，之后所有"这把东西是不是我的"判断只读 `mczju:mi_id` 前缀，**不要**用 displayName / lore / material 判断。

### 8.5 `custom_model_data`：IC 没给，怎么补

Paper 26.2 的 API 是有的（`javap` 确认）：

```
org.bukkit.inventory.meta.ItemMeta:
  public abstract void setCustomModelData(java.lang.Integer);
  public abstract void setCustomModelDataComponent(org.bukkit.inventory.meta.components.CustomModelDataComponent);
io.papermc.paper.datacomponent.DataComponentTypes:
  public static final ... CUSTOM_MODEL_DATA;
  public static final ... ITEM_MODEL;
```

所以在 IC 构建完之后补一刀即可：

```java
// McGO 侧包装（示意）：IC 只管"像什么"，cmd 由我们补
ItemStack stack = api.createItem("mcgo:gun_rifle").orElseThrow();
ItemMeta meta = stack.getItemMeta();
meta.setCustomModelData(12001);            // 或 setCustomModelDataComponent(...)（26.2 新 API）
stack.setItemMeta(meta);
```

> 注意 AGENTS.md 明说本项目**只服务 26.2**，所以不必为 1.21.x 的 `custom_model_data` 写法做兼容；
> 但 `setCustomModelData(Integer)` 在 26.2 是否已标记 deprecated 未逐字确认（`javap` 不显示注解），见 §11。

### 8.6 三个"具体要写什么"

#### (a) 独立小刀物品

`src/main/resources/items/knife.yml`（McGO 自己的，**不注册进 IC**）：

```yaml
mcgo:knife_iron:
  material: IRON_SWORD
  customName: "<gray>战术小刀"
  itemModel: IRON_SWORD          # 皮肤：换成别的材质做"伪装"
  lore:
    - "<dark_gray>局内随身，永不掉落"
  maxStackSize: 1
  unbreakable: true               # 策划草案：刀是 10 点伤害的常驻物，不掉耐久
  glint: true                     # 策划草案：刀"均附魔"
  attributeModifiers:             # 若要改攻速/攻击力（10 点 = 5 颗心）
    - id: "mcgo:knife_damage"     # 修饰符 ID，必须唯一
      attribute: attack_damage
      amount: 9.0                 # 1(空手) + 9 = 10
      operation: ADD_NUMBER
      slot: mainhand
  pdc:
    - key: "mcgo:item_kind"
      type: STRING
      value: "KNIFE"
  customData:
    magicItemId: "mcgo:knife_iron"
    noPlacement: true
    noGrinder: true
```

代码侧：

```java
ItemStack knife = api.parseYamlToItems(yaml).get("mcgo:knife_iron").clone();
p.getInventory().setItem(1, knife);        // 固定第 2 格（策划草案 §48）
```

⚠️ **`material: IRON_SWORD` + `attack_damage` 会同时吃到原版剑的横扫/攻击冷却**。若只要"左键 10 点、无横扫"，更稳的是 `material: STICK`/`PAPER` + `itemModel: IRON_SWORD`（用 `item_model` 伪装），这样没有武器附带的原版攻击行为 —— **推断，需实机验证**（原版 `attack_damage` 是材质自带的默认属性修正，能不能被完全覆盖取决于组件写入顺序，建议用 `attributeModifiers` 显式声明全部需要的槽位）。

#### (b) 弩（枪）物品

```yaml
mcgo:gun_rifle_sculk:
  material: CROSSBOW
  customName: "<aqua>Sculk 精确步枪"
  itemModel: CROSSBOW
  lore:
    - "<gray>伤害 19 · 爆头 ×2.0 · 20 发"
    - "<dark_gray>按住右键连射"
  maxStackSize: 1
  unbreakable: true                 # 枪械不消耗耐久（耐久在本系统里没有语义）
  repairCost: 999                   # 配合 noGrinder 封铁砧
  tooltipDisplay:
    hiddenComponents: [attribute_modifiers]   # 藏掉没用的属性行
  pdc:
    - key: "mcgo:weapon_id"
      type: STRING
      value: "mcgo:gun_rifle_sculk"
  customData:
    magicItemId: "mcgo:gun_rifle_sculk"
    noPlacement: true
    noGrinder: true
```

要点：
1. **不要**写 `useCooldown`（枪的节奏由我们自己的 tick 任务控制，原版 CD 会和 `charged_projectiles` 打架）；
2. **不要**写 `consumable`/`food`（会让右键变成"吃"）；
3. `material` 必须是 `CROSSBOW`：只有弩才有"上膛"模型与 `charged_projectiles` 语义；
4. 弹匣/射速/爆头倍率**不写进 item yml**，写进 McGO 自己的 `data/weapons.yml`（AGENTS.md §5：数值唯一来源是 `05-武器数据表` + `weapons.yml`）。IC 只负责"长什么样"。

#### (c) 投掷物物品

```yaml
mcgo:grenade_he:
  material: SNOWBALL              # 载体：Snowball 是 Projectile，能收 ProjectileHitEvent 且可反弹
  customName: "<red>高爆手雷"
  maxStackSize: 1                 # 携带上限由背包槽位逻辑控制，不靠堆叠
  pdc:
    - key: "mcgo:throwable_id"
      type: STRING
      value: "HE"
  customData:
    magicItemId: "mcgo:grenade_he"
    noPlacement: true
```

要点：
1. 载体材质决定"投出去是什么实体"：`SNOWBALL` / `EGG` / `SPLASH_POTION` 都是 `Projectile`，`setVelocity` + `setGravity` 自己控制；
2. 反弹要自己写：`ProjectileHitEvent#getHitBlockFace()` → 反射速度、乘 0.8 切向/0.5 法向（策划草案 §50）；
3. 引爆计时用"登记 UUID + 1 tick 任务"（照抄 `tickTntShells` 的结构，但不用 `TNTPrimed`）；
4. 消耗用 `player.getInventory().getItemInMainHand().setAmount(n-1)`（**只动自己这一格**，禁止清背包 —— AGENTS.md §6.3）。

---

## 9. H — 哪些部分**不能照搬**

| 机制 | 为什么不能照搬 | 建议 |
| --- | --- | --- |
| **词条系统**（`CrossbowAffixData`/`CrossbowEffect`/`CROSSBOW_EFFECTS`/`CROSSBOW_AFFIX_LEVELS`/`forgeLimit`/`CrossbowLoreWriter` 整个文件） | PvE 法器的成长线：多重射击 9 发、宙斯 30% 50 伤、阿克琉斯 1% 1000 伤、锻造次数由外部工作站维护（`MAGIC-RES\items.yml`/`sets.yml`；Lore 里固定写"剩余可锻造次数"）。PvP 里这些是平衡灾难，而且 McGO 没有工作站 | **全删**。枪的差异只来自 `weapons.yml` 的数值 |
| **耐久消耗 / 铁砧封锁**（`applyLoadDurability`、`repairCost: 999`、`noGrinder`） | 枪械不该"用久报废"；`durabilityCost` 每发扣耐久会把 PvP 变成资源管理 | 枪设 `unbreakable: true`，不做耐久 |
| **副手实物弹药**（`CrossbowAmmoService.resolve` 按副手物品匹配、`allowedAmmo` 白名单、`ammoService.count`） | McGO 没有"背包里的子弹"：弹匣是枪的属性，备弹是无限或按购买决定 | 弹匣计数只写枪 PDC；**不要**做副手匹配 |
| **原版 25 tick 蓄力窗口**（`CrossbowAmmoConfig.fullReloadTicks` 告警、`completedBatches` 压缩节奏） | 它是因为"装填必须塞进原版一次蓄力"才存在的；我们全自动后不再走原版蓄力 | 换弹时长直接读 `weapons.yml.reloadTicks`，用 tick 任务倒计时 |
| **动作栏/Lore 实时刷新**（`ActionBarManager`、`CrossbowLoreWriter.updateLore` 每发都改 Lore） | 全自动 1~3 tick 一发时，每发改 Lore 会疯狂发包、且 Lore 变化会触发客户端重绘 | 弹匣数走**自家 HUD**（BossBar/actionbar 节流），Lore 只在换枪时写一次 |
| **"危险实体"过滤**（`Predicate<Entity> ammoTargets`，只打敌对生物/炒鸡怪，见 `MAGIC-DOC\item-effects\shooting-and-block-tools.md:180`） | PvE 语义。PvP 里敌人就是玩家，且要区分队友 | 换成"本局玩家 + 非队友 + 非旁观/无敌" |
| **InfernalMobs 联动**（`InfernalMobsService`、声纳显示词条、断腿封锁 ender） | 与枪械无关 | 全删 |
| **套装倍率**（`ArtisanModifierService.damageMultiplier/arrowSpeedMultiplier/preserveChance/capacityBonus`） | 需要外部套装系统 | 换成"枪械类别 + 配件" |
| **多重射击 / 重奏**（`volleyCount`、`multiShotAngle`、`pendingVolleys`） | 词条产物；霰弹枪的"多弹丸"是**另一种东西**（同一次击发、多颗独立弹丸、各自独立伤害衰减），语义不同 | 霰弹枪自己实现"一次击发 N 颗弹丸"，不要复用散射角那套（它按 `volley/2` 排布，中心发在正中，霰弹不需要"正中优先"） |
| **`HOLD_REPEAT_TICKS` 的"吞包"逻辑** | 它是为了**避免连发**（客户端模型抖动补丁） | McGO 要的正好相反：保留"识别同一次按住"的思想，但把后续包当**持续按住的心跳** |
| **`charged_projectiles` 存"展示用箭"** | 那是因为它有真实弹药物品（箭/药水箭/烟花）需要显示 | 我们弹匣里没有物品，只需放一支固定 `ARROW`（或干脆不放，见 §11 待验证项） |
| **`fireIntervalTicks` 的默认值表**（`CrossbowAmmoConfig.java:416-427`：箭系 4、爆炸 10…） | 是 PvE 手感，与"1200 RPM = 1 tick"量级完全不同 | 射速唯一真值放 `weapons.yml`，范围 1~24 tick |

---

## 10. 射击系统「可复用 / 需重写」清单

### 10.1 可直接复用（改包名即可）

| # | 能力 | 复用源码 | 备注 |
| --- | --- | --- | --- |
| R1 | `world.spawnArrow(loc, dir, speed, spread)` 生成弹丸 + 设置重力/穿透/拾取 | `CrossbowShotService.java:577-599`、`340-382` | 逐行可抄 |
| R2 | 弹丸打 PDC 标记（弹药 ID + 结算伤害 + 词条） | `CrossbowProjectileData.java:15-40`、`Keys.java:38-46` | 换成 `mcgo:bullet_damage` 等 |
| R3 | `ProjectileHitEvent` → 命中点解析 → 按类型分派 | `CrossbowImpactHandler.java:286-412`、`1119-1129` | 实体命中点要改成精确点（见 §5.5） |
| R4 | 插件直伤 + **恢复速度取消击退** | `CrossbowImpactHandler.java:1732-1750` | 核心手感 |
| R5 | 箭的"无击退"另一路：`setKnockbackStrength(0)` / 换 `setWeapon` | `javap AbstractArrow`、`HawkeyeCrossbowFeature.java:106-111` | 走原版命中时用 |
| R6 | **爆头判定 + 爆头音 + 爆头粒子** | `ArcherCombatService.java:119-187` | 换 `EntityDamageByEntityEvent` 为自己的结算点 |
| R7 | 拖尾：线段补点 + 上一帧位置表 + 失效清理 | `CrossbowImpactHandler.java:886-971` | 必须用线段版，别用游侠弩的"点"版 |
| R8 | 命中爆开：一次性 emit 两组粒子（方块碎屑 + 物品碎片） | `CrossbowImpactHandler.java:1716-1730` | 正好对应"命中特效"商城 |
| R9 | 锥形/射线瞬时命中（霰弹、狙击"射线枪"） | `1439-1478`（锥）、`1629-1686`（射线） | |
| R10 | 音效三路（本人/位置/广播）+ 命中叠层 | `Sounds.java` 全文件 | |
| R11 | 弹匣 PDC 读写（含"打空卸膛/有弹补膛"） | `CrossbowPdc.java` 全文件 | 键名换掉 |
| R12 | 1 tick 主循环组织方式（一个任务干所有事，`close()` 统一清理） | `ArtisanCrossbowFeature.java:106-132`、`158-176` | 与 AGENTS.md"一个权威 game loop"一致 |
| R13 | 事件优先级/取消策略的"最小侵入"写法 | `InteractListener.java:42-50`、`InteractListener.java:94-101` | 避免打死大厅菜单 |
| R14 | 自定义爆炸（伤害/击退分离） | `CustomExplosion` + `CrossbowImpactHandler.java:1148-1179` | 霰弹/手雷都用 |
| R15 | IC 物品发放/缓存模式（`parseYamlToItems` + clone + PDC 兜底） | `Maggoteers ItemService.java:51-71/170-190` | |

### 10.2 必须重写

| # | 能力 | 现状 | 要做什么 |
| --- | --- | --- | --- |
| W1 | **按住右键连射** | 不存在（重复包被吞） | `PlayerInteractEvent` 心跳（≤4~6 tick 超时）+ 1 tick 射击时钟 + 压掉原版那一发 |
| W2 | **射速/弹匣/换弹的数据源** | `crossbow_ammo.yml` + 词条 + 套装 | 全部走 `weapons.yml`（AGENTS.md §5） |
| W3 | **爆头的"精确命中点"** | 用 `arrow.getLocation()`（源码自认首版） | 用 `ProjectileHitEvent` 的精确点 / 线段求交；玩家头高比例实测标定 |
| W4 | **射程衰减** | 没有（只有 Hawkeye 弓的"距离增伤"反向逻辑，`MAGIC-DOC\...:35`） | 按 `近/中/远/霰弹` 预设实现分段衰减（纯函数 + 单测，AGENTS.md §7） |
| W5 | **消音距离** | 只有 `broadcast` 布尔 | 本局玩家 + 距离过滤，`radius` 由 `weapons.yml` 给 |
| W6 | **后坐力 / 开镜** | 完全不存在 | 需另行调研（本文不含） |
| W7 | **切枪时间** | 不存在 | 切手持 → 记 `readyAtTick`，期间禁止开火 |
| W8 | **持枪移速** | 不存在（原版弩不影响移速） | `Attribute.MOVEMENT_SPEED` 修饰符（要记账并在退出/换枪时移除） |
| W9 | **手枪/霰弹/狙击的"单发"** | 工匠弩本身就是点射 | 用同一套 tick 时钟，`fireMode: SEMI/AUTO/BURST` 分支 |
| W10 | **霰弹多弹丸** | 多重射击语义不同 | 一次击发 N 颗、各自独立伤害（可复用 R1 生成） |
| W11 | **三连发（Furnance）** | 无 | burst 状态机：击发后 3 发、内部 CD 8 tick |
| W12 | **投掷物反弹** | 无（工匠弩的 TNT/铁砧只会炸） | `ProjectileHitEvent` + 法向/切向分解 |
| W13 | **装备槽位/背包清理** | 工匠弩不碰背包 | 只清 `mczju:mi_id` 前缀物品（AGENTS.md §6.3） |
| W14 | **子弹实体账本** | 工匠弩只记 TNT/铁砧/尾迹 | 所有子弹登记 `ProjectileLedger`，结束按 UUID 清（AGENTS.md §6.3） |

---

## 11. 不确定 / 需实机验证

> 以下每条都写清楚"我看到了什么"和"我为什么不敢下结论"。

| # | 待验证 | 现有证据 | 验证方法 |
| --- | --- | --- | --- |
| V1 | 按住右键时客户端重复使用包的**真实间隔** | 源码注释"`HOLD_REPEAT_TICKS = 4`（客户端按住右键时的重复使用包间隔）"，`MAGIC\...\ArtisanCrossbowFeature.java:58-59` | 打日志统计 `PlayerInteractEvent(RIGHT_CLICK_AIR)` 到达间隔；若抖动 >6 tick，心跳超时要放宽 |
| V2 | 每 tick 重写 `charged_projectiles` 会不会导致客户端**模型闪烁/抬手回弹** | 工匠弩专门写了 `pendingRecharge` 补丁，注释提到"避免客户端反复抬手—放下造成模型抖动"（`:182-189`）。说明**存在**抖动风险 | 全自动模式下观察第一人称/第三人称弩模型 |
| V3 | 全自动时"取消 `EntityShootBowEvent`"会不会留下客户端预测残影 | 未测。工匠弩是"放行 + replace"，没试过"全取消" | 对比两种方案的手感与动画 |
| V4 | 玩家**背包无箭**时，`charged_projectiles` 已设置能否触发原版射击 | 逻辑上能（组件里就带着弹射物）；但 `EntityLoadCrossbowEvent` 被取消后是否还有别的门槛未测 | 单机造一把带组件的弩、清空箭，右键看是否射 |
| V5 | 原版箭伤公式 `ceil(speed × baseDamage=2.0)` 在 26.2 是否仍成立 | 只有配置注释（`crossbow_ammo.yml:67-68/221-222`） | 固定速度打训练人偶，记录实际伤害 |
| V6 | 声音可听半径 `≈ 16 × volume` | MC 通用规律，未在 26.2 实测 | 两个人相隔 8/16/32 格，用 volume 0.5/1.0/2.0 听 |
| V7 | 玩家爆头的 `headTopRatio` 该取多少 | 玩家高 1.8、眼高 1.62；默认 0.25 是按"生物"给的；`ArcherCombatService` 自己标注是"首版判定" | 用 `arrow.getLocation()` 与真实命中点对照，扫 0.15~0.30 |
| V8 | ~~`ProjectileHitEvent` 有没有精确命中点~~ **已确认没有** | `javap org.bukkit.event.entity.ProjectileHitEvent`（26.2.build.121）只有 `getEntity/getHitEntity/getHitBlock/getHitBlockFace` | 影响：爆头必须自己做包围盒求交（§5.5），或退回 `arrow.getLocation()` 近似 |
| V9 | `ItemMeta#setCustomModelData(Integer)` 在 26.2 是否 deprecated / 是否仍生效 | `javap` 能看到方法存在，但不显示注解 | 编译 + 实机看 `custom_model_data` 是否进物品 |
| V10 | `material: IRON_SWORD` + `attributeModifiers` 能否完全覆盖原版剑的伤害/攻速 | 未测；IC 的 `attributeModified` 是 **ADDED** 语义还是替换未确认 | 造刀看 tooltip 与实测伤害 |
| V11 | `ItemBuilder` 在 IC 升级后是否保持签名 | 不在 `api` 包（`builder` 包），无 `@ApiStatus` 标注 | 锁版本 `1.1.0`，升级前 diff |
| V12 | 断腿/爆头判定在**移动中的玩家**身上是否稳定 | 用的是 `arrow.getLocation()` + 目标当前 `BoundingBox`，两者不同 tick 可能错位 | 跑动中射击统计误判率 |
| V13 | 弹匣 PDC 在**创造模式中键取物**、**死亡掉落**、**箱子转移**后是否保留 | 都是物品 PDC，理论上跟随；未测 | 四条路径各测一次 |
| V14 | 狙击镜（开镜/FOV）与后坐力能否做到 | **本文未调研**；`策划草案.txt:25/57` 明确要求"先去网络上找样例" | 另开调研，不要在本系统里硬猜 |

---

## 12. 附：关键行号速查

| 主题 | 文件:行 |
| --- | --- |
| 1 tick 主循环 | `MAGIC\item\feature\artisan\ArtisanCrossbowFeature.java:106-132` |
| 交互入口（装填/开火分流） | 同上 `:153-278` |
| 同一次按住的吞包 | 同上 `:182-189` |
| F 键换弹 | 同上 `:284-295`、`:297-412` |
| 装填进度推进 | 同上 `:490-558` |
| 补膛 | 同上 `:560-593` |
| 装填提交（扣副手/写 PDC/扣耐久） | 同上 `:623-716` |
| 拦原版装填 | 同上 `:719-727` |
| 发射主流程 | `CrossbowShotService.java:115-227` |
| `spawnArrow` 生成 | 同上 `:577-599` |
| 直发（瞄实体） | 同上 `:666-717` |
| 扣弹 | 同上 `:891-938` |
| 每发后补 `charged` | 同上 `:940-955` |
| 命中分派 | `CrossbowImpactHandler.java:286-412` |
| 命中点解析 | 同上 `:1119-1129` |
| 直伤 + 取消击退 | 同上 `:1732-1750` |
| 爆炸（伤害/击退分离） | 同上 `:1131-1184` |
| 锥形（龙息） | 同上 `:1439-1501` |
| 射线（水晶） | 同上 `:1629-1686` |
| 命中爆开粒子 | 同上 `:1716-1730` |
| 拖尾 | 同上 `:886-971` |
| 爆头判定 | `MAGIC\set\capability\ArcherCombatService.java:119-187` |
| 音效三路 | `MAGIC\support\sound\Sounds.java:22-155` |
| 粒子引擎 | `MAGIC\particle\ParticleEngine.java:44-100` |
| 粒子工厂 | `MAGIC\particle\spawn\Particles.java:15-52` |
| PDC 键表 | `MAGIC\support\pdc\Keys.java:24-46` |
| 弹匣读写 | `MAGIC\item\feature\artisan\CrossbowPdc.java:22-131` |
| 弹药/弩配置解析 | `MAGIC\item\config\CrossbowAmmoConfig.java:180-343` |
| 弹药默认音/默认间隔 | 同上 `:416-497` |
| 实际弹药数值 | `MAGIC-RES\crossbow_ammo.yml`（水晶 `:152-167`、龙息 `:132-150`） |
| IC API | `javap io.mczju.mczjuitemcreator.api.ItemCreatorApi` |
| IC 字段解析 | `javap -c io.mczju.mczjuitemcreator.builder.ItemParser` |
| IC 物品定义 | `javap io.mczju.mczjuitemcreator.config.model.ItemDefinition` |
| IC 自定义数据 | `javap io.mczju.mczjuitemcreator.builder.model.CustomData` |
| IC 键/稀有度 | `IC-UNPACK\config.yml` |
| IC 调用范例 | `E:\Intellij_Idea\plugins\Maggoteers-release\src\main\java\io\mczju\maggoteers\item\ItemService.java:51-71` |
