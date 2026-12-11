package io.mczju.mcgo.ui;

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
import java.util.UUID;

/** 幽灵/爆破共用的对局结算：按击杀降序展示每一名玩家的战绩。 */
public final class GhostResultMenu {

    public record Row(UUID uuid, String name, int kills, int deaths, String side, boolean winner) {
    }

    private GhostResultMenu() {
    }

    public static void open(Player player, McGoMenuHolder holder, List<Row> rows, String subtitle) {
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("对局结算", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        inventory.setItem(4, GuiItems.item(Material.CLOCK,
                Component.text(subtitle, NamedTextColor.WHITE),
                Component.text("按击杀排名", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        int slot = 9;
        for (int i = 0; i < rows.size() && slot <= 44; i++) {
            Row row = rows.get(i);
            while (slot <= 44 && (slot % 9 == 0 || slot % 9 == 8)) {
                slot++;
            }
            if (slot > 44) {
                break;
            }
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta meta) {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(row.uuid()));
                meta.displayName(Component.text("#" + (i + 1) + "  " + row.name(),
                        row.winner() ? NamedTextColor.GOLD : NamedTextColor.WHITE,
                        TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
                meta.lore(List.of(
                        line("击杀  " + row.kills(), NamedTextColor.WHITE),
                        line("死亡  " + row.deaths(), NamedTextColor.GRAY),
                        line("阵营  " + row.side(), NamedTextColor.AQUA),
                        line(row.winner() ? "获胜" : "完成",
                                row.winner() ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY)));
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
