package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.game.room.menu.GameRoomSelectMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * MGC 游戏图标兼容：MGC 的 {@code GameMeta} 只收 {@link Material}，没法给图标加附魔。
 *
 * <p>所以在「选择房间」界面打开时，把槽位 4 的图标换成**附魔耐久 X 的望远镜**，
 * 名字与 lore 从原图标复制，保留原有视觉信息。只改 MGC 的 {@link GameRoomSelectMenu}，
 * 其他菜单一律不碰。
 */
public final class GameIconListener implements Listener {

    private static final int ICON_SLOT = 4;

    @EventHandler(priority = EventPriority.MONITOR)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getInventory().getHolder() instanceof GameRoomSelectMenu)) {
            return;
        }
        ItemStack original = event.getInventory().getItem(ICON_SLOT);
        ItemStack icon = new ItemStack(Material.SPYGLASS);
        ItemMeta meta = icon.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.addEnchant(Enchantment.UNBREAKING, 10, true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        Component name = original != null && original.getItemMeta() != null
                ? original.getItemMeta().displayName() : null;
        if (name != null) {
            meta.displayName(name);
        }
        List<Component> lore = original != null && original.getItemMeta() != null
                ? original.getItemMeta().lore() : null;
        meta.lore(lore != null ? lore : List.of(Component.text("MC版CS")));
        icon.setItemMeta(meta);
        event.getInventory().setItem(ICON_SLOT, icon);
    }
}
