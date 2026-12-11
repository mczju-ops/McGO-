package io.mczju.mcgo.ui;

import io.mczju.mcgo.game.MatchSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/** 生化结算：54 格，按积分排序展示每一名玩家的成绩。 */
public final class BioResultMenu {

    private BioResultMenu() {
    }

    public static void open(Player player, McGoMenuHolder holder, List<MatchSession.BioScore> scores,
                            int rounds) {
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("生化结算", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        inventory.setItem(4, GuiItems.item(Material.CLOCK,
                Component.text("共 " + rounds + " 回合", NamedTextColor.WHITE),
                Component.text("按积分排名；击杀数只做参考", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        int slot = 9;
        for (int i = 0; i < scores.size() && slot <= 44; i++) {
            MatchSession.BioScore score = scores.get(i);
            while (slot <= 44 && (slot % 9 == 0 || slot % 9 == 8)) {
                slot++;
            }
            if (slot > 44) {
                break;
            }
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta meta) {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(score.uuid()));
                String state = score.eliminated() ? "已出局" : score.zombie() ? "僵尸" : "人类";
                meta.displayName(Component.text("#" + (i + 1) + "  " + score.name(),
                        i == 0 ? NamedTextColor.GOLD : NamedTextColor.WHITE, TextDecoration.BOLD)
                        .decoration(TextDecoration.ITALIC, false));
                meta.lore(List.of(
                        line("积分  " + score.points(), NamedTextColor.GOLD),
                        line("身份  " + state, score.zombie() ? NamedTextColor.GREEN : NamedTextColor.GRAY),
                        line("击杀  " + score.kills(), NamedTextColor.WHITE)));
                head.setItemMeta(meta);
            }
            inventory.setItem(slot, head);
            slot++;
        }
        inventory.setItem(49, GuiItems.button(Material.ARROW, "关闭", NamedTextColor.WHITE,
                "回到等待区"));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        if (slot == 49) {
            player.closeInventory();
        }
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
