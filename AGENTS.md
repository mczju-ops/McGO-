# AGENTS.md — McGO 项目工作约定

> 本文件是本仓库的**唯一入口约定**。任何 AI Agent（或人类协作者）在修改本仓库前必须先读：
> 1. 本文件；
> 2. `docs/README.md`（文档索引）；
> 3. 与任务相关的 `docs/design/*`；
> 4. `.agent/README.md`（Agent 协作流程）。
>
> 若本文件与代码、草案、口头描述冲突，**以本文件 + `docs/design/` 定稿文档为准**；
> 发现冲突先记入 `.agent/decisions/`，不要自行选择一边实现。

---

## 1. 项目是什么

| 项 | 值 |
|---|---|
| 项目名 | **McGO**（开发名；游戏内 MGC 显示名：`McGO！！！！！`） |
| 一句话 | 基于 **MCZJUGameCore（MGC）** 框架、以**弩为枪**的 CS 风格 PvP 小游戏：个人死斗 + 团队死斗 + 爆破模式 |
| 形态 | MGC 子插件（Paper 插件，非独立服务端） |
| 服务器 | 私有 Paper 服，常年在线；并发 ≤ 40；每年真实玩家数百 |
| Paper API | `26.2.build.121-stable`（**不是** 1.21.x，不要按旧版本推断 API） |
| Java | 25 |
| 框架依赖 | `com.github.mczju-ops:MCZJUGameCore:1.5.0`（provided） |
| 物品依赖 | `io.mczju:MCZJUItemCreator:1.1.0`（provided） |
| 构建 | Maven（`pom.xml`），产物 `target/McGO-*.jar` |
| 游戏 ID | `mcgo`（加入用 `/mgc joinroom mcgo <房间>`） |
| Java 包 | `io.mczju.mcgo` |
| 语言 | 代码注释、日志、文档、提交信息**一律中文**（专有名词、API 名保留英文） |
| 状态 | **1.1（2026-12-12）：生化 + 幽灵 + 队伍语音** |

### 1.1 设计目标（摘要）

1. **手感优先**：射击、击退、爆头、换弹、切枪的手感要接近 CS，而不是"MC 射箭"。
2. **可复用**：武器数据全部配置化，新增一把枪不改代码。
3. **可运维**：房间/地图/点位全在管理菜单里可视化编辑，不手改文件。
4. **不越界**：严格遵守 `mgc-subplugin-safety` 的安全红线（见 §6），绝不广域操作实体/玩家/世界状态。
5. **小团队可维护**：宁可少写抽象，不要为假想需求建框架。

### 1.2 明确不做（非目标）

- 不做客户端模组、**v1 不做资源包**；一切表现由服务端完成。
- 不做跨服匹配、排位、天梯（当前只做单服多房间）。
- 不做 PvE、不做 Boss、不做职业/技能（那是 Anomaly/Maggoteers 的领域）。
- 不兼容 1.21.x 及更早版本；不做 Spigot/Folia 兼容层。
- 不引入数据库、Redis、消息队列（玩家数据量级用 YAML/JSON 足够）。

---

## 2. 文档优先（Documentation-Driven）

**玩法/数值/UI/协议的任何变更，先改文档，再改代码。**

```
docs/
├── README.md                 文档索引与阅读顺序
├── design/                   定稿设计（唯一事实来源）
│   ├── 01-概述与核心循环.md
│   ├── 02-模式与回合规则.md
│   ├── 03-大厅-房间-地图.md
│   ├── 04-武器与射击系统.md
│   ├── 05-武器数据表.md        ← 数值唯一来源（与 data/weapons.yml 同步）
│   ├── 06-投掷物.md
│   ├── 07-经济与商店.md
│   ├── 08-UI与信息架构.md
│   ├── 09-成长与收藏.md
│   ├── 10-技术方案.md
│   ├── 11-开发计划与验收.md
│   ├── 12-运维-测试-风险.md
│   └── 附录A-草案裁定表.md
├── 运维手册.md
└── data/                     机器可读数据（weapons.yml 等），代码从这里读
.agent/
├── README.md                 协作流程
├── tasks/                    任务卡（一个任务一个 md）
├── decisions/                决策记录（ADR，一事一档）
└── journal/                  工作日志（按日期）
```

规则：

- `docs/design/` 里写「定稿」；早期草案与争议记录留在 `附录A` 和 `.agent/decisions/`。
- 调研底稿、历史交接稿、已裁定问题清单已在 M6 收尾时清理；新调研结论直接回写 `docs/design/`，不再恢复 `docs/research/`。
- 改数值必须同时改 **`docs/design/05-武器数据表.md`** 与 **`docs/data/weapons.yml`**，并在 `.agent/journal/` 记一笔原因。
- 文档用 UTF-8、中文标点；表格优先于长段落。

---

## 3. 常用命令

```powershell
# 构建（默认不自动跑，见 §7）
mvn -q clean package

# 只编译
mvn -q -DskipTests compile

# 本地部署到测试服（路径按现场实际改）
Copy-Item target\McGO-*.jar <测试服>\plugins\ -Force
```

- 服务器控制台命令前缀：`/mcgo`（玩家）、`/mcgoop`（管理员）。
- MGC 自带命令：`/mgc joinroom mcgo <房间>`、`/mgcop room ...`、`/mgc leave`。

### 3.1 构建后必须部署到测试服（2026-12-11 用户要求）

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\deploy-test.ps1 -Build
```

- 测试服目录 `E:\MCpaper`（JDK 25 在 `E:\MCpaper\_jdk25`，Maven 用 IDEA 自带的）。
- 脚本会：`mvn package` → 旧 jar 备份到 `E:\MCpaper\_jar-backup\` → 复制到 `plugins/` → 校验 SHA256。
- **不重启服务器**；服务器在跑时 Windows 会锁 jar，先停服再部署。

---

## 4. 目录与代码结构约定

```
src/main/java/io/mczju/mcgo/
├── McGOPlugin.java            插件入口：注册 MGC 游戏、命令、监听器、配置
├── config/                    ConfigManager + 各领域配置对象（预解析，不裸读 YAML）
├── game/                      McGOGame（继承 AbstractGame）、McGORoom、模式实现
│   ├── mode/                  死斗 / 团队死斗 / 爆破 三套规则
│   └── round/                 回合状态机（准备→进行→结算）
├── weapon/                    武器数据、物品构建、射击、换弹、弹道、爆头、后坐力、开镜
├── combat/                    伤害结算、射程衰减、命中反馈、击杀播报
├── equipment/                 装备槽位、防弹衣、小刀、投掷物
├── economy/                   局内经济、局外 Go 币、商店
├── ui/                        容器菜单、侧边栏、Tab、HUD
├── chat/                      队内/全局聊天路由
├── map/                       地图定义、复活点、包点、等待区
├── player/                    对局内玩家状态、玩家状态还原账本
├── command/                   Brigadier 命令
├── listener/                  事件监听（薄，只做路由与守卫）
└── util/                      纯工具
src/main/resources/
├── plugin.yml
├── config.yml
└── data/weapons.yml           武器数值（构建时拷贝，运行时只读）
```

**命名与风格**

- 继承 MGC 系列既有风格：构造注入、无 Lombok、`record` 用于不可变数据载体、注释写「为什么」。
- 类名用英文，玩家可见文本用中文 + MiniMessage。
- 不建公共 API / SPI，不做第三方扩展点。
- 武器/模式用**数据 + 枚举**驱动，不要为每把枪写一个类。
- 监听器里只做：取上下文 → 判断归属 → 交给 Service；不在监听器里写业务长逻辑。

---

## 5. 武器与数值约定（高频改动区）

1. **一把枪 = `weapons.yml` 里的一条记录**。代码里禁止出现武器专属的硬编码数值。
2. 字段必须齐全（缺字段构建期报错），必填项见 `docs/design/05-武器数据表.md` §字段定义：
   `id / 名称 / 类别 / 价格 / 伤害 / 爆头倍率 / 弹匣 / 换弹 / 移速 / 切枪 / 射击间隔 / 消音 / 射程预设 / 音效 / 开火模式`。
   伤害是**每发总伤害**（霰弹枪也是总伤害）；子弹是**即时命中**，没有弹速/弹丸数/实体。
3. 伤害单位是**点（HP）**，玩家 20 点生命，允许小数（保留 1 位）。
4. 所有"射速"以 **tick 间隔**为唯一真值；RPM 是展示换算（`RPM = 1200 / 间隔tick`），不要反过来存 RPM。
5. 射程衰减只由 `射程预设` 决定（近/中/远/霰弹），不要在单把枪上写衰减曲线。
6. 变更任何数值，必须给出「击杀所需命中数 STK」与「理论 TTK」的变化，写进 journal。

---

## 6. 安全红线（违反即打回，不是建议）

> 完整版见 `mgc-subplugin-safety` 技能与 `docs/design/10-技术方案.md` §安全设计。
> 以下是**硬性**要求，任何 PR/提交都要能自证。

### 6.1 禁止的广域操作

- ❌ `world.getEntities()` / `getLivingEntities()` / `getEntitiesByClass()` 后批量 `remove/kill/damage/teleport/setHealth`。
- ❌ 以 `Bukkit.getOnlinePlayers()` / `Bukkit.getWorlds()` 为范围做状态修改或播报。
- ❌ 删除/清空不是自己创建的 team、objective、计分板。
- ❌ 无过滤 `event.setCancelled(true)`（会打死 MGC 大厅菜单、别的玩法）。
- ❌ 改世界规则/时间/天气/难度（除非用户点名，且必须记原值并还原）。
- ❌ 在别的插件目录写文件；`Bukkit.reload()`；禁用别的插件。

### 6.2 必须做到

- 任何实体操作先判**归属**（PDC 标记 / 本局 UUID 账本 / 半径 + 类型白名单），缺一则不动。
- 范围界定失败时**fail-safe 跳过 + 告警**，绝不退化成"全世界"。
- 清场三层：① 对局结束按 UUID 账本删（失败进 `pending` 幂等重试）② 重启兜底（PDC + 点位 ±64 格 + 只扫已加载区块）③ 对局开始、玩家传送后再兜底一次。
- 玩家状态（无敌/飞行/药水/经验/背包）**落盘的必须先记账**，并有 `PlayerQuit / PlayerJoin / ProfileLoaded / onEnable` 四个还原入口。
- `onDisable` 里先判 `plugin.isEnabled()`，再碰调度器。
- 所有清理日志带**数量**，便于对账。

### 6.3 本项目特有的雷区

- **局内玩家背包**：只删自己 PDC 标记的物品，绝不清空背包（MGC 大厅道具在 9 号格）。
- **子弹无实体**：枪械是水晶弹即时命中，不生成箭/雪球；需要账本的是投掷物/炸弹/尸体展示（`GrenadeLedger` / `BombLedger` / `CorpseLedger`），结束/中止/退出按 UUID 清，不用 `getNearbyEntities` 兜底删别家的。
- **聊天拦截**：只拦本局玩家的 `AsyncChatEvent`，且必须放行以 `/` 开头和 MGC 自己的命令。

---

## 7. 构建与测试

- **默认不跑** `mvn package`、不跑全量测试；只做源码级审查。
- 涉及下列内容时**必须**补纯函数单测（`src/test/java`）：
  经济结算（含封顶/下包奖励）、射程衰减、爆头判定、霰弹锥形命中、回合状态机（含加时）、退出判负规则、清场范围判定。
- 不允许声称"已编译/已通过/已在服上验证"，除非真的执行过并留下日志。
- 实机验证只走 `docs/design/12-运维-测试-风险.md` 的冒烟清单，逐条打勾。

---

## 8. Git 约定

- 分支：`main` 常绿；功能分支 `feat/<主题>`，修复 `fix/<主题>`。
- 提交信息：`<类型>(<范围>): <中文摘要>`，类型限 `feat/fix/docs/refactor/test/chore/balance`。
  例：`balance(weapons): 狙击枪统一改为 2 发击杀`
- 一个提交只做一件事；文档与对应数值改动放在**同一个提交**。
- **不执行 `git push`**；`git commit` 仅在任务要求或收尾时执行。
- 不提交 `target/`、日志、测试服目录。

---

## 9. Agent 协作流程

1. 领任务前先读 `.agent/tasks/` 里是否有同主题任务卡；没有就新建一张（模板见 `.agent/README.md`）。
2. 动手前在 `.agent/journal/YYYY-MM-DD.md` 写「计划」三行：目标 / 影响面 / 验证方式。
3. 遇到以下情况**停下来记 ADR**（`.agent/decisions/NNNN-标题.md`）再继续：
   - 两种合理解释且影响玩家体验；
   - 会改配置/存档格式；
   - 需要 NMS / 协议层 / 资源包；
   - 与草案或既有文档冲突。
4. 收尾必须更新：文档、任务卡状态、journal 的「实际结果 / 未验证项」。
5. 同一目录下多个 Agent 并行时，**各写各的文件**；合并由主 Agent 统一做，避免互相覆盖。

---

## 10. 交付前自检清单

- [ ] 改动与任务卡一致，没有顺手扩大范围
- [ ] 涉及的数值/规则已同步到 `docs/design/` 与 `docs/data/`
- [ ] 没有引入 §6 的禁止操作；新增实体/状态都有归属与清理路径
- [ ] 退出 / 掉线 / 关服 / 重启四条链都想过
- [ ] 新增配置项有默认值，缺省行为与旧版本一致
- [ ] journal 写清「没验证什么」
