package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** 个人设置：27 格，点击循环切换，立即写回 playerdata。 */
public final class SettingsMenu {

    private SettingsMenu() {
    }

    public static void open(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        McGOPlayerData data = plugin == null || plugin.goCoins() == null
                ? null : plugin.goCoins().data(player.getUniqueId());
        if (data == null) {
            player.sendMessage(Component.text("玩家档案未加载。", NamedTextColor.RED));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.PLAYER_SETTINGS, null, null);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("McGO · 个人设置", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        inventory.setItem(10, GuiItems.button(Material.FEATHER, "镜头抖动",
                NamedTextColor.WHITE, "当前  " + shakeName(data.shakeLevel), "点击循环切换"));
        inventory.setItem(11, GuiItems.button(data.hitParticlesEnabled ? Material.LIME_DYE : Material.GRAY_DYE,
                "命中粒子", NamedTextColor.WHITE,
                "当前  " + onOff(data.hitParticlesEnabled), "点击切换"));
        inventory.setItem(12, GuiItems.button(data.trailParticlesEnabled ? Material.LIME_DYE : Material.GRAY_DYE,
                "拖尾粒子", NamedTextColor.WHITE,
                "当前  " + onOff(data.trailParticlesEnabled), "点击切换"));
        inventory.setItem(14, GuiItems.button(data.lowHealthWarning ? Material.RED_DYE : Material.GRAY_DYE,
                "低血量提示", NamedTextColor.WHITE,
                "当前  " + onOff(data.lowHealthWarning), "点击切换"));
        inventory.setItem(15, GuiItems.button(Material.BOOK, "默认聊天频道",
                NamedTextColor.WHITE, "当前  " + data.chatChannelDefault, "队伍 / 全局"));
        inventory.setItem(16, GuiItems.button(Material.NAME_TAG, "语言",
                NamedTextColor.GRAY, "简体中文（预留）"));
        inventory.setItem(26, GuiItems.button(Material.ARROW, "关闭", NamedTextColor.WHITE,
                "设置已保存"));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, int slot) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        McGOPlayerData data = plugin == null || plugin.goCoins() == null
                ? null : plugin.goCoins().data(player.getUniqueId());
        if (data == null) {
            player.closeInventory();
            return;
        }
        switch (slot) {
            case 10 -> data.shakeLevel = (data.shakeLevel + 1) % 3;
            case 11 -> data.hitParticlesEnabled = !data.hitParticlesEnabled;
            case 12 -> data.trailParticlesEnabled = !data.trailParticlesEnabled;
            case 14 -> data.lowHealthWarning = !data.lowHealthWarning;
            case 15 -> data.chatChannelDefault = "TEAM".equals(data.chatChannelDefault)
                    ? "GLOBAL" : "TEAM";
            case 16, 26 -> {
                player.closeInventory();
                player.sendMessage(Component.text("设置已保存。", NamedTextColor.GREEN));
                return;
            }
            default -> {
                return;
            }
        }
        data.touch();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
        open(player);
    }

    private static String shakeName(int level) {
        return switch (level) {
            case 0 -> "关";
            case 2 -> "高";
            default -> "低";
        };
    }

    private static String onOff(boolean value) {
        return value ? "开" : "关";
    }
}
