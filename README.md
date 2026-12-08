# McGO · 枪火行动

> **MGC 框架下的 CS 风格 PvP 小游戏策划案 + Agent 工作环境**
> 原始草案：[`策划草案.txt`](策划草案.txt) → 定稿入口：[`docs/README.md`](docs/README.md)

---

## 这是什么

McGO 是一个跑在 **Paper 26.2** 上、接入 **MCZJUGameCore（MGC）** 的多房间 PvP 小游戏：

- **个人死斗**：8~16 人混战，复活自选武器，限时击杀最多者胜。
- **团队死斗**：红蓝对抗，团队击杀定胜负。
- **爆破**：CS 式回合制，买枪、经济、下包/拆包、半场交换、先到 7 胜。

**用弩当枪**：物品外观是 IC 构建的弩，子弹由服务端生成并逐 tick 推进，
所以射速、弹道、爆头、距离衰减、后坐力全部服务端可控。

- 游戏 ID：`mcgo`（`/mgc join mcgo`）
- Java 包：`io.mczju.mcgo`（待建代码）
- 依赖：`MCZJUGameCore:1.5.0`、`MCZJUItemCreator:1.1.0`、Paper `26.2`

## 当前状态

| 部分 | 状态 |
|---|---|
| 调研（5 份底稿） | ✅ |
| 策划案（13 篇） | ✅ |
| 武器/规则数据（YAML） | ✅ |
| Agent 工作环境（AGENTS.md / .agent / git） | ✅ |
| 插件代码 | ⬜ 未开始（M0 任务卡已就绪） |
| 实机验证 | ⬜ 全部未验证（见 `docs/design/12`） |

## 目录

```
McGO/
├── AGENTS.md                 # 项目约定、安全红线、文档优先流程（先读这个）
├── README.md                 # 本文件
├── 策划草案.txt               # 原始需求（135 行）
├── docs/
│   ├── README.md             # 文档索引与阅读顺序
│   ├── design/               # 13 篇定稿（唯一事实来源）
│   ├── research/             # 5 份调研底稿（证据链）
│   └── data/                 # weapons.yml / round-rules.yml / maps/
└── .agent/
    ├── README.md             # 任务卡 / ADR / journal 模板
    ├── tasks/                # 任务卡（0001 已完成、0002/0003 待做）
    ├── decisions/            # 4 份 ADR（开镜、退出判负、地图占用、伤害重算）
    └── journal/              # 工作日志
```

## 快速阅读

1. **想了解玩法** → [`01-概述`](docs/design/01-概述与核心循环.md) → [`02-模式与回合规则`](docs/design/02-模式与回合规则.md)
2. **想看数值** → [`05-武器数据表`](docs/design/05-武器数据表.md)（与 [`weapons.yml`](docs/data/weapons.yml) 同步）
3. **想写代码** → [`10-技术方案`](docs/design/10-技术方案.md) + [`AGENTS.md`](AGENTS.md)
4. **想知道改了什么** → [`附录A-草案裁定表`](docs/design/附录A-草案裁定表.md)

## 与草案的 7 处口径差异

草案本身是完整的想法，但有 7 处必须调整才能落地（逐条理由见附录 A 的 D 节）：

1. **伤害重算**：草案的 20 伤害在 20 点生命下是一枪必杀；定稿按目标击杀弹数（STK）重算 21 把枪。
2. **经济封顶**：草案公式无上限，10 回合后经济失效；定稿加封顶 + 半场重置。
3. **"lobby 已修好"**：lobby 只是大厅；每张对战图仍需等待区/战斗区/出生点/包点。
4. **狙击开镜**：26.2 **没有 FOV API**，望远镜开镜时客户端忽略左键 → v1 用"假开镜 + 左键开火"（ADR 0001）。
5. **工匠弩移植**：只移植数据/物品/装填/连射机制，发射改为服务端 `spawnArrow`。
6. **霰弹伤害口径**：按"单弹丸 × 弹丸数"，不是总和。
7. **Kravager 射速 60**：按笔误修正为 600。

> 这 7 条不是擅自改需求，是"按草案原样做会坏"的地方；评审时请重点看
> [`附录A`](docs/design/附录A-草案裁定表.md) 与 [`12`](docs/design/12-运维-测试-风险.md) §8 的 Q1~Q10。

## 关键调研结论（都有证据）

- **MGC 1.5.0**：`registerGame` 反射 `new` Game → 配置必须先加载；房间字段必须 `public` 非 `final`；
  `endGame()` 不释放房间，必须走 `GameManager`；队内聊天/自动平衡要自己写。
- **Paper 26.2**：没有 FOV API；`ProjectileHitEvent` 没有 `getHitLocation()`；后坐力可以用
  `teleport(Relative.YAW/PITCH)` 做相对旋转；`damage()` 前要 `setNoDamageTicks(0)`。
- **Anomaly 实机经验**：客户端按住右键约每 5 tick 才发一个 use 包，连发要靠 tick 补射；
  `World#spawnArrow` 才能让箭不"斜着飞"；爆头必须用包围盒比例，不能用箭坐标。

## 下一步

1. 评审 7 处差异与 Q1~Q10（尤其 Q1 开镜、Q4 生命值、Q7 经济封顶）。
2. 领 [`0002-M0骨架`](.agent/tasks/0002-M0骨架.md)：建 pom + 主类 + 房间，跑通 `/mgc join`。
3. M2 前先做实验 E1/E4/E5（连发间隔、连发伤害、高速隧穿），结论回写文档。

## 约定

- 文档优先：改玩法/数值先改 `docs/design/` 与 `docs/data/`，再改代码。
- 安全红线：见 [`AGENTS.md`](AGENTS.md) §6（禁止广域实体操作、清场三层、玩家状态还原）。
- 不跑构建、不声称"已验证"；实机结论写进 `docs/design/12`。
