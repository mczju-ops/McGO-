# McGO 策划案 · 文档索引

> 本仓库是「McGO」（MGC 框架下的 CS 风格 PvP 小游戏）的**完整策划案 + Agent 工作环境**。
> 原始草案见根目录 `策划草案.txt`，其中每一条的取舍见 [`附录A-草案裁定表.md`](design/附录A-草案裁定表.md)。

## 怎么读

| 你是 | 先读 |
|---|---|
| 第一次接触项目 | [01-概述与核心循环](design/01-概述与核心循环.md) → [02-模式与回合规则](design/02-模式与回合规则.md) |
| 要改数值 | [05-武器数据表](design/05-武器数据表.md) + [05A-数值体检](design/05A-数值体检与待重算.md) + [07-经济与商店](design/07-经济与商店.md) + [`data/weapons.yml`](data/weapons.yml) |
| 要写代码 | [M5 开始交接](交接-M5开始.md) → [M4 后交接](交接-M4完成后.md) → [上下文摘要](上下文摘要.md) → [AGENTS.md](../AGENTS.md) |
| 要排期 | [11-开发计划与验收](design/11-开发计划与验收.md) |
| 要上线/排查 | [12-运维-测试-风险](design/12-运维-测试-风险.md) · [运维手册](运维手册.md) |
| 想看裁定 | [待裁定问题](待裁定问题.md)（Q01~Q34，已全部裁定） |
| 想知道"为什么这么定" | [附录A-草案裁定表](design/附录A-草案裁定表.md) + [`.agent/decisions/`](../.agent/decisions/) |
| 想看调研底稿 | [`research/`](research/)（含 MGC API、工匠弩、Paper 26.2 能力、狙击镜与后坐力、CS2 规则） |

## 定稿文档

1. [01-概述与核心循环](design/01-概述与核心循环.md) — 定位、目标用户、核心循环、术语表、范围
2. [02-模式与回合规则](design/02-模式与回合规则.md) — 死斗 / 团队死斗 / 爆破的完整规则与状态机
3. [03-大厅-房间-地图](design/03-大厅-房间-地图.md) — 大厅、多房间、队伍面板、房间设置、地图规范与点位
4. [04-武器与射击系统](design/04-武器与射击系统.md) — 射击模型、连射、换弹、切枪、后坐力与散布、爆头、衰减、开镜
5. [05-武器数据表](design/05-武器数据表.md) — 全部武器数值（**草案原值**，含 20/28/32 有效生命的 STK/TTK）
5A. [05A-数值体检与待重算](design/05A-数值体检与待重算.md) — 含防弹衣后的强弱排序与"哪些可能真要改"
6. [06-投掷物](design/06-投掷物.md) — 烟/闪/雷/毒气与投掷物理
7. [07-经济与商店](design/07-经济与商店.md) — 局内经济、局外 Go 币、商店与皮肤、防刷
8. [08-UI与信息架构](design/08-UI与信息架构.md) — 侧边栏、Tab、HUD、菜单、聊天、击杀播报
9. [09-成长与收藏](design/09-成长与收藏.md) — 局外解锁线、任务、收藏与展示
10. [10-技术方案](design/10-技术方案.md) — MGC 集成、模块划分、数据流、性能预算、安全设计
11. [11-开发计划与验收](design/11-开发计划与验收.md) — 里程碑、任务拆分、验收标准
12. [12-运维-测试-风险](design/12-运维-测试-风险.md) — 命令、配置、冒烟清单、风险与未决问题
13. [实现缺口与开工检查](design/13-实现缺口与开工检查.md) — 哪些能写、哪些先 spike
14. [附录A-草案裁定表](design/附录A-草案裁定表.md) — 草案 135 行的逐条裁定
15. [待裁定问题](待裁定问题.md) — Q01~Q34 的裁定记录（2026-12-08，已全部裁定）

## 机器可读数据

- [`data/weapons.yml`](data/weapons.yml) — 武器数值唯一来源（代码读取它，文档 §05 与它同步）
- [`data/falloff.yml`](data/falloff.yml) — 近/中/远/霰弹的阶梯衰减（默认值 = 草案，可按地图覆盖）
- [`data/round-rules.yml`](data/round-rules.yml) — 回合时长、经济公式、购买阶段、对局增益（占位，按 §02/§07 填写）
- [`data/shop.yml`](data/shop.yml) — 局外商店商品/价格/粒子/小刀皮肤唯一来源（M5 读取）
- [`messages.yml`](../src/main/resources/messages.yml) — 玩家可见 UI/HUD/击杀播报文案（MiniMessage；启动时只补缺失键）
- [`data/weapons.yml`](data/weapons.yml) — 每把枪的 `description` 也在这里编辑

## 调研底稿

| 文件 | 内容 |
|---|---|
| `research/01-mgc-api.md` | MGC 1.5.0 API：AbstractGame / Room / Team / Sidebar / Menu / 计时器 |
| `research/02-crossbow-and-ic.md` | 工匠弩实现、弹药、右键连射检测、IC 物品构建 |
| `research/03-paper262-capabilities.md` | Paper 26.2 能力核查：FOV/开镜、抖动、伤害、粒子、聊天、计分板 |
| `research/04-anomaly-gun-system.md` | AnomalyContainment 已实机验证的枪械系统（本项目的直接前身） |
| `research/05-web-scope-recoil-cs-rules.md` | 外部方案与 CS2 规则基线 |
| `research/06-cs-map-sources.md` | FPS/枪战地图（爆破 + 死斗）的 Minecraft 可下载来源与可用性 |
| `research/07-weapon-name-origins.md` | 21 把武器的现实原型与 MC 元素猜测 |

> 调研稿是**过程证据**，可能过时；与 `design/` 冲突时以 `design/` 为准。
