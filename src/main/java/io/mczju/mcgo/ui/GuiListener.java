package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.MatchSession;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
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
                } else {
                    LoadoutMenu.handleLobbyClick(player, holder, slot);
                }
            }
            case CODEX -> CodexMenu.handleClick(player, holder, slot);
            case GAME_MENU -> GameMenu.handleClick(player, holder, slot);
            case BIO_RESULT -> BioResultMenu.handleClick(player, holder, slot);
            case GHOST_RESULT -> GhostResultMenu.handleClick(player, holder, slot);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof McGoMenuHolder) {
            event.setCancelled(true);
        }
    }

    /**
     * 选枪界面 ESC 关闭：下一 tick 如果玩家没有再打开选枪界面，就用上次武器/默认手枪出战，
     * 避免 sidebar 一直停在“选择武器中”。重新打开（选另一把）时顶层仍是 LOADOUT，跳过。
     */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof McGoMenuHolder holder
                && holder.type() == McGoMenuHolder.Type.TEAM) {
            TeamMenu.stopRefresh(event.getPlayer().getUniqueId());
        }
        // 房间设置关闭时落盘，避免重启后设置丢失（MGC 只在 saveGameRoom 时写 JSON）。
        if (event.getInventory().getHolder() instanceof McGoMenuHolder settingsHolder
                && settingsHolder.type() == McGoMenuHolder.Type.SETTINGS) {
            com.github.mczjuops.mczjugamecore.MCZJUGameCore.getGameRoomManager()
                    .saveGameRoom(io.mczju.mcgo.game.McGOGame.ID);
        }
        if (!(event.getInventory().getHolder() instanceof McGoMenuHolder holder)
                || (holder.type() != McGoMenuHolder.Type.LOADOUT
                && holder.type() != McGoMenuHolder.Type.BUY)) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player)
                || holder.game() == null || holder.game().session() == null) {
            return;
        }
        MatchSession session = holder.game().session();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !session.isAwaitingLoadout(player.getUniqueId())) {
                return;
            }
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof McGoMenuHolder h
                    && (h.type() == McGoMenuHolder.Type.LOADOUT || h.type() == McGoMenuHolder.Type.BUY)) {
                return;
            }
            if (session.isFfa() || session.isTdm() || session.isBio()) {
                session.spawnWithCurrentLoadout(player);
            } else {
                session.spawnWithLoadout(player, session.lastLoadoutOrDefault(player.getUniqueId()));
            }
        });
    }
}
