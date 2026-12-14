package io.mczju.mcgo.weapon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import io.mczju.mczjuitemcreator.builder.ItemBuilder;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.economy.ShopCatalog;
import io.mczju.mcgo.economy.ShopService;
import io.mczju.mcgo.player.McGOPlayerData;
import io.mczju.mcgo.ui.WeaponColors;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;

import java.util.ArrayList;
import java.util.List;

/** 枪械/小刀的 ItemStack 构建与 PDC 读写；M2 只用原版物品 + PDC，不依赖资源包。 */
public final class ItemFactory {

    private final JavaPlugin plugin;
    private final NamespacedKey weaponKey;
    private final NamespacedKey ammoKey;
    private final NamespacedKey reserveKey;
    private final NamespacedKey knifeKey;
    private final NamespacedKey knifeDamageKey;
    private final NamespacedKey knifeSpeedKey;
    private final NamespacedKey peachKey;
    private final NamespacedKey slotPlaceholderKey;
    private final NamespacedKey utilitySpyglassKey;
    private final NamespacedKey taserKey;

    public ItemFactory(JavaPlugin plugin) {
        this.plugin = plugin;
        this.weaponKey = new NamespacedKey(plugin, "weapon");
        this.ammoKey = new NamespacedKey(plugin, "ammo");
        this.reserveKey = new NamespacedKey(plugin, "ammo_reserve");
        this.knifeKey = new NamespacedKey(plugin, "knife");
        this.knifeDamageKey = new NamespacedKey(plugin, "knife_damage");
        this.knifeSpeedKey = new NamespacedKey(plugin, "knife_speed");
        this.peachKey = new NamespacedKey(plugin, "peach_sword");
        this.slotPlaceholderKey = new NamespacedKey(plugin, "slot_placeholder");
        this.utilitySpyglassKey = new NamespacedKey(plugin, "utility_spyglass");
        this.taserKey = new NamespacedKey(plugin, "taser");
    }

    /** 1~5 号槽中“没有对应物品”的灰色玻璃占位符；协同换枪/换包靠它判断栏位。 */
    public ItemStack slotPlaceholder(int slot) {
        return slotPlaceholder(slot, "空槽位 · " + (slot + 1) + "号");
    }

    public ItemStack slotPlaceholder(int slot, String name) {
        ItemStack stack = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("该栏位没有装备", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(slotPlaceholderKey, PersistentDataType.INTEGER, slot);
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isSlotPlaceholder(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer()
                .has(slotPlaceholderKey, PersistentDataType.INTEGER);
    }

    public boolean isSlotPlaceholder(ItemStack stack, int slot) {
        if (!isSlotPlaceholder(stack)) {
            return false;
        }
        Integer value = stack.getItemMeta().getPersistentDataContainer()
                .get(slotPlaceholderKey, PersistentDataType.INTEGER);
        return value != null && value == slot;
    }

    /** 7 号位原版望远镜：用于修复开镜死亡后灵敏度变化；8 号位是游戏菜单。 */
    public ItemStack utilitySpyglass() {
        ItemStack stack = new ItemStack(Material.SPYGLASS);
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(utilitySpyglassKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    /** 6 号位电击枪：右键 3 格 hitscan，5 秒冷却。 */
    public ItemStack taser() {
        ItemStack stack = new ItemStack(Material.LIGHTNING_ROD);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text("电击枪", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("击晕靠近的敌人", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(taserKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public void giveUtilityItems(Player player) {
        // 电击枪改为购买道具（4 号槽，与拆弹器互斥），这里只发 7 号位望远镜。
        player.getInventory().setItem(7, utilitySpyglass());
    }

    public boolean isUtilitySpyglass(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer()
                .has(utilitySpyglassKey, PersistentDataType.BYTE);
    }

    public boolean isTaser(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer()
                .has(taserKey, PersistentDataType.BYTE);
    }

    public ItemStack createWeapon(WeaponSpec spec, int ammo, boolean scoped) {
        ItemStack stack = spec.isSpyglassScope() ? spyglassWithCrossbowModel() : new ItemStack(Material.CROSSBOW);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(spec.name(), WeaponColors.of(spec.price()), TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, spec.id());
        meta.getPersistentDataContainer().set(ammoKey, PersistentDataType.INTEGER, Math.max(0, ammo));
        meta.addEnchant(Enchantment.UNBREAKING, 10, true);
        // 耐久 X 只是内部保护，不把数值/附魔 tooltip 露在 lore 里。
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES,
                ItemFlag.HIDE_UNBREAKABLE);
        addBaseSpeed(meta, spec);
        meta.setCustomModelData(1000 + Math.abs(spec.id().hashCode() % 100));
        stack.setItemMeta(meta);
        // 除狙击枪外统一显示“上膛”的弩；狙击枪保留未上膛/开镜状态。
        if (!spec.isSniper()) {
            chargeCrossbow(stack);
        }
        applyScopeTexture(stack, spec, scoped);
        applyScopeSpeed(stack, spec, scoped);
        updateLore(stack, spec, ammo, scoped);
        return stack;
    }

    private void addBaseSpeed(ItemMeta meta, WeaponSpec spec) {
        double delta = spec.moveSpeed() - 1.0;
        if (Math.abs(delta) < 0.0001) {
            return;
        }
        NamespacedKey key = new NamespacedKey(plugin, "weapon_speed_" + spec.id());
        meta.addAttributeModifier(Attribute.MOVEMENT_SPEED,
                new AttributeModifier(key, delta, AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                        EquipmentSlotGroup.HAND));
    }

    /** 开镜额外减速：MULTIPLY_SCALAR_1 -0.55，和枪械基础移速乘算。 */
    public void applyScopeSpeed(ItemStack stack, WeaponSpec spec, boolean scoped) {
        if (stack == null || spec == null) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return;
        }
        NamespacedKey key = new NamespacedKey(plugin, "weapon_scope_" + spec.id());
        var modifiers = meta.getAttributeModifiers(Attribute.MOVEMENT_SPEED);
        if (modifiers != null) {
            for (AttributeModifier modifier : List.copyOf(modifiers)) {
                if (modifier.getKey().equals(key)) {
                    meta.removeAttributeModifier(Attribute.MOVEMENT_SPEED, modifier);
                }
            }
        }
        if (scoped) {
            // Sculk 的假开镜按用户要求只减速 50%；其余假开镜保持 55%。
            double reduction = "sculk".equals(spec.id()) ? -0.50 : -0.55;
            meta.addAttributeModifier(Attribute.MOVEMENT_SPEED,
                    new AttributeModifier(key, reduction,
                            AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                            EquipmentSlotGroup.HAND));
        }
        stack.setItemMeta(meta);
    }

    public ItemStack createKnife() {
        return createKnife("default");
    }

    /** 按玩家当前装备的皮肤生成小刀；所有模式共用。 */
    public ItemStack createKnife(Player player) {
        String skin = "default";
        try {
            McGOPlayerData data = new PlayerExt(player).getData(McGOPlayerData.class);
            if (data != null && data.equippedKnife != null && !data.equippedKnife.isBlank()) {
                skin = data.equippedKnife;
            }
        } catch (RuntimeException ignored) {
            // 档案未就绪时退回默认皮肤。
        }
        return createKnife(skin);
    }

    /**
     * 桃木剑（生化暴走）：木剑 + **真实伤害**（由 {@code WeaponService} 走 {@code DamageKind.TRUE} 结算）。
     *
     * <p>不加锋利：锋利是「物理伤害加成」，会被僵尸的保护 IV + 抗性 IV 砍到只剩零头（实测 4 刀）。
     * 真实伤害绕过减伤，直接在 20 真实血上结算 → 一刀带走。
     * 用独立 PDC 标记，不走小刀分支（否则会被当普通近战）。
     */
    public ItemStack createPeachSword() {
        ItemStack stack = new ItemStack(Material.WOODEN_SWORD);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        meta.displayName(Component.text("桃木剑", NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("真实伤害 · 对僵尸一击必杀", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(peachKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isPeachSword(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(peachKey, PersistentDataType.BYTE);
    }

    /** 按玩家已装备的皮肤生成小刀；伤害恒 20，只改材质/名称。 */
    public ItemStack createKnife(String skinId) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        ShopCatalog.ShopItem skin = shop == null ? null : shop.catalog().item(skinId);
        Material appearance = shop == null ? Material.IRON_SWORD : shop.knifeMaterial(skin);
        String name = shop == null ? "小刀" : shop.knifeName(skin);
        // 剑底座：所有皮肤统一 IRON_SWORD，外观由 item_model 承载；
        // 铲/锄/盾/矛只影响模型，不影响剑的属性语义。
        ItemStack stack;
        try {
            stack = ItemBuilder.of(Material.IRON_SWORD).itemModel(appearance).build();
        } catch (Throwable ignored) {
            stack = new ItemStack(Material.IRON_SWORD);
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return new ItemStack(Material.IRON_SWORD);
        }
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.UNBREAKING, 10, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES,
                ItemFlag.HIDE_UNBREAKABLE);
        meta.displayName(Component.text(name, NamedTextColor.WHITE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(knifeKey, PersistentDataType.BYTE, (byte) 1);
        meta.setCustomModelData(1100);
        meta.lore(List.of());
        // 属性必须显式给全：给物品 addAttributeModifier 之后，材质自带的属性会**整组被替换**，
        // 铁剑原来的 +6 攻击力、-2.4 攻速都不再存在（2026-12-11 实机：只写了 +13 → 平砍 14 点、攻速 4.0）。
        // 现在：玩家基础 1 + 19 = 20 点；玩家基础 4.0 - 2.4 = 1.6 攻速（满蓄力 0.625s）。
        meta.removeAttributeModifier(Attribute.ATTACK_DAMAGE);
        meta.removeAttributeModifier(Attribute.ATTACK_SPEED);
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE,
                new AttributeModifier(this.knifeDamageKey, KnifeStats.ATTACK_DAMAGE_MODIFIER,
                        AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(Attribute.ATTACK_SPEED,
                new AttributeModifier(this.knifeSpeedKey, KnifeStats.ATTACK_SPEED_MODIFIER,
                        AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack spyglassWithCrossbowModel() {
        try {
            return ItemBuilder.of(Material.SPYGLASS).itemModel(Material.CROSSBOW).build();
        } catch (Throwable ignored) {
            return new ItemStack(Material.SPYGLASS);
        }
    }

    public boolean isWeapon(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(weaponKey, PersistentDataType.STRING);
    }

    public boolean isKnife(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(knifeKey, PersistentDataType.BYTE);
    }

    public String weaponId(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
    }

    public int ammo(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return 0;
        }
        return stack.getItemMeta().getPersistentDataContainer()
                .getOrDefault(ammoKey, PersistentDataType.INTEGER, 0);
    }

    public void setAmmo(ItemStack stack, int ammo) {
        if (stack == null || !stack.hasItemMeta()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(ammoKey, PersistentDataType.INTEGER, Math.max(0, ammo));
        stack.setItemMeta(meta);
    }

    /** 备弹；{@code null} = 无限备弹（非幽灵模式/旧物品）。 */
    public Integer reserve(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer()
                .get(reserveKey, PersistentDataType.INTEGER);
    }

    public void setReserve(ItemStack stack, int reserve) {
        if (stack == null || !stack.hasItemMeta()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(reserveKey, PersistentDataType.INTEGER, Math.max(0, reserve));
        stack.setItemMeta(meta);
    }

    /** 幽灵补给枪：满弹匣 + 默认 2 个弹匣备弹（总 3 匣；Nether 等可用 ghost-total-ammo 覆盖）。 */
    public ItemStack createGhostWeapon(WeaponSpec spec) {
        ItemStack stack = createWeapon(spec, spec.magazine(), false);
        setReserve(stack, AmmoReserve.ghostInitial(spec.magazine(), spec.ghostTotalAmmo()));
        return stack;
    }

    /** 幽灵防守方每回合发的枪（含 Block-19）同样按总弹量写备弹。 */
    public void applyGhostAmmoReserve(Player player, WeaponCatalog catalog) {
        if (player == null || catalog == null) {
            return;
        }
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            applyGhostAmmoReserve(inventory.getItem(slot), catalog);
        }
        applyGhostAmmoReserve(inventory.getItemInOffHand(), catalog);
    }

    private void applyGhostAmmoReserve(ItemStack stack, WeaponCatalog catalog) {
        if (!isWeapon(stack)) {
            return;
        }
        WeaponSpec spec = catalog.weapon(weaponId(stack));
        if (spec != null) {
            setReserve(stack, AmmoReserve.ghostInitial(spec.magazine(), spec.ghostTotalAmmo()));
        }
    }

    public void updateLore(ItemStack stack, WeaponSpec spec, int ammo, boolean scoped) {
        // 局内武器 lore 只保留 description；数值/开火提示只在图鉴里。
        ItemMeta meta = stack.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (spec.description() != null && !spec.description().isBlank()) {
            McGOPlugin plugin = McGOPlugin.getInstance();
            var messages = plugin == null ? null : plugin.messages();
            Component line = messages == null
                    ? Component.text(spec.description(), NamedTextColor.GRAY)
                    : messages.text("weapon.lore.description", "description", spec.description());
            lore.add(line.decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        stack.setItemMeta(meta);
    }

    public void applyScopeTexture(ItemStack stack, WeaponSpec spec, boolean scoped) {
        if (!spec.isFakeScope()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof CrossbowMeta crossbow) {
            // 非狙击枪即便未开镜也保持上膛外观；只有狙击枪在未开镜时卸下箭。
            boolean charged = scoped || !spec.isSniper();
            crossbow.setChargedProjectiles(charged
                    ? List.of(new ItemStack(Material.ARROW)) : List.of());
            stack.setItemMeta(crossbow);
        }
    }

    private void chargeCrossbow(ItemStack stack) {
        if (stack.getType() != Material.CROSSBOW) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof CrossbowMeta crossbow) {
            crossbow.setChargedProjectiles(List.of(new ItemStack(Material.ARROW)));
            stack.setItemMeta(crossbow);
        }
    }

    /** 仅补空槽，不覆盖已有物品；用于回合准备保留武器时。 */
    public void fillEmptySlots(Player player) {
        for (int slot = 0; slot <= 4; slot++) {
            ItemStack current = player.getInventory().getItem(slot);
            if (current == null || current.getType().isAir()) {
                player.getInventory().setItem(slot, slotPlaceholder(slot));
            }
        }
    }

    public void giveDefaultLoadout(Player player, WeaponCatalog catalog) {
        WeaponSpec pistol = catalog.weapon(catalog.defaultPistol());
        if (pistol == null) {
            return;
        }
        for (int slot = 0; slot <= 4; slot++) {
            player.getInventory().setItem(slot, slotPlaceholder(slot));
        }
        player.getInventory().setItem(1, createWeapon(pistol, pistol.magazine(), false));
        player.getInventory().setItem(2, createKnife(player));
        giveUtilityItems(player);
    }

    private String hintOf(WeaponSpec spec, boolean scoped) {
        if (spec.isFakeScope()) {
            return scoped ? "已开镜  ·  右键开火" : "左键开镜  ·  右键开火";
        }
        return spec.isSpyglassScope() ? "按住右键开镜  ·  松手开火" : "右键开火  ·  F 换弹";
    }

    private String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((int) value) : String.format("%.1f", value);
    }
}
