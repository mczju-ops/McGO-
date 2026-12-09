package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 简化投掷物：雪球载体 + 自定义 PDC，命中即生效（暂不做自定义反弹）。
 * 烟/闪/雷/毒气都按 06 的半径与大致数值。
 */
public final class GrenadeService implements Listener {

    public enum Type {
        HE("手雷", 200),
        FLASH("闪光", 200),
        SMOKE("烟雾", 200),
        GAS("毒气", 200);

        public final String display;
        public final int price;

        Type(String display, int price) {
            this.display = display;
            this.price = price;
        }
    }

    private final McGOPlugin plugin;
    private final NamespacedKey key;
    private final java.util.Map<UUID, Type> live = new java.util.HashMap<>();
    private final Set<BukkitTask> tasks = new HashSet<>();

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

    @EventHandler
    public void onThrow(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack stack = player.getInventory().getItemInMainHand();
        Type type = type(stack);
        if (type == null) {
            return;
        }
        MatchSession session = sessionOf(player);
        if (session == null || !session.isDefuse() || session.phase() != MatchPhase.LIVE) {
            return;
        }
        event.setCancelled(true);
        if (stack.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            stack.setAmount(stack.getAmount() - 1);
            player.getInventory().setItemInMainHand(stack);
        }
        Location eye = player.getEyeLocation();
        var velocity = eye.getDirection().normalize().multiply(0.6);
        Snowball snowball = player.launchProjectile(Snowball.class, velocity);
        snowball.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.name());
        live.put(snowball.getUniqueId(), type);
    }

    @EventHandler
    public void onHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Snowball snowball)) {
            return;
        }
        Type type = live.remove(snowball.getUniqueId());
        if (type == null) {
            snowball.remove();
            return;
        }
        if (type == Type.GAS) {
            detonate(type, snowball.getLocation());
            snowball.remove();
            return;
        }
        BlockFace face = event.getHitBlockFace();
        if (face == null) {
            detonate(type, snowball.getLocation());
            snowball.remove();
            return;
        }
        Vector velocity = snowball.getVelocity();
        Vector normal = face.getDirection().normalize();
        Vector reflected = velocity.clone().subtract(normal.clone().multiply(2 * velocity.dot(normal)));
        reflected.multiply(0.55);
        reflected.setY(reflected.getY() * 0.7);
        if (reflected.length() < 0.12) {
            detonate(type, snowball.getLocation());
            snowball.remove();
            return;
        }
        Location next = snowball.getLocation().add(normal.clone().multiply(0.25));
        Snowball bounced = snowball.getWorld().spawn(next, Snowball.class, entity -> {
            entity.setVelocity(reflected);
            entity.setShooter(snowball.getShooter());
            entity.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.name());
        });
        live.put(bounced.getUniqueId(), type);
        snowball.remove();
    }

    private void detonate(Type type, Location location) {
        switch (type) {
            case HE -> explode(location);
            case FLASH -> flash(location);
            case SMOKE -> smoke(location);
            case GAS -> gas(location);
        }
    }

    private void explode(Location location) {
        location.getWorld().spawnParticle(Particle.EXPLOSION, location, 3, 0.3, 0.3, 0.3, 0);
        location.getWorld().playSound(location, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
        for (Player player : location.getWorld().getNearbyPlayers(location, 4)) {
            player.damage(8.0);
        }
    }

    private void flash(Location location) {
        location.getWorld().playSound(location, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 1.4f);
        for (Player player : location.getWorld().getNearbyPlayers(location, 10)) {
            int duration = 30 + 10 * (int) Math.floor(player.getLocation().distance(location));
            player.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, Math.min(130, duration), 0));
        }
    }

    private void smoke(Location location) {
        location.getWorld().playSound(location, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 1.0f);
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticks = 300;

            @Override
            public void run() {
                if (ticks <= 0 || !plugin.isEnabled()) {
                    return;
                }
                ticks -= 10;
                location.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE,
                        location, 25, 3.0, 1.0, 3.0, 0.01);
            }
        }, 0L, 10L);
        tasks.add(task);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            task.cancel();
            tasks.remove(task);
        }, 300L);
    }

    private void gas(Location location) {
        location.getWorld().playSound(location, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.8f);
        for (Player player : location.getWorld().getNearbyPlayers(location, 6)) {
            player.damage(6.0);
            player.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0));
        }
    }

    public void cleanup() {
        for (BukkitTask task : tasks) {
            task.cancel();
        }
        tasks.clear();
        live.clear();
    }

    private MatchSession sessionOf(Player player) {
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
