# McGO 文档索引

> McGO 是运行在 MCZJUGameCore 下的 CS 风格 PvP 小游戏。
> **M6 已于 2026-12-10 完成，版本 1.0。** 本目录只保留现役文档；调研底稿、历史交接稿和已裁定问题已清理。

## 先读哪份

| 你是 | 先读 |
|---|---|
| 第一次接触项目 | [01-概述与核心循环](design/01-概述与核心循环.md) → [02-模式与回合规则](design/02-模式与回合规则.md) |
| 要玩 / 发给玩家 | 根目录 [README.md](../README.md)（玩家手册） |
| 要改数值 | [05-武器数据表](design/05-武器数据表.md) + [`data/weapons.yml`](data/weapons.yml) + [07-经济与商店](design/07-经济与商店.md) |
| 要写代码 | [10-技术方案](design/10-技术方案.md) → [AGENTS.md](../AGENTS.md) → [11-开发计划与验收](design/11-开发计划与验收.md) |
| 要开服 / 排障 | [运维手册](运维手册.md) + [12-运维-测试-风险](design/12-运维-测试-风险.md) |
| 想查历史决策 | `.agent/decisions/`、`.agent/journal/`、[附录A-草案裁定表](design/附录A-草案裁定表.md) |

## 现役设计文档

1. [01-概述与核心循环](design/01-概述与核心循环.md) — 定位、目标用户、核心循环、术语、范围
2. [02-模式与回合规则](design/02-模式与回合规则.md) — 个人死斗 / 团队死斗 / 爆破的规则与状态机
3. [03-大厅-房间-地图](design/03-大厅-房间-地图.md) — 大厅、多房间、队伍面板、房间设置、地图规范与点位
4. [04-武器与射击系统](design/04-武器与射击系统.md) — 射击、连发、换弹、切枪、散布、爆头、衰减、开镜
5. [05-武器数据表](design/05-武器数据表.md) — 全部武器数值与 STK/TTK
6. [06-投掷物](design/06-投掷物.md) — 烟、闪、雷、毒气与投掷物理
7. [07-经济与商店](design/07-经济与商店.md) — 局内经济、局外 Go 币、商店与皮肤、防刷
8. [08-UI与信息架构](design/08-UI与信息架构.md) — 侧边栏、Tab、HUD、菜单、聊天、击杀播报
9. [09-成长与收藏](design/09-成长与收藏.md) — 局外解锁线、收藏与展示（长期目标）
10. [10-技术方案](design/10-技术方案.md) — MGC 集成、模块划分、数据流、性能预算、安全设计
11. [11-开发计划与验收](design/11-开发计划与验收.md) — 里程碑、任务拆分、验收标准；M6 已收尾
12. [12-运维-测试-风险](design/12-运维-测试-风险.md) — 命令、配置、冒烟清单、风险
13. [附录A-草案裁定表](design/附录A-草案裁定表.md) — 早期草案的逐条取舍（历史参考）

## 机器可读数据

- [`data/weapons.yml`](data/weapons.yml) — 武器数值唯一来源（构建时拷贝，运行时读取）
- [`data/falloff.yml`](data/falloff.yml) — 距离衰减阶梯
- [`data/round-rules.yml`](data/round-rules.yml) — 回合时长、经济公式、购买阶段、对局增益
- [`data/shop.yml`](data/shop.yml) — 局外商店商品、价格、皮肤
- [`src/main/resources/messages.yml`](../src/main/resources/messages.yml) — 玩家可见 UI/HUD/击杀播报文案
- [`src/main/resources/config.yml`](../src/main/resources/config.yml) — 大厅、默认房间数、后坐力/散布开关

## 约定

- `docs/design/` 是玩法与数值的唯一事实来源；与代码不一致时先改文档再改代码。
- 武器数值改动必须同步 `design/05` 与 `data/weapons.yml`，并在 `.agent/journal/` 记录原因。
- 服务器实际配置在 `plugins/McGO/config.yml`，不要用仓库默认值覆盖现场房间/地图配置。
- 调研底稿、M4/M5 交接稿、已全部裁定的问题清单已删除；需要追溯时看 Git 历史与 `.agent/decisions/`。
