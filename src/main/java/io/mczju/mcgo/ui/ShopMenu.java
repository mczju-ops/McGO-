package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.config.Messages;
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

import java.util.ArrayList;
import java.util.List;

/** 局外外观商店：顶部三页签（弹道/命中特效/近战武器皮肤），左键买/装备、右键预览。 */
public final class ShopMenu {

    private static final ShopCatalog.Category[] TABS = {
            ShopCatalog.Category.TRAIL,
            ShopCatalog.Category.HIT,
            ShopCatalog.Category.KNIFE,
            ShopCatalog.Category.ZOMBIE
    };

    private ShopMenu() {
    }

    public static void open(Player player) {
        open(player, ShopCatalog.Category.TRAIL);
    }

    public static void open(Player player, ShopCatalog.Category category) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        Messages m = plugin == null ? null : plugin.messages();
        if (shop == null || m == null) {
            message(player, m, "shop.not-loaded");
            return;
        }
        McGOPlayerData data = shop.data(player);
        if (data == null) {
            message(player, m, "shop.no-profile");
            return;
        }
        GoCoinService coins = plugin.goCoins();
        if (coins == null) {
            message(player, m, "shop.no-coins-service");
            return;
        }
        long balance = coins.balance(player.getUniqueId());
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.SHOP, null, null);
        holder.category(category.name());
        Inventory inventory = Bukkit.createInventory(holder, 54,
                m.text("shop.title", "balance", format(balance)));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        // 顶部页签：0 弹道 / 1 命中特效 / 2 近战武器皮肤。
        for (int i = 0; i < TABS.length; i++) {
            ShopCatalog.Category tab = TABS[i];
            boolean selected = tab == category;
            inventory.setItem(i, GuiItems.item(
                    selected ? Material.ENCHANTED_BOOK : Material.BOOK,
                    m.text(tabKey(tab)),
                    selected ? m.text("shop.hint-switch") : m.text("shop.hint-switch")));
        }
        inventory.setItem(8, GuiItems.item(Material.GOLD_INGOT,
                m.text("shop.balance", "balance", format(balance))));

        int slot = 9;
        for (ShopCatalog.ShopItem item : shop.catalog().items(category)) {
            if (slot > 44) {
                break;
            }
            holder.offers().put(slot, item.id());
            boolean owned = shop.owns(data, item);
            boolean equipped = isEquipped(data, item);
            boolean insufficient = !owned && item.price() > balance;
            List<Component> lore = new ArrayList<>();
            lore.add(m.text("shop.item.tier",
                    "tier", item.tier().name(),
                    "price", item.price() == 0 ? m.raw("shop.item.default-price") : item.price() + " Go 币"));
            if (item.description() != null && !item.description().isBlank()) {
                lore.add(m.text("shop.item.description", "description", item.description()));
            }
            if (equipped) {
                lore.add(m.text("shop.status.equipped"));
            } else if (owned) {
                lore.add(m.text(item.category() == ShopCatalog.Category.ZOMBIE
                        ? "shop.status.select" : "shop.status.owned"));
            } else if (insufficient) {
                lore.add(m.text("shop.status.no-coins",
                        "missing", String.valueOf(item.price() - balance)));
            } else {
                lore.add(m.text("shop.status.buy"));
            }
            lore.add(m.text("shop.status.preview"));
            NamedTextColor color = equipped || owned ? NamedTextColor.GREEN
                    : insufficient ? NamedTextColor.GRAY : NamedTextColor.WHITE;
            Material icon = shop.shopIcon(item).getType();
            inventory.setItem(slot, GuiItems.item(icon,
                    Component.text(item.name(), color, TextDecoration.BOLD), lore));
            slot++;
        }
        inventory.setItem(49, GuiItems.item(Material.SPYGLASS, m.text("shop.preview"),
                m.text("shop.preview-hint")));
        inventory.setItem(53, GuiItems.item(Material.ARROW, m.text("shop.close"),
                m.text("shop.close-hint")));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot, boolean rightClick) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        Messages m = plugin == null ? null : plugin.messages();
        if (shop == null || m == null) {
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
                    case ZOMBIE -> shop.equippedZombie(data);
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
        long balance = plugin.goCoins() == null ? 0 : plugin.goCoins().balance(player.getUniqueId());
        if (item.price() > balance) {
            player.sendMessage(m.text("shop.status.no-coins",
                    "missing", String.valueOf(item.price() - balance)));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
            return;
        }
        openConfirm(player, item, category);
    }

    private static void openConfirm(Player player, ShopCatalog.ShopItem item,
                                    ShopCatalog.Category category) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        Messages m = plugin == null ? null : plugin.messages();
        if (plugin == null || plugin.goCoins() == null || m == null) {
            message(player, m, "shop.no-coins-service");
            player.closeInventory();
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.SHOP_CONFIRM, null, null);
        holder.category(category.name());
        holder.offerId(item.id());
        Inventory inventory = Bukkit.createInventory(holder, 27,
                m.text("shop.confirm.title", "item", item.name()));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 27; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        long balance = plugin.goCoins().balance(player.getUniqueId());
        inventory.setItem(13, GuiItems.item(Material.GOLD_INGOT,
                Component.text(item.name(), NamedTextColor.GOLD, TextDecoration.BOLD),
                m.text("shop.confirm.price", "price", String.valueOf(item.price())),
                m.text("shop.confirm.balance", "balance", format(balance)),
                m.text("shop.confirm.note")));
        inventory.setItem(11, GuiItems.item(Material.LIME_CONCRETE, m.text("shop.confirm.buy"),
                m.text("shop.confirm.buy-hint", "price", String.valueOf(item.price()))));
        inventory.setItem(15, GuiItems.item(Material.RED_CONCRETE, m.text("shop.confirm.cancel"),
                m.text("shop.confirm.cancel-hint")));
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
            case ZOMBIE -> shop.equippedZombie(data);
        };
        shop.preview(player, item);
    }

    private static boolean isEquipped(McGOPlayerData data, ShopCatalog.ShopItem item) {
        if (item.category() == ShopCatalog.Category.ZOMBIE) {
            return item.id().equals(data.selectedZombieSkill);
        }
        if (item.tier() == ShopCatalog.Tier.DEFAULT) {
            String equipped = switch (item.category()) {
                case TRAIL -> data.equippedTrail;
                case HIT -> data.equippedHitEffect;
                case KNIFE -> data.equippedKnife;
                case ZOMBIE -> data.selectedZombieSkill;
            };
            return equipped == null || equipped.isBlank() || "default".equals(equipped)
                    || item.id().equals(equipped);
        }
        return switch (item.category()) {
            case TRAIL -> item.id().equals(data.equippedTrail);
            case HIT -> item.id().equals(data.equippedHitEffect);
            case KNIFE -> item.id().equals(data.equippedKnife);
            case ZOMBIE -> item.id().equals(data.selectedZombieSkill);
        };
    }

    private static String tabKey(ShopCatalog.Category category) {
        return switch (category) {
            case TRAIL -> "shop.tab.trail";
            case HIT -> "shop.tab.hit";
            case KNIFE -> "shop.tab.knife";
            case ZOMBIE -> "shop.tab.zombie";
        };
    }

    private static void message(Player player, Messages messages, String key) {
        player.sendMessage(messages == null ? Component.text(key) : messages.text(key));
    }

    private static String format(long value) {
        return String.format("%,d", value);
    }
}
