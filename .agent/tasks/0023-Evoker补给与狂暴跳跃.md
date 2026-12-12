# 0023 Evoker 加入生化补给（3100）+ 狂暴加跳跃提升 III

- 状态：done
- 负责人：lead
- 相关文档：docs/design/13 §3.4/§3.7/§3.8；docs/design/05 §3.6；docs/design/07 §2；docs/data/{weapons,round-rules}.yml
- 相关提交：未提交

## 背景

用户 2026-12-12 要求：

1. Evoker-8 加入生化模式补给，价格调整到 **3100**；
2. 僵尸技能「狂暴」增加 **跳跃提升 III**。

## 目标（可验收）

- [x] `evoker8` 价格 1800 → **3100**（`docs/data/weapons.yml`，`data-version` 5 → 6 以覆盖服务器旧文件）。
- [x] 生化补给池加入 `evoker8`，权重 **10**（总权重 100 → 110）。
- [x] 狂暴 6 秒内追加 `JUMP_BOOST` amplifier 2（跳跃提升 III）。
- [x] 6 秒结束、死亡/回合重置/离开对局时清除跳跃提升。
- [x] 技能物品 lore 与文档同步。
- [x] 单测/编译通过。

## 实现

| 位置 | 改动 |
|---|---|
| `docs/data/weapons.yml` | `evoker8.price: 3100`；`meta.data-version: 6` |
| `SupplyService.randomItem` | 生化池 ids 增加 `evoker8`，weights 增加 `10` |
| `BioListener.useZombieSkill` | 6 秒内加 `JUMP_BOOST`（amplifier 2），结束时移除 |
| `BioKit` | 技能 lore 加跳跃提升；`applyHuman` / `restore` 清 `JUMP_BOOST` |
| `docs/data/round-rules.yml` | `zombie-skill.effects.jump-boost-amplifier: 2` |

## 影响面

- Evoker-8 在爆破/幽灵经济里从 1800 档升到 3100 档；生化预算 3000，仍**不可直接购买**，只能补给捡。
- 生化补给 8 选 1，Evoker 约 9.1%（10/110）；其他项概率略降。
- 狂暴期间僵尸跳跃高度提高，可上箱子/矮台；速度/力量数值不变。
- 无新增实体/账本；跳跃提升是药水效果，离开/重置时已清理。

## 验收

- [x] `mvn test` 全绿。
- [x] `tools/deploy-test.ps1 -Build` 部署到 `E:\MCpaper\plugins\McGO-1.1.jar`（旧包备份 `McGO-1.1-20261212-220517.jar`）。
- [ ] 实机：生化补给能开出 Evoker-8；商店/购买界面价格 3100；狂暴期间能跳上矮台，6 秒后恢复。

## 备注

- Evoker 当前 `damage: 20`（2026-12-11 裁定），05 数据表 §3.6 的伤害列仍是旧的 10，属历史遗留，未在本次顺手改。
- `weapons.yml` 的 `data-version` 升到 6，服务器下次启动会备份并覆盖 `plugins/McGO/data/weapons.yml`。
