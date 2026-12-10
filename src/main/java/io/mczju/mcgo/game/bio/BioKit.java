package io.mczju.mcgo.game.bio;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.weapon.ItemFactory;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

/**
 * 生化的两套「装备外观」与两个自定义道具（docs/design/13 §3.3.3 / §3.6 / §3.7）。
 *
 * <p>关键数值：僵尸的真实血量仍是 20，坦度来自「保护 V（四件皮革甲）+ 抗性提升 IV」，
 * 所以皮革甲必须同时做两件事：**加 Protection 附魔**、**把护甲值压成 0**（负 ARMOR 修饰符）。
 * 这样才符合 ADR 0020 的「约 500 有效血」模型，而不是又吃护甲点又吃保护。
 */
public final class BioKit {

    /** 自定义道具的类型标记：{@code bio_skill} / {@code bio_berserk}。 */
    public static final String ITEM_ZOMBIE_SKILL = "bio_skill";
    public static final String ITEM_BERSERK = "bio_berserk";

    private static final Color ZOMBIE_GREEN = Color.fromRGB(0x33AA33);
    private static final Color HUMAN_WHITE = Color.fromRGB(0xFFFFFF);
    /** 抗性 IV 的时长（tick）：足够覆盖一整回合，回合结束/离开时显式移除。 */
    private static final int RESISTANCE_TICKS = 20 * 60 * 10;

    private BioKit() {
    }

    public static NamespacedKey itemKey(McGOPlugin plugin) {
        return new NamespacedKey(plugin, "bio_item");
    }

    /** 僵尸的 5 号技能物品：狂暴。 */
    public static ItemStack skillItem(McGOPlugin plugin) {
        return tagged(plugin, Material.ROTTEN_FLESH, ITEM_ZOMBIE_SKILL,
                Component.text("狂暴", NamedTextColor.RED, TextDecoration.BOLD),
                List.of(Component.text("右键：6 秒 速度 IV + 力量 IV", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
    }

    /** 暴走强化剂：幸存人类拿到的那瓶。 */
    public static ItemStack berserkItem(McGOPlugin plugin) {
        return tagged(plugin, Material.POTION, ITEM_BERSERK,
                Component.text("暴走强化剂", NamedTextColor.GOLD, TextDecoration.BOLD),
                List.of(Component.text("右键：失去枪械，换成桃木剑", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
    }

    private static ItemStack tagged(McGOPlugin plugin, Material material, String id,
                                    Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        var meta = stack.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(itemKey(plugin), PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    /** 取道具类型；不是生化道具返回 null。 */
    public static String itemId(McGOPlugin plugin, ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer()
                .get(itemKey(plugin), PersistentDataType.STRING);
    }

    /** 转成僵尸：清空 1~5 槽、发小刀 + 技能、绿色皮革甲（保护 V、护甲值 0）、抗性 IV。 */
    public static void applyZombie(McGOPlugin plugin, Player player, ItemFactory items) {
        clearLoadout(player);
        player.getInventory().setItem(2, items.createKnife());
        player.getInventory().setItem(4, skillItem(plugin));
        equipArmor(player, true);
        player.setAbsorptionAmount(0);
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, RESISTANCE_TICKS, 3,
                false, false, false));
        player.setHealth(20.0);
    }

    /** 回到人类：白色皮革甲（护甲值 0、无保护）、清掉僵尸效果。 */
    public static void applyHuman(McGOPlugin plugin, Player player) {
        clearLoadout(player);
        equipArmor(player, false);
        player.removePotionEffect(PotionEffectType.RESISTANCE);
        player.removePotionEffect(PotionEffectType.STRENGTH);
        player.setAbsorptionAmount(0);
        player.setHealth(20.0);
    }

    /** 离开对局/关服：卸掉生成的外观与效果（玩家状态账本之外的最后一道保险）。 */
    public static void restore(Player player) {
        player.getInventory().setHelmet(null);
        player.getInventory().setChestplate(null);
        player.getInventory().setLeggings(null);
        player.getInventory().setBoots(null);
        player.removePotionEffect(PotionEffectType.RESISTANCE);
        player.removePotionEffect(PotionEffectType.STRENGTH);
    }

    private static void clearLoadout(Player player) {
        for (int slot = 0; slot <= 4; slot++) {
            player.getInventory().setItem(slot, null);
        }
    }

    private static void equipArmor(Player player, boolean zombie) {
        Color color = zombie ? ZOMBIE_GREEN : HUMAN_WHITE;
        int[] armorValues = {1, 3, 2, 1};
        EquipmentSlotGroup[] groups = {EquipmentSlotGroup.HEAD, EquipmentSlotGroup.CHEST,
                EquipmentSlotGroup.LEGS, EquipmentSlotGroup.FEET};
        ItemStack[] pieces = {
                zombie ? head() : leather(Material.LEATHER_HELMET, color),
                leather(Material.LEATHER_CHESTPLATE, color),
                leather(Material.LEATHER_LEGGINGS, color),
                leather(Material.LEATHER_BOOTS, color)
        };
        for (int i = 0; i < pieces.length; i++) {
            ItemStack piece = pieces[i];
            var meta = piece.getItemMeta();
            if (zombie) {
                meta.addEnchant(Enchantment.PROTECTION, 5, true);
            }
            // 护甲值压成 0：皮革自带 1/3/2/1 点护甲，用负修饰符抵掉（与爆破队标甲同一套做法）。
            meta.addAttributeModifier(Attribute.ARMOR,
                    new AttributeModifier(new NamespacedKey("mcgo", "bio_armor_" + i),
                            -armorValues[i], AttributeModifier.Operation.ADD_NUMBER, groups[i]));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS,
                    ItemFlag.HIDE_UNBREAKABLE);
            meta.setUnbreakable(true);
            piece.setItemMeta(meta);
        }
        player.getInventory().setHelmet(pieces[0]);
        player.getInventory().setChestplate(pieces[1]);
        player.getInventory().setLeggings(pieces[2]);
        player.getInventory().setBoots(pieces[3]);
    }

    private static ItemStack head() {
        ItemStack stack = new ItemStack(Material.ZOMBIE_HEAD);
        var meta = stack.getItemMeta();
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.setUnbreakable(true);
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack leather(Material material, Color color) {
        ItemStack stack = new ItemStack(material);
        if (stack.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(color);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
