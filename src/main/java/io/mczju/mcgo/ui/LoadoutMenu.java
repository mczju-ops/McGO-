package io.mczju.mcgo.ui;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.config.Messages;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** FFA/TDM 等待区免费选枪：21 把武器，选好后确认传送战斗出生点。 */
public final class LoadoutMenu {

    private LoadoutMenu() {
    }

    public static void open(Player player, MatchSession session) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.weapons() == null || session == null) {
            return;
        }
        Messages m = plugin.messages();
        if (m == null) {
            return;
        }
        if (!session.isAwaitingLoadout(player.getUniqueId())) {
            player.sendMessage(m.text("loadout.only-waiting"));
            return;
        }
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.LOADOUT, session.game(), null);
        Inventory inventory = Bukkit.createInventory(holder, 54, m.text("loadout.title"));
        holder.setInventory(inventory);
        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        int slot = 9;
        for (WeaponSpec spec : plugin.weapons().weapons()) {
            if (slot > 44) {
                break;
            }
            holder.offers().put(slot, spec.id());
            boolean selected = spec.id().equals(holder.offerId());
            inventory.setItem(slot, GuiItems.item(icon(spec),
                    Component.text(spec.name(), selected ? NamedTextColor.GREEN : NamedTextColor.WHITE,
                            TextDecoration.BOLD),
                    m.text("loadout.item-line",
                            "category", spec.category(),
                            "interval", String.valueOf(spec.fireInterval()),
                            "damage", String.format("%.1f", spec.damage())),
                    selected ? m.text("loadout.selected") : m.text("loadout.select")));
            slot++;
        }
        inventory.setItem(49, GuiItems.item(Material.LIME_CONCRETE, m.text("loadout.confirm"),
                holder.offerId() == null ? m.text("loadout.need-select") : m.text("loadout.confirm-hint")));
        inventory.setItem(53, GuiItems.item(Material.ARROW, m.text("loadout.close"),
                m.text("loadout.close-hint")));
        player.openInventory(inventory);
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot, MatchSession session) {
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        if (slot == 49) {
            if (holder.offerId() == null) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
                return;
            }
            if (!session.isAwaitingLoadout(player.getUniqueId())) {
                player.closeInventory();
                return;
            }
            session.spawnWithLoadout(player, holder.offerId());
            return;
        }
        String id = holder.offers().get(slot);
        if (id == null) {
            return;
        }
        holder.offerId(id);
        refreshSelection(holder, id);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    /** 原地刷新选中态；不要重开 inventory（新 holder 会丢选中 id，也会触发关闭兜底）。 */
    private static void refreshSelection(McGoMenuHolder holder, String selectedId) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.weapons() == null || holder.getInventory() == null) {
            return;
        }
        Messages m = plugin.messages();
        if (m == null) {
            return;
        }
        for (var entry : holder.offers().entrySet()) {
            WeaponSpec spec = plugin.weapons().weapon(entry.getValue());
            if (spec == null) {
                continue;
            }
            boolean selected = spec.id().equals(selectedId);
            holder.getInventory().setItem(entry.getKey(), GuiItems.item(icon(spec),
                    Component.text(spec.name(), selected ? NamedTextColor.GREEN : NamedTextColor.WHITE,
                            TextDecoration.BOLD),
                    m.text("loadout.item-line",
                            "category", spec.category(),
                            "interval", String.valueOf(spec.fireInterval()),
                            "damage", String.format("%.1f", spec.damage())),
                    selected ? m.text("loadout.selected") : m.text("loadout.select")));
        }
        holder.getInventory().setItem(49, GuiItems.item(Material.LIME_CONCRETE,
                m.text("loadout.confirm"), m.text("loadout.confirm-hint")));
    }

    private static Material icon(WeaponSpec spec) {
        return switch (spec.category().toUpperCase()) {
            case "SNIPER" -> Material.SPYGLASS;
            case "SHOTGUN" -> Material.CROSSBOW;
            case "SMG" -> Material.ARROW;
            case "LMG" -> Material.FIREWORK_ROCKET;
            case "PISTOL" -> Material.FLINT;
            default -> Material.IRON_SWORD;
        };
    }
}
