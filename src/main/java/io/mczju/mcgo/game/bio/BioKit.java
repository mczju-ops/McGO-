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
 * 生化的两套「装备外观」与技能物品（docs/design/14 §3）。
 *
 * <p>关键数值：僵尸的真实血量仍是 20，坦度来自「保护 V（四件皮革甲）+ 抗性提升 IV」，
 * 所以皮革甲必须同时做两件事：**加 Protection 附魔**、**把护甲值压成 0**（负 ARMOR 修饰符）。
 * 生命提升 V 由 {@link ZombieSkillService} 用 HEALTH_BOOST 效果表达，不在这里改最大生命。
 */
public final class BioKit {

    /** 自定义道具的类型标记：{@code bio_skill} / {@code bio_berserk}。 */
    public static final String ITEM_ZOMBIE_SKILL = "bio_skill";
    public static final String ITEM_BERSERK = "bio_berserk";

    private static final Color ZOMBIE_GREEN = Color.fromRGB(0x33AA33);
    private static final Color HUMAN_WHITE = Color.fromRGB(0xFFFFFF);
    /** 抗性 IV 的时长（tick）：由 ZombieSkillService 每 20t 刷新，死亡/离开显式移除。 */
    private static final int RESISTANCE_TICKS = 20 * 60;

    private BioKit() {
    }

    public static NamespacedKey itemKey(McGOPlugin plugin) {
        return new NamespacedKey(plugin, "bio_item");
    }

    public static NamespacedKey skillKey(McGOPlugin plugin) {
        return new NamespacedKey(plugin, "bio_skill_id");
    }

    public static NamespacedKey armorKey(McGOPlugin plugin) {
        return new NamespacedKey(plugin, "bio_armor");
    }

    /** 僵尸的 5 号技能物品：兼容旧调用，默认狂暴。 */
    public static ItemStack skillItem(McGOPlugin plugin) {
        return skillItem(plugin, ZombieSkill.BERSERK);
    }

    /** 僵尸的 5 号技能物品：按角色生成名称/lore/PDC。 */
    public static ItemStack skillItem(McGOPlugin plugin, ZombieSkill skill) {
        ZombieSkill effective = skill == null ? ZombieSkill.BERSERK : skill;
        ItemStack stack = new ItemStack(effective.icon());
        var meta = stack.getItemMeta();
        meta.displayName(Component.text(effective.fullName(), NamedTextColor.RED, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                line("右键：" + effective.activeText()),
                line("冷却：" + effective.cooldownSeconds() + " 秒"),
                line("进化：" + effective.evolutionText())
        ));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(itemKey(plugin), PersistentDataType.STRING, ITEM_ZOMBIE_SKILL);
        meta.getPersistentDataContainer().set(skillKey(plugin), PersistentDataType.STRING, effective.id());
        stack.setItemMeta(meta);
        return stack;
    }

    /** 暴走强化剂：幸存人类拿到的那瓶。 */
    public static ItemStack berserkItem(McGOPlugin plugin) {
        ItemStack stack = new ItemStack(Material.POTION);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("暴走强化剂", NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(line("右键：失去枪械，换成桃木剑并回满血")));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(itemKey(plugin), PersistentDataType.STRING, ITEM_BERSERK);
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component line(String text) {
        return Component.text(text, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false);
    }

    /** 取道具类型；不是生化道具返回 null。 */
    public static String itemId(McGOPlugin plugin, ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer()
                .get(itemKey(plugin), PersistentDataType.STRING);
    }

    /** 取技能 id；旧物品没有新字段时回退 berserk。 */
    public static ZombieSkill skillOf(McGOPlugin plugin, ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        String raw = stack.getItemMeta().getPersistentDataContainer()
                .get(skillKey(plugin), PersistentDataType.STRING);
        return raw == null ? ZombieSkill.BERSERK : ZombieSkill.byIdOrDefault(raw);
    }

    /** 转成僵尸：清空 1~5 槽、发小刀 + 选中技能、按角色染胸甲、抗性 IV。 */
    public static void applyZombie(McGOPlugin plugin, Player player, ItemFactory items) {
        applyZombie(plugin, player, items, ZombieSkill.BERSERK);
    }

    public static void applyZombie(McGOPlugin plugin, Player player, ItemFactory items, ZombieSkill skill) {
        clearState(player);
        clearLoadout(player);
        player.getInventory().setItem(2, items.createKnife(player));
        player.getInventory().setItem(4, skillItem(plugin, skill));
        items.giveUtilityItems(player);
        equipArmor(player, skill == null ? ZombieSkill.BERSERK.chestColor() : skill.chestColor(), true);
        player.setAbsorptionAmount(0);
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, RESISTANCE_TICKS, 3,
                false, false, false));
        // 生命提升由 ZombieSkillService 在进化时挂；基础僵尸回到 20/20。
        // 死亡回调里不能 setHealth（会再次触发 PlayerDeathEvent 递归）。
        if (!player.isDead()) {
            player.setHealth(Math.min(20.0, player.getMaxHealth()));
        }
    }

    /** 回到人类：白色皮革甲（护甲值 0、无保护）、清掉所有生化效果。 */
    public static void applyHuman(McGOPlugin plugin, Player player) {
        clearState(player);
        clearLoadout(player);
        equipArmor(player, HUMAN_WHITE, false);
        if (McGOPlugin.getInstance() != null && McGOPlugin.getInstance().weaponService() != null) {
            McGOPlugin.getInstance().weaponService().items().giveUtilityItems(player);
        }
        player.setAbsorptionAmount(0);
        if (!player.isDead()) {
            player.setHealth(Math.min(20.0, player.getMaxHealth()));
        }
    }

    /** 离开对局/关服：卸掉自己发的僵尸甲/技能物品与效果；不碰玩家原装备。 */
    public static void restore(McGOPlugin plugin, Player player) {
        clearState(player);
        for (int slot = 0; slot <= 4; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (itemId(plugin, stack) != null) {
                player.getInventory().setItem(slot, null);
            }
        }
        for (var slot : new org.bukkit.inventory.EquipmentSlot[]{
                org.bukkit.inventory.EquipmentSlot.HEAD,
                org.bukkit.inventory.EquipmentSlot.CHEST,
                org.bukkit.inventory.EquipmentSlot.LEGS,
                org.bukkit.inventory.EquipmentSlot.FEET}) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (isBioArmor(plugin, stack)) {
                player.getInventory().setItem(slot, null);
            }
        }
        // 血量由 restoreSnapshot/复活流程处理；这里不 setHealth，
        // 避免死亡回调里再次触发 PlayerDeathEvent。
    }

    /**
     * 清除本插件可能写进 playerdata 的生化状态。
     * 保留玩家原有的其它药水（这里只清生化会添加的几种）。
     */
    public static void clearState(Player player) {
        player.removePotionEffect(PotionEffectType.RESISTANCE);
        player.removePotionEffect(PotionEffectType.STRENGTH);
        player.removePotionEffect(PotionEffectType.JUMP_BOOST);
        player.removePotionEffect(PotionEffectType.REGENERATION);
        player.removePotionEffect(PotionEffectType.HEALTH_BOOST);
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.removePotionEffect(PotionEffectType.INVISIBILITY);
        player.setAbsorptionAmount(0);
        player.setInvisible(false);
    }

    public static boolean isBioArmor(McGOPlugin plugin, ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer()
                .has(armorKey(plugin), PersistentDataType.BYTE);
    }

    private static void clearLoadout(Player player) {
        for (int slot = 0; slot <= 4; slot++) {
            player.getInventory().setItem(slot, null);
        }
    }

    private static void equipArmor(Player player, Color chestColor, boolean zombie) {
        Color main = zombie ? (chestColor == null ? ZOMBIE_GREEN : chestColor) : HUMAN_WHITE;
        Color rest = zombie ? ZOMBIE_GREEN : HUMAN_WHITE;
        int[] armorValues = {1, 3, 2, 1};
        McGOPlugin plugin = McGOPlugin.getInstance();
        EquipmentSlotGroup[] groups = {EquipmentSlotGroup.HEAD, EquipmentSlotGroup.CHEST,
                EquipmentSlotGroup.LEGS, EquipmentSlotGroup.FEET};
        ItemStack[] pieces = {
                zombie ? head() : leather(Material.LEATHER_HELMET, rest),
                leather(Material.LEATHER_CHESTPLATE, main),
                leather(Material.LEATHER_LEGGINGS, rest),
                leather(Material.LEATHER_BOOTS, rest)
        };
        for (int i = 0; i < pieces.length; i++) {
            ItemStack piece = pieces[i];
            var meta = piece.getItemMeta();
            if (zombie) {
                meta.addEnchant(Enchantment.PROTECTION, 4, true);
            }
            // 护甲值压成 0：皮革自带 1/3/2/1 点护甲，用负修饰符抵掉（与爆破队标甲同一套做法）。
            meta.addAttributeModifier(Attribute.ARMOR,
                    new AttributeModifier(new NamespacedKey("mcgo", "bio_armor_" + i),
                            -armorValues[i], AttributeModifier.Operation.ADD_NUMBER, groups[i]));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS,
                    ItemFlag.HIDE_UNBREAKABLE);
            meta.setUnbreakable(true);
            if (plugin != null) {
                meta.getPersistentDataContainer().set(armorKey(plugin), PersistentDataType.BYTE, (byte) 1);
            }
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
