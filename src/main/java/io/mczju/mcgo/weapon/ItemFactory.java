package io.mczju.mcgo.weapon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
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

    private final NamespacedKey weaponKey;
    private final NamespacedKey ammoKey;
    private final NamespacedKey knifeKey;
    private final NamespacedKey slotPlaceholderKey;

    public ItemFactory(JavaPlugin plugin) {
        this.weaponKey = new NamespacedKey(plugin, "weapon");
        this.ammoKey = new NamespacedKey(plugin, "ammo");
        this.knifeKey = new NamespacedKey(plugin, "knife");
        this.slotPlaceholderKey = new NamespacedKey(plugin, "slot_placeholder");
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

    public ItemStack createWeapon(WeaponSpec spec, int ammo, boolean scoped) {
        ItemStack stack = spec.isSpyglassScope() ? spyglassWithCrossbowModel() : new ItemStack(Material.CROSSBOW);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(spec.name(), WeaponColors.of(spec.price()), TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, spec.id());
        meta.getPersistentDataContainer().set(ammoKey, PersistentDataType.INTEGER, Math.max(0, ammo));
        meta.addEnchant(Enchantment.UNBREAKING, 10, true);
        meta.setCustomModelData(1000 + Math.abs(spec.id().hashCode() % 100));
        stack.setItemMeta(meta);
        applyScopeTexture(stack, spec, scoped);
        updateLore(stack, spec, ammo, scoped);
        return stack;
    }

    public ItemStack createKnife() {
        return createKnife("default");
    }

    /** 按玩家已装备的皮肤生成小刀；伤害恒 10，只改材质/名称。 */
    public ItemStack createKnife(String skinId) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        ShopCatalog.ShopItem skin = shop == null ? null : shop.catalog().item(skinId);
        Material material = shop == null ? Material.IRON_SWORD : shop.knifeMaterial(skin);
        String name = shop == null ? "小刀" : shop.knifeName(skin);
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return new ItemStack(Material.IRON_SWORD);
        }
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.UNBREAKING, 10, true);
        meta.displayName(Component.text(name, NamedTextColor.WHITE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(knifeKey, PersistentDataType.BYTE, (byte) 1);
        meta.setCustomModelData(1100);
        meta.lore(List.of(Component.text("左键挥刀  ·  伤害 10", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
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

    public void updateLore(ItemStack stack, WeaponSpec spec, int ammo, boolean scoped) {
        ItemMeta meta = stack.getItemMeta();
        List<Component> lore = new ArrayList<>();
        McGOPlugin plugin = McGOPlugin.getInstance();
        var messages = plugin == null ? null : plugin.messages();
        if (spec.description() != null && !spec.description().isBlank() && messages != null) {
            lore.add(messages.text("weapon.lore.description", "description", spec.description()));
        }
        if (messages != null) {
            lore.add(messages.text(spec.isShotgun() ? "weapon.lore.shotgun" : "weapon.lore.damage",
                    "damage", trim(spec.damage()),
                    "multiplier", trim(spec.headshotMultiplier())));
            lore.add(messages.text("weapon.lore.ammo",
                    "ammo", String.valueOf(ammo), "magazine", String.valueOf(spec.magazine())));
            lore.add(messages.text("weapon.lore.rate",
                    "interval", String.valueOf(spec.fireInterval()), "range", spec.rangePreset()));
            String hintKey = spec.isFakeScope()
                    ? (scoped ? "weapon.hint.fake-scoped" : "weapon.hint.fake")
                    : (spec.isSpyglassScope() ? "weapon.hint.spyglass" : "weapon.hint.normal");
            lore.add(messages.text("weapon.lore.hint-scope", "hint", messages.raw(hintKey)));
        } else {
            lore.add(Component.text("伤害  " + trim(spec.damage())
                    + (spec.isShotgun() ? "（锥形）" : "  ·  爆头 ×" + trim(spec.headshotMultiplier())),
                    NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("弹药  " + ammo + " / " + spec.magazine(), NamedTextColor.WHITE)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("射速  " + spec.fireInterval() + "t  ·  射程 " + spec.rangePreset(),
                    NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text(hintOf(spec, scoped), NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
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
            if (scoped) {
                crossbow.setChargedProjectiles(List.of(new ItemStack(Material.ARROW)));
            } else {
                crossbow.setChargedProjectiles(List.of());
            }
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
        String skin = "default";
        try {
            McGOPlayerData data = new PlayerExt(player).getData(McGOPlayerData.class);
            if (data != null && data.equippedKnife != null && !data.equippedKnife.isBlank()) {
                skin = data.equippedKnife;
            }
        } catch (RuntimeException ignored) {
            // 档案未就绪时退回默认铁剑。
        }
        player.getInventory().setItem(2, createKnife(skin));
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
