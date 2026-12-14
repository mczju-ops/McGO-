package io.mczju.mcgo.game.bio;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.GrenadeService;
import io.mczju.mcgo.game.InvisibilityParticles;
import io.mczju.mcgo.game.MatchPhase;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 生化角色技能的运行时（docs/design/14 §3/§4/§6.5）。
 *
 * <p>设计取舍：
 * <ul>
 *   <li>一个玩家一条 20t 刷新任务，统一补基线/进化常驻效果，避免每个技能各开一条任务；</li>
 *   <li>临时效果（狂暴/伪装/再生/硬化）各用一条 runTaskLater，死亡/离开统一取消；</li>
 *   <li>所有效果用有限时长 + 刷新，不写 INFINITE，崩溃最多残留 60 秒；</li>
 *   <li>生命提升 V 只加最大生命，不补当前血（用户 2026-12-13 裁定）。</li>
 * </ul>
 */
public final class ZombieSkillService {

    private static final int REFRESH_TICKS = 60 * 20;
    private static final int REFRESH_PERIOD = 20;
    private static final int THROWABLE_CAP = 2;

    private final McGOPlugin plugin;
    private final Map<UUID, BukkitTask> refreshTasks = new HashMap<>();
    private final Map<UUID, BukkitTask> tempTasks = new HashMap<>();
    private final Set<UUID> evolved = new HashSet<>();
    private final Set<UUID> hardenActive = new HashSet<>();
    /** 伪装期间临时脱下的僵尸甲；显形/死亡/退出时原样穿回。 */
    private final Map<UUID, ItemStack[]> hiddenArmor = new HashMap<>();
    /** 上次粒子判定位置：只有位移才生成暗影粒子。 */
    private final Map<UUID, Location> lastPositions = new HashMap<>();
    /** 下次允许生成粒子的 tick（降低频率）。 */
    private final Map<UUID, Long> nextParticleTick = new HashMap<>();

    public ZombieSkillService(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    // 选择/装备
    // ------------------------------------------------------------------

    public ZombieSkill selected(Player player) {
        if (player == null) {
            return ZombieSkill.BERSERK;
        }
        McGOPlayerData data = data(player);
        if (data == null) {
            return ZombieSkill.BERSERK;
        }
        ZombieSkill skill = ZombieSkill.byIdOrDefault(data.selectedZombieSkill);
        boolean unlocked = skill.defaultUnlocked()
                || (data.unlockedZombieSkills != null && data.unlockedZombieSkills.contains(skill.id()));
        return unlocked ? skill : ZombieSkill.BERSERK;
    }

    /** 转化/复活：按档案选中技能发装备，并启动刷新任务。 */
    public void applyZombie(Player player, ZombieSkill skill) {
        if (player == null) {
            return;
        }
        if (plugin.weaponService() == null) {
            return;
        }
        restoreHiddenArmor(player);
        cancelTasks(player.getUniqueId());
        evolved.remove(player.getUniqueId());
        hardenActive.remove(player.getUniqueId());
        BioKit.applyZombie(plugin, player, plugin.weaponService().items(), skill);
        resetCooldowns(player);
        markDirty(player);
        startRefresh(player);
    }

    /** 重生为基础僵尸（死亡后），不恢复进化。 */
    public void respawnZombie(Player player) {
        applyZombie(player, selected(player));
    }

    public boolean isEvolved(UUID uuid) {
        return evolved.contains(uuid);
    }

    public boolean isHardenActive(UUID uuid) {
        return hardenActive.contains(uuid);
    }

    // ------------------------------------------------------------------
    // 使用
    // ------------------------------------------------------------------

    public void use(Player player, MatchSession session, ZombieSkill skill) {
        if (player == null || session == null || skill == null) {
            return;
        }
        if (!session.isBio() || session.phase() != MatchPhase.LIVE
                || !session.isZombie(player.getUniqueId())
                || session.isBioEliminated(player.getUniqueId())) {
            return;
        }
        if (player.getCooldown(skill.icon()) > 0) {
            player.sendActionBar(Component.text("技能冷却中", NamedTextColor.RED));
            return;
        }
        boolean ok = switch (skill) {
            case BERSERK -> {
                useBerserk(player);
                yield true;
            }
            case GRENADE, FLASH, SMOKE, POISON -> grantThrowable(player, skill);
            case DISGUISE -> {
                useDisguise(player);
                yield true;
            }
            case LEAP -> {
                useLeap(player);
                yield true;
            }
            case REGEN -> {
                useRegen(player);
                yield true;
            }
            case HARDEN -> {
                useHarden(player);
                yield true;
            }
        };
        if (ok) {
            player.setCooldown(skill.icon(), skill.cooldownSeconds() * 20);
        }
    }

    private void useBerserk(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 10, 4,
                false, false, false));
        player.sendActionBar(Component.text("狂暴 10 秒 · 速度 V", NamedTextColor.RED));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.0f);
        scheduleTemp(player, 20 * 10, () -> {
            if (!player.isOnline()) {
                return;
            }
            player.removePotionEffect(PotionEffectType.SPEED);
            applyBaselineSpeed(player);
        });
    }

    private void useDisguise(Player player) {
        // 与幽灵模式一致：用会话级 setInvisible，不写无限隐身药水。
        // 僵尸甲会显示轮廓，所以隐身期间先临时脱下，显形/死亡/退出时穿回。
        // 伪装只给隐身，不再附带跳跃提升（否则会完爆其他角色）。
        hideArmor(player);
        player.setInvisible(true);
        player.sendActionBar(Component.text("伪装 10 秒 · 完全隐身", NamedTextColor.LIGHT_PURPLE));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.2f);
        scheduleTemp(player, 20 * 10, () -> {
            if (!player.isOnline()) {
                return;
            }
            // 进化后的永久隐身由 tick 持续维持；未进化则 10 秒后显形并穿回护甲。
            if (!isPermanentInvisible(player)) {
                player.setInvisible(false);
                restoreHiddenArmor(player);
            }
        });
    }

    private void useLeap(Player player) {
        // 疯狂宝贝不隐身：主动只给 10 秒跳跃提升 V；进化后常驻跳跃提升 II。
        player.setInvisible(false);
        player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 20 * 10, 4,
                false, false, false));
        player.sendActionBar(Component.text("狂跃 10 秒 · 跳跃提升 V", NamedTextColor.WHITE));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 0.8f);
        scheduleTemp(player, 20 * 10, () -> {
            if (!player.isOnline()) {
                return;
            }
            player.removePotionEffect(PotionEffectType.JUMP_BOOST);
            // 进化后的常驻跳跃提升 II 由 tick 维持；这里补回，避免主动 V 到期后掉档。
            if (isEvolvedLeap(player)) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST,
                        REFRESH_TICKS, 1, false, false, false));
            }
        });
    }

    private boolean isEvolvedLeap(Player player) {
        return evolved.contains(player.getUniqueId())
                && selected(player) == ZombieSkill.LEAP;
    }

    private void useRegen(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 10, 2,
                false, false, false));
        player.sendActionBar(Component.text("再生 10 秒 · 生命恢复 III", NamedTextColor.RED));
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.4f, 1.4f);
        scheduleTemp(player, 20 * 10, () -> {
            if (player.isOnline()) {
                player.removePotionEffect(PotionEffectType.REGENERATION);
            }
        });
    }

    private void useHarden(Player player) {
        hardenActive.add(player.getUniqueId());
        // 进化后技能不再施加缓慢（用户 2026-12-13 裁定）。
        if (!evolved.contains(player.getUniqueId())) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 4, 2,
                    false, false, false));
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 20 * 4, 4,
                false, false, false));
        player.sendActionBar(Component.text("硬化 4 秒 · 抗性 V + 无击退", NamedTextColor.BLUE));
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.2f);
        scheduleTemp(player, 20 * 4, () -> {
            hardenActive.remove(player.getUniqueId());
            if (!player.isOnline()) {
                return;
            }
            player.removePotionEffect(PotionEffectType.SLOWNESS);
            player.removePotionEffect(PotionEffectType.RESISTANCE);
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,
                    REFRESH_TICKS, 3, false, false, false));
        });
    }

    private boolean grantThrowable(Player player, ZombieSkill skill) {
        GrenadeService.Type type = switch (skill) {
            case GRENADE -> GrenadeService.Type.HE;
            case FLASH -> GrenadeService.Type.FLASH;
            case SMOKE -> GrenadeService.Type.SMOKE;
            case POISON -> GrenadeService.Type.GAS;
            default -> null;
        };
        if (type == null) {
            return false;
        }
        return grantThrowable(player, type, 1);
    }

    /** 4 号槽发投掷物，同类上限 2；返回是否实际发放。 */
    private boolean grantThrowable(Player player, GrenadeService.Type type, int amount) {
        if (plugin.grenades() == null) {
            return false;
        }
        ItemStack current = player.getInventory().getItem(3);
        int have = 0;
        if (current != null && type == plugin.grenades().type(current)) {
            have = current.getAmount();
        }
        if (have >= THROWABLE_CAP) {
            player.sendActionBar(Component.text("投掷物已满（2 枚）", NamedTextColor.RED));
            return false;
        }
        int add = Math.min(amount, THROWABLE_CAP - have);
        player.getInventory().setItem(3, plugin.grenades().item(type, have + add));
        player.sendActionBar(Component.text("获得 " + type.display + " ×" + add, NamedTextColor.GOLD));
        return true;
    }

    // ------------------------------------------------------------------
    // 进化
    // ------------------------------------------------------------------

    /** 每次感染都调用；第一次/后续都刷新常驻，并重复一次性奖励。 */
    public void evolve(Player player, ZombieSkill skill) {
        if (player == null || skill == null || !player.isOnline()) {
            return;
        }
        evolved.add(player.getUniqueId());
        switch (skill) {
            case BERSERK -> {
                applyAbsorption(player, 4.0, 1);
            }
            case GRENADE -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                        REFRESH_TICKS, 2, false, false, false));
            }
            case FLASH -> {
                grantThrowable(player, GrenadeService.Type.FLASH, 2);
            }
            case SMOKE -> {
                player.setHealth(player.getMaxHealth());
            }
            case POISON -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,
                        REFRESH_TICKS, 0, false, false, false));
            }
            case DISGUISE -> {
                hideArmor(player);
                player.setInvisible(true);
            }
            case LEAP -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST,
                        REFRESH_TICKS, 1, false, false, false));
            }
            case REGEN -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST,
                        REFRESH_TICKS, HealthBoostRules.AMPLIFIER, false, false, false));
                // 不补当前生命：进化后 20/40，需用再生技能回血。
            }
            case HARDEN -> {
                // 被动：useHarden 检查 isEvolved 决定是否加缓慢。
            }
        }
        player.sendActionBar(Component.text("已进化：你变得更强大了！", NamedTextColor.GOLD));
        // 进化只用 actionbar，不弹 Title：Title 会挡视野。
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.35f, 1.4f);
    }

    private void applyAbsorption(Player player, double amount, int amplifier) {
        AttributeInstance max = player.getAttribute(Attribute.MAX_ABSORPTION);
        if (max != null && max.getBaseValue() < 32.0) {
            max.setBaseValue(32.0);
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,
                REFRESH_TICKS, amplifier, false, false, false));
        if (player.getAbsorptionAmount() < amount) {
            player.setAbsorptionAmount(amount);
        }
    }

    // ------------------------------------------------------------------
    // 刷新/清理
    // ------------------------------------------------------------------

    private void startRefresh(Player player) {
        UUID uuid = player.getUniqueId();
        cancelRefresh(uuid);
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(uuid), 1L, REFRESH_PERIOD);
        refreshTasks.put(uuid, task);
    }

    private void tick(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) {
            cancelRefresh(uuid);
            return;
        }
        MatchSession session = sessionOf(player);
        if (session == null || !session.isBio() || session.phase() != MatchPhase.LIVE
                || !session.isZombie(uuid) || session.isBioEliminated(uuid)) {
            cancelRefresh(uuid);
            return;
        }
        ZombieSkill skill = selected(player);
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,
                REFRESH_TICKS, 0, false, false, false));
        if (!hardenActive.contains(uuid)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,
                    REFRESH_TICKS, 3, false, false, false));
        }
        applyBaselineSpeed(player);
        // 暗影幽灵：主动 10 秒伪装与进化后的永久隐身都显示紫色粒子；静止不显示。
        if (player.isInvisible()) {
            Location current = player.getLocation();
            Location previous = lastPositions.put(uuid, current.clone());
            long now = Bukkit.getCurrentTick();
            if (InvisibilityParticles.moved(previous, current)
                    && now >= nextParticleTick.getOrDefault(uuid, 0L)) {
                InvisibilityParticles.shadow(player);
                int interval = InvisibilityParticles.intervalTicks(true, player.isSneaking());
                nextParticleTick.put(uuid, now + interval);
            }
        } else {
            lastPositions.remove(uuid);
            nextParticleTick.remove(uuid);
        }
        if (!evolved.contains(uuid)) {
            return;
        }
        switch (skill) {
            case BERSERK -> applyAbsorption(player, 4.0, 1);
            case GRENADE -> player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                    REFRESH_TICKS, 2, false, false, false));
            case POISON -> player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,
                    REFRESH_TICKS, 0, false, false, false));
            case DISGUISE -> {
                hideArmor(player);
                player.setInvisible(true);
            }
            case LEAP -> {
                PotionEffect current = player.getPotionEffect(PotionEffectType.JUMP_BOOST);
                if (current == null || current.getAmplifier() <= 1) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST,
                            REFRESH_TICKS, 1, false, false, false));
                }
            }
            case REGEN -> player.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST,
                    REFRESH_TICKS, HealthBoostRules.AMPLIFIER, false, false, false));
            default -> {
            }
        }
    }

    private void applyBaselineSpeed(Player player) {
        // 如果当前有更强的速度（狂暴 V / 进化 III），不要用 II 覆盖。
        PotionEffect current = player.getPotionEffect(PotionEffectType.SPEED);
        if (current != null && current.getAmplifier() > 1) {
            return;
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                REFRESH_TICKS, 1, false, false, false));
    }

    /** 死亡：清空所有效果/进化/冷却，回到基础僵尸；不卸僵尸甲（复活时重发）。 */
    public void clearOnDeath(Player player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        cancelTasks(uuid);
        restoreHiddenArmor(player);
        evolved.remove(uuid);
        hardenActive.remove(uuid);
        BioKit.clearState(player);
        // 不能在死亡回调里 setHealth：Paper 会在 setHealth 时再次触发 PlayerDeathEvent，
        // 造成 onBioDeath → clearOnDeath → setHealth 的无限递归（2026-12-13 实机崩溃）。
        // 玩家已经死亡，血量由 respawn 流程重置；这里只清状态。
        resetCooldowns(player);
        markDirty(player);
    }

    /** 离开/回合结束：取消任务、清效果、卸僵尸甲/技能物品。 */
    public void restore(Player player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        cancelTasks(uuid);
        restoreHiddenArmor(player);
        evolved.remove(uuid);
        hardenActive.remove(uuid);
        BioKit.restore(plugin, player);
        resetCooldowns(player);
        clearDirty(player);
    }

    public void shutdown() {
        // 先尽量把在线玩家还原，再取消任务；离线玩家由 bioStateDirty 上线兜底。
        for (UUID uuid : new HashSet<>(refreshTasks.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                restore(player);
            } else {
                cancelRefresh(uuid);
            }
        }
        for (UUID uuid : new HashSet<>(tempTasks.keySet())) {
            cancelTemp(uuid);
        }
        refreshTasks.clear();
        tempTasks.clear();
        evolved.clear();
        hardenActive.clear();
        hiddenArmor.clear();
        lastPositions.clear();
        nextParticleTick.clear();
    }

    private void cancelTasks(UUID uuid) {
        cancelRefresh(uuid);
        cancelTemp(uuid);
        lastPositions.remove(uuid);
        nextParticleTick.remove(uuid);
    }

    private void cancelRefresh(UUID uuid) {
        BukkitTask task = refreshTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    private void cancelTemp(UUID uuid) {
        BukkitTask task = tempTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    private void scheduleTemp(Player player, long delayTicks, Runnable action) {
        UUID uuid = player.getUniqueId();
        cancelTemp(uuid);
        tempTasks.put(uuid, Bukkit.getScheduler().runTaskLater(plugin, action, delayTicks));
    }

    private void resetCooldowns(Player player) {
        for (ZombieSkill skill : ZombieSkill.values()) {
            player.setCooldown(skill.icon(), 0);
        }
    }

    private boolean isPermanentInvisible(Player player) {
        return evolved.contains(player.getUniqueId())
                && selected(player) == ZombieSkill.DISGUISE;
    }

    /** 隐身时临时脱下护甲，避免护甲轮廓暴露位置；原样暂存在 hiddenArmor。 */
    private void hideArmor(Player player) {
        UUID uuid = player.getUniqueId();
        if (hiddenArmor.containsKey(uuid)) {
            return;
        }
        hiddenArmor.put(uuid, player.getInventory().getArmorContents().clone());
        player.getInventory().setArmorContents(new ItemStack[4]);
    }

    private void restoreHiddenArmor(Player player) {
        ItemStack[] armor = hiddenArmor.remove(player.getUniqueId());
        if (armor != null) {
            player.getInventory().setArmorContents(armor);
        }
    }

    private MatchSession sessionOf(Player player) {
        var game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }

    private McGOPlayerData data(Player player) {
        if (plugin.goCoins() == null) {
            return null;
        }
        return plugin.goCoins().data(player.getUniqueId());
    }

    private void markDirty(Player player) {
        McGOPlayerData data = data(player);
        if (data != null) {
            data.bioStateDirty = true;
            data.touch();
        }
    }

    private void clearDirty(Player player) {
        McGOPlayerData data = data(player);
        if (data != null) {
            data.bioStateDirty = false;
            data.touch();
        }
    }

    /** 供 UI/测试读取：当前是否处于硬化窗口。 */
    public Set<UUID> hardenActiveSnapshot() {
        return Set.copyOf(hardenActive);
    }
}
