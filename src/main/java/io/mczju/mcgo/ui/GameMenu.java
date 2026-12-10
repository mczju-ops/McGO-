package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.McGOGame;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** 局内菜单：右键罗盘打开；房间设置 / 重新选枪 / 退出游戏。 */
public final class GameMenu {

    private GameMenu() {
    }

    private static NamespacedKey menuKey() {
        return new NamespacedKey(McGOPlugin.getInstance(), "game_menu");
    }

    public static ItemStack item() {
        ItemStack stack = new ItemStack(Material.COMPASS);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text("McGO 菜单", NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("右键打开局内菜单", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(menuKey(), PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public static boolean isMenuItem(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer()
                .has(menuKey(), PersistentDataType.BYTE);
    }

    public static void give(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.getInventory().setItem(8, item());
    }

    public static void remove(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        ItemStack current = player.getInventory().getItem(8);
        if (isMenuItem(current)) {
            player.getInventory().setItem(8, null);
        }
    }

    public static void open(Player player, McGOGame game) {
        MatchSession session = game == null ? null : game.session();
        if (session == null) {
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.GAME_MENU, game, session.room());
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("McGO · 菜单", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }

        inventory.setItem(11, GuiItems.item(Material.COMPARATOR,
                Component.text("队伍界面", NamedTextColor.WHITE, TextDecoration.BOLD),
                Component.text("队伍、准备、开始与房间设置", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));

        boolean ffa = session.isFfa();
        boolean bioPrep = session.isBio() && session.phase() == io.mczju.mcgo.game.MatchPhase.PREP;
        boolean canRebuy = ffa || session.isTdm() || bioPrep;
        inventory.setItem(13, GuiItems.item(
                canRebuy ? Material.CROSSBOW : Material.GRAY_DYE,
                Component.text("重新购买武器", canRebuy ? NamedTextColor.WHITE : NamedTextColor.GRAY,
                        TextDecoration.BOLD),
                Component.text(!canRebuy ? "仅死斗 / 生化准备阶段可用"
                                : bioPrep ? "打开购买界面（本回合预算 3000）"
                                : "打开购买界面（死斗免费）",
                        NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));

        inventory.setItem(15, GuiItems.item(Material.BARRIER,
                Component.text("退出游戏", NamedTextColor.RED, TextDecoration.BOLD),
                Component.text("离开当前房间", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        McGOGame game = holder.game();
        MatchSession session = game == null ? null : game.session();
        if (session == null) {
            player.closeInventory();
            return;
        }
        if (slot == 11) {
            player.closeInventory();
            TeamMenu.open(player, game);
            return;
        }
        if (slot == 13) {
            boolean ffa = session.isFfa();
            boolean bioPrep = session.isBio() && session.phase() == io.mczju.mcgo.game.MatchPhase.PREP;
            if (!ffa && !session.isTdm() && !bioPrep) {
                player.sendMessage(Component.text("现在不能重新购买武器（死斗随时 / 生化仅准备阶段）。",
                        NamedTextColor.RED));
                return;
            }
            player.closeInventory();
            session.reselectWeapon(player);
            return;
        }
        if (slot == 15) {
            player.closeInventory();
            player.performCommand("mgc leave");
        }
    }
}
