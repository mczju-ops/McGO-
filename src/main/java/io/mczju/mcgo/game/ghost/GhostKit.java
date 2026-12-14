package io.mczju.mcgo.game.ghost;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.GrenadeService;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.mode.Mode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * 幽灵模式的装备（docs/design/13 §4.3）：
 * 进攻方只有小刀、没有护甲；防守方 Block-19 + 小刀 + 免费拆弹器。
 */
public final class GhostKit {

    private GhostKit() {
    }

    /** 进攻方：清空 1~5 槽，只发小刀，并把皮革甲脱掉（隐身不该有轮廓）。 */
    public static void applyAttacker(McGOPlugin plugin, Player player) {
        clearMatchItems(plugin, player);
        player.getInventory().setHelmet(null);
        player.getInventory().setChestplate(null);
        player.getInventory().setLeggings(null);
        player.getInventory().setBoots(null);
        player.setAbsorptionAmount(0);
        if (plugin != null && plugin.weaponService() != null) {
            player.getInventory().setItem(2, plugin.weaponService().items().createKnife(player));
        }
        // 幽灵开局额外带 1 颗闪光弹（3 号投掷物槽）。
        if (plugin != null && plugin.grenades() != null) {
            player.getInventory().setItem(3, plugin.grenades().item(GrenadeService.Type.FLASH, 1));
        }
        player.setHealth(20.0);
    }

    /** 防守方：每回合重新发 Block-19 + 小刀（清掉上回合捡的补给枪），再补拆弹器与 3 秒拆弹权限。 */
    public static void applyDefender(McGOPlugin plugin, MatchSession session, Player player) {
        if (plugin == null || session == null) {
            return;
        }
        clearMatchItems(plugin, player);
        if (plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
            // 幽灵：Block-19 也走总弹量上限（2 个弹匣 = 32 发）。
            plugin.weaponService().items().applyGhostAmmoReserve(player, plugin.weapons());
        }
        if (plugin.armorService() != null) {
            var team = session.teamOf(player.getUniqueId());
            if (team != null) {
                plugin.armorService().apply(player, team);
            }
        }
        if (plugin.bombService() != null) {
            player.getInventory().setItem(4, plugin.bombService().kitItem());
        }
        session.giveKit(player.getUniqueId());
    }

    private static void clearMatchItems(McGOPlugin plugin, Player player) {
        if (plugin == null) {
            return;
        }
        if (plugin.weaponService() != null) {
            plugin.weaponService().resetCombatState(player);
            plugin.weaponService().removeMcgoItems(player);
        }
        if (plugin.grenades() != null) {
            plugin.grenades().removeItems(player);
        }
        if (plugin.bombService() != null) {
            plugin.bombService().removeItems(player);
        }
    }

    public static boolean isGhost(MatchSession session) {
        return session != null && session.modeType() == Mode.GHOST;
    }
}
