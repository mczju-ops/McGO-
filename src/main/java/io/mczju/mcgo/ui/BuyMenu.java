package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.MatchPhase;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.weapon.ItemFactory;
import io.mczju.mcgo.weapon.WeaponCatalog;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** 爆破购买界面：54 格，PREP 限时，左键买/右键退同名，同栏位禁止重复。 */
public final class BuyMenu {

    private static final String[] CATEGORIES = {"PISTOL", "SMG", "RIFLE", "SHOTGUN", "SNIPER", "LMG"};

    private BuyMenu() {
    }

    public static void open(Player player, McGOGame game, String category) {
        MatchSession session = game.session();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (session == null || plugin == null || plugin.weapons() == null) {
            return;
        }
        if (session.phase() != MatchPhase.PREP) {
            player.sendMessage(Component.text("只能在准备阶段购买。", NamedTextColor.RED));
            return;
        }
        String selected = category == null ? "PISTOL" : category;
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.BUY, game, session.room());
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("购买 · 金币 " + session.moneyOf(player.getUniqueId()),
                        NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        for (int i = 0; i < CATEGORIES.length; i++) {
            String cat = CATEGORIES[i];
            inventory.setItem(i, GuiItems.button(
                    cat.equals(selected) ? Material.ENCHANTED_BOOK : Material.BOOK,
                    categoryName(cat), cat.equals(selected) ? NamedTextColor.GOLD : NamedTextColor.WHITE,
                    "点击切换分类"));
        }
        inventory.setItem(8, GuiItems.button(Material.GOLD_INGOT,
                "金币 " + session.moneyOf(player.getUniqueId()), NamedTextColor.GOLD,
                "击杀/胜负/下包拆包获得"));

        WeaponCatalog catalog = plugin.weapons();
        ItemFactory items = plugin.weaponService().items();
        int slot = 9;
        for (WeaponSpec spec : catalog.weapons()) {
            if (slot > 44) {
                break;
            }
            if (!spec.category().equalsIgnoreCase(selected)) {
                continue;
            }
            holder.offers().put(slot, spec.id());
            boolean owned = owned(player, items, spec);
            Material icon = spec.isSpyglassScope() ? Material.SPYGLASS : Material.CROSSBOW;
            inventory.setItem(slot, GuiItems.item(icon, spec.name(), NamedTextColor.WHITE,
                    "价格  " + spec.price() + " 金币",
                    "伤害  " + trim(spec.damage()) + (spec.isShotgun() ? "（锥形）" : "  ·  爆头 ×" + trim(spec.headshotMultiplier())),
                    "弹匣  " + spec.magazine() + "  ·  射速 " + spec.fireInterval() + "t",
                    owned ? "已拥有（右键退款）" : "左键购买"));
            slot++;
        }
        inventory.setItem(45, GuiItems.button(Material.EMERALD, "当前装备", NamedTextColor.GREEN,
                currentLine(player, items, 0, "主武器"),
                currentLine(player, items, 1, "手枪")));
        inventory.setItem(49, GuiItems.button(Material.BARRIER, "关闭", NamedTextColor.RED, "关闭购买界面"));
        inventory.setItem(53, GuiItems.button(Material.BARRIER, "关闭", NamedTextColor.RED, "关闭购买界面"));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot, boolean rightClick) {
        McGOGame game = holder.game();
        MatchSession session = game == null ? null : game.session();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (session == null || plugin == null || plugin.weapons() == null) {
            player.closeInventory();
            return;
        }
        if (slot >= 0 && slot < CATEGORIES.length) {
            open(player, game, CATEGORIES[slot]);
            return;
        }
        if (slot == 49 || slot == 53) {
            player.closeInventory();
            return;
        }
        String id = holder.offers().get(slot);
        if (id == null) {
            return;
        }
        WeaponSpec spec = plugin.weapons().weapon(id);
        if (spec == null) {
            return;
        }
        ItemFactory items = plugin.weaponService().items();
        int targetSlot = spec.category().equalsIgnoreCase("PISTOL") ? 1 : 0;
        ItemStack current = player.getInventory().getItem(targetSlot);
        boolean owned = items.isWeapon(current) && spec.id().equals(items.weaponId(current));

        if (rightClick) {
            if (!owned) {
                player.sendMessage(Component.text("当前栏位没有这把武器。", NamedTextColor.RED));
                return;
            }
            player.getInventory().setItem(targetSlot, null);
            session.addMoney(player.getUniqueId(), spec.price());
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.6f, 1.2f);
            player.sendMessage(Component.text("已退款 " + spec.name() + "，返还 " + spec.price() + " 金币。",
                    NamedTextColor.GREEN));
            open(player, game, spec.category());
            return;
        }

        if (session.phase() != MatchPhase.PREP) {
            player.sendMessage(Component.text("只能在准备阶段购买。", NamedTextColor.RED));
            return;
        }
        if (owned) {
            player.sendMessage(Component.text("已拥有这把武器，右键可退款。", NamedTextColor.YELLOW));
            return;
        }
        if (current != null && items.isWeapon(current)) {
            player.sendMessage(Component.text("该栏位已有武器，请先右键退款。", NamedTextColor.RED));
            return;
        }
        if (!session.spend(player.getUniqueId(), spec.price())) {
            player.sendMessage(Component.text("金币不足。", NamedTextColor.RED));
            return;
        }
        player.getInventory().setItem(targetSlot, items.createWeapon(spec, spec.magazine(), false));
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.6f, 1.2f);
        player.sendMessage(Component.text("已购买 " + spec.name() + "。", NamedTextColor.GREEN));
        open(player, game, spec.category());
    }

    private static boolean owned(Player player, ItemFactory items, WeaponSpec spec) {
        int slot = spec.category().equalsIgnoreCase("PISTOL") ? 1 : 0;
        ItemStack stack = player.getInventory().getItem(slot);
        return items.isWeapon(stack) && spec.id().equals(items.weaponId(stack));
    }

    private static String currentLine(Player player, ItemFactory items, int slot, String label) {
        ItemStack stack = player.getInventory().getItem(slot);
        if (!items.isWeapon(stack)) {
            return label + "  空";
        }
        return label + "  " + items.weaponId(stack);
    }

    private static String categoryName(String category) {
        return switch (category) {
            case "PISTOL" -> "手枪";
            case "SMG" -> "冲锋枪";
            case "RIFLE" -> "步枪";
            case "SHOTGUN" -> "霰弹枪";
            case "SNIPER" -> "狙击";
            case "LMG" -> "轻机枪";
            default -> category;
        };
    }

    private static String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((int) value) : String.format("%.1f", value);
    }
}
