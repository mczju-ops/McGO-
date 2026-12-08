package io.mczju.mcgo.weapon;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.combat.CombatMath;
import io.mczju.mcgo.combat.DamageService;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.TeamColor;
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
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

    private final Map<UUID, Long> lastShotAt = new HashMap<>();
    private final Map<UUID, BukkitTask> reloadTasks = new HashMap<>();
    private final Set<UUID> scoped = new HashSet<>();
    private final Set<UUID> bursting = new HashSet<>();
    private final Map<UUID, BukkitTask> autoTasks = new HashMap<>();
    private final Map<UUID, Integer> autoAmmo = new HashMap<>();
    private final Map<UUID, Integer> autoSlot = new HashMap<>();
    private final Map<UUID, Integer> autoLastTick = new HashMap<>();
    private final Map<UUID, Long> autoLastUse = new HashMap<>();
    private final Set<UUID> autoConfirmed = new HashSet<>();

    public WeaponService(McGOPlugin plugin, WeaponCatalog catalog, ItemFactory items) {
        this.plugin = plugin;
        this.catalog = catalog;
        this.items = items;
    }

    public ItemFactory items() {
        return items;
    }

    public java.util.UUID lastDamager(Player victim) {
        return damageService.lastDamager(victim);
    }

    public void clearDamager(Player victim) {
        damageService.clear(victim);
    }

    public WeaponCatalog catalog() {
        return catalog;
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
            player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_USE, 0.7f, 1.0f);
            player.sendActionBar(Component.text("开镜  ·  松手开火", NamedTextColor.AQUA));
            return;
        }

        if (spec.isAuto()) {
            // AUTO 需要真正进入 using 状态，isHandRaised 才能保持；不能 deny block/item。
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.ALLOW);
            event.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
            startAuto(player, stack, spec);
        } else {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            tryFire(player, stack, spec);
        }
    }

    @EventHandler
    public void onStopUsing(PlayerStopUsingItemEvent event) {
        Player player = event.getPlayer();
        stopAuto(player.getUniqueId());
        if (!scoped.remove(player.getUniqueId())) {
            return;
        }
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (!items.isWeapon(stack)) {
            return;
        }
        WeaponSpec spec = spec(stack);
        if (spec != null && spec.isSpyglassScope()) {
            player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_STOP_USING, 0.7f, 1.0f);
            if (event.getTicksHeldFor() < 10) {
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
        }
    }

    @EventHandler
    public void onShootBow(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && items.isWeapon(event.getBow())) {
            // AUTO 的 using 状态只用于判断按住，不能真的把弩箭射出去。
            stopAuto(player.getUniqueId());
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopAuto(event.getPlayer().getUniqueId());
        removeMcgoItems(event.getPlayer());
        cleanup(event.getPlayer());
    }

    // ------------------------------------------------------------------
    // 开火/换弹
    // ------------------------------------------------------------------

    private void startAuto(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        if (autoTasks.containsKey(uuid) || reloadTasks.containsKey(uuid)) {
            long now = System.currentTimeMillis();
            Long previous = autoLastUse.put(uuid, now);
            if (previous != null && now - previous <= 500L) {
                autoConfirmed.add(uuid);
            }
            return;
        }
        int ammo = items.ammo(stack);
        if (ammo <= 0) {
            playEmpty(player);
            return;
        }
        // 连发期间弹药放运行时 map，不改主手物品；否则 setItemInMainHand 会清掉 using 状态，
        // 客户端下一次 use 包才重新开始，射速会被锁在 ~4 发/秒。
        autoAmmo.put(uuid, ammo);
        autoSlot.put(uuid, player.getInventory().getHeldItemSlot());
        autoLastTick.put(uuid, Bukkit.getCurrentTick());
        autoLastUse.put(uuid, System.currentTimeMillis());
        autoConfirmed.remove(uuid);
        fireAutoOnce(player, spec);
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
            long nowMs = System.currentTimeMillis();
            Long lastUse = autoLastUse.get(uuid);
            if (lastUse == null || nowMs - lastUse > 500L) {
                stopAuto(uuid);
                return;
            }
            if (player.isHandRaised()) {
                autoConfirmed.add(uuid);
            }
            if (!autoConfirmed.contains(uuid)) {
                return;
            }
            if (player.hasActiveItem()) {
                player.setActiveItemRemainingTime(72000);
            }
            int remaining = autoAmmo.getOrDefault(uuid, 0);
            if (remaining <= 0) {
                playEmpty(player);
                stopAuto(uuid);
                return;
            }
            int nowTick = Bukkit.getCurrentTick();
            int lastTick = autoLastTick.getOrDefault(uuid, nowTick);
            if (nowTick - lastTick >= Math.max(1, spec.fireInterval())) {
                fireAutoOnce(player, spec);
            }
        }, Math.max(1L, spec.fireInterval()), 1L);
        autoTasks.put(uuid, task);
    }

    /** 连发专用：只扣运行时弹药，不碰主手物品，保住 using 状态。 */
    private void fireAutoOnce(Player player, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        int remaining = autoAmmo.getOrDefault(uuid, 0);
        if (remaining <= 0) {
            playEmpty(player);
            stopAuto(uuid);
            return;
        }
        autoAmmo.put(uuid, remaining - 1);
        autoLastTick.put(uuid, Bukkit.getCurrentTick());
        player.sendActionBar(Component.text("弹药  " + (remaining - 1) + " / " + spec.magazine(),
                remaining - 1 <= 2 ? NamedTextColor.RED : NamedTextColor.WHITE));
        shoot(player, spec);
        recoil(player, spec);
    }
    private void stopAuto(UUID uuid) {
        BukkitTask task = autoTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
        Integer ammo = autoAmmo.remove(uuid);
        Integer slot = autoSlot.remove(uuid);
        autoLastTick.remove(uuid);
        autoLastUse.remove(uuid);
        autoConfirmed.remove(uuid);
        if (ammo == null || slot == null) {
            return;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) {
            return;
        }
        ItemStack item = player.getInventory().getItem(slot);
        if (items.isWeapon(item)) {
            items.setAmmo(item, ammo);
            WeaponSpec spec = spec(item);
            if (spec != null) {
                items.updateLore(item, spec, ammo, scoped.contains(uuid));
            }
            player.getInventory().setItem(slot, item);
        }
    }

    private void tryFire(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        if (reloadTasks.containsKey(uuid)) {
            return;
        }
        if (bursting.contains(uuid)) {
            return;
        }
        long now = System.currentTimeMillis();
        long interval = Math.max(1, spec.fireInterval()) * 50L;
        Long last = lastShotAt.get(uuid);
        if (last != null && now - last < interval) {
            return;
        }
        if (items.ammo(stack) <= 0) {
            playEmpty(player);
            return;
        }
        lastShotAt.put(uuid, now);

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
        int ammo = items.ammo(stack);
        if (ammo <= 0) {
            playEmpty(player);
            return;
        }
        items.setAmmo(stack, ammo - 1);
        items.updateLore(stack, spec, ammo - 1, scoped.contains(player.getUniqueId()));
        player.getInventory().setItemInMainHand(stack);
        player.sendActionBar(Component.text("弹药  " + (ammo - 1) + " / " + spec.magazine(),
                ammo - 1 <= 2 ? NamedTextColor.RED : NamedTextColor.WHITE));
        shoot(player, spec);
        recoil(player, spec);
    }

    private void reload(Player player, ItemStack stack, WeaponSpec spec) {
        UUID uuid = player.getUniqueId();
        stopAuto(uuid);
        if (reloadTasks.containsKey(uuid)) {
            return;
        }
        int ammo = items.ammo(stack);
        if (ammo >= spec.magazine()) {
            player.sendActionBar(Component.text("弹药已满", NamedTextColor.GRAY));
            return;
        }
        boolean shellByShell = "SHELL".equalsIgnoreCase(spec.reloadMode());
        int targetAmmo = shellByShell ? Math.min(spec.magazine(), ammo + 1) : spec.magazine();
        if (!plugin.isEnabled()) {
            return;
        }
        player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_MIDDLE, 0.6f, 1.0f);
        player.sendActionBar(Component.text(shellByShell ? "装填一发…" : "换弹中…", NamedTextColor.YELLOW));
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
            items.updateLore(current, spec, targetAmmo, scoped.contains(uuid));
            player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 0.6f, 1.0f);
            player.sendActionBar(Component.text("弹药  " + targetAmmo + " / " + spec.magazine(),
                    NamedTextColor.WHITE));
        }, spec.reloadTicks());
        reloadTasks.put(uuid, task);
    }

    private void stopReload(Player player) {
        BukkitTask task = reloadTasks.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
        }
    }

    /** 只删自己 PDC 标记的枪/刀，不碰 MGC 大厅物品。 */
    public void removeMcgoItems(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (items.isWeapon(stack) || items.isKnife(stack)) {
                inventory.setItem(slot, null);
            }
        }
        ItemStack offhand = inventory.getItemInOffHand();
        if (items.isWeapon(offhand) || items.isKnife(offhand)) {
            inventory.setItemInOffHand(null);
        }
    }

    private void cleanup(Player player) {
        stopAuto(player.getUniqueId());
        stopReload(player);
        bursting.remove(player.getUniqueId());
        scoped.remove(player.getUniqueId());
        lastShotAt.remove(player.getUniqueId());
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
        items.updateLore(stack, spec, items.ammo(stack), nowScoped);
        player.getInventory().setItemInMainHand(stack);
        player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_USE, 0.5f, nowScoped ? 1.4f : 0.8f);
        player.sendActionBar(Component.text(nowScoped ? "已开镜" : "已收镜", NamedTextColor.AQUA));
    }

    // ------------------------------------------------------------------
    // 命中
    // ------------------------------------------------------------------

    private void shoot(Player player, WeaponSpec spec) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();
        double range = Math.min(catalog.maxRange(), spec.isShotgun() ? spec.coneRange() : catalog.maxRange());

        if (spec.isShotgun()) {
            shootCone(player, eye, direction, spec, range);
            return;
        }

        playFireSound(eye, spec);
        RayTraceResult blockHit = player.getWorld().rayTraceBlocks(
                eye, direction, range, FluidCollisionMode.NEVER, true);
        RayTraceResult entityHit = player.getWorld().rayTraceEntities(
                eye, direction, range, 0.35,
                entity -> entity instanceof LivingEntity && !entity.equals(player) && !entity.isDead());

        double blockDistance = blockHit == null ? Double.MAX_VALUE
                : eye.toVector().distance(blockHit.getHitPosition());
        double entityDistance = entityHit == null ? Double.MAX_VALUE
                : eye.toVector().distance(entityHit.getHitPosition());

        if (entityHit != null && entityDistance <= blockDistance) {
            Entity entity = entityHit.getHitEntity();
            if (entity instanceof LivingEntity living && canDamage(player, living)) {
                double distance = entityDistance;
                boolean headshot = isHeadshot(living, entityHit.getHitPosition());
                double damage = CombatMath.damage(spec.damage(),
                        falloff(spec, distance), spec.headshotMultiplier(), headshot);
                damageService.apply(living, damage, player.getUniqueId());
                hitParticles(living, headshot, false);
                hitSound(living, headshot);
                tracer(eye, direction, distance);
                return;
            }
        }

        double visualDistance = blockHit == null ? range : blockDistance;
        tracer(eye, direction, visualDistance);
        if (blockHit != null && blockHit.getHitBlock() != null) {
            player.getWorld().spawnParticle(Particle.BLOCK, blockHit.getHitPosition().toLocation(player.getWorld()),
                    6, 0.15, 0.15, 0.15, blockHit.getHitBlock().getBlockData());
        }
    }

    private void shootCone(Player player, Location eye, Vector direction, WeaponSpec spec, double range) {
        playFireSound(eye, spec);
        tracerCone(player, eye, direction, spec, range);
        int hitCount = 0;
        for (Entity entity : player.getWorld().getNearbyEntities(eye, range, range, range,
                e -> e instanceof LivingEntity && !e.equals(player) && !e.isDead())) {
            if (!(entity instanceof LivingEntity living) || !canDamage(player, living)) {
                continue;
            }
            Vector target = living.getEyeLocation().toVector();
            if (!CombatMath.inCone(eye.toVector(), direction, target, spec.coneAngle(), range)) {
                continue;
            }
            double distance = eye.toVector().distance(target);
            Vector toTarget = target.clone().subtract(eye.toVector()).normalize();
            RayTraceResult wall = player.getWorld().rayTraceBlocks(
                    eye, toTarget, distance - 0.3, FluidCollisionMode.NEVER, true);
            if (wall != null) {
                continue;
            }
            double damage = CombatMath.damage(spec.damage(), falloff(spec, distance), 1.0, false);
            damageService.apply(living, damage, player.getUniqueId());
            hitParticles(living, false, true);
            if (hitCount == 0) {
                hitSound(living, false);
            }
            tracer(eye, toTarget, distance);
            hitCount++;
        }
    }

    private boolean canDamage(Player attacker, LivingEntity victim) {
        if (!(victim instanceof Player target)) {
            return true;
        }
        AbstractGameHolder holder = new AbstractGameHolder(attacker);
        MatchSession session = holder.session();
        if (session == null || session.isFfa()) {
            return true;
        }
        TeamColor a = session.teamOf(attacker.getUniqueId());
        TeamColor b = session.teamOf(target.getUniqueId());
        return a == null || b == null || a != b;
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

    private void tracer(Location eye, Vector direction, double distance) {
        Location start = eye.clone()
                .add(direction.clone().multiply(0.25))
                .add(0, -0.18, 0);
        for (double step = 1.0; step < distance; step += 2.0) {
            Location point = start.clone().add(direction.clone().multiply(step));
            point.getWorld().spawnParticle(Particle.CRIT, point, 1, 0, 0, 0, 0);
        }
    }

    private void hitParticles(LivingEntity entity, boolean headshot, boolean shotgun) {
        Location location = entity.getLocation().add(0, entity.getHeight() * 0.5, 0);
        if (shotgun) {
            entity.getWorld().spawnParticle(Particle.DUST, location, 12, 0.3, 0.3, 0.3,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(180, 60, 255), 1.2f));
        } else {
            entity.getWorld().spawnParticle(Particle.BLOCK, location, 8, 0.2, 0.2, 0.2,
                    Material.IRON_BLOCK.createBlockData());
        }
        if (headshot) {
            entity.getWorld().spawnParticle(Particle.RAID_OMEN,
                    entity.getEyeLocation(), 12, 0.2, 0.2, 0.2, 0);
        }
    }

    /** 按设计文档 05 §6.1：手枪/冲锋枪烈焰人，霰弹末影龙，步枪/机枪/狙爆炸。 */
    private void playFireSound(Location location, WeaponSpec spec) {
        Sound sound = switch (spec.category().toUpperCase()) {
            case "PISTOL", "SMG" -> Sound.ENTITY_BLAZE_HURT;
            case "SHOTGUN" -> Sound.ENTITY_ENDER_DRAGON_HURT;
            default -> Sound.ENTITY_GENERIC_EXPLODE;
        };
        float volume = spec.suppressed() ? 0.5f : 1.0f;
        location.getWorld().playSound(location, sound, volume, 1.0f);
    }

    /** 命中：非爆头 breeze.jump；爆头再叠加 arrow.hit_player。 */
    private void hitSound(LivingEntity victim, boolean headshot) {
        Location location = victim.getLocation();
        // 命中基础音：玩家重击 + breeze.jump 叠加；爆头再叠 arrow.hit_player。
        location.getWorld().playSound(location, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.0f);
        location.getWorld().playSound(location, Sound.ENTITY_BREEZE_JUMP, 0.9f, 1.0f);
        if (headshot) {
            location.getWorld().playSound(location, Sound.ENTITY_ARROW_HIT_PLAYER, 1.0f, 1.0f);
        }
    }

    /** 把 60° 锥体铺满龙息粒子（不是只画一条中心线）。 */
    private void tracerCone(Player player, Location eye, Vector direction, WeaponSpec spec, double range) {
        java.util.Random random = new java.util.Random();
        float baseYaw = player.getLocation().getYaw();
        float basePitch = player.getLocation().getPitch();
        double half = spec.coneAngle() / 2.0;
        for (int i = 0; i < 90; i++) {
            float yaw = baseYaw + (float) ((random.nextDouble() * 2 - 1) * half);
            float pitch = basePitch + (float) ((random.nextDouble() * 2 - 1) * (half * 0.6));
            Vector directionAt = new Location(player.getWorld(), 0, 0, 0, yaw, pitch).getDirection();
            double distance = 0.6 + random.nextDouble() * Math.max(0.1, range - 0.6);
            Location point = eye.clone().add(directionAt.multiply(distance));
            player.getWorld().spawnParticle(Particle.DUST, point, 1, 0, 0, 0,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(180, 60, 255), 1.2f));
        }
    }

    private void recoil(Player player, WeaponSpec spec) {
        float kick = spec.isSniper() ? 1.6f : spec.isShotgun() ? 1.2f : 0.6f;
        Location location = player.getLocation();
        player.setRotation(location.getYaw() + (float) (Math.random() * 0.4 - 0.2),
                Math.max(-90f, location.getPitch() - kick));
    }

    private void playEmpty(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.6f);
    }

    private WeaponSpec spec(ItemStack stack) {
        String id = items.weaponId(stack);
        return id == null ? null : catalog.weapon(id);
    }

    /** 小工具：从玩家取当前 McGO 对局会话。 */
    private record AbstractGameHolder(Player player) {
        MatchSession session() {
            var game = new PlayerExt(player).getGame();
            return game instanceof McGOGame mcgo ? mcgo.session() : null;
        }
    }
} 
