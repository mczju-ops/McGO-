package io.mczju.mcgo.game;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 爆破队伍皮革甲：颜色区分红/蓝，护甲值用 ARMOR 负修饰符抵消为 0。
 * 只由 McGO 发放和清理，不碰玩家原有装备。
 */
public final class ArmorService {

    private final NamespacedKey key;
    private final java.util.Map<java.util.UUID, ItemStack[]> originals = new java.util.HashMap<>();

    public ArmorService(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "team_armor");
    }

    public void apply(Player player, TeamColor team) {
        originals.computeIfAbsent(player.getUniqueId(), id -> new ItemStack[]{
                player.getInventory().getChestplate(),
                player.getInventory().getHelmet()
        });
        player.getInventory().setChestplate(piece(Material.LEATHER_CHESTPLATE, team,
                -3.0, "team_armor_chest", EquipmentSlotGroup.CHEST));
        player.getInventory().setHelmet(piece(Material.LEATHER_HELMET, team,
                -1.0, "team_armor_helmet", EquipmentSlotGroup.HEAD));
    }

    private ItemStack piece(Material material, TeamColor team, double armor,
                            String keyName, EquipmentSlotGroup slot) {
        ItemStack stack = new ItemStack(material);
        LeatherArmorMeta meta = (LeatherArmorMeta) stack.getItemMeta();
        meta.setColor(team == TeamColor.RED ? Color.RED : Color.BLUE);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(
                new NamespacedKey(key.getNamespace(), keyName), armor,
                AttributeModifier.Operation.ADD_NUMBER, slot));
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isTeamArmor(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public void remove(Player player) {
        ItemStack[] original = originals.remove(player.getUniqueId());
        if (original != null) {
            player.getInventory().setChestplate(original[0]);
            player.getInventory().setHelmet(original[1]);
            return;
        }
        if (isTeamArmor(player.getInventory().getChestplate())) {
            player.getInventory().setChestplate(null);
        }
        if (isTeamArmor(player.getInventory().getHelmet())) {
            player.getInventory().setHelmet(null);
        }
    }
}
