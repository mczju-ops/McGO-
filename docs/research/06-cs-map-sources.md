# 06 · CS 经典地图的 Minecraft 存档调研

> 问题：Dust II / Nuke / Train 能不能从网上直接找存档？
> 结论：**能找到不少重制版，但没有一个能直接当 McGO 地图用**——要么是基岩版、要么是整张独立世界、
> 要么是建筑展示图，而且都需要改造成 lobby 世界内的区域 + 补点位。

---

## 1. 找到的候选

### Java 版（更接近可用）

| 地图 | 来源 | 说明 |
|---|---|---|
| Dust II（de_dust2 精确重制，带 schematic） | [Planet Minecraft · de_dust2](https://www.planetminecraft.com/project/dust-ii---recreation---aem-network-nazi-zombies/) | 无资源包、比例还原；schematic 可粘贴到 lobby 世界；发布较早，版本需转换 |
| Dust II CS2（Codre） | [Planet Minecraft · Valve Maps 合集](https://www.planetminecraft.com/collection/254358/valve-maps/) | 建筑向、下载量高；整张世界 |
| Dust II（LesRaisins，1.20.1/1.21.1） | [millida.net](https://millida.net/en/maps/lesraisins-csgo-dust-ii) | 整张世界存档（约 574KB），可转成区域后使用 |

### 基岩版（不能直接用）

| 地图 | 来源 | 说明 |
|---|---|---|
| CS 1.6 Dust II | [MCModsHub](https://mcmodshub.com/mod/72964) | `.mcworld`，基岩版 |
| Counter-Strike FC（Mirage/Dust2/Train/Nuke） | [modscraft](https://modscraft.net/en/maps/page,1,3,11111-counter-strike-mirage.html) | 基岩版一键包 |
| Counter-Strike Bedrock | [MCFUN](https://mcfun.cc/resource/counter-strike) | 基岩版，带买枪/下包脚本 |

> Nuke / Train 的 **Java 版**专门重制较少，多数出现在"CS 合集"里（基岩版）；
> 需要的话可以按 Dust II 的方式找 schematic 或委托建筑。

---

## 2. 为什么不能直接用

1. **世界形态**：McGO 的地图是 **lobby 世界内的一块 AABB 区域**（用户 2026-12-08 裁定），
   而下载存档都是独立世界；需要 WorldEdit 复制进 lobby 并保证不与其它区域重叠。
2. **比例与玩法**：CS 地图按 CS 的移动速度/跳跃高度设计，MC 的移动/跳跃不同；
   直接搬会导致"路口太远/箱子跳不上/狙位太强"。
3. **点位缺失**：没有 McGO 需要的等待区、准备区、10 个红/蓝出生点、20 个 FFA 点、A/B 包点。
4. **版权**：Dust II/Nuke/Train 是 Valve 的知识产权；私服自用风险较低，但不建议公开分发。
5. **质量参差**：建筑展示图可能没有内部结构/可通行性，不能当 FPS 图。

---

## 3. 建议

| 方案 | 成本 | 适用 |
|---|---|---|
| A 用 schematic 粘贴 Dust II 到 lobby，再补点位 | 低~中 | 首发最快 |
| B 参考 CS 布局自己/委托建筑 | 中~高 | 想要 10v10 与 MC 手感 |
| C 先用简单对称图（非 CS 复刻）验证玩法 | 低 | M0~M4 开发期 |

**推荐**：开发期用 C（一张 80×80 的测试图），上线前用 A 做 Dust II、用 B 做 Nuke/Train。

---

## 4. 参考链接

- [Planet Minecraft · de_dust2（schematic）](https://www.planetminecraft.com/project/dust-ii---recreation---aem-network-nazi-zombies/)
- [Planet Minecraft · Valve Maps 合集](https://www.planetminecraft.com/collection/254358/valve-maps/)
- [millida · LesRaisins Dust II（Java）](https://millida.net/en/maps/lesraisins-csgo-dust-ii)
- [MCModsHub · CS 1.6 Dust II（基岩）](https://mcmodshub.com/mod/72964)
- [modscraft · Counter-Strike FC（基岩）](https://modscraft.net/en/maps/page,1,3,11111-counter-strike-mirage.html)
- [MCFUN · Counter-Strike（基岩）](https://mcfun.cc/resource/counter-strike)
