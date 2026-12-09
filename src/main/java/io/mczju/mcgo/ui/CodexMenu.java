package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.weapon.WeaponCatalog;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;

/** 枪械图鉴：/mcgo codex；顶部类别页签，lore 显示完整数据。 */
public final class CodexMenu {

    private static final String[] CATEGORIES = {"PISTOL", "SMG", "RIFLE", "SHOTGUN", "SNIPER", "LMG"};

    private CodexMenu() {
    }

    public static void open(Player player) {
        open(player, "PISTOL");
    }

    public static void open(Player player, String category) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.weapons() == null) {
            return;
        }
        String selected = category == null ? "PISTOL" : category;
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.CODEX, null, null);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("枪械图鉴 · " + categoryName(selected),
                        NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        holder.category(selected);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        for (int i = 0; i < CATEGORIES.length; i++) {
            String cat = CATEGORIES[i];
            inventory.setItem(i, GuiItems.item(
                    cat.equals(selected) ? Material.ENCHANTED_BOOK : Material.BOOK,
                    Component.text(categoryName(cat), cat.equals(selected)
                            ? NamedTextColor.GOLD : NamedTextColor.WHITE)));
        }
        inventory.setItem(8, GuiItems.item(Material.BOOK,
                Component.text("图鉴", NamedTextColor.GOLD, TextDecoration.BOLD),
                Component.text("点击顶部页签切换类别", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));

        int slot = 9;
        for (WeaponSpec spec : plugin.weapons().weapons()) {
            if (slot > 44) {
                break;
            }
            if (!spec.category().equalsIgnoreCase(selected)) {
                continue;
            }
            inventory.setItem(slot, icon(spec));
            slot++;
        }
        inventory.setItem(53, GuiItems.item(Material.ARROW,
                Component.text("关闭", NamedTextColor.WHITE)));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        if (slot >= 0 && slot < CATEGORIES.length) {
            open(player, CATEGORIES[slot]);
            return;
        }
        if (slot == 53) {
            player.closeInventory();
        }
    }

    private static org.bukkit.inventory.ItemStack icon(WeaponSpec spec) {
        Material material = switch (spec.category().toUpperCase()) {
            case "SNIPER" -> Material.SPYGLASS;
            case "SHOTGUN" -> Material.CROSSBOW;
            case "SMG" -> Material.ARROW;
            case "LMG" -> Material.FIREWORK_ROCKET;
            case "PISTOL" -> Material.FLINT;
            default -> Material.IRON_SWORD;
        };
        List<Component> lore = new ArrayList<>();
        if (spec.description() != null && !spec.description().isBlank()) {
            lore.add(Component.text(spec.description(), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.empty());
        }
        lore.add(line("伤害  " + trim(spec.damage())
                + (spec.isShotgun() ? "（锥形）" : "  ·  爆头 ×" + trim(spec.headshotMultiplier()))));
        lore.add(line("弹匣  " + spec.magazine() + "  ·  换弹 " + spec.reloadTicks() + "t"));
        lore.add(line("射速  " + spec.fireInterval() + "t  ·  射程 " + spec.rangePreset()));
        lore.add(line("模式  " + spec.fireMode() + "  ·  消音 " + (spec.suppressed() ? "是" : "否")));
        lore.add(line("移速  " + trim(spec.moveSpeed()) + "  ·  切枪 " + spec.switchTicks() + "t"));
        lore.add(line("价格  " + spec.price() + " 金币"));
        return GuiItems.item(material,
                Component.text(spec.name(), WeaponColors.of(spec.price()), TextDecoration.BOLD),
                lore);
    }

    private static Component line(String text) {
        return Component.text(text, NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static String categoryName(String category) {
        return switch (category.toUpperCase()) {
            case "PISTOL" -> "手枪";
            case "SMG" -> "冲锋枪";
            case "RIFLE" -> "步枪";
            case "SHOTGUN" -> "霰弹枪";
            case "SNIPER" -> "狙击枪";
            case "LMG" -> "轻机枪";
            default -> category;
        };
    }

    private static String trim(double value) {
        return String.format("%.1f", value);
    }
}
