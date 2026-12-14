package io.mczju.mcgo.weapon;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.combat.CombatMath;
import io.mczju.mcgo.config.Messages;
import io.mczju.mcgo.combat.CombatGuard;
import io.mczju.mcgo.combat.DamageKind;
import io.mczju.mcgo.combat.DamageService;
import io.mczju.mcgo.economy.ShopCatalog;
import io.mczju.mcgo.economy.ShopService;
import io.mczju.mcgo.game.MatchPhase;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.TeamColor;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.NamespacedKey;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import io.papermc.paper.math.Angle;
import org.bukkit.GameMode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * M2 射击服务：射线/锥形命中、弹药、换弹、开镜、空仓音效。
 *
 * <p>还没有经济/护甲购买/击杀结算；先保证"能开枪、能命中、能爆头"。
 */
public final class WeaponService implements Listener {

    private final McGOPlugin plugin;
    private final WeaponCatalog catalog;
    private final ItemFactory items;
    private final DamageService damageService = new DamageService();

    /** 桃木剑的真实伤害：僵尸真实血 20，一刀带走。 */
    private static final double PEACH_TRUE_DAMAGE = 20.0;

    private final Map<UUID, Integer> lastShotTick = new HashMap<>();
    private final Map<UUID, Integer> fireSlowStamp = new HashMap<>();
    private NamespacedKey fireSlowKey;
    private final Map<UUID, BukkitTask> reloadTasks = new HashMap<>();
    private final Set<UUID> scoped = new HashSet<>();
    /** 大厅靶场：允许无 MatchSession 时开火。 */
    private final Set<UUID> rangePlayers = new HashSet<>();
    private final Set<UUID> bursting = new HashSet<>();
    private final Map<UUID, BukkitTask> autoTasks = new HashMap<>();
    /** 按住窗口：客户端按住右键约每 5t 才发一次 use 包，窗口内由 tick 补齐到精确射速。 */
    private final Map<UUID, Long> autoHoldUntil = new HashMap<>();
    private final Map<UUID, Long> autoLastUse = new HashMap<>();
    /** 跳跃后 20t 内散布 ×2。 */
    private final Map<UUID, Integer> jumpUntil = new HashMap<>();
    /** 最近一次水平移动 tick；5t 没动视为静止。 */
    private final Map<UUID, Integer> lastMoveTick = new HashMap<>();

    public WeaponService(McGOPlugin plugin, WeaponCatalog catalog, ItemFactory items) {
        this.plugin = plugin;
        this.catalog = catalog;
        this.items = items;
        this.fireSlowKey = new NamespacedKey(plugin, "fire_slow");
    }

    public ItemFactory items() {
        return items;
    }

    public java.util.UUID lastDamager(Player victim) {
        return damageService.lastDamager(victim);
    }

    /** 最后一击的伤害类型（生化：刀杀 / 生化手雷 = 永久出局）。 */
    public DamageKind lastKind(Player victim) {
        return damageService.lastKind(victim);
    }

    public void clearDamager(Player victim) {
        damageService.clear(victim);
    }

    public WeaponCatalog catalog() {
        return catalog;
    }

    /** 大厅靶场领取武器：无对局 session 时也允许使用。 */
    public void giveRangeWeapon(Player player, WeaponSpec spec) {
        if (player == null || spec == null) {
            return;
        }
        rangePlayers.add(player.getUniqueId());
        player.getInventory().setItem(0,
                items.createWeapon(spec, spec.magazine(), false));
        player.getInventory().setHeldItemSlot(0);
    }

    public boolean isRangePlayer(UUID uuid) {
        return rangePlayers.contains(uuid);
    }

    /** 给投掷物/炸弹用：走同一套原版伤害管线，避免另写一份减伤逻辑。 */
    public void applyDamage(LivingEntity victim, double damage, UUID attacker) {
        damageService.apply(victim, damage, attacker, DamageKind.EXPLOSION);
    }

    /** 指定伤害类型（生化手雷用 {@link DamageKind#TRUE}）。 */
    public void applyDamage(LivingEntity victim, double damage, UUID attacker, DamageKind kind) {
        damageService.apply(victim, damage, attacker, kind);
    }

    // ------------------------------------------------------------------
    // 输入
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (!items.isWeapon(stack)) {
            return;
        }
        WeaponSpec spec = spec(stack);
        if (spec == null) {
            return;
        }
        if (!canShoot(player)) {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            return;
        }
        Action action = event.getAction();
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            stopAuto(player.getUniqueId());
            if (spec.isFakeScope()) {
                toggleScope(player, stack, spec);
            }
            return;
        }
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        // A-Wither 用真望远镜：允许右键使用（客户端才有变焦），松手时开火。
        if (spec.isSpyglassScope()) {
            scoped.add(player.getUniqueId());
            items.applyScopeSpeed(stack, spec, true);
            player.getInventory().setItemInMainHand(stack);
            player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_USE, 0.7f, 1.0f);
            player.sendActionBar(message("weapon.actionbar.spyglass"));
            return;
        }

        if (spec.isAuto()) {
            // ACP 同款按住模型：不依赖 isHandRaised（刷新主手会清 using），
            // 而是用 use 包刷新一个 tick 窗口，窗口内每 tick 按 fireInterval 补射。
            UUID uuid = player.getUniqueId();
            long now = Bukkit.getCurrentTick();
            Long lastUse = autoLastUse.put(uuid, now);
            long window = lastUse != null && now - lastUse <= 8 ? 6L : 5L;
            autoHoldUntil.put(uuid, now + window);
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.ALLOW);
            event.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
            startAuto(player, stack, spec);
        } else {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            tryFire(player, stack, spec);
        }
    }

    /** 6 号位电击枪：3 格 hitscan，32 伤害，不判爆头，5 秒物品冷却。 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTaserInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        if (!items.isTaser(event.getItem())) {
            return;
        }
        Player player = event.getPlayer();
        MatchSession session = sessionOf(player);
        if (session == null || session.phase() != MatchPhase.LIVE) {
            return;
        }
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        if (player.getCooldown(Material.LIGHTNING_ROD) > 0) {
            player.sendActionBar(Component.text("电击枪冷却中", NamedTextColor.RED));
            return;
        }
        player.setCooldown(Material.LIGHTNING_ROD, 100);

        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();
        RayTraceResult entityHit = player.getWorld().rayTraceEntities(
                eye, direction, 3.0, 0.35,
                entity -> entity instanceof Player target
                        && !target.getUniqueId().equals(player.getUniqueId())
                        && session.isCombatReady(target.getUniqueId())
                        && session.damageAllowedBetween(player.getUniqueId(), target.getUniqueId()));
        RayTraceResult blockHit = player.getWorld().rayTraceBlocks(
                eye, direction, 3.0, FluidCollisionMode.NEVER, true);
        if (entityHit == null || entityHit.getHitEntity() == null
                || (blockHit != null && blockHit.getHitPosition().distance(eye.toVector())
                < entityHit.getHitPosition().distance(eye.toVector()))) {
            player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_THROW, 0.4f, 1.8f);
            return;
        }
        LivingEntity target = (LivingEntity) entityHit.getHitEntity();
        applyDamage(target, 32.0, player.getUniqueId(), DamageKind.GUN);
        session.markWeapon(target.getUniqueId(), "电击枪");
        session.markDamaged(target.getUniqueId());
        target.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,
                target.getLocation().add(0, 1.0, 0), 20, 0.25, 0.4, 0.25, 0.05);
        player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.35f, 1.8f);
    }

    @EventHandler
    public void onStopUsing(PlayerStopUsingItemEvent event) {
        Player player = event.getPlayer();
        // AUTO 不在这里停：客户端按住时 use 包约每 5t 才来一次，靠 autoHoldUntil 窗口收尾。
        if (!scoped.remove(player.getUniqueId())) {
            return;
        }
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (!items.isWeapon(stack)) {
            return;
        }
        WeaponSpec spec = spec(stack);
        if (spec != null && spec.isSpyglassScope() && canShoot(player)) {
            items.applyScopeSpeed(stack, spec, false);
            player.getInventory().setItemInMainHand(stack);
            player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_STOP_USING, 0.7f, 1.0f);
            if (event.getTicksHeldFor() < 2) {
                return;
            }
            tryFire(player, stack, spec);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        // 事件触发时，event.getMainHandItem() 已经是“交换后”的物品；
        // 必须读玩家当前主手，否则第一次 F 只会把枪换到副手。
        ItemStack stack = event.getPlayer().getInventory().getItemInMainHand();
        if (!items.isWeapon(stack)) {
            if (sessionOf(event.getPlayer()) != null) {
                event.setCancelled(true);
            }
            return;
        }
        event.setCancelled(true);
        stopAuto(event.getPlayer().getUniqueId());
        WeaponSpec spec = spec(stack);
        if (spec != null) {
            reload(event.getPlayer(), stack, spec);
        }
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        stopAuto(event.getPlayer().getUniqueId());
        stopReload(event.getPlayer());
        bursting.remove(event.getPlayer().getUniqueId());
        if (scoped.remove(event.getPlayer().getUniqueId())) {
            event.getPlayer().clearActiveItem();
            ItemStack held = event.getPlayer().getInventory().getItemInMainHand();
            WeaponSpec spec = spec(held);
            if (spec != null && (spec.isSpyglassScope() || spec.isFakeScope())) {
                items.applyScopeSpeed(held, spec, false);
                event.getPlayer().getInventory().setItemInMainHand(held);
            }
        }
    }

    @EventHandler
    public void onShootBow(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && items.isWeapon(event.getBow())) {
            // 只取消原版弩箭；不要在这里 stopAuto，否则客户端每次举弩都会把连发任务停掉。
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onMelee(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) {
            return;
        }
        ItemStack held = attacker.getInventory().getItemInMainHand();
        // 桃木剑：真实伤害（绕过保护 V + 抗性 IV），一刀带走 20 真实血的僵尸。
        if (items.isPeachSword(held)) {
            if (CombatGuard.isApplying()) {
                return;
            }
            event.setCancelled(true);
            if (!canShoot(attacker)
                    || !(event.getEntity() instanceof Player victim)
                    || !canDamage(attacker, victim)) {
                return;
            }
            MatchSession session = sessionOf(attacker);
            if (session != null) {
                session.markWeapon(victim.getUniqueId(), "桃木剑");
                session.markDamaged(victim.getUniqueId());
            }
            damageService.apply(victim, PEACH_TRUE_DAMAGE, attacker.getUniqueId(), DamageKind.TRUE);
            return;
        }
        if (!items.isKnife(held)) {
            return;
        }
        if (!canShoot(attacker)) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof Player victim) || !canDamage(attacker, victim)) {
            event.setCancelled(true);
            return;
        }
        MatchSession session = sessionOf(attacker);
        if (session != null) {
            session.markWeapon(victim.getUniqueId(), "小刀");
            session.markDamaged(victim.getUniqueId());
        }
        // 伤害不再在这里写死：物品属性已经给了 +13（合计 20），原版结算会照常算暴击 ×1.5。
        // 这里只记「最后一击是小刀」，供生化判永久死亡。
        damageService.note(victim, attacker.getUniqueId(), DamageKind.KNIFE);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopAuto(event.getPlayer().getUniqueId());
        removeMcgoItems(event.getPlayer());
        jumpUntil.remove(event.getPlayer().getUniqueId());
        lastMoveTick.remove(event.getPlayer().getUniqueId());
        cleanup(event.getPlayer());
    }

    @EventHandler
    public void onJump(PlayerJumpEvent event) {
        Player player = event.getPlayer();
        if (sessionOf(player) == null && !rangePlayers.contains(player.getUniqueId())) {
            return;
        }
        jumpUntil.put(player.getUniqueId(), Bukkit.getCurrentTick() + 20);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (sessionOf(player) == null && !rangePlayers.contains(player.getUniqueId())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz > 0.0004) {
            lastMoveTick.put(player.getUniqueId(), Bukkit.getCurrentTick());
        }
    }

    // ------------------------------------------------------------------
    // 开火/换弹
    // ------------------------------------------------------------------

    private void startAuto(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        if (!canShoot(player) || autoTasks.containsKey(uuid) || reloadTasks.containsKey(uuid)) {
            return;
        }
        if (items.ammo(stack) <= 0) {
            playEmpty(player);
            return;
        }
        // 首发出膛由 tryFire 控制 tick 间隔；窗口内的补射由下面的 tick 任务负责。
        tryFire(player, stack, spec);
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || player.isDead()) {
                stopAuto(uuid);
                return;
            }
            ItemStack current = player.getInventory().getItemInMainHand();
            if (!items.isWeapon(current) || !spec.id().equals(items.weaponId(current))) {
                stopAuto(uuid);
                return;
            }
            long now = Bukkit.getCurrentTick();
            if (now > autoHoldUntil.getOrDefault(uuid, 0L)) {
                stopAuto(uuid);
                return;
            }
            if (player.hasActiveItem()) {
                player.setActiveItemRemainingTime(72000);
            }
            if (items.ammo(current) <= 0) {
                playEmpty(player);
                stopAuto(uuid);
                return;
            }
            int nowTick = Bukkit.getCurrentTick();
            int interval = Math.max(1, spec.fireInterval());
            Integer last = lastShotTick.get(uuid);
            if (last == null || nowTick - last >= interval) {
                lastShotTick.put(uuid, nowTick);
                fireOnce(player, current, spec);
            }
        }, 1L, 1L);
        autoTasks.put(uuid, task);
    }

    private void stopAuto(UUID uuid) {
        BukkitTask task = autoTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
        autoHoldUntil.remove(uuid);
        autoLastUse.remove(uuid);
        lastShotTick.remove(uuid);
    }

    private void tryFire(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        if (!canShoot(player) || reloadTasks.containsKey(uuid)) {
            return;
        }
        if (bursting.contains(uuid)) {
            return;
        }
        int nowTick = Bukkit.getCurrentTick();
        Integer last = lastShotTick.get(uuid);
        if (last != null && nowTick - last < Math.max(1, spec.fireInterval())) {
            return;
        }
        if (items.ammo(stack) <= 0) {
            playEmpty(player);
            return;
        }
        lastShotTick.put(uuid, nowTick);

        if (spec.isBurst() && spec.burstCount() > 1) {
            if (!plugin.isEnabled()) {
                return;
            }
            bursting.add(uuid);
            for (int i = 0; i < spec.burstCount(); i++) {
                long delay = i * 2L;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    ItemStack current = player.getInventory().getItemInMainHand();
                    if (!items.isWeapon(current) || !spec.id().equals(items.weaponId(current))) {
                        return;
                    }
                    fireOnce(player, current, spec);
                }, delay);
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> bursting.remove(uuid),
                    Math.max(1, spec.burstCount() * 2L + spec.burstCooldown()));
            return;
        }
        fireOnce(player, stack, spec);
    }

    private void fireOnce(Player player, ItemStack stack, WeaponSpec spec) {
        if (!canShoot(player)) {
            return;
        }
        int ammo = items.ammo(stack);
        if (ammo <= 0) {
            playEmpty(player);
            return;
        }
        items.setAmmo(stack, ammo - 1);
        items.updateLore(stack, spec, ammo - 1, scoped.contains(player.getUniqueId()));
        // 半自动/栓动：必须写回主手，否则弹药只改在局部副本上，下一次开镜/读物品会看到「子弹又满了」。
        // 自动武器例外：每发刷新物品会清掉客户端的 using 状态，射速会被锁到 ~4 发/秒。
        if (!spec.isAuto()) {
            player.getInventory().setItemInMainHand(stack);
        }
        // 不要 setItemInMainHand：ItemStack 是背包镜像，原地改 meta 即可；
        // 每发刷新物品会清掉客户端的 using 状态，射速被锁到 ~4 发/秒（ACP 同样不刷新）。
        int left = ammo - 1;
        Integer reserve = items.reserve(stack);
        if (reserve != null) {
            player.sendActionBar(message(left <= 2
                            ? "weapon.actionbar.ammo-low-reserve" : "weapon.actionbar.ammo-reserve",
                    "ammo", String.valueOf(left), "magazine", String.valueOf(spec.magazine()),
                    "reserve", String.valueOf(reserve)));
        } else {
            player.sendActionBar(message(left <= 2
                            ? "weapon.actionbar.ammo-low" : "weapon.actionbar.ammo",
                    "ammo", String.valueOf(left), "magazine", String.valueOf(spec.magazine())));
        }
        shoot(player, spec);
        recoil(player, spec);
        applyFireSlowdown(player, spec);
    }

    /** 开火减速：突击步枪/机枪/Him-416c 每发刷新一个短暂的移速 -30%（0.3s）。 */
    private void applyFireSlowdown(Player player, WeaponSpec spec) {
        if (!FireSlowdown.appliesTo(spec.category(), spec.id())) {
            return;
        }
        var attribute = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attribute == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        attribute.getModifiers().stream()
                .filter(modifier -> modifier.getKey().equals(fireSlowKey))
                .toList()
                .forEach(attribute::removeModifier);
        attribute.addModifier(new AttributeModifier(fireSlowKey, FireSlowdown.MULTIPLIER,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        int stamp = fireSlowStamp.merge(uuid, 1, Integer::sum);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || fireSlowStamp.getOrDefault(uuid, 0) != stamp) {
                return;
            }
            var current = player.getAttribute(Attribute.MOVEMENT_SPEED);
            if (current != null) {
                current.getModifiers().stream()
                        .filter(modifier -> modifier.getKey().equals(fireSlowKey))
                        .toList()
                        .forEach(current::removeModifier);
            }
        }, FireSlowdown.SLOW_TICKS);
    }

    private void reload(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        stopAuto(uuid);
        if (reloadTasks.containsKey(uuid)) {
            return;
        }
        int ammo = items.ammo(stack);
        if (ammo >= spec.magazine()) {
            player.sendActionBar(message("weapon.actionbar.ammo-full"));
            return;
        }
        boolean shellByShell = "SHELL".equalsIgnoreCase(spec.reloadMode());
        Integer reserve = items.reserve(stack);
        int load = AmmoReserve.load(spec.magazine(), ammo,
                reserve == null ? -1 : reserve, shellByShell);
        if (load <= 0) {
            // 幽灵模式：备弹打空后不能换弹（其他模式 reserve == null，永远不会走到这里）。
            player.sendActionBar(message("weapon.actionbar.no-reserve"));
            return;
        }
        int targetAmmo = ammo + load;
        int reserveAfter = reserve == null ? -1 : reserve - load;
        if (!plugin.isEnabled()) {
            return;
        }
        player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_MIDDLE, 0.6f, 1.0f);
        player.sendActionBar(message(shellByShell
                ? "weapon.actionbar.shell-by-shell" : "weapon.actionbar.reloading"));
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            reloadTasks.remove(uuid);
            if (!player.isOnline()) {
                return;
            }
            ItemStack current = player.getInventory().getItemInMainHand();
            if (!items.isWeapon(current) || !spec.id().equals(items.weaponId(current))) {
                return;
            }
            items.setAmmo(current, targetAmmo);
            if (reserveAfter >= 0) {
                items.setReserve(current, reserveAfter);
            }
            items.updateLore(current, spec, targetAmmo, scoped.contains(uuid));
            player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 0.6f, 1.0f);
            if (reserveAfter >= 0) {
                player.sendActionBar(message("weapon.actionbar.ammo-reserve",
                        "ammo", String.valueOf(targetAmmo), "magazine", String.valueOf(spec.magazine()),
                        "reserve", String.valueOf(reserveAfter)));
            } else {
                player.sendActionBar(message("weapon.actionbar.ammo",
                        "ammo", String.valueOf(targetAmmo), "magazine", String.valueOf(spec.magazine())));
            }
        }, spec.reloadTicks());
        reloadTasks.put(uuid, task);
    }

    private void stopReload(Player player) {
        BukkitTask task = reloadTasks.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
        }
    }

    /** 死亡/回合结束/退出时复位连发、换弹、开镜状态（04 §8：强制收镜）。 */
    public void resetCombatState(Player player) {
        cleanup(player);
        player.clearActiveItem();
    }

    /** 只清除本插件的枪械（不含小刀/占位符/大厅物品）。 */
    public int removeWeapons(Player player) {
        if (player == null) {
            return 0;
        }
        int removed = 0;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (items.isWeapon(stack)) {
                inventory.setItem(slot, null);
                removed++;
            }
        }
        ItemStack offhand = inventory.getItemInOffHand();
        if (items.isWeapon(offhand)) {
            inventory.setItemInOffHand(null);
            removed++;
        }
        if (removed > 0) {
            resetCombatState(player);
        }
        return removed;
    }

    /** 只删自己 PDC 标记的枪/刀，不碰 MGC 大厅物品。 */
    public void removeMcgoItems(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (items.isWeapon(stack) || items.isKnife(stack) || items.isSlotPlaceholder(stack)
                    || items.isUtilitySpyglass(stack) || items.isTaser(stack)) {
                inventory.setItem(slot, null);
            }
        }
        ItemStack offhand = inventory.getItemInOffHand();
        if (items.isWeapon(offhand) || items.isKnife(offhand) || items.isSlotPlaceholder(offhand)
                || items.isUtilitySpyglass(offhand) || items.isTaser(offhand)) {
            inventory.setItemInOffHand(null);
        }
    }

    private void cleanup(Player player) {
        stopAuto(player.getUniqueId());
        stopReload(player);
        bursting.remove(player.getUniqueId());
        scoped.remove(player.getUniqueId());
        rangePlayers.remove(player.getUniqueId());
        lastShotTick.remove(player.getUniqueId());
        jumpUntil.remove(player.getUniqueId());
        lastMoveTick.remove(player.getUniqueId());
    }

    private void toggleScope(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        boolean nowScoped;
        if (scoped.remove(uuid)) {
            nowScoped = false;
        } else {
            scoped.add(uuid);
            nowScoped = true;
        }
        items.applyScopeTexture(stack, spec, nowScoped);
        items.applyScopeSpeed(stack, spec, nowScoped);
        items.updateLore(stack, spec, items.ammo(stack), nowScoped);
        player.getInventory().setItemInMainHand(stack);
        player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_USE, 0.5f, nowScoped ? 1.4f : 0.8f);
        player.sendActionBar(message(nowScoped ? "weapon.actionbar.scoped" : "weapon.actionbar.unscoped"));
    }

    // ------------------------------------------------------------------
    // 命中
    // ------------------------------------------------------------------

    /**
     * 四档服务端散布，只偏移弹道，不改变玩家视角：
     * 0 单点主武器；小 手枪/非 Creeper 步枪；中 Creeper/Quartz/Him-416c；大 其它 SMG/Piggod/Nether。
     */
    private Vector applySpread(Player player, WeaponSpec spec, Vector direction) {
        double degrees = spreadDegrees(player, spec) * spreadMultiplier(player);
        if (degrees <= 0.0) {
            return direction;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double yaw = Math.toRadians((random.nextDouble() * 2.0 - 1.0) * degrees);
        double pitch = Math.toRadians((random.nextDouble() * 2.0 - 1.0) * degrees);
        Vector right = direction.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1.0e-6) {
            right = new Vector(1, 0, 0);
        }
        right.normalize();
        Vector up = direction.clone().crossProduct(right).normalize();
        return direction.clone()
                .add(right.multiply(Math.tan(yaw)))
                .add(up.multiply(Math.tan(pitch)))
                .normalize();
    }

    private double spreadMultiplier(Player player) {
        double multiplier = 1.0;
        if (player.isSneaking()) {
            multiplier *= plugin.getConfig().getDouble("combat.spread.crouch", 0.25);
        }
        int now = Bukkit.getCurrentTick();
        if (jumpUntil.getOrDefault(player.getUniqueId(), 0) > now) {
            multiplier *= plugin.getConfig().getDouble("combat.spread.jump", 2.0);
        }
        int lastMove = lastMoveTick.getOrDefault(player.getUniqueId(), now - 100);
        if (now - lastMove >= 5) {
            multiplier *= plugin.getConfig().getDouble("combat.spread.still", 0.50);
        }
        return multiplier;
    }

    private double spreadDegrees(Player player, WeaponSpec spec) {
        String category = spec.category().toUpperCase();
        String id = spec.id();
        // 假开镜：BridgeKeeper/Fortune/Sculk 未开镜中等散布，开镜后 0。
        if (spec.isFakeScope()) {
            if (scoped.contains(player.getUniqueId())) {
                return 0.0;
            }
            return plugin.getConfig().getDouble("combat.spread.medium", 2.10);
        }
        if (spec.isShotgun() || "SNIPER".equals(category)) {
            return 0.0;
        }
        if ("creeper47".equals(id) || "quartz191".equals(id) || "him416c".equals(id)) {
            return plugin.getConfig().getDouble("combat.spread.medium", 2.10);
        }
        if ("piggod".equals(id) || "nether".equals(id) || "SMG".equals(category)) {
            return plugin.getConfig().getDouble("combat.spread.large", 3.90);
        }
        if ("PISTOL".equals(category) || "RIFLE".equals(category)) {
            return plugin.getConfig().getDouble("combat.spread.small", 1.05);
        }
        return 0.0;
    }

    /**
     * 枪械命中判定半径（格）：把实体碰撞箱向外膨胀，不改玩家准星。
     *
     * <p>0 = 严格贴合原版碰撞箱（玩家 0.6×1.8）；0.10 时总宽 0.6 + 2×0.10 = 0.8 格；
     * 0.35 的旧值会膨胀到 1.3 格，擦边也能命中。值来自 {@code combat.hitbox.ray-size}，
     * 走配置快照，{@code /mcgoop reload} 后即时生效。
     */
    private double hitRaySize() {
        return plugin.config().hitRaySize();
    }

    private void shoot(Player player, WeaponSpec spec) {
        MatchSession session = sessionOf(player);
        if (session == null) {
            if (rangePlayers.contains(player.getUniqueId())) {
                shootRange(player, spec);
            }
            return;
        }
        Location eye = player.getEyeLocation();
        Vector direction = applySpread(player, spec, eye.getDirection().normalize());
        double range = Math.min(catalog.maxRange(), spec.isShotgun() ? spec.coneRange() : catalog.maxRange());

        if (spec.isShotgun()) {
            shootCone(player, session, eye, direction, spec, range);
            return;
        }

        playFireSound(session, eye, spec);
        RayTraceResult blockHit = player.getWorld().rayTraceBlocks(
                eye, direction, range, FluidCollisionMode.NEVER, true);
        RayTraceResult entityHit = player.getWorld().rayTraceEntities(
                eye, direction, range, hitRaySize(),
                entity -> entity instanceof LivingEntity target && canHit(player, target));

        double blockDistance = blockHit == null ? Double.MAX_VALUE
                : eye.toVector().distance(blockHit.getHitPosition());
        double entityDistance = entityHit == null ? Double.MAX_VALUE
                : eye.toVector().distance(entityHit.getHitPosition());

        if (entityHit != null && entityDistance <= blockDistance) {
            Entity entity = entityHit.getHitEntity();
            if (entity instanceof LivingEntity target && canHit(player, target)) {
                boolean playerTarget = target instanceof Player;
                double distance = entityDistance;
                boolean headshot = isHeadshot(target, entityHit.getHitPosition())
                        && spec.headshotMultiplier() != 1.0;
                double damage = CombatMath.damage(spec.damage(),
                        falloff(spec, distance), spec.headshotMultiplier(), headshot);
                if (playerTarget) {
                    // 必须在 setHealth(0) 触发 PlayerDeathEvent 之前写击杀上下文。
                    session.markWeapon(target.getUniqueId(), spec.name());
                    session.markDamaged(target.getUniqueId());
                    if (headshot) {
                        session.markHeadshot(target.getUniqueId());
                    }
                }
                damageService.apply(target, damage, player.getUniqueId());
                if (target instanceof Player hitPlayer) {
                    applyHitSlow(hitPlayer);
                }
                if (playerTarget) {
                    if (headshot && target.getHealth() > 0.0) {
                        session.clearHeadshot(target.getUniqueId());
                    } else if (headshot) {
                        session.addHeadshot(player.getUniqueId());
                    }
                }
                hitParticles(session, player, target, headshot, false);
                hitSound(session, player, target, headshot);
                tracer(session, player, spec, eye, direction, distance);
                return;
            }
        }

        double visualDistance = blockHit == null ? range : blockDistance;
        tracer(session, player, spec, eye, direction, visualDistance);
        if (blockHit != null && blockHit.getHitBlock() != null) {
            particleForMatch(session, blockHit.getHitPosition().toLocation(player.getWorld()),
                    Particle.BLOCK, 6, 0.15, 0.15, 0.15, 0, blockHit.getHitBlock().getBlockData());
        }
    }

    private void shootCone(Player player, MatchSession session, Location eye, Vector direction,
                           WeaponSpec spec, double range) {
        playFireSound(session, eye, spec);
        tracerCone(session, player, eye, spec, range);
        for (var ext : session.players()) {
            Player target = ext.player();
            if (target.getUniqueId().equals(player.getUniqueId()) || !canDamage(player, target)) {
                continue;
            }
            Vector targetEye = target.getEyeLocation().toVector();
            if (!CombatMath.inCone(eye.toVector(), direction, targetEye, spec.coneAngle(), range)) {
                continue;
            }
            double distance = eye.toVector().distance(targetEye);
            Vector toTarget = targetEye.clone().subtract(eye.toVector()).normalize();
            RayTraceResult wall = player.getWorld().rayTraceBlocks(
                    eye, toTarget, Math.max(0.1, distance - 0.3), FluidCollisionMode.NEVER, true);
            if (wall != null) {
                continue;
            }
            double damage = CombatMath.damage(spec.damage(), falloff(spec, distance), 1.0, false);
            session.markWeapon(target.getUniqueId(), spec.name());
            session.markDamaged(target.getUniqueId());
            damageService.apply(target, damage, player.getUniqueId());
            applyHitSlow(target);
            shotgunKnockback(session, player, target);
            hitParticles(session, player, target, false, true);
            hitSound(session, player, target, false);
        }
        // 测试用：霰弹锥形也覆盖敌对生物（范围受射程限制，绝不广域扫描）。
        for (Entity entity : player.getWorld().getNearbyEntities(eye, range, range, range,
                e -> e instanceof Monster && !e.isDead() && !e.isInvulnerable())) {
            Monster monster = (Monster) entity;
            Vector targetEye = monster.getEyeLocation().toVector();
            if (!CombatMath.inCone(eye.toVector(), direction, targetEye, spec.coneAngle(), range)) {
                continue;
            }
            double distance = eye.toVector().distance(targetEye);
            Vector toTarget = targetEye.clone().subtract(eye.toVector()).normalize();
            if (player.getWorld().rayTraceBlocks(eye, toTarget,
                    Math.max(0.1, distance - 0.3), FluidCollisionMode.NEVER, true) != null) {
                continue;
            }
            double damage = CombatMath.damage(spec.damage(), falloff(spec, distance), 1.0, false);
            damageService.apply(monster, damage, player.getUniqueId());
            shotgunKnockback(session, player, monster);
            hitParticles(session, player, monster, false, true);
            hitSound(session, player, monster, false);
        }
    }

    /**
     * 霰弹枪击退：沿「射手 → 目标」的水平方向推一下，并给一点上抛。
     *
     * <p>必须在 {@code damageService.apply()} **之后**调：那里会在 finally 里把速度还原成受伤前的值
     * （枪械默认无击退），提前设会被冲掉。
     */
    /**
     * 枪械命中减速：默认 1 秒缓慢 II，每次命中刷新。
     * 不按敌我过滤（友伤命中也生效），硬化只免疫击退；目标已死亡时不补效果。
     */
    private void applyHitSlow(Player target) {
        if (target == null || target.isDead() || !target.isOnline() || target.getHealth() <= 0.0
                || plugin == null || plugin.config() == null
                || !plugin.config().hitSlowEnabled()) {
            return;
        }
        int ticks = plugin.config().hitSlowTicks();
        if (ticks <= 0) {
            return;
        }
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks,
                plugin.config().hitSlowAmplifier(), false, false, false));
    }

    private void shotgunKnockback(MatchSession session, Player shooter, LivingEntity target) {
        // 硬化（钙化幽灵）期间无法被击退：霰弹是手写 setVelocity，不会触发 EntityKnockbackEvent，
        // 必须在这条入口单独拦。只对「本局僵尸 + 硬化窗口」生效，不影响其它目标。
        if (target instanceof Player player
                && session != null && session.isBio() && session.isZombie(player.getUniqueId())
                && plugin.zombieSkills() != null
                && plugin.zombieSkills().isHardenActive(player.getUniqueId())) {
            return;
        }
        Vector push = target.getLocation().toVector().subtract(shooter.getLocation().toVector());
        if (push.lengthSquared() < 0.01) {
            push = shooter.getEyeLocation().getDirection().clone();
        }
        // 2026-12-14 用户要求提高霰弹击退：水平 0.45 → 0.65，上抛 0.18 → 0.24。
        Vector velocity = target.getVelocity().add(push.normalize().multiply(0.65));
        velocity.setY(Math.max(velocity.getY(), 0.24));
        target.setVelocity(velocity);
    }

    /**
     * 只允许命中“同一局、存活、非观战”的玩家。
     * 爆破开友伤；TDM 过滤队友；FFA 所有人互为敌人。
     */
    /** 测试用：敌对生物也视为可命中目标；玩家之间仍走队伍/自我保护规则。 */
    private boolean canHit(Player attacker, LivingEntity victim) {
        if (victim instanceof Player target) {
            return canDamage(attacker, target);
        }
        return victim instanceof Monster && !victim.isDead() && !victim.isInvulnerable()
                && victim.getUniqueId() != null;
    }

    private boolean canDamage(Player attacker, LivingEntity victim) {
        if (!(victim instanceof Player target)) {
            return false;
        }
        // 射线从眼睛起点出发，可能先命中射手自己的碰撞箱；必须显式排除自己。
        if (attacker.getUniqueId().equals(target.getUniqueId())) {
            return false;
        }
        MatchSession session = sessionOf(attacker);
        if (session == null || sessionOf(target) != session) {
            return false;
        }
        if (!session.isCombatReady(target.getUniqueId())
                || session.isSpawnProtected(target.getUniqueId())
                || target.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        if (session.isBio()) {
            // 生化：人类之间互不伤害；人↔尸照常，且不再被队伍残留分组拦住。
            return session.bioAllowsDamage(attacker.getUniqueId(), target.getUniqueId());
        }
        if (session.isDefuse()) {
            // 爆破/幽灵：队伍面板可以关友伤；关闭后同队互不伤害。
            return session.friendlyFireEnabled()
                    || !session.sameTeam(attacker.getUniqueId(), target.getUniqueId());
        }
        TeamColor a = session.teamOf(attacker.getUniqueId());
        TeamColor b = session.teamOf(target.getUniqueId());
        return a == null || b == null || a != b;
    }

    private boolean canShoot(Player player) {
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        MatchSession session = sessionOf(player);
        if (session != null) {
            return session.isCombatReady(player.getUniqueId());
        }
        return rangePlayers.contains(player.getUniqueId()) && !player.isDead();
    }

    /** 大厅靶场简化射击：命中非玩家 LivingEntity/方块，不写对局账本。 */
    private void shootRange(Player player, WeaponSpec spec) {
        Location eye = player.getEyeLocation();
        Vector direction = applySpread(player, spec, eye.getDirection().normalize());
        double range = Math.min(catalog.maxRange(),
                spec.isShotgun() ? spec.coneRange() : catalog.maxRange());

        Sound fire = switch (spec.category().toUpperCase()) {
            case "PISTOL", "SMG" -> Sound.ENTITY_BLAZE_HURT;
            case "SHOTGUN" -> Sound.ENTITY_ENDER_DRAGON_HURT;
            default -> Sound.ENTITY_GENERIC_EXPLODE;
        };
        if (spec.suppressed()) {
            player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.9f, 1.0f);
            player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.5f, 1.0f);
        } else {
            player.playSound(player.getLocation(), fire, 1.0f, 1.0f);
            player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.9f, 1.0f);
        }

        RayTraceResult blockHit = player.getWorld().rayTraceBlocks(
                eye, direction, range, FluidCollisionMode.NEVER, true);
        RayTraceResult entityHit = player.getWorld().rayTraceEntities(
                eye, direction, range, hitRaySize(),
                entity -> entity instanceof LivingEntity living
                        && !(living instanceof Player) && !living.isDead());
        double blockDistance = blockHit == null ? Double.MAX_VALUE
                : eye.toVector().distance(blockHit.getHitPosition());
        double entityDistance = entityHit == null ? Double.MAX_VALUE
                : eye.toVector().distance(entityHit.getHitPosition());
        double visualDistance = blockHit == null ? range : blockDistance;
        if (entityHit != null && entityDistance <= blockDistance
                && entityHit.getHitEntity() instanceof LivingEntity target) {
            visualDistance = entityDistance;
            double damage = CombatMath.damage(spec.damage(),
                    falloff(spec, entityDistance), 1.0, false);
            damageService.apply(target, damage, player.getUniqueId());
            ShopService shop = plugin.shopService();
            if (shop != null) {
                McGOPlayerData data = shop.data(player);
                ShopCatalog.ShopItem hit = shop.equippedHit(data);
                if (hit != null) {
                    shop.spawnHit(player, hit, entityHit.getHitPosition()
                            .toLocation(player.getWorld()));
                }
            }
            player.playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.0f);
        } else if (blockHit != null && blockHit.getHitBlock() != null) {
            player.spawnParticle(Particle.BLOCK, blockHit.getHitPosition()
                            .toLocation(player.getWorld()), 12, 0.2, 0.2, 0.2, 0,
                    blockHit.getHitBlock().getBlockData());
        }
        ShopService shop = plugin.shopService();
        if (shop != null) {
            McGOPlayerData data = shop.data(player);
            ShopCatalog.ShopItem trail = shop.equippedTrail(data);
            // 默认白色细尘需要更密的点才像一条线；购买的拖尾保持原间距。
            double spacing = trail != null
                    && ("trail_default".equals(trail.id()) || "trail_rainbow".equals(trail.id()))
                    ? 0.6 : 1.0;
            int index = 0;
            for (double step = 1.0; step < visualDistance; step += spacing) {
                Location point = eye.clone().add(direction.clone().multiply(step));
                if (trail != null) {
                    shop.spawnTrail(player, trail, point, index++);
                } else {
                    player.spawnParticle(Particle.CRIT, point, 1, 0, 0, 0, 0);
                }
            }
        }
        recoil(player, spec);
    }

    private boolean isHeadshot(LivingEntity entity, Vector hit) {
        var box = entity.getBoundingBox();
        double line = box.getMinY() + (box.getMaxY() - box.getMinY()) * 0.65;
        return hit.getY() >= line;
    }

    private double falloff(WeaponSpec spec, double distance) {
        FalloffProfile profile = catalog.falloff(spec.rangePreset());
        return profile == null ? 1.0 : profile.multiplier(distance);
    }

    private java.util.List<Player> sessionPlayers(MatchSession session) {
        java.util.List<Player> result = new java.util.ArrayList<>();
        if (session == null) {
            return result;
        }
        for (var ext : session.players()) {
            result.add(ext.player());
        }
        return result;
    }

    private void tracer(MatchSession session, Player shooter, WeaponSpec spec,
                        Location eye, Vector direction, double distance) {
        ShopService shop = McGOPlugin.getInstance() == null ? null : McGOPlugin.getInstance().shopService();
        McGOPlayerData data = shop == null ? null : shop.data(shooter);
        ShopCatalog.ShopItem trail = shop == null ? null : shop.equippedTrail(data);
        Location start = eye.clone()
                .add(direction.clone().multiply(0.25))
                .add(0, -0.18, 0);
        java.util.List<Player> viewers = sessionPlayers(session);
        int stepIndex = 0;
        // 弹道粒子间距：不死鸟/默认白色细尘/传说虹彩更密（细线感），其他拖尾 1 格。
        double spacing = trail != null
                && ("trail_ash".equals(trail.id())
                || "trail_default".equals(trail.id())
                || "trail_rainbow".equals(trail.id())) ? 0.6 : 1.0;
        for (double step = 1.0; step < distance; step += spacing) {
            Location point = start.clone().add(direction.clone().multiply(step));
            for (Player viewer : viewers) {
                if (spec.suppressed() && !canSeeSuppressed(session, shooter, viewer)) {
                    continue;
                }
                if (!trailParticlesEnabled(shop, viewer)) {
                    continue;
                }
                if (viewer.getWorld() == point.getWorld()
                        && viewer.getLocation().distanceSquared(point) <= 128 * 128) {
                    if (shop != null && trail != null) {
                        shop.spawnTrail(viewer, trail, point, stepIndex);
                    } else {
                        viewer.spawnParticle(Particle.CRIT, point, 1, 0, 0, 0, 0);
                    }
                }
            }
            stepIndex++;
        }
    }

    private void hitParticles(MatchSession session, Player attacker, LivingEntity entity,
                              boolean headshot, boolean shotgun) {
        Location location = entity.getLocation().add(0, entity.getHeight() * 0.5, 0);
        ShopService shop = McGOPlugin.getInstance() == null ? null : McGOPlugin.getInstance().shopService();
        McGOPlayerData data = shop == null ? null : shop.data(attacker);
        if (shotgun) {
            particleForHit(session, location, Particle.DUST, 28, 0.6, 0.6, 0.6, 0.05,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(180, 60, 255), 1.35f));
        } else if (shop != null && data != null) {
            ShopCatalog.ShopItem hit = shop.equippedHit(data);
            for (Player viewer : sessionPlayers(session)) {
                if (!hitParticlesEnabled(shop, viewer)) {
                    continue;
                }
                if (viewer.getWorld() == location.getWorld()
                        && viewer.getLocation().distanceSquared(location) <= 128 * 128) {
                    shop.spawnHit(viewer, hit, location);
                }
            }
        } else {
            particleForHit(session, location, Particle.BLOCK, 20, 0.5, 0.5, 0.5, 0.06,
                    Material.IRON_BLOCK.createBlockData());
        }
        if (headshot) {
            particleForHit(session, entity.getEyeLocation(), Particle.RAID_OMEN,
                    12, 0.2, 0.2, 0.2, 0, null);
        }
    }

    /** 命中粒子按“每个观察者自己的设置”过滤，而不是被攻击者的开关一刀切。 */
    private void particleForHit(MatchSession session, Location location, Particle particle,
                                int count, double ox, double oy, double oz, double speed, Object data) {
        ShopService shop = McGOPlugin.getInstance() == null ? null : McGOPlugin.getInstance().shopService();
        for (Player viewer : sessionPlayers(session)) {
            if (!hitParticlesEnabled(shop, viewer)) {
                continue;
            }
            if (viewer.getWorld() != location.getWorld()
                    || viewer.getLocation().distanceSquared(location) > 128 * 128) {
                continue;
            }
            if (data == null) {
                viewer.spawnParticle(particle, location, count, ox, oy, oz, speed);
            } else {
                viewer.spawnParticle(particle, location, count, ox, oy, oz, speed, data);
            }
        }
    }

    private boolean hitParticlesEnabled(ShopService shop, Player viewer) {
        McGOPlayerData data = shop == null ? null : shop.data(viewer);
        return data == null || data.hitParticlesEnabled;
    }

    private boolean trailParticlesEnabled(ShopService shop, Player viewer) {
        McGOPlayerData data = shop == null ? null : shop.data(viewer);
        return data == null || data.trailParticlesEnabled;
    }

    private void particleForMatch(MatchSession session, Location location, Particle particle,
                                  int count, double ox, double oy, double oz, double speed, Object data) {
        for (Player viewer : sessionPlayers(session)) {
            if (viewer.getWorld() != location.getWorld()
                    || viewer.getLocation().distanceSquared(location) > 128 * 128) {
                continue;
            }
            if (data == null) {
                viewer.spawnParticle(particle, location, count, ox, oy, oz, speed);
            } else {
                viewer.spawnParticle(particle, location, count, ox, oy, oz, speed, data);
            }
        }
    }

    /**
     * 枪声只在开枪位置播放：旋风人跳跃 + 按类别音效。
     * 消音枪（Agent-db5 / Minec-10 / Mace-1）单独替换为旋风人 + arrow.shoot。
     */
    private void playFireSound(MatchSession session, Location location, WeaponSpec spec) {
        if (spec.suppressed()) {
            soundForMatch(session, location, Sound.ENTITY_BREEZE_JUMP, 0.9f, 1.0f);
            soundForMatch(session, location, Sound.ENTITY_ARROW_SHOOT, 0.5f, 1.0f);
            return;
        }
        Sound sound = switch (spec.category().toUpperCase()) {
            case "PISTOL", "SMG" -> Sound.ENTITY_BLAZE_HURT;
            case "SHOTGUN" -> Sound.ENTITY_ENDER_DRAGON_HURT;
            default -> Sound.ENTITY_GENERIC_EXPLODE;
        };
        soundForMatch(session, location, sound, 1.0f, 1.0f);
        // 发射音：旋风人跳跃（用户 2026-12-09 反馈：不应放在命中）。
        soundForMatch(session, location, Sound.ENTITY_BREEZE_JUMP, 0.9f, 1.0f);
    }

    /**
     * 命中：player.crit 同时在开枪者与目标处播放；爆头 arrow.hit_player 只在开枪者处播放。
     * 对怪物目标没有“目标客户端”，重击仍按位置广播给本局玩家。
     */
    private void hitSound(MatchSession session, Player shooter, LivingEntity victim, boolean headshot) {
        if (victim instanceof Player target) {
            shooter.playSound(shooter.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.0f);
            target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.0f);
        } else {
            shooter.playSound(shooter.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.0f);
            soundForMatch(session, victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.0f);
        }
        if (headshot) {
            shooter.playSound(shooter.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 1.0f, 1.0f);
        }
    }

    private void soundForMatch(MatchSession session, Location location, Sound sound,
                               float volume, float pitch) {
        for (Player viewer : sessionPlayers(session)) {
            if (viewer.getWorld() == location.getWorld()
                    && viewer.getLocation().distanceSquared(location) <= 48 * 48) {
                viewer.playSound(location, sound, volume, pitch);
            }
        }
    }

    /** 把 60° 锥体铺满紫色烟花粒子（只发给本局玩家）。 */
    /** 消音武器：敌人看不到弹道；队友/自己/观战可见。 */
    private boolean canSeeSuppressed(MatchSession session, Player shooter, Player viewer) {
        if (viewer.getUniqueId().equals(shooter.getUniqueId()) || session.isSpectator(viewer.getUniqueId())) {
            return true;
        }
        if (session.isFfa()) {
            return false;
        }
        var shooterTeam = session.teamOf(shooter.getUniqueId());
        return shooterTeam != null && shooterTeam == session.teamOf(viewer.getUniqueId());
    }

    private void tracerCone(MatchSession session, Player player, Location eye, WeaponSpec spec, double range) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        ShopService shop = plugin == null ? null : plugin.shopService();
        McGOPlayerData data = shop == null ? null : shop.data(player);
        ShopCatalog.ShopItem trail = shop == null ? null : shop.equippedTrail(data);
        boolean defaultTrail = trail == null || trail.tier() == ShopCatalog.Tier.DEFAULT;
        java.util.Random random = new java.util.Random();
        float baseYaw = player.getLocation().getYaw();
        float basePitch = player.getLocation().getPitch();
        double half = spec.coneAngle() / 2.0;
        java.util.List<Location> points = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) {
            float yaw = baseYaw + (float) ((random.nextDouble() * 2 - 1) * half);
            float pitch = basePitch + (float) ((random.nextDouble() * 2 - 1) * (half * 0.6));
            Vector directionAt = new Location(player.getWorld(), 0, 0, 0, yaw, pitch).getDirection();
            double distance = 0.6 + random.nextDouble() * Math.max(0.1, range - 0.6);
            points.add(eye.clone().add(directionAt.multiply(distance)));
        }
        for (Player viewer : sessionPlayers(session)) {
            if (spec.suppressed() && !canSeeSuppressed(session, player, viewer)) {
                continue;
            }
            if (!trailParticlesEnabled(shop, viewer)) {
                continue;
            }
            if (viewer.getWorld() != eye.getWorld()
                    || viewer.getLocation().distanceSquared(eye) > 128 * 128) {
                continue;
            }
            for (int i = 0; i < points.size(); i++) {
                Location point = points.get(i);
                if (defaultTrail) {
                    viewer.spawnParticle(Particle.DUST, point, 1, 0, 0, 0,
                            new Particle.DustOptions(org.bukkit.Color.fromRGB(180, 60, 255), 1.2f));
                } else {
                    shop.spawnTrail(viewer, trail, point, i);
                }
            }
        }
    }

    private void recoil(Player player, WeaponSpec spec) {
        if (!plugin.getConfig().getBoolean("combat.recoil-enabled", false)) {
            return;
        }
        // 1t 默认关闭视觉后坐力；Vindicator 是用户点名要保留/加强的例外。
        if (spec.fireInterval() <= 1 && !"vindicator".equals(spec.id())) {
            return;
        }
        McGOPlayerData data = plugin.shopService() == null ? null
                : plugin.shopService().data(player);
        if (data != null && data.shakeLevel <= 0) {
            return;
        }
        float setting = data != null && data.shakeLevel >= 2 ? 1.4f : 1.0f;
        float multiplier = setting * recoilMultiplier(spec);
        float kick = (spec.isSniper() ? 1.2f : spec.isShotgun() ? 1.2f
                : spec.category().equalsIgnoreCase("RIFLE") ? 0.6f
                : spec.category().equalsIgnoreCase("LMG") ? 0.4f : 0.3f) * multiplier;
        float yaw = (float) ((Math.random() * 0.6 - 0.3) * multiplier);
        // 04 §7.3：只能用相对角度，绝不能传绝对 yaw/pitch。
        player.setRotation(Angle.relative(yaw), Angle.relative(-kick));
    }

    /** 用户 2026-12-09 点名的后坐力倍率；其余武器 1.0。 */
    private float recoilMultiplier(WeaponSpec spec) {
        return switch (spec.id()) {
            case "vindicator" -> 2.5f;
            case "creeper47" -> 2.5f;
            case "sculk" -> 2.8f;
            case "nether", "quartz191" -> 2.5f;
            case "mace1" -> 0.65f;
            case "phantom" -> 3.5f;
            case "magma1014", "evoker8" -> 3.5f;
            case "bridgekeeper", "illusioner700", "fortune", "awither" -> 3.5f;
            default -> 1.0f;
        };
    }

    private Component message(String key, String... replacements) {
        Messages messages = plugin.messages();
        return messages == null ? Component.text(key) : messages.text(key, replacements);
    }

    private void playEmpty(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.6f);
    }

    private WeaponSpec spec(ItemStack stack) {
        String id = items.weaponId(stack);
        return id == null ? null : catalog.weapon(id);
    }

    private MatchSession sessionOf(Player player) {
        var game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
} 
