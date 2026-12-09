package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.economy.GoCoinService;
import io.mczju.mcgo.economy.ShopCatalog;
import io.mczju.mcgo.economy.ShopService;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** 局外商店：54 格、三页签、左键买/装备、右键预览、二次确认。 */
public final class ShopMenu {

    private static final ShopCatalog.Category[] TABS = {
            ShopCatalog.Category.TRAIL,
            ShopCatalog.Category.HIT,
            ShopCatalog.Category.KNIFE
    };

    private ShopMenu() {
    }

    public static void open(Player player) {
        open(player, ShopCatalog.Category.TRAIL);
    }

    public static void open(Player player, ShopCatalog.Category category) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        if (shop == null) {
            player.sendMessage(Component.text("商店尚未加载。", NamedTextColor.RED));
            return;
        }
        McGOPlayerData data = shop.data(player);
        if (data == null) {
            player.sendMessage(Component.text("玩家档案未加载。", NamedTextColor.RED));
            return;
        }
        GoCoinService coins = plugin.goCoins();
        if (coins == null) {
            player.sendMessage(Component.text("Go 币服务尚未加载。", NamedTextColor.RED));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.SHOP, null, null);
        holder.category(category.name());
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("商店 · Go币 " + format(coins.balance(player.getUniqueId())),
                        NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        for (int i = 0; i < TABS.length; i++) {
            ShopCatalog.Category tab = TABS[i];
            inventory.setItem(i, GuiItems.button(
                    tab == category ? Material.ENCHANTED_BOOK : Material.BOOK,
                    tabName(tab), tab == category ? NamedTextColor.GOLD : NamedTextColor.WHITE,
                    "点击切换页签"));
        }
        inventory.setItem(8, GuiItems.button(Material.GOLD_INGOT,
                "Go 币 " + format(coins.balance(player.getUniqueId())), NamedTextColor.GOLD,
                "来源：完成对局 / 获胜 / FFA 在线"));

        int slot = 9;
        for (ShopCatalog.ShopItem item : shop.catalog().items(category)) {
            if (slot > 44) {
                break;
            }
            holder.offers().put(slot, item.id());
            boolean owned = shop.owns(data, item);
            boolean equipped = isEquipped(data, item);
            String status;
            if (equipped) {
                status = "已装备";
            } else if (owned) {
                status = "已拥有（左键装备）";
            } else if (item.price() > coins.balance(player.getUniqueId())) {
                status = "Go 币不足（还差 " + (item.price() - coins.balance(player.getUniqueId())) + "）";
            } else {
                status = "左键购买";
            }
            Material icon = shop.shopIcon(item).getType();
            NamedTextColor nameColor = equipped || owned ? NamedTextColor.GREEN
                    : (item.price() > coins.balance(player.getUniqueId())
                    ? NamedTextColor.GRAY : NamedTextColor.WHITE);
            inventory.setItem(slot, GuiItems.item(icon, item.name(), nameColor,
                    item.tier().name() + "  ·  " + (item.price() == 0 ? "默认" : item.price() + " Go 币"),
                    item.description() == null || item.description().isBlank() ? "" : item.description(),
                    status,
                    "右键预览"));
            slot++;
        }
        inventory.setItem(49, GuiItems.button(Material.SPYGLASS, "预览当前页签", NamedTextColor.AQUA,
                "右键商品可单独预览"));
        inventory.setItem(53, GuiItems.button(Material.ARROW, "关闭", NamedTextColor.WHITE,
                "返回游戏"));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot, boolean rightClick) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        if (shop == null) {
            player.closeInventory();
            return;
        }
        ShopCatalog.Category category;
        try {
            category = holder.category() == null
                    ? ShopCatalog.Category.TRAIL
                    : ShopCatalog.Category.valueOf(holder.category());
        } catch (IllegalArgumentException e) {
            category = ShopCatalog.Category.TRAIL;
        }
        if (slot >= 0 && slot < TABS.length) {
            open(player, TABS[slot]);
            return;
        }
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        if (slot == 49) {
            McGOPlayerData data = shop.data(player);
            if (data != null) {
                ShopCatalog.ShopItem item = switch (category) {
                    case TRAIL -> shop.equippedTrail(data);
                    case HIT -> shop.equippedHit(data);
                    case KNIFE -> shop.equippedKnife(data);
                };
                shop.preview(player, item);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
            }
            return;
        }
        String id = holder.offers().get(slot);
        if (id == null) {
            return;
        }
        ShopCatalog.ShopItem item = shop.catalog().item(id);
        if (item == null) {
            return;
        }
        if (rightClick) {
            shop.preview(player, item);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
            return;
        }
        McGOPlayerData data = shop.data(player);
        if (data == null) {
            return;
        }
        if (shop.owns(data, item)) {
            shop.equip(player, item);
            open(player, category);
            return;
        }
        if (item.price() > plugin.goCoins().balance(player.getUniqueId())) {
            player.sendMessage(Component.text("Go 币不足（还差 "
                    + (item.price() - plugin.goCoins().balance(player.getUniqueId())) + "）",
                    NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
            return;
        }
        openConfirm(player, item, category);
    }

    private static void openConfirm(Player player, ShopCatalog.ShopItem item,
                                    ShopCatalog.Category category) {
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.SHOP_CONFIRM, null, null);
        holder.category(category.name());
        holder.offerId(item.id());
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("确认购买 · " + item.name(), NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.goCoins() == null) {
            player.sendMessage(Component.text("Go 币服务尚未加载。", NamedTextColor.RED));
            player.closeInventory();
            return;
        }
        long balance = plugin.goCoins().balance(player.getUniqueId());
        inventory.setItem(13, GuiItems.item(Material.GOLD_INGOT, item.name(), NamedTextColor.GOLD,
                "价格  " + item.price() + " Go 币",
                "余额  " + balance,
                "购买后永久拥有，可随时切换"));
        inventory.setItem(11, GuiItems.button(Material.LIME_CONCRETE, "确认购买", NamedTextColor.GREEN,
                "扣除 " + item.price() + " Go 币"));
        inventory.setItem(15, GuiItems.button(Material.RED_CONCRETE, "取消", NamedTextColor.RED,
                "不购买，返回商店"));
        player.openInventory(inventory);
    }

    public static void handleConfirm(Player player, McGoMenuHolder holder, int slot) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        if (shop == null) {
            player.closeInventory();
            return;
        }
        ShopCatalog.ShopItem item = shop.catalog().item(holder.offerId());
        ShopCatalog.Category category = ShopCatalog.Category.TRAIL;
        try {
            if (holder.category() != null) {
                category = ShopCatalog.Category.valueOf(holder.category());
            }
        } catch (IllegalArgumentException ignored) {
        }
        if (slot == 11) {
            if (item != null) {
                shop.buy(player, item);
            }
            open(player, category);
            return;
        }
        if (slot == 15 || slot == 22) {
            open(player, category);
        }
    }

    public static void previewEquipped(Player player, ShopCatalog.Category category) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        McGOPlayerData data = shop == null ? null : shop.data(player);
        if (shop == null || data == null) {
            return;
        }
        ShopCatalog.ShopItem item = switch (category) {
            case TRAIL -> shop.equippedTrail(data);
            case HIT -> shop.equippedHit(data);
            case KNIFE -> shop.equippedKnife(data);
        };
        shop.preview(player, item);
    }

    private static boolean isEquipped(McGOPlayerData data, ShopCatalog.ShopItem item) {
        if (item.tier() == ShopCatalog.Tier.DEFAULT) {
            String equipped = switch (item.category()) {
                case TRAIL -> data.equippedTrail;
                case HIT -> data.equippedHitEffect;
                case KNIFE -> data.equippedKnife;
            };
            return equipped == null || equipped.isBlank() || "default".equals(equipped)
                    || item.id().equals(equipped);
        }
        return switch (item.category()) {
            case TRAIL -> item.id().equals(data.equippedTrail);
            case HIT -> item.id().equals(data.equippedHitEffect);
            case KNIFE -> item.id().equals(data.equippedKnife);
        };
    }

    private static String tabName(ShopCatalog.Category category) {
        return switch (category) {
            case TRAIL -> "拖尾";
            case HIT -> "命中特效";
            case KNIFE -> "小刀";
        };
    }

    private static String format(long value) {
        return String.format("%,d", value);
    }
}
