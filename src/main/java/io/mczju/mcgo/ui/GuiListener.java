package io.mczju.mcgo.ui;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** 只处理 McGoMenuHolder 的点击；别的插件菜单一律放行。 */
public final class GuiListener implements Listener {

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof McGoMenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) {
            return;
        }
        switch (holder.type()) {
            case ROOM_LIST -> RoomListMenu.handleClick(player, holder, slot);
            case TEAM -> TeamMenu.handleClick(player, holder, slot);
            case SETTINGS -> RoomSettingsMenu.handleClick(player, holder, slot);
            case BUY -> BuyMenu.handleClick(player, holder, slot, event.isRightClick());
            case SHOP -> ShopMenu.handleClick(player, holder, slot, event.isRightClick());
            case SHOP_CONFIRM -> ShopMenu.handleConfirm(player, holder, slot);
            case PLAYER_SETTINGS -> SettingsMenu.handleClick(player, slot);
            case LOADOUT -> {
                if (holder.game() != null && holder.game().session() != null) {
                    LoadoutMenu.handleClick(player, holder, slot, holder.game().session());
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof McGoMenuHolder) {
            event.setCancelled(true);
        }
    }
}
