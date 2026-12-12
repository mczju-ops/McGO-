package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.combat.GrenadeMath;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 投掷物：雪球载体 + 自定义引信/反弹/效果。
 *
 * <p>与 06 对齐：
 * <ul>
 *   <li>烟 60t 引信、15s 粒子；闪 30t、10 格 LOS + 背对减半；雷 60t、5 格 LOS、5~30 伤害；</li>
 *   <li>毒气接触方块即爆、4 格云 8s、每秒 6 点 + 缓慢；</li>
 *   <li>只影响本局玩家；结束/中止按 UUID 删实体与任务。</li>
 * </ul>
 */
public final class GrenadeService implements Listener {

    public enum Type {
        HE("手雷", 200, 60),
        FLASH("闪光", 200, 30),
        SMOKE("烟雾", 200, 60),
        GAS("毒气", 200, 0),
        /** 生化手雷：仅补给可得，50 点真实伤害，只伤僵尸（一刀斩）。 */
        BIO("生化手雷", 0, 60);

        public final String display;
        public final int price;
        public final int fuseTicks;

        Type(String display, int price, int fuseTicks) {
            this.display = display;
            this.price = price;
            this.fuseTicks = fuseTicks;
        }
    }

    private static final class LiveGrenade {
        private final Type type;
        private final UUID owner;
        private final MatchSession session;
        private UUID entity;
        private boolean dead;

        private LiveGrenade(Type type, UUID owner, MatchSession session, UUID entity) {
            this.type = type;
            this.owner = owner;
            this.session = session;
            this.entity = entity;
        }
    }

    private final McGOPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, LiveGrenade> live = new HashMap<>();
    private final Map<BukkitTask, MatchSession> tasks = new HashMap<>();
    private final Map<UUID, Long> lastThrow = new HashMap<>();

    public GrenadeService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "grenade_type");
    }

    public ItemStack item(Type type, int amount) {
        ItemStack stack = new ItemStack(Material.SNOWBALL, amount);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text(type.display, NamedTextColor.GOLD));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.name());
        stack.setItemMeta(meta);
        return stack;
    }

    public Type type(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        String raw = stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return Type.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 投掷
    // ------------------------------------------------------------------

    @EventHandler
    public void onThrow(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack stack = player.getInventory().getItemInMainHand();
        Type type = type(stack);
        if (type == null) {
            return;
        }
        MatchSession session = sessionOf(player);
        if (session == null || !session.isCombatReady(player.getUniqueId())
                || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastThrow.get(player.getUniqueId());
        if (last != null && now - last < 500) {
            return;
        }
        lastThrow.put(player.getUniqueId(), now);
        event.setCancelled(true);
        if (stack.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            stack.setAmount(stack.getAmount() - 1);
            player.getInventory().setItemInMainHand(stack);
        }
        // 初速 0.5 → 0.65，飞得更远；引信/反弹/伤害不变。
        Vector velocity = player.getEyeLocation().getDirection().normalize().multiply(0.65);
        Snowball snowball = player.launchProjectile(Snowball.class, velocity);
        snowball.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.name());
        LiveGrenade state = new LiveGrenade(type, player.getUniqueId(), session, snowball.getUniqueId());
        live.put(snowball.getUniqueId(), state);
        if (type.fuseTicks > 0) {
            BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin,
                    () -> fuseOut(state), type.fuseTicks);
            tasks.put(task, session);
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Snowball snowball)) {
            return;
        }
        LiveGrenade state = live.remove(snowball.getUniqueId());
        if (state == null || state.dead) {
            // 不是我们的雪球：绝不删除别家实体。
            return;
        }
        if (state.type == Type.GAS || event.getHitBlockFace() == null) {
            detonate(state, snowball.getLocation());
            snowball.remove();
            return;
        }
        BlockFace face = event.getHitBlockFace();
        Vector velocity = snowball.getVelocity();
        Vector normal = face.getDirection().normalize();
        double normalSpeed = velocity.dot(normal);
        Vector tangential = velocity.clone().subtract(normal.clone().multiply(normalSpeed));
        // 06 §2：切向 ×0.8，法向 ×0.5 并反转；|v| < 0.12 直接引爆。
        Vector reflected = tangential.multiply(0.8)
                .subtract(normal.clone().multiply(normalSpeed * 0.5));
        if (reflected.length() < 0.12) {
            detonate(state, snowball.getLocation());
            snowball.remove();
            return;
        }
        Location next = snowball.getLocation().add(normal.clone().multiply(0.25));
        Snowball bounced = snowball.getWorld().spawn(next, Snowball.class, entity -> {
            entity.setVelocity(reflected);
            entity.setShooter(snowball.getShooter());
            entity.getPersistentDataContainer().set(key, PersistentDataType.STRING, state.type.name());
        });
        state.entity = bounced.getUniqueId();
        live.put(bounced.getUniqueId(), state);
        snowball.remove();
    }

    private void fuseOut(LiveGrenade state) {
        if (state.dead) {
            return;
        }
        if (state.entity == null) {
            return;
        }
        var entity = Bukkit.getEntity(state.entity);
        if (entity == null) {
            state.dead = true;
            return;
        }
        detonate(state, entity.getLocation());
        entity.remove();
    }

    // ------------------------------------------------------------------
    // 效果
    // ------------------------------------------------------------------

    private void detonate(LiveGrenade state, Location location) {
        if (state.dead) {
            return;
        }
        state.dead = true;
        if (state.entity != null) {
            live.remove(state.entity);
        }
        switch (state.type) {
            case HE -> explode(state, location);
            case FLASH -> flash(state, location);
            case SMOKE -> smoke(state, location);
            case GAS -> gas(state, location);
            case BIO -> bioExplode(state, location);
        }
    }

    /**
     * 生化手雷：只对僵尸生效，50 点**真实伤害**（走 {@code DamageKind.TRUE}，绕过保护 V + 抗性 IV）。
     *
     * <p>为什么是真实伤害：僵尸真实血只有 20，被保护/抗性减到 4% 后，物理 1200 也只能打掉 48——
     * 用户直接给定「50 真实伤害足够杀死僵尸」，实现上就是这个值。
     */
    private void bioExplode(LiveGrenade state, Location location) {
        Location origin = location.clone();
        Location losPoint = origin.clone().add(0, 1.0, 0);
        playToSession(state.session, losPoint, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f, 32);
        for (Player victim : sessionPlayers(state.session)) {
            if (!state.session.isCombatReady(victim.getUniqueId())
                    || state.session.isSpawnProtected(victim.getUniqueId())
                    || victim.getGameMode() == org.bukkit.GameMode.SPECTATOR
                    || victim.getWorld() != origin.getWorld()
                    || !state.session.damageAllowedBetween(state.owner, victim.getUniqueId())) {
                continue;
            }
            // 只伤僵尸：人类 0 伤害（甚至不吃击退）。
            if (!state.session.isZombie(victim.getUniqueId())) {
                continue;
            }
            double distance = victim.getLocation().distance(origin);
            if (distance > 4.0 || !hasLineOfSight(losPoint, victim)) {
                continue;
            }
            victim.setNoDamageTicks(0);
            state.session.markWeapon(victim.getUniqueId(), "生化手雷");
            state.session.markDamaged(victim.getUniqueId());
            if (plugin.weaponService() != null) {
                plugin.weaponService().applyDamage(victim, 50.0, state.owner, io.mczju.mcgo.combat.DamageKind.TRUE);
            } else {
                victim.damage(50.0);
            }
            Vector push = victim.getLocation().toVector().subtract(losPoint.toVector());
            if (push.lengthSquared() > 0.01) {
                victim.setVelocity(victim.getVelocity().add(push.normalize().multiply(0.3)));
            }
        }
    }

    private void explode(LiveGrenade state, Location location) {
        // 距离必须从爆点地面算；之前用 +1 后的中心算，贴脸会被多算 1 格，伤害档位整体偏移。
        Location origin = location.clone();
        Location losPoint = origin.clone().add(0, 1.0, 0);
        playToSession(state.session, losPoint, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f, 32);
        for (Player victim : sessionPlayers(state.session)) {
            if (!state.session.isCombatReady(victim.getUniqueId())
                    || state.session.isSpawnProtected(victim.getUniqueId())
                    || victim.getGameMode() == org.bukkit.GameMode.SPECTATOR
                    || victim.getWorld() != origin.getWorld()
                    || !state.session.damageAllowedBetween(state.owner, victim.getUniqueId())) {
                continue;
            }
            double distance = victim.getLocation().distance(origin);
            if (distance > GrenadeMath.HE_RADIUS || !hasLineOfSight(losPoint, victim)) {
                continue;
            }
            double damage = GrenadeMath.heDamage(distance);
            victim.setNoDamageTicks(0);
            state.session.markWeapon(victim.getUniqueId(), "手雷");
            state.session.markDamaged(victim.getUniqueId());
            if (plugin.weaponService() != null) {
                plugin.weaponService().applyDamage(victim, damage, state.owner);
            } else {
                victim.damage(damage);
            }
            Vector push = victim.getLocation().toVector().subtract(losPoint.toVector());
            if (push.lengthSquared() > 0.01) {
                victim.setVelocity(victim.getVelocity().add(push.normalize().multiply(0.3)));
            }
        }
    }

    private void flash(LiveGrenade state, Location location) {
        Location origin = location.clone();
        Location losPoint = origin.clone().add(0, 1.0, 0);
        playToSession(state.session, losPoint, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 1.4f, 32);
        for (Player victim : sessionPlayers(state.session)) {
            if (!state.session.isCombatReady(victim.getUniqueId())
                    || victim.getGameMode() == org.bukkit.GameMode.SPECTATOR
                    || victim.getWorld() != origin.getWorld()
                    || !state.session.damageAllowedBetween(state.owner, victim.getUniqueId())) {
                continue;
            }
            double distance = victim.getLocation().distance(origin);
            // 贴脸时爆点常常在脚下，LOS 射线会被地面/碰撞箱挡住；近距离直接视为可见。
            boolean pointBlank = distance <= 1.5;
            if (distance > GrenadeMath.FLASH_RADIUS
                    || (!pointBlank && !hasLineOfSight(losPoint, victim))) {
                continue;
            }
            double angle = 0.0;
            if (distance > 0.1) {
                Vector toBlast = losPoint.toVector().subtract(victim.getEyeLocation().toVector());
                angle = Math.toDegrees(victim.getEyeLocation().getDirection().angle(toBlast));
            }
            int duration = GrenadeMath.flashDuration(distance, angle);
            if (duration <= 0) {
                continue;
            }
            // 用户裁定：用失明（BLINDNESS）而不是黑暗（DARKNESS）。
            PotionEffect current = victim.getPotionEffect(PotionEffectType.BLINDNESS);
            if (current == null || current.getDuration() < duration) {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, duration, 0, false, false));
            }
            // 局内永久夜视会把失明“顶亮”；闪光期间临时摘掉夜视，结束后恢复。
            PotionEffect nightVision = victim.getPotionEffect(PotionEffectType.NIGHT_VISION);
            if (nightVision != null) {
                victim.removePotionEffect(PotionEffectType.NIGHT_VISION);
                Bukkit.getScheduler().runTaskLater(plugin,
                        () -> restoreNightVision(victim, state.session), duration + 5L);
            }
            victim.playSound(victim.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 0.35f, 1.6f);
        }
    }

    /** 闪光结束后恢复局内永久夜视；若又被闪到，等这次失明结束再恢复。 */
    private void restoreNightVision(Player victim, MatchSession session) {
        if (!plugin.isEnabled() || !victim.isOnline()) {
            return;
        }
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(victim).getGame();
        if (!(game instanceof McGOGame mcgo) || mcgo.session() != session) {
            return;
        }
        if (victim.getPotionEffect(PotionEffectType.BLINDNESS) != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> restoreNightVision(victim, session), 20L);
            return;
        }
        victim.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,
                PotionEffect.INFINITE_DURATION, 0, false, false, true));
    }

    private void smoke(LiveGrenade state, Location location) {
        Location cloud = location.clone().add(0, 1.0, 0);
        playToSession(state.session, cloud, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 1.0f, 32);
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticks = 300;

            @Override
            public void run() {
                if (ticks <= 0 || !plugin.isEnabled()) {
                    return;
                }
                ticks -= 4;
                for (Player viewer : sessionPlayers(state.session)) {
                    if (viewer.getWorld() != cloud.getWorld()
                            || viewer.getLocation().distanceSquared(cloud) > 32 * 32) {
                        continue;
                    }
                    // 用户实测：EXPLOSION_EMITTER 单体铺满效果最好，作为主粒子；
                    // 只保留少量 CAMPFIRE/LARGE 维持烟团的柔和边缘。
                    viewer.spawnParticle(Particle.EXPLOSION_EMITTER, cloud,
                            2, 4.2, 1.8, 4.2, 0);
                    viewer.spawnParticle(Particle.EXPLOSION_EMITTER,
                            cloud.clone().add(0, 1.2, 0),
                            1, 3.6, 1.4, 3.6, 0);
                    viewer.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, cloud,
                            12, 4.2, 1.8, 4.2, 0.02);
                    viewer.spawnParticle(Particle.LARGE_SMOKE, cloud,
                            6, 4.0, 1.6, 4.0, 0.02);
                }
            }
        }, 0L, 4L);
        tasks.put(task, state.session);
        BukkitTask stop = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            task.cancel();
            tasks.remove(task);
        }, 300L);
        tasks.put(stop, state.session);
    }

    private void gas(LiveGrenade state, Location location) {
        Location origin = location.clone();
        Location cloud = origin.clone().add(0, 1.0, 0);
        playToSession(state.session, cloud, Sound.BLOCK_CANDLE_EXTINGUISH, 1.0f, 0.8f, 32);
        BukkitTask damageTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticks = 160;

            @Override
            public void run() {
                if (ticks <= 0 || !plugin.isEnabled()) {
                    return;
                }
                ticks -= 20;
                for (Player viewer : sessionPlayers(state.session)) {
                    if (!state.session.isCombatReady(viewer.getUniqueId())
                            || viewer.getGameMode() == org.bukkit.GameMode.SPECTATOR
                            || viewer.getWorld() != origin.getWorld()
                            || !state.session.damageAllowedBetween(state.owner, viewer.getUniqueId())
                            || viewer.getLocation().distanceSquared(origin) > 4.0 * 4.0) {
                        continue;
                    }
                    viewer.setNoDamageTicks(0);
                    state.session.markWeapon(viewer.getUniqueId(), "毒气");
                    state.session.markDamaged(viewer.getUniqueId());
                    if (plugin.weaponService() != null) {
                        plugin.weaponService().applyDamage(viewer, 6.0, state.owner);
                    } else {
                        viewer.damage(6.0);
                    }
                    viewer.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, false, false));
                }
            }
        }, 0L, 20L);
        tasks.put(damageTask, state.session);
        // 毒气云：单独每 5t 补密集绿色粒子，持续 8s。
        BukkitTask cloudTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticks = 160;

            @Override
            public void run() {
                if (ticks <= 0 || !plugin.isEnabled()) {
                    return;
                }
                ticks -= 5;
                for (Player viewer : sessionPlayers(state.session)) {
                    if (viewer.getWorld() != cloud.getWorld()
                            || viewer.getLocation().distanceSquared(cloud) > 32 * 32) {
                        continue;
                    }
                    viewer.spawnParticle(Particle.DUST, cloud, 20, 3.5, 1.2, 3.5, 0,
                            new Particle.DustOptions(org.bukkit.Color.fromRGB(70, 210, 90), 1.2f));
                    viewer.spawnParticle(Particle.SNEEZE, cloud, 6, 3.0, 1.0, 3.0, 0.01);
                    viewer.spawnParticle(Particle.SPORE_BLOSSOM_AIR, cloud, 4, 3.0, 1.0, 3.0, 0.01);
                }
            }
        }, 0L, 5L);
        tasks.put(cloudTask, state.session);
        BukkitTask stop = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            damageTask.cancel();
            cloudTask.cancel();
            tasks.remove(damageTask);
            tasks.remove(cloudTask);
        }, 160L);
        tasks.put(stop, state.session);
    }

    // ------------------------------------------------------------------
    // 工具/清理
    // ------------------------------------------------------------------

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

    private boolean hasLineOfSight(Location from, Player target) {
        Vector delta = target.getEyeLocation().toVector().subtract(from.toVector());
        double distance = delta.length();
        if (distance < 0.2) {
            return true;
        }
        RayTraceResult hit = from.getWorld().rayTraceBlocks(from, delta.normalize(),
                Math.max(0.1, distance - 0.3), FluidCollisionMode.NEVER, true);
        return hit == null;
    }

    private void playToSession(MatchSession session, Location location, Sound sound,
                               float volume, float pitch, double radius) {
        for (Player player : sessionPlayers(session)) {
            if (player.getWorld() == location.getWorld()
                    && player.getLocation().distanceSquared(location) <= radius * radius) {
                player.playSound(location, sound, volume, pitch);
            }
        }
    }

    /** 删除玩家身上的投掷物物品（退出/结束）。 */
    public void removeItems(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (type(stack) != null) {
                inventory.setItem(slot, null);
            }
        }
        if (type(inventory.getItemInOffHand()) != null) {
            inventory.setItemInOffHand(null);
        }
    }

    /** 清理本局投掷物实体/任务；{@code session == null} 表示全清。 */
    public void cleanup(MatchSession session) {
        java.util.Iterator<Map.Entry<BukkitTask, MatchSession>> taskIterator = tasks.entrySet().iterator();
        while (taskIterator.hasNext()) {
            Map.Entry<BukkitTask, MatchSession> entry = taskIterator.next();
            if (session != null && entry.getValue() != session) {
                continue;
            }
            entry.getKey().cancel();
            taskIterator.remove();
        }
        java.util.Iterator<Map.Entry<UUID, LiveGrenade>> iterator = live.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, LiveGrenade> entry = iterator.next();
            LiveGrenade state = entry.getValue();
            if (session != null && state.session != session) {
                continue;
            }
            state.dead = true;
            var entity = Bukkit.getEntity(entry.getKey());
            if (entity != null) {
                entity.remove();
            }
            iterator.remove();
        }
        lastThrow.clear();
    }

    public int activeCount() {
        return live.size();
    }

    private MatchSession sessionOf(Player player) {
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
