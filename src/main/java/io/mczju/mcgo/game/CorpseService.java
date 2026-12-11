package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.weapon.ItemFactory;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 爆破尸体：只生成头颅（名称=主武器→副武器→空手），左键按槽位换枪；
 * 带包尸体 + 手持占位符左键换包；回合/对局/中止/退出时按账本清理。
 *
 * <p>载体是隐身、小号、无重力、无敌的 ArmorStand（头盔=玩家头）。
 * 设计文档写 ItemDisplay，但 ItemDisplay 没有可左键的碰撞箱；载体差异见 ADR 0014。
 */
public final class CorpseService implements Listener {

    private record Corpse(UUID stand, UUID owner, MatchSession session,
                          ItemStack primary, ItemStack secondary, boolean hasBomb) {
    }

    private static final int SWAP_COOLDOWN_TICKS = 20;

    private final McGOPlugin plugin;
    private final NamespacedKey corpseKey;
    private final NamespacedKey ownerKey;
    private final NamespacedKey hasBombKey;
    private final Map<UUID, Corpse> corpses = new HashMap<>();
    private final Map<String, Integer> cooldowns = new HashMap<>();

    public CorpseService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.corpseKey = new NamespacedKey(plugin, "corpse");
        this.ownerKey = new NamespacedKey(plugin, "corpse_owner");
        this.hasBombKey = new NamespacedKey(plugin, "corpse_has_bomb");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        MatchSession session = sessionOf(player);
        if (session == null || !session.isDefuse() || session.phase() != MatchPhase.LIVE) {
            return;
        }
        ItemStack primary = player.getInventory().getItem(0);
        ItemStack secondary = player.getInventory().getItem(1);
        boolean hasBomb = plugin.bombService() != null
                && plugin.bombService().isBomb(player.getInventory().getItem(4));
        if (hasBomb) {
            player.getInventory().setItem(4, null);
            // 炸弹不再塞进尸体（尸体捡不了）：改成脚下的补给箱，进攻方踩上去就能捡回来。
            boolean dropped = plugin.supply() != null && plugin.bombService() != null
                    && plugin.supply().spawnAt(session.room().getRoomName(), player.getLocation(),
                    plugin.bombService().bombItem(),
                    io.mczju.mcgo.game.supply.SupplyService.Audience.ATTACKER);
            if (!dropped) {
                // 兜底：区块没加载/服务不可用时，直接转交给最近的存活进攻方。
                for (var ext : session.players()) {
                    Player candidate = ext.player();
                    if (candidate != null && !candidate.getUniqueId().equals(player.getUniqueId())
                            && session.isAttacker(candidate.getUniqueId()) && !candidate.isDead()) {
                        candidate.getInventory().setItem(4, plugin.bombService().bombItem());
                        break;
                    }
                }
            }
            hasBomb = false;
        }
        spawn(player.getUniqueId(), player.getLocation().add(0, 1.2, 0), session,
                copy(primary), copy(secondary), hasBomb);
    }

    /**
     * 爆破进行中主动退出/掉线：视为死亡并生成尸体（02 §7.1）。
     * 携带者由 {@link #spawnBombCorpse} 单独处理，避免同一位置生成两个尸体。
     */
    public boolean spawnQuitCorpse(Player player, MatchSession session) {
        if (player == null || session == null || !session.isDefuse()
                || session.phase() != MatchPhase.LIVE
                || session.isDead(player.getUniqueId())
                || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
            return false;
        }
        if (plugin.bombService() != null
                && plugin.bombService().isBomb(player.getInventory().getItem(4))) {
            return false;
        }
        return spawn(player.getUniqueId(), player.getLocation().add(0, 1.2, 0), session,
                copy(player.getInventory().getItem(0)),
                copy(player.getInventory().getItem(1)), false) != null;
    }

    /** 携带者掉线时在其位置生成「炸弹补给箱」；失败返回 false，由 BombService 回退转交。 */
    public boolean spawnBombCorpse(Player player, Location location, MatchSession session) {
        if (player == null || location == null || session == null || !session.isDefuse()) {
            return false;
        }
        if (location.getWorld() == null || plugin.supply() == null || plugin.bombService() == null) {
            return false;
        }
        return plugin.supply().spawnAt(session.room().getRoomName(), location,
                plugin.bombService().bombItem(),
                io.mczju.mcgo.game.supply.SupplyService.Audience.ATTACKER);
    }

    private ArmorStand spawn(UUID owner, Location location, MatchSession session,
                             ItemStack primary, ItemStack secondary, boolean hasBomb) {
        if (location.getWorld() == null) {
            return null;
        }
        ArmorStand stand = location.getWorld().spawn(location, ArmorStand.class, entity -> {
            entity.setInvisible(true);
            entity.setGravity(false);
            entity.setSmall(true);
            entity.setBasePlate(false);
            // 不设 invulnerable：否则部分版本不会 fire EntityDamageByEntityEvent，左键换枪会失效。
            // 伤害事件里统一 cancel，实体本身不会被玩家打掉。
            entity.setInvulnerable(false);
            entity.setSilent(true);
            entity.setCanPickupItems(false);
            entity.setHelmet(head(owner, primary, secondary));
            entity.getPersistentDataContainer().set(corpseKey, PersistentDataType.BYTE, (byte) 1);
            entity.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, owner.toString());
            entity.getPersistentDataContainer().set(hasBombKey, PersistentDataType.BYTE, (byte) (hasBomb ? 1 : 0));
        });
        corpses.put(stand.getUniqueId(), new Corpse(stand.getUniqueId(), owner, session,
                primary, secondary, hasBomb));
        return stand;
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
        if (corpse == null || session == null || corpse.session() != session) {
            return;
        }
        String cooldownKey = player.getUniqueId() + ":" + stand.getUniqueId();
        int now = Bukkit.getCurrentTick();
        Integer last = cooldowns.get(cooldownKey);
        if (last != null && now - last < SWAP_COOLDOWN_TICKS) {
            return;
        }
        cooldowns.put(cooldownKey, now);

        if (corpse.hasBomb()) {
            handleBombSwap(player, stand, corpse, session);
            return;
        }
        handleWeaponSwap(player, stand, corpse);
    }

    private void handleBombSwap(Player player, ArmorStand stand, Corpse corpse, MatchSession session) {
        ItemStack held = player.getInventory().getItemInMainHand();
        ItemFactory items = plugin.weaponService().items();
        boolean attacker = session.teamOf(player.getUniqueId()) == session.attackTeam();
        if (plugin.bombService().isBomb(held)) {
            player.sendMessage(Component.text("不能把炸弹放回尸体。", NamedTextColor.RED));
            return;
        }
        // 5 号槽的炸弹占位符才是“取包”；其余情况（防守方/手持枪）走武器交换。
        if (attacker && items.isSlotPlaceholder(held, 4)) {
            player.getInventory().setItemInMainHand(plugin.bombService().bombItem());
            corpses.put(corpse.stand(), new Corpse(corpse.stand(), corpse.owner(), corpse.session(),
                    corpse.primary(), corpse.secondary(), false));
            stand.getPersistentDataContainer().set(hasBombKey, PersistentDataType.BYTE, (byte) 0);
            player.sendMessage(Component.text("已从尸体换出炸弹。", NamedTextColor.RED));
            return;
        }
        if (items.isWeapon(held) || items.isSlotPlaceholder(held, 0) || items.isSlotPlaceholder(held, 1)) {
            handleWeaponSwap(player, stand, corpse);
            return;
        }
        player.sendMessage(Component.text(attacker
                ? "手持 5 号槽占位符取包，或手持 1/2 号槽武器换枪。"
                : "请手持 1/2 号槽武器与尸体换枪。", NamedTextColor.RED));
    }

    private void handleWeaponSwap(Player player, ArmorStand stand, Corpse corpse) {
        ItemStack held = player.getInventory().getItemInMainHand();
        ItemFactory items = plugin.weaponService().items();
        int heldSlot = player.getInventory().getHeldItemSlot();
        boolean placeholder = items.isSlotPlaceholder(held, heldSlot);
        if (!items.isWeapon(held) && !placeholder) {
            player.sendMessage(Component.text("小刀、投掷物和其他槽位不能交换。", NamedTextColor.RED));
            return;
        }
        WeaponSpec spec = items.isWeapon(held) && plugin.weapons() != null
                ? plugin.weapons().weapon(items.weaponId(held)) : null;
        boolean pistol;
        if (placeholder) {
            if (heldSlot != 0 && heldSlot != 1) {
                player.sendMessage(Component.text("只有 1/2 号槽的空槽位可以换枪。", NamedTextColor.RED));
                return;
            }
            pistol = heldSlot == 1;
        } else {
            if (spec == null) {
                return;
            }
            pistol = "PISTOL".equalsIgnoreCase(spec.category());
            if (heldSlot != (pistol ? 1 : 0)) {
                player.sendMessage(Component.text(pistol ? "请手持 2 号槽的手枪再交换。" : "请手持 1 号槽的主武器再交换。",
                        NamedTextColor.RED));
                return;
            }
        }
        ItemStack theirs = pistol ? corpse.secondary() : corpse.primary();
        if (theirs == null || !items.isWeapon(theirs)) {
            player.sendMessage(Component.text("该槽位没有武器。", NamedTextColor.RED));
            return;
        }
        player.getInventory().setItem(pistol ? 1 : 0, theirs);
        ItemStack newPrimary = corpse.primary();
        ItemStack newSecondary = corpse.secondary();
        if (pistol) {
            newSecondary = placeholder ? null : held;
        } else {
            newPrimary = placeholder ? null : held;
        }
        corpses.put(corpse.stand(), new Corpse(corpse.stand(), corpse.owner(), corpse.session(),
                newPrimary, newSecondary, corpse.hasBomb()));
        stand.setHelmet(head(corpse.owner(), newPrimary, newSecondary));
        player.sendMessage(Component.text("已与尸体交换武器。", NamedTextColor.GREEN));
    }

    private ItemStack head(UUID owner, ItemStack primary, ItemStack secondary) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (owner != null) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(owner));
        }
        // 只显示枪名：优先主武器，没有主武器再显示手枪；绝不回退到玩家名。
        String name = weaponLabel(primary);
        if (name == null) {
            name = weaponLabel(secondary);
        }
        if (name == null) {
            name = "空手";
        }
        meta.displayName(Component.text(name, NamedTextColor.WHITE));
        head.setItemMeta(meta);
        return head;
    }

    private String weaponLabel(ItemStack stack) {
        ItemFactory items = plugin.weaponService().items();
        if (!items.isWeapon(stack)) {
            return null;
        }
        String id = items.weaponId(stack);
        WeaponSpec spec = plugin.weapons() == null ? null : plugin.weapons().weapon(id);
        if (spec != null) {
            return spec.name();
        }
        var meta = stack.getItemMeta();
        return meta != null && meta.hasDisplayName()
                ? PlainTextComponentSerializer.plainText().serialize(meta.displayName())
                : "武器";
    }

    private ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.clone();
    }

    /** 清理本局尸体；{@code session == null} 表示全清。 */
    public void cleanup(MatchSession session) {
        Iterator<Map.Entry<UUID, Corpse>> iterator = corpses.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Corpse> entry = iterator.next();
            if (session != null && entry.getValue().session() != session) {
                continue;
            }
            var entity = Bukkit.getEntity(entry.getKey());
            if (entity != null) {
                entity.remove();
            }
            iterator.remove();
        }
        cooldowns.clear();
    }

    /** 玩家退出/掉线时删除其尸体（02 §5.9）。 */
    public void cleanupForOwner(UUID owner) {
        Iterator<Map.Entry<UUID, Corpse>> iterator = corpses.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Corpse> entry = iterator.next();
            if (!entry.getValue().owner().equals(owner)) {
                continue;
            }
            var entity = Bukkit.getEntity(entry.getKey());
            if (entity != null) {
                entity.remove();
            }
            iterator.remove();
        }
        cooldowns.clear();
    }

    public int count() {
        return corpses.size();
    }

    private MatchSession sessionOf(Player player) {
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
