package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.weapon.ItemFactory;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 爆破尸体：只生成头颅（名称=主武器→副武器→空手）；左键换枪；
 * 带包尸体 + 手持占位符左键换包；回合结束统一清理。
 */
public final class CorpseService implements Listener {

    private record Corpse(UUID stand, UUID owner, ItemStack primary, ItemStack secondary, boolean hasBomb) {
    }

    private final McGOPlugin plugin;
    private final NamespacedKey corpseKey;
    private final Map<UUID, Corpse> corpses = new HashMap<>();

    public CorpseService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.corpseKey = new NamespacedKey(plugin, "corpse");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        MatchSession session = sessionOf(player);
        if (session == null || !session.isDefuse()) {
            return;
        }
        ItemFactory items = plugin.weaponService().items();
        ItemStack primary = player.getInventory().getItem(0);
        ItemStack secondary = player.getInventory().getItem(1);
        boolean hasBomb = plugin.bombService().isBomb(player.getInventory().getItem(4));
        if (hasBomb) {
            player.getInventory().setItem(4, null);
        }
        ItemStack head = head(player, primary, secondary, items);
        ArmorStand stand = player.getWorld().spawn(player.getLocation(), ArmorStand.class, entity -> {
            entity.setInvisible(true);
            entity.setGravity(false);
            entity.setSmall(true);
            entity.setBasePlate(false);
            entity.setInvulnerable(true);
            entity.setHelmet(head);
            entity.getPersistentDataContainer().set(corpseKey, PersistentDataType.BYTE, (byte) 1);
        });
        corpses.put(stand.getUniqueId(), new Corpse(stand.getUniqueId(), player.getUniqueId(),
                copy(primary), copy(secondary), hasBomb));
    }

    @EventHandler
    public void onHitCorpse(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand)
                || !stand.getPersistentDataContainer().has(corpseKey, PersistentDataType.BYTE)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        Corpse corpse = corpses.get(stand.getUniqueId());
        MatchSession session = sessionOf(player);
        if (corpse == null || session == null) {
            return;
        }
        ItemFactory items = plugin.weaponService().items();

        if (corpse.hasBomb()) {
            if (session.teamOf(player.getUniqueId()) == session.attackTeam()
                    && plugin.bombService().isPlaceholder(player.getInventory().getItemInMainHand())) {
                player.getInventory().setItemInMainHand(plugin.bombService().bombItem());
                corpses.put(stand.getUniqueId(), new Corpse(corpse.stand(), corpse.owner(),
                        corpse.primary(), corpse.secondary(), false));
                player.sendMessage(Component.text("已从尸体换出炸弹。", NamedTextColor.RED));
            } else {
                player.sendMessage(Component.text("需要手持占位符，且仅进攻方可换包。", NamedTextColor.RED));
            }
            return;
        }

        if (corpse.primary() == null && corpse.secondary() == null) {
            return;
        }
        ItemStack mine = player.getInventory().getItem(0);
        ItemStack theirs = corpse.primary() != null ? corpse.primary() : corpse.secondary();
        if (!items.isWeapon(theirs)) {
            return;
        }
        player.getInventory().setItem(0, theirs);
        ItemStack newCorpsePrimary = items.isWeapon(mine) ? mine : null;
        corpses.put(stand.getUniqueId(), new Corpse(corpse.stand(), corpse.owner(),
                newCorpsePrimary, null, false));
        stand.setHelmet(head(Bukkit.getPlayer(corpse.owner()), newCorpsePrimary, null, items));
        player.sendMessage(Component.text("已与尸体交换武器。", NamedTextColor.GREEN));
    }

    private ItemStack head(Player owner, ItemStack primary, ItemStack secondary, ItemFactory items) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (owner != null) {
            meta.setOwningPlayer(owner);
        }
        String name = "空手";
        ItemStack source = items.isWeapon(primary) ? primary : (items.isWeapon(secondary) ? secondary : null);
        if (source != null) {
            var metaSource = source.getItemMeta();
            name = metaSource.hasDisplayName() ? net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(metaSource.displayName()) : "武器";
        }
        meta.displayName(Component.text(name, NamedTextColor.WHITE));
        head.setItemMeta(meta);
        return head;
    }

    private ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.clone();
    }

    public void cleanup() {
        for (Corpse corpse : corpses.values()) {
            var entity = Bukkit.getEntity(corpse.stand());
            if (entity != null) {
                entity.remove();
            }
        }
        corpses.clear();
    }

    private MatchSession sessionOf(Player player) {
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
