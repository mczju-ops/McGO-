package io.mczju.mcgo.game.bio;

import com.github.mczjuops.mczjugamecore.event.PlayerProfileLoadedEvent;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.player.McGOPlayerData;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.MatchSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.UUID;

/**
 * 生化的「转化」与僵尸技能（docs/design/14 §3）。
 *
 * <p>为什么用 {@code EntityDamageEvent} 拦致命伤：人类「死亡即变僵尸」不该真的走一遍死亡流程
 * （不掉落、不生成尸体、不插死亡播报）。在伤害结算前取消并转化，最干净。
 */
public final class BioListener implements Listener {

    private final McGOPlugin plugin;

    public BioListener(McGOPlugin plugin) {
        this.plugin = plugin;
    }

    /** 崩溃/关服后残留的生化状态：不在对局里的玩家上线时补还原。 */
    @EventHandler
    public void onProfileLoaded(PlayerProfileLoadedEvent event) {
        cleanupResidual(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // profile 可能比 join 晚一点；延迟一拍再兜底一次。
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin,
                () -> cleanupResidual(event.getPlayer()), 20L);
    }

    private void cleanupResidual(Player player) {
        if (player == null || !player.isOnline() || plugin.zombieSkills() == null) {
            return;
        }
        if (new PlayerExt(player).isInGame()) {
            return;
        }
        McGOPlayerData data = plugin.goCoins() == null ? null : plugin.goCoins().data(player.getUniqueId());
        if (data == null || !data.bioStateDirty) {
            return;
        }
        plugin.zombieSkills().restore(player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLethal(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.isCancelled()) {
            return;
        }
        MatchSession session = sessionOf(player);
        if (session == null || !session.isBio() || session.phase() != io.mczju.mcgo.game.MatchPhase.LIVE) {
            return;
        }
        if (session.isZombie(player.getUniqueId()) || session.isBioEliminated(player.getUniqueId())) {
            return;
        }
        // 人类打人类：伤害由守卫取消，不能触发「致死即感染」。
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player attacker
                && !session.bioAllowsDamage(attacker.getUniqueId(), player.getUniqueId())) {
            return;
        }
        // 人类：这一下会致死 → 原地转化。必须把抗性算进去，否则开了暴走（抗性 IV）也会被判成致命。
        PotionEffect resistance = player.getPotionEffect(PotionEffectType.RESISTANCE);
        int amplifier = resistance == null ? -1 : resistance.getAmplifier();
        if (!BioDamage.lethal(event.getDamage(), player.getHealth(), player.getAbsorptionAmount(), amplifier)) {
            return;
        }
        event.setCancelled(true);
        session.convertToZombie(player, infectorOf(event));
    }

    /** 从伤害来源里找出「造成感染的僵尸」；找不到返回 null（不触发进化）。 */
    private UUID infectorOf(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent byEntity)) {
            return null;
        }
        if (byEntity.getDamager() instanceof Player damager) {
            return damager.getUniqueId();
        }
        if (byEntity.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            return shooter.getUniqueId();
        }
        return null;
    }

    /**
     * 生化：人类之间互不伤害（枪/刀已有 {@code canDamage} 过滤，这里兜住空手、原版近战等所有来源）。
     *
     * <p>与 {@link #onLethal} 同为 LOWEST：即使本方法后执行，{@code onLethal} 里也会先判人类攻击者，
     * 不会出现「人类一拳把人类打成僵尸」。
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHumanVsHuman(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)
                || !(event.getDamager() instanceof Player attacker)) {
            return;
        }
        MatchSession session = sessionOf(attacker);
        if (session == null || !session.isBio()) {
            return;
        }
        if (!session.bioAllowsDamage(attacker.getUniqueId(), victim.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** 硬化期间无法被击退；只对本局僵尸、本技能窗口生效。 */
    @EventHandler(ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (plugin.zombieSkills() == null || !plugin.zombieSkills().isHardenActive(player.getUniqueId())) {
            return;
        }
        MatchSession session = sessionOf(player);
        if (session != null && session.isBio() && session.isZombie(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack item = event.getItem();
        String id = BioKit.itemId(plugin, item);
        if (id == null) {
            return;
        }
        Player player = event.getPlayer();
        MatchSession session = sessionOf(player);
        if (session == null || !session.isBio()) {
            return;
        }
        event.setCancelled(true);
        if (BioKit.ITEM_ZOMBIE_SKILL.equals(id) && session.isZombie(player.getUniqueId())) {
            ZombieSkill skill = BioKit.skillOf(plugin, item);
            if (plugin.zombieSkills() != null && skill != null) {
                plugin.zombieSkills().use(player, session, skill);
            }
        } else if (BioKit.ITEM_BERSERK.equals(id)) {
            useBerserk(player, session);
        }
    }

    /** 暴走：失去全部枪械，换桃木剑 + 抗性 IV + 生命恢复 I 20 秒（docs/design/13 §3.6）。 */
    private void useBerserk(Player player, MatchSession session) {
        if (session.isZombie(player.getUniqueId()) || session.isBioEliminated(player.getUniqueId())) {
            return;
        }
        if (session.phase() != io.mczju.mcgo.game.MatchPhase.LIVE) {
            return;
        }
        player.getInventory().setItem(4, null);
        if (plugin.weaponService() != null) {
            plugin.weaponService().resetCombatState(player);
            plugin.weaponService().removeMcgoItems(player);
            player.getInventory().setItem(2, plugin.weaponService().items().createPeachSword());
        }
        if (plugin.grenades() != null) {
            plugin.grenades().removeItems(player);
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 20 * 20, 3,
                false, false, false));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 20, 0,
                false, false, false));
        // 强化同时回满当前生命（人类强化 = 抗性 + 桃木剑 + 回满血）。
        if (!player.isDead()) {
            player.setHealth(player.getMaxHealth());
        }
        // 按要求只给一个大字标题，不再解释效果。
        player.showTitle(net.kyori.adventure.title.Title.title(
                Component.text("暴走", NamedTextColor.GOLD, net.kyori.adventure.text.format.TextDecoration.BOLD),
                Component.empty(),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO,
                        java.time.Duration.ofMillis(1200), java.time.Duration.ofMillis(300))));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.4f);
    }

    private MatchSession sessionOf(Player player) {
        var game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
