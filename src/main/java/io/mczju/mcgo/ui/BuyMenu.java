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

    private static final String[] CATEGORIES = {"PISTOL", "SMG", "RIFLE", "SHOTGUN", "SNIPER", "LMG", "EQUIPMENT"};

    private BuyMenu() {
    }

    public static void open(Player player, McGOGame game, String category) {
        MatchSession session = game.session();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (session == null || plugin == null || plugin.weapons() == null) {
            return;
        }
        if (!session.canBuy()) {
            player.sendMessage(Component.text("只能在准备阶段购买。", NamedTextColor.RED));
            return;
        }
        String selected = category == null ? "PISTOL" : category;
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.BUY, game, session.room());
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("购买 · 金币 " + moneyDisplay(session, player),
                        NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);
        holder.category(selected);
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
                "金币 " + moneyDisplay(session, player), NamedTextColor.GOLD,
                session.infiniteMoney() ? "死斗模式：金币无限" : "击杀/胜负/下包拆包获得"));

        WeaponCatalog catalog = plugin.weapons();
        ItemFactory items = plugin.weaponService().items();
        int slot = 9;
        if (selected.equals("EQUIPMENT")) {
            boolean hasKit = session.hasKit(player.getUniqueId());
            boolean defender = session.teamOf(player.getUniqueId()) != session.attackTeam();
            holder.offers().put(9, "defuse_kit");
            inventory.setItem(9, GuiItems.item(Material.SHEARS, "拆弹器", NamedTextColor.GREEN,
                    priceLine(session, player, 300) + "（仅防守方）",
                    "拆弹 6s → 3s，本回合有效",
                    hasKit ? "已拥有（右键退款）" : (defender ? "左键购买" : "仅防守方可购买")));
            boolean armor1 = session.armorLevel(player.getUniqueId()) == 1;
            boolean armor2 = session.armorLevel(player.getUniqueId()) == 2;
            holder.offers().put(10, "armor1");
            holder.offers().put(11, "armor2");
            inventory.setItem(10, GuiItems.item(Material.IRON_CHESTPLATE, "防弹衣 I", NamedTextColor.WHITE,
                    priceLine(session, player, 600), "吸收 II（+8）",
                    armor1 ? "已拥有（右键退款）" : "左键购买"));
            inventory.setItem(11, GuiItems.item(Material.DIAMOND_CHESTPLATE, "防弹衣 II", NamedTextColor.WHITE,
                    priceLine(session, player, 1200), "吸收 III（+12）",
                    armor2 ? "已拥有（右键退款）" : "左键购买"));
            ItemStack taser = player.getInventory().getItem(4);
            boolean hasTaser = items.isTaser(taser);
            holder.offers().put(12, "taser");
            inventory.setItem(12, GuiItems.item(Material.LIGHTNING_ROD, "电击枪", NamedTextColor.AQUA,
                    priceLine(session, player, 100),
                    "击晕靠近的敌人",
                    hasTaser ? "已拥有" : "左键购买"));
            // 投掷物并入「道具」页：4 个装备 + 4 种投掷物一字排开。
            offerGrenade(inventory, holder, plugin, 13, io.mczju.mcgo.game.GrenadeService.Type.HE);
            offerGrenade(inventory, holder, plugin, 14, io.mczju.mcgo.game.GrenadeService.Type.FLASH);
            offerGrenade(inventory, holder, plugin, 15, io.mczju.mcgo.game.GrenadeService.Type.SMOKE);
            offerGrenade(inventory, holder, plugin, 16, io.mczju.mcgo.game.GrenadeService.Type.GAS);
            slot = 17;
        }
        for (WeaponSpec spec : catalog.weaponsByPrice(selected)) {
            if (slot > 44) {
                break;
            }
            holder.offers().put(slot, spec.id());
            boolean owned = owned(player, items, spec);
            Material icon = spec.isSpyglassScope() ? Material.SPYGLASS : Material.CROSSBOW;
            String description = spec.description() == null || spec.description().isBlank()
                    ? "" : spec.description();
            inventory.setItem(slot, GuiItems.item(icon, spec.name(), WeaponColors.of(spec.price()),
                    description,
                    priceLine(session, player, spec.price()),
                    owned ? "已拥有（右键退款）" : "左键购买"));
            slot++;
        }
        inventory.setItem(45, GuiItems.button(Material.EMERALD, "退款当前栏位", NamedTextColor.GREEN,
                "退款当前分类里已购买的物品"));
        inventory.setItem(49, GuiItems.button(Material.EMERALD, "当前装备", NamedTextColor.GREEN,
                currentLine(player, items, 0, "主武器"),
                currentLine(player, items, 1, "手枪"),
                "拆弹器  " + (session.hasKit(player.getUniqueId()) ? "有" : "无")));
        String closeLabel = session.isBio() ? "进入地图"
                : session.infiniteMoney() ? "确认出战" : "关闭";
        String closeHint = session.isBio() ? "带着当前装备传送到生化重生点"
                : session.infiniteMoney() ? "带着当前装备传送到随机出生点" : "关闭购买界面";
        inventory.setItem(53, GuiItems.button(Material.BARRIER, closeLabel, NamedTextColor.RED, closeHint));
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
        // 退款/购买/装备都只允许在 PREP（含加时准备）；GUI 残留点击也拦。
        if (!session.canBuy()) {
            player.closeInventory();
            player.sendMessage(Component.text("购买阶段已结束。", NamedTextColor.RED));
            return;
        }
        if (slot >= 0 && slot < CATEGORIES.length) {
            open(player, game, CATEGORIES[slot]);
            return;
        }
        if (slot == 45) {
            refundCurrent(player, game, session, plugin, holder.category());
            return;
        }
        if (slot == 53) {
            if (session.infiniteMoney() || session.isBio()) {
                session.spawnWithCurrentLoadout(player);
            } else {
                player.closeInventory();
            }
            return;
        }
        String id = holder.offers().get(slot);
        if (id == null) {
            return;
        }
        if (id.equals("defuse_kit")) {
            handleKit(player, game, session, plugin, rightClick);
            return;
        }
        if (id.equals("taser")) {
            handleTaser(player, game, session, plugin, rightClick);
            return;
        }
        if (id.startsWith("grenade_")) {
            handleGrenade(player, game, session, plugin, id.substring("grenade_".length()), rightClick);
            return;
        }
        if (id.equals("armor1") || id.equals("armor2")) {
            handleArmor(player, game, session, id.equals("armor2") ? 2 : 1, rightClick);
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
            player.getInventory().setItem(targetSlot, items.slotPlaceholder(targetSlot));
            session.addMoney(player.getUniqueId(), spec.price());
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.6f, 1.2f);
            player.sendMessage(Component.text("已退款 " + spec.name() + "，返还 " + spec.price() + " 金币。",
                    NamedTextColor.GREEN));
            open(player, game, spec.category());
            return;
        }

        if (!session.canBuy()) {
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

    /** 电击枪：4 号槽，100 金币；与拆弹器/炸弹互斥。 */
    private static void handleTaser(Player player, McGOGame game, MatchSession session,
                                    McGOPlugin plugin, boolean rightClick) {
        ItemFactory items = plugin.weaponService().items();
        ItemStack slot4 = player.getInventory().getItem(4);
        boolean owned = items.isTaser(slot4);
        if (rightClick) {
            if (!owned) {
                player.sendMessage(Component.text("你还没有电击枪。", NamedTextColor.RED));
                return;
            }
            player.getInventory().setItem(4, items.slotPlaceholder(4));
            session.addMoney(player.getUniqueId(), 100);
            player.sendMessage(Component.text("已退款电击枪，返还 100 金币。", NamedTextColor.GREEN));
            open(player, game, "EQUIPMENT");
            return;
        }
        if (owned) {
            player.sendMessage(Component.text("已拥有电击枪，右键可退款。", NamedTextColor.YELLOW));
            return;
        }
        if (session.hasKit(player.getUniqueId())) {
            player.sendMessage(Component.text("4 号槽已有拆弹器，电击枪与拆弹器不能同时拥有。",
                    NamedTextColor.RED));
            return;
        }
        if (plugin.bombService() != null && plugin.bombService().isBomb(slot4)) {
            player.sendMessage(Component.text("4 号槽正带着炸弹，不能购买电击枪。", NamedTextColor.RED));
            return;
        }
        if (!session.spend(player.getUniqueId(), 100)) {
            player.sendMessage(Component.text("金币不足。", NamedTextColor.RED));
            return;
        }
        player.getInventory().setItem(4, items.taser());
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.6f, 1.8f);
        player.sendMessage(Component.text("已购买电击枪（4 号槽，5 秒冷却）。", NamedTextColor.GREEN));
        open(player, game, "EQUIPMENT");
    }

    private static void handleKit(Player player, McGOGame game, MatchSession session,
                                  McGOPlugin plugin, boolean rightClick) {
        if (!session.isDefuse()) {
            player.sendMessage(Component.text("死斗模式没有拆弹器。", NamedTextColor.RED));
            return;
        }
        ItemFactory items = plugin.weaponService().items();
        ItemStack slot4 = player.getInventory().getItem(4);
        if (!rightClick && items.isTaser(slot4)) {
            player.sendMessage(Component.text("4 号槽已有电击枪，电击枪与拆弹器不能同时拥有。",
                    NamedTextColor.RED));
            return;
        }
        if (session.teamOf(player.getUniqueId()) == session.attackTeam()) {
            player.sendMessage(Component.text("拆弹器仅防守方可购买。", NamedTextColor.RED));
            return;
        }
        if (rightClick) {
            if (!session.hasKit(player.getUniqueId())) {
                player.sendMessage(Component.text("你还没有拆弹器。", NamedTextColor.RED));
                return;
            }
            session.removeKit(player.getUniqueId());
            player.getInventory().setItem(4, items.slotPlaceholder(4));
            session.addMoney(player.getUniqueId(), 300);
            player.sendMessage(Component.text("已退款拆弹器。", NamedTextColor.GREEN));
            open(player, game, "EQUIPMENT");
            return;
        }
        if (session.hasKit(player.getUniqueId())) {
            player.sendMessage(Component.text("已拥有拆弹器，右键可退款。", NamedTextColor.YELLOW));
            return;
        }
        if (!session.spend(player.getUniqueId(), 300)) {
            player.sendMessage(Component.text("金币不足。", NamedTextColor.RED));
            return;
        }
        session.giveKit(player.getUniqueId());
        player.getInventory().setItem(4, plugin.bombService().kitItem());
        player.sendMessage(Component.text("已购买拆弹器（本回合拆弹 3s）。", NamedTextColor.GREEN));
        open(player, game, "EQUIPMENT");
    }

    private static void offerGrenade(Inventory inventory, McGoMenuHolder holder, McGOPlugin plugin,
                                     int slot, io.mczju.mcgo.game.GrenadeService.Type type) {
        holder.offers().put(slot, "grenade_" + type.name());
        inventory.setItem(slot, GuiItems.item(Material.SNOWBALL, type.display, NamedTextColor.GOLD,
                "价格  200 金币", "同种最多 2 颗", "左键购买"));
    }

    private static String priceLine(MatchSession session, Player player, int price) {
        if (session.infiniteMoney()) {
            return "价格  免费";
        }
        int money = session.moneyOf(player.getUniqueId());
        return price <= money ? "价格  " + price + " 金币"
                : "价格  " + price + " 金币（还差 " + (price - money) + "）";
    }

    private static String moneyDisplay(MatchSession session, Player player) {
        return session.infiniteMoney() ? "∞" : String.valueOf(session.moneyOf(player.getUniqueId()));
    }

    private static void handleGrenade(Player player, McGOGame game, MatchSession session,
                                      McGOPlugin plugin, String typeName, boolean rightClick) {
        io.mczju.mcgo.game.GrenadeService.Type type;
        try {
            type = io.mczju.mcgo.game.GrenadeService.Type.valueOf(typeName);
        } catch (IllegalArgumentException e) {
            return;
        }
        ItemFactory items = plugin.weaponService().items();
        ItemStack current = player.getInventory().getItem(3);
        if (items.isSlotPlaceholder(current, 3)) {
            current = null;
        }
        var currentType = plugin.grenades().type(current);
        if (rightClick) {
            if (currentType != type) {
                player.sendMessage(Component.text("没有这种投掷物。", NamedTextColor.RED));
                return;
            }
            if (current.getAmount() <= 1) {
                player.getInventory().setItem(3, items.slotPlaceholder(3));
            } else {
                current.setAmount(current.getAmount() - 1);
            }
            session.addMoney(player.getUniqueId(), 200);
            player.sendMessage(Component.text("已退款 1 颗投掷物。", NamedTextColor.GREEN));
            open(player, game, "EQUIPMENT");
            return;
        }
        if (current != null && currentType != type) {
            player.sendMessage(Component.text("同栏位只能带一种投掷物，请先退款。", NamedTextColor.RED));
            return;
        }
        if (current != null && current.getAmount() >= 2) {
            player.sendMessage(Component.text("同种最多 2 颗。", NamedTextColor.RED));
            return;
        }
        if (!session.spend(player.getUniqueId(), 200)) {
            player.sendMessage(Component.text("金币不足。", NamedTextColor.RED));
            return;
        }
        if (current == null) {
            player.getInventory().setItem(3, plugin.grenades().item(type, 1));
        } else {
            current.setAmount(current.getAmount() + 1);
        }
        player.sendMessage(Component.text("已购买 " + type.display + "。", NamedTextColor.GREEN));
        open(player, game, "EQUIPMENT");
    }

    private static void handleArmor(Player player, McGOGame game, MatchSession session,
                                    int level, boolean rightClick) {
        int current = session.armorLevel(player.getUniqueId());
        int price = level == 2 ? 1200 : 600;
        if (rightClick) {
            if (current != level) {
                player.sendMessage(Component.text("没有这件防弹衣。", NamedTextColor.RED));
                return;
            }
            session.setArmor(player.getUniqueId(), 0);
            session.refreshArmor(player);
            session.addMoney(player.getUniqueId(), price);
            player.sendMessage(Component.text("已退款防弹衣。", NamedTextColor.GREEN));
            open(player, game, "EQUIPMENT");
            return;
        }
        if (current == level) {
            player.sendMessage(Component.text("已拥有这件防弹衣，右键可退款。", NamedTextColor.YELLOW));
            return;
        }
        if (current > 0) {
            player.sendMessage(Component.text("请先退款当前防弹衣。", NamedTextColor.RED));
            return;
        }
        if (!session.spend(player.getUniqueId(), price)) {
            player.sendMessage(Component.text("金币不足。", NamedTextColor.RED));
            return;
        }
        session.setArmor(player.getUniqueId(), level);
        session.refreshArmor(player);
        player.sendMessage(Component.text("已购买防弹衣。", NamedTextColor.GREEN));
        open(player, game, "EQUIPMENT");
    }

    private static void refundCurrent(Player player, McGOGame game, MatchSession session,
                                      McGOPlugin plugin, String category) {
        if ("EQUIPMENT".equals(category)) {
            ItemFactory items = plugin.weaponService().items();
            ItemStack slot4 = player.getInventory().getItem(4);
            ItemStack slot3 = player.getInventory().getItem(3);
            if (items.isTaser(slot4)) {
                player.getInventory().setItem(4, items.slotPlaceholder(4));
                session.addMoney(player.getUniqueId(), 100);
                player.sendMessage(Component.text("已退款电击枪，返还 100 金币。", NamedTextColor.GREEN));
            } else if (session.hasKit(player.getUniqueId())) {
                session.removeKit(player.getUniqueId());
                player.getInventory().setItem(4, items.slotPlaceholder(4));
                session.addMoney(player.getUniqueId(), 300);
                player.sendMessage(Component.text("已退款拆弹器。", NamedTextColor.GREEN));
            } else if (session.armorLevel(player.getUniqueId()) > 0) {
                int level = session.armorLevel(player.getUniqueId());
                session.setArmor(player.getUniqueId(), 0);
                player.setAbsorptionAmount(0);
                session.addMoney(player.getUniqueId(), level == 2 ? 1200 : 600);
                player.sendMessage(Component.text("已退款防弹衣。", NamedTextColor.GREEN));
            } else if (plugin.grenades().type(slot3) != null) {
                if (slot3.getAmount() <= 1) {
                    player.getInventory().setItem(3, items.slotPlaceholder(3));
                } else {
                    slot3.setAmount(slot3.getAmount() - 1);
                }
                session.addMoney(player.getUniqueId(), 200);
                player.sendMessage(Component.text("已退款 1 颗投掷物。", NamedTextColor.GREEN));
            } else {
                player.sendMessage(Component.text("没有可退款的道具。", NamedTextColor.RED));
            }
            open(player, game, "EQUIPMENT");
            return;
        }
        int targetSlot = "PISTOL".equals(category) ? 1 : 0;
        ItemStack stack = player.getInventory().getItem(targetSlot);
        if (!plugin.weaponService().items().isWeapon(stack)) {
            player.sendMessage(Component.text("当前栏位没有武器。", NamedTextColor.RED));
            return;
        }
        String id = plugin.weaponService().items().weaponId(stack);
        WeaponSpec spec = plugin.weapons().weapon(id);
        player.getInventory().setItem(targetSlot, plugin.weaponService().items().slotPlaceholder(targetSlot));
        int refund = spec == null ? 0 : spec.price();
        session.addMoney(player.getUniqueId(), refund);
        player.sendMessage(Component.text("已退款，返还 " + refund + " 金币。", NamedTextColor.GREEN));
        open(player, game, category);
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
            case "EQUIPMENT" -> "道具";
            default -> category;
        };
    }

    private static String trim(double value) {
        return value == Math.floor(value) ? String.valueOf((int) value) : String.format("%.1f", value);
    }
}
