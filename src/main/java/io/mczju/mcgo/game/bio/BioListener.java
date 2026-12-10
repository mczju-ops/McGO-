package io.mczju.mcgo.game.bio;

import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.MatchSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * 生化模式的「转化」与僵尸技能（docs/design/13 §3.3.2 / §3.7）。
 *
 * <p>为什么用 {@code EntityDamageEvent} 拦致命伤：人类「死亡即变僵尸」不该真的走一遍死亡流程
 * （不掉落、不生成尸体、不插死亡播报）。在伤害结算前取消并转化，最干净。
 */
public final class BioListener implements Listener {

    private final McGOPlugin plugin;

    public BioListener(McGOPlugin plugin) {
        this.plugin = plugin;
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
        // 人类：这一下会致死 → 原地转化。必须把抗性算进去，否则开了暴走（抗性 IV）也会被判成致命。
        PotionEffect resistance = player.getPotionEffect(PotionEffectType.RESISTANCE);
        int amplifier = resistance == null ? -1 : resistance.getAmplifier();
        if (!BioDamage.lethal(event.getDamage(), player.getHealth(), player.getAbsorptionAmount(), amplifier)) {
            return;
        }
        event.setCancelled(true);
        session.convertToZombie(player);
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
            useZombieSkill(player);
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
        // 按要求只给一个大字标题，不再解释效果。
        player.showTitle(net.kyori.adventure.title.Title.title(
                Component.text("暴走", NamedTextColor.GOLD, net.kyori.adventure.text.format.TextDecoration.BOLD),
                Component.empty(),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO,
                        java.time.Duration.ofMillis(1200), java.time.Duration.ofMillis(300))));
        player.getWorld().playSound(player.getLocation(),
                org.bukkit.Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.4f);
    }

    /** 狂暴：30s 冷却、6 秒 速度 IV + 力量 IV；结束后把常驻速度 II 挂回去。 */
    private void useZombieSkill(Player player) {
        if (player.getCooldown(Material.ROTTEN_FLESH) > 0) {
            player.sendActionBar(Component.text("狂暴冷却中", NamedTextColor.RED));
            return;
        }
        player.setCooldown(Material.ROTTEN_FLESH, 20 * 30);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 6, 3,
                false, false, false));
        player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 20 * 6, 3,
                false, false, false));
        player.sendActionBar(Component.text("狂暴 6 秒", NamedTextColor.RED));
        player.getWorld().playSound(player.getLocation(),
                org.bukkit.Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.0f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            player.removePotionEffect(PotionEffectType.STRENGTH);
            // 速度药水会覆盖而不是叠加：6 秒结束后必须把常驻速度 II 挂回去。
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 60 * 10, 1,
                    false, false, false));
        }, 20L * 6);
    }

    private MatchSession sessionOf(Player player) {
        var game = new PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
