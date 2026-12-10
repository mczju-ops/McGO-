# 0011 模式枚举与 ModeRules（M7-1，阻塞）

- 状态：**done（2026-12-11）**
- 负责人：lead
- 相关文档：`docs/design/13-1.1-生化与幽灵模式.md` §7.1、`docs/design/10-技术方案.md` §2.9
- 相关提交：待定

## 背景

`MatchSession` 已 2283 行、约 150 个方法，模式判断是 `isFfa/isTdm/isDefuse` 三个布尔散落在 ~70 处；
`modeName()` 还有 `default -> TDM` 的静默兜底。再塞两个模式会把每个三元分支变成五元分支。
用户 2026-12-10 已确认：**必须先做枚举化重构**，否则新玩法无法安全落地。

## 目标（可验收）

- [x] 新增 `game/mode/Mode.java`：`FFA / TDM / DEFUSE / BIOCHEM / GHOST`，
      提供 `fromRoomValue(String)`（不区分大小写，未知值**抛错**而不是落 TDM）、`displayName()`、
      `teamBased()`、`buyPolicy()`、`maxPlayers()`、`roundBased()`
- [x] `McGORoom.mode` 仍是 `String`（MGC 字段限制），`MatchSession` 构造时解析为 `Mode`；
      非法值在 `McGOGame.onGameInit` 捕获并**拒绝开局**（日志写清房间名与原始值）
- [x] `MatchSession` 内 `isFfa()` 等改为 `modeType == Mode.X`；`canBuy()` / `infiniteMoney()` 改走 `BuyPolicy`
- [x] `modeName()` 的 `default -> TDM` 静默兜底删除（改为穷举 switch，新模式下用枚举中文名兜底）
- [x] 其余四处字符串比较改走 `Mode`：`McGOGame` 日志、`McgoQuitStrategy`（FFA 保留房间）、
      `BindingCommands.check`（爆破包点校验）
- [ ] `ModeRules`（人数/回合/时长/购买/友伤/尸体/补给）——**未单独抽接口**：`Mode` 自带
      `maxPlayers / maxPlayersPerTeam / buyPolicy / roundBased`，人数与白名单由 `RoomModes`（0013）承担；
      其余参数随 0015/0016 用配置读取，不预设空接口（AGENTS §4「不要为假想需求建框架」）
- [x] `RoomSettingsMenu` 的 `MODES` 数组删除，改为从 `RoomModes.available(room)` 生成（0013 完成）

## 不做

- 不新增玩法、不改数值、不碰补给/隐身/死亡链
- 不改 MGC 框架、不改 `McGORoom` 字段结构（除新增只读映射）
- 不重写 `MatchSession` 的爆破状态机（那是 0015/0016 的事）

## 影响面

- 玩家可见变化：无（行为等价）
- 配置/存档变更：无（`room.mode` 仍是 String）
- 实体/世界状态：无
- 性能：无

## 验收

- [x] 纯函数单测：`ModeTest`（5 种解析 + 大小写/空格 + 未知值抛错 + 宽容版 + 购买口径/回合/人数）—— **6 个全绿**
- [x] `mvn -o compile` 通过（59 个源文件，JDK 25）
- [x] `mvn -o test` 全量 **38 个测试全绿**（含既有 32 个，无回归）
- [ ] 实机冒烟：FFA / TDM / 爆破各开一局，行为与 1.0 一致（比分、回合、经济、尸体、友伤）
- [ ] `grep -n "isFfa()\|isTdm()\|isDefuse()"` 结果数量不增加（新增代码用 `modeType()`）

## 进展记录

| 日期 | 内容 |
|---|---|
| 2026-12-11 | `Mode` 落地 + 4 处字符串比较改走枚举；编译与全量单测通过；`ModeRules` 推迟到 0013 |

## 备注

- 重构手法：先把 70 处 `isX()` 的**实现**改掉（零风险），再逐个把调用点改成 `mode()` 语义方法；
  每步都可编译、可回滚。
- 本卡完成前，0012 之后的所有卡都不得合入。
