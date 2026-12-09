package io.mczju.mcgo.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** GUI 物品构建的小工具，避免每个菜单重复 setDisplayName/setLore。 */
public final class GuiItems {

    private GuiItems() {
    }

    public static ItemStack item(Material material, String name, NamedTextColor color, String... lore) {
        List<Component> lines = new ArrayList<>();
        for (String line : lore) {
            lines.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        return item(material, Component.text(name, color, TextDecoration.BOLD), lines);
    }

    /** 配置文案版本：名称/描述可带 MiniMessage 颜色。 */
    public static ItemStack item(Material material, Component name, Component... lore) {
        return item(material, name, List.of(lore));
    }

    public static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (Component line : lore) {
            lines.add(line.decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack filler(Material material) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(" "));
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack button(Material material, String name, NamedTextColor color, String... lore) {
        return item(material, name, color, lore);
    }
}
