package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.ui.GameMenu;
import io.mczju.mcgo.ui.McGoMenuHolder;
import io.mczju.mcgo.weapon.ItemFactory;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;

/**
 * 局内 1~5 号槽锁定：禁止丢弃/拖出/与其它槽交换枪械、小刀、投掷物、炸弹与占位符。
 * 自己的 GUI（McGoMenuHolder）不在这里拦，由各菜单处理。
 */
public final class InventoryGuard implements Listener {

    private final McGOPlugin plugin;

    public InventoryGuard(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent event) {
        MatchSession session = sessionOf(event.getPlayer());
        if (session == null) {
            return;
        }
        ItemStack item = event.getItemDrop().getItemStack();
        if (isLockedItem(item) || event.getPlayer().getInventory().getHeldItemSlot() <= 4) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("局内物品不能丢弃。", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getInventory().getHolder() instanceof McGoMenuHolder) {
            return;
        }
        if (sessionOf(player) == null || event.getClickedInventory() == null) {
            return;
        }
        if (!event.getClickedInventory().equals(player.getInventory())) {
            return;
        }
        int slot = event.getSlot();
        ClickType click = event.getClick();
        if (slot >= 0 && slot <= 4 || slot == 8
                || (click.isKeyboardClick() && event.getHotbarButton() >= 0 && event.getHotbarButton() <= 4)
                || (click.isKeyboardClick() && event.getHotbarButton() == 8)
                || click == ClickType.SWAP_OFFHAND
                || event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getInventory().getHolder() instanceof McGoMenuHolder
                || sessionOf(player) == null) {
            return;
        }
        for (int raw : event.getRawSlots()) {
            if (raw >= 0 && raw <= 4 || raw == 8) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private MatchSession sessionOf(Player player) {
        var game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo && mcgo.session() != null ? mcgo.session() : null;
    }

    private boolean isLockedItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        ItemFactory items = plugin.weaponService() == null ? null : plugin.weaponService().items();
        if (items != null && (items.isWeapon(item) || items.isKnife(item) || items.isSlotPlaceholder(item))) {
            return true;
        }
        if (plugin.bombService() != null
                && (plugin.bombService().isBomb(item) || plugin.bombService().isPlaceholder(item)
                || plugin.bombService().isKit(item))) {
            return true;
        }
        return (plugin.grenades() != null && plugin.grenades().type(item) != null)
                || GameMenu.isMenuItem(item);
    }
}
