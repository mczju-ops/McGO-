package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.config.Messages;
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
        Messages m = plugin == null ? null : plugin.messages();
        McGOPlayerData data = plugin == null || plugin.goCoins() == null
                ? null : plugin.goCoins().data(player.getUniqueId());
        if (data == null || m == null) {
            player.sendMessage(m == null ? Component.text("messages.yml") : m.text("settings.no-profile"));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.PLAYER_SETTINGS, null, null);
        Inventory inventory = Bukkit.createInventory(holder, 27, m.text("settings.title"));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        inventory.setItem(10, GuiItems.item(Material.FEATHER, m.text("settings.shake"),
                m.text("settings.current", "value", shakeValue(m, data.shakeLevel)),
                m.text("settings.click-cycle")));
        inventory.setItem(11, GuiItems.item(
                data.hitParticlesEnabled ? Material.LIME_DYE : Material.GRAY_DYE, m.text("settings.hit"),
                m.text("settings.current", "value", onOff(m, data.hitParticlesEnabled)),
                m.text("settings.click-toggle")));
        inventory.setItem(12, GuiItems.item(
                data.trailParticlesEnabled ? Material.LIME_DYE : Material.GRAY_DYE, m.text("settings.trail"),
                m.text("settings.current", "value", onOff(m, data.trailParticlesEnabled)),
                m.text("settings.click-toggle")));
        inventory.setItem(14, GuiItems.item(
                data.lowHealthWarning ? Material.RED_DYE : Material.GRAY_DYE, m.text("settings.low-health"),
                m.text("settings.current", "value", onOff(m, data.lowHealthWarning)),
                m.text("settings.click-toggle")));
        inventory.setItem(15, GuiItems.item(Material.BOOK, m.text("settings.chat"),
                m.text("settings.current", "value",
                        "TEAM".equals(data.chatChannelDefault)
                                ? m.raw("settings.value.team") : m.raw("settings.value.global"))));
        inventory.setItem(16, GuiItems.item(Material.NAME_TAG, m.text("settings.language")));
        inventory.setItem(26, GuiItems.item(Material.ARROW, m.text("settings.close"),
                m.text("settings.saved")));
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
        Messages m = plugin.messages();
        switch (slot) {
            case 10 -> data.shakeLevel = (data.shakeLevel + 1) % 3;
            case 11 -> data.hitParticlesEnabled = !data.hitParticlesEnabled;
            case 12 -> data.trailParticlesEnabled = !data.trailParticlesEnabled;
            case 14 -> data.lowHealthWarning = !data.lowHealthWarning;
            case 15 -> data.chatChannelDefault = "TEAM".equals(data.chatChannelDefault)
                    ? "GLOBAL" : "TEAM";
            case 16, 26 -> {
                player.closeInventory();
                player.sendMessage(m == null ? Component.text("saved") : m.text("settings.saved"));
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

    private static String shakeValue(Messages m, int level) {
        return m.raw(switch (level) {
            case 0 -> "settings.value.off";
            case 2 -> "settings.value.high";
            default -> "settings.value.low";
        });
    }

    private static String onOff(Messages m, boolean value) {
        return m.raw(value ? "settings.value.on" : "settings.value.off");
    }
}
