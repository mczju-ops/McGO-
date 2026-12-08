package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mczjuitemcreator.builder.ItemBuilder;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.UUID;

/**
 * 爆破最小闭环：5 号槽炸弹/占位符、右键方块下包、潜行右键拆包、TNT 爆炸。
 * 尸体换包、拆弹器、蜂鸣/BossBar 后续补。
 */
public final class BombService implements Listener {

    private final McGOPlugin plugin;
    private final NamespacedKey bombKey;
    private final NamespacedKey placeholderKey;
    private final NamespacedKey kitKey;

    private UUID bombEntity;
    private BukkitTask plantTask;
    private BukkitTask defuseTask;
    private BukkitTask bombTimerTask;
    private BossBar bossBar;
    private int bombTicks;

    public BombService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.bombKey = new NamespacedKey(plugin, "bomb_item");
        this.placeholderKey = new NamespacedKey(plugin, "bomb_placeholder");
        this.kitKey = new NamespacedKey(plugin, "defuse_kit");
    }

    // ------------------------------------------------------------------
    // 回合准备
    // ------------------------------------------------------------------

    public void prepareRound(MatchSession session) {
        cleanup(session);
        TeamColor attackers = session.attackTeam();
        List<PlayerExtHolder> players = session.players().stream()
                .map(p -> new PlayerExtHolder(p.getUniqueId(), p.player()))
                .filter(p -> !p.player().isDead() && session.teamOf(p.uuid()) == attackers)
                .toList();
        if (players.isEmpty()) {
            return;
        }
        Player carrier = players.get(new java.util.Random().nextInt(players.size())).player();
        for (PlayerExtHolder holder : players) {
            Player player = holder.player();
            if (player.getUniqueId().equals(carrier.getUniqueId())) {
                player.getInventory().setItem(4, bombItem());
            } else {
                player.getInventory().setItem(4, placeholderItem());
            }
        }
        for (var player : session.players()) {
            if (session.teamOf(player.getUniqueId()) != attackers) {
                ItemStack slot = player.player().getInventory().getItem(4);
                if (isBomb(slot) || isPlaceholder(slot) || isKit(slot)) {
                    player.player().getInventory().setItem(4, null);
                }
                if (session.hasKit(player.getUniqueId())) {
                    player.player().getInventory().setItem(4, kitItem());
                }
            }
        }
    }

    private record PlayerExtHolder(UUID uuid, Player player) {
    }

    public ItemStack bombItem() {
        ItemStack stack;
        try {
            stack = ItemBuilder.of(Material.CLOCK).itemModel(Material.TNT).build();
        } catch (Throwable ignored) {
            stack = new ItemStack(Material.CLOCK);
        }
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("C4 炸弹", NamedTextColor.RED));
        meta.setCustomModelData(1200);
        meta.getPersistentDataContainer().set(bombKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public ItemStack placeholderItem() {
        ItemStack stack = new ItemStack(Material.GRAY_DYE);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("炸弹占位符", NamedTextColor.DARK_GRAY));
        meta.lore(List.of(Component.text("队友拿到炸弹后，用占位符换包", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(placeholderKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public ItemStack kitItem() {
        ItemStack stack = new ItemStack(Material.SHEARS);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("拆弹器", NamedTextColor.GREEN));
        meta.setUnbreakable(true);
        meta.lore(List.of(Component.text("拆弹时间 6s → 3s（本回合）", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(kitKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isKit(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(kitKey, PersistentDataType.BYTE);
    }

    public boolean isBomb(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(bombKey, PersistentDataType.BYTE);
    }

    public boolean isPlaceholder(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(placeholderKey, PersistentDataType.BYTE);
    }

    // ------------------------------------------------------------------
    // 下包/拆包
    // ------------------------------------------------------------------

    @EventHandler
    public void onPlant(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        MatchSession session = sessionOf(player);
        if (session == null || !session.isDefuse() || session.phase() != MatchPhase.LIVE) {
            return;
        }
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (!isBomb(stack)) {
            return;
        }
        if (plantTask != null) {
            return;
        }
        var clicked = event.getClickedBlock();
        if (clicked == null || !session.isInBombSite(clicked.getLocation())) {
            player.sendActionBar(Component.text("只能把炸弹安放在包点内", NamedTextColor.RED));
            return;
        }
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        player.sendActionBar(Component.text("安放炸弹…", NamedTextColor.RED));
        plantTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            plantTask = null;
            if (!player.isOnline() || !isBomb(player.getInventory().getItemInMainHand())) {
                return;
            }
            player.getInventory().setItemInMainHand(null);
            var block = event.getClickedBlock();
            var location = block == null ? player.getLocation() : block.getLocation().add(0.5, 1, 0.5);
            TNTPrimed tnt = player.getWorld().spawn(location, TNTPrimed.class, entity -> {
                entity.setFuseTicks(800);
                entity.setYield(0f);
            });
            bombEntity = tnt.getUniqueId();
            session.setBombPlanted(true);
            session.awardPlant(player.getUniqueId());
            startBombTimer(session);
            for (var p : session.players()) {
                p.player().sendMessage(Component.text("炸弹已安放！", NamedTextColor.RED));
            }
        }, 60L);
    }

    @EventHandler
    public void onGiveBomb(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Player target) || target.equals(event.getPlayer())) {
            return;
        }
        Player giver = event.getPlayer();
        MatchSession session = sessionOf(giver);
        if (session == null || !session.isDefuse()) {
            return;
        }
        if (!isBomb(giver.getInventory().getItem(4))) {
            return;
        }
        if (session.teamOf(giver.getUniqueId()) != session.attackTeam()
                || session.teamOf(target.getUniqueId()) != session.attackTeam()) {
            return;
        }
        if (isBomb(target.getInventory().getItem(4))) {
            return;
        }
        giver.getInventory().setItem(4, placeholderItem());
        target.getInventory().setItem(4, bombItem());
        giver.sendMessage(Component.text("已把炸弹交给 " + target.getName(), NamedTextColor.RED));
        target.sendMessage(Component.text("你拿到了炸弹。", NamedTextColor.RED));
    }

    @EventHandler
    public void onDefuse(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof TNTPrimed tnt) || bombEntity == null
                || !bombEntity.equals(tnt.getUniqueId())) {
            return;
        }
        Player player = event.getPlayer();
        MatchSession session = sessionOf(player);
        if (session == null || session.teamOf(player.getUniqueId()) == session.attackTeam()) {
            return;
        }
        if (!player.isSneaking() || defuseTask != null) {
            return;
        }
        player.sendActionBar(Component.text("拆弹中…", NamedTextColor.GREEN));
        defuseTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            defuseTask = null;
            if (!tnt.isValid()) {
                return;
            }
            tnt.remove();
            bombEntity = null;
            session.setBombPlanted(false);
            session.awardDefuse(player.getUniqueId());
            session.endRound(session.attackTeam().opposite());
        }, session.hasKit(player.getUniqueId()) ? 60L : 120L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplode(EntityExplodeEvent event) {
        if (bombEntity == null || !bombEntity.equals(event.getEntity().getUniqueId())) {
            return;
        }
        event.blockList().clear();
        event.setYield(0f);
        Player carrier = null;
        bombEntity = null;
        MatchSession session = null;
        for (var player : Bukkit.getOnlinePlayers()) {
            MatchSession candidate = sessionOf(player);
            if (candidate != null) {
                session = candidate;
                break;
            }
        }
        if (session != null) {
            session.setBombPlanted(false);
            session.endRound(session.attackTeam());
        }
        event.getLocation().getWorld().playSound(event.getLocation(),
                Sound.ENTITY_ENDER_DRAGON_DEATH, 1.0f, 1.0f);
    }

    // ------------------------------------------------------------------
    // 清理
    // ------------------------------------------------------------------

    public void cleanup(MatchSession session) {
        if (plantTask != null) {
            plantTask.cancel();
            plantTask = null;
        }
        if (defuseTask != null) {
            defuseTask.cancel();
            defuseTask = null;
        }
        stopBombTimer();
        if (bombEntity != null) {
            var entity = Bukkit.getEntity(bombEntity);
            if (entity != null) {
                entity.remove();
            }
            bombEntity = null;
        }
        if (session != null) {
            session.setBombPlanted(false);
            for (var player : session.players()) {
                ItemStack slot = player.player().getInventory().getItem(4);
                if (isBomb(slot) || isPlaceholder(slot) || isKit(slot)) {
                    player.player().getInventory().setItem(4, null);
                }
            }
        }
    }

    private void startBombTimer(MatchSession session) {
        stopBombTimer();
        bombTicks = 800;
        bossBar = BossBar.bossBar(Component.text("炸弹  40s", NamedTextColor.RED),
                1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        for (var p : session.players()) {
            p.player().showBossBar(bossBar);
        }
        bombTimerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (bombTicks <= 0) {
                stopBombTimer();
                return;
            }
            bombTicks--;
            if (bossBar != null) {
                float progress = Math.max(0f, bombTicks / 800f);
                bossBar.progress(progress);
                if (bombTicks % 5 == 0) {
                    bossBar.name(Component.text("炸弹  " + (bombTicks / 20) + "s", NamedTextColor.RED));
                }
            }
            boolean beep = (bombTicks > 400 && bombTicks % 20 == 0)
                    || (bombTicks > 200 && bombTicks % 10 == 0)
                    || (bombTicks <= 200 && bombTicks % 5 == 0);
            if (beep) {
                for (var p : session.players()) {
                    p.player().playSound(p.player().getLocation(),
                            Sound.ENTITY_ARROW_HIT_PLAYER, 0.8f,
                            bombTicks < 200 ? 1.6f : 1.0f);
                }
            }
        }, 1L, 1L);
    }

    private void stopBombTimer() {
        if (bombTimerTask != null) {
            bombTimerTask.cancel();
            bombTimerTask = null;
        }
        if (bossBar != null) {
            for (var p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bossBar);
            }
            bossBar = null;
        }
    }

    private MatchSession sessionOf(Player player) {
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
