package io.mczju.mcgo.map;

import io.mczju.mcgo.McGOPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

/** 绑定棒：左键 pos1、右键 pos2；只处理带 PDC 的 blaze rod。 */
public final class BindingWandListener implements Listener {

    private final NamespacedKey key;

    public BindingWandListener(McGOPlugin plugin) {
        this.key = new NamespacedKey(plugin, "bind_wand");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.LEFT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        var item = player.getInventory().getItemInMainHand();
        if (!item.hasItemMeta()
                || !item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
            return;
        }
        event.setCancelled(true);
        int index = event.getAction() == Action.LEFT_CLICK_BLOCK ? 0 : 1;
        McGOPlugin.getInstance().roomBindings().setSelection(player, index, event.getClickedBlock().getLocation());
        player.sendMessage(Component.text("pos" + (index + 1) + " = "
                + event.getClickedBlock().getX() + "," + event.getClickedBlock().getY()
                + "," + event.getClickedBlock().getZ(), NamedTextColor.GREEN));
    }
}
