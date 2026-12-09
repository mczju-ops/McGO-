package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import io.mczju.mczjuitemcreator.builder.ItemBuilder;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * 爆破炸弹：5 号槽炸弹/占位符、右键方块读条下包、潜行右键拆包、
 * TNT 爆炸伤害、蜂鸣/BossBar、携带者掉线处理。
 *
 * <p>安全：所有实体与任务都带本局会话；清理按 UUID，不扫世界。
 */
public final class BombService implements Listener {

    private static final int PLANT_TICKS = 60;       // 3s
    private static final int DEFUSE_TICKS = 120;     // 6s
    private static final int KIT_DEFUSE_TICKS = 60;  // 3s
    private static final int BOMB_FUSE_TICKS = 800;  // 40s
    private static final double BOMB_DAMAGE_RADIUS = 12.0;
    private static final double BOMB_DAMAGE_CENTER = 40.0;
    private static final double BOMB_DAMAGE_EDGE = 5.0;

    private final McGOPlugin plugin;
    private final NamespacedKey bombKey;
    private final NamespacedKey kitKey;
    private final Random random = new Random();

    private UUID bombEntity;
    private MatchSession bombSession;
    private UUID planter;

    private BukkitTask plantTask;
    private Player plantPlayer;
    private MatchSession plantSession;
    private Location plantStart;
    private Location plantLocation;
    private int plantElapsed;

    private BukkitTask defuseTask;
    private Player defusePlayer;
    private MatchSession defuseSession;
    private Location defuseStart;
    private UUID defuseTnt;
    private int defuseElapsed;

    private BukkitTask bombTimerTask;
    private BossBar bossBar;
    private MatchSession bossBarSession;
    private int bombTicks;

    public BombService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.bombKey = new NamespacedKey(plugin, "bomb_item");
        this.kitKey = new NamespacedKey(plugin, "defuse_kit");
    }

    // ------------------------------------------------------------------
    // 回合准备
    // ------------------------------------------------------------------

    public void prepareRound(MatchSession session) {
        cleanup(session);
        TeamColor attackers = session.attackTeam();
        List<Player> attackersAlive = new ArrayList<>();
        for (var player : session.players()) {
            if (!player.player().isDead() && session.teamOf(player.getUniqueId()) == attackers) {
                attackersAlive.add(player.player());
            }
        }
        if (attackersAlive.isEmpty()) {
            return;
        }
        Player carrier = attackersAlive.get(random.nextInt(attackersAlive.size()));
        for (var player : session.players()) {
            Player bukkit = player.player();
            if (session.teamOf(player.getUniqueId()) == attackers) {
                bukkit.getInventory().setItem(4,
                        bukkit.getUniqueId().equals(carrier.getUniqueId()) ? bombItem() : placeholderItem());
            } else {
                ItemStack slot = bukkit.getInventory().getItem(4);
                if (isBomb(slot) || isPlaceholder(slot) || isKit(slot)) {
                    bukkit.getInventory().setItem(4, null);
                }
                if (session.hasKit(player.getUniqueId())) {
                    bukkit.getInventory().setItem(4, kitItem());
                } else {
                    bukkit.getInventory().setItem(4, placeholderItem());
                }
            }
        }
    }

    public ItemStack bombItem() {
        ItemStack stack;
        try {
            stack = ItemBuilder.of(Material.CLOCK).itemModel(Material.TNT).build();
        } catch (Throwable ignored) {
            stack = new ItemStack(Material.CLOCK);
        }
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("C4 炸弹", NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false));
        meta.setCustomModelData(1200);
        meta.getPersistentDataContainer().set(bombKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public ItemStack placeholderItem() {
        var items = plugin.weaponService() == null ? null : plugin.weaponService().items();
        if (items != null) {
            return items.slotPlaceholder(4, "炸弹占位符");
        }
        return new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
    }

    public ItemStack kitItem() {
        ItemStack stack = new ItemStack(Material.SHEARS);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("拆弹器", NamedTextColor.GREEN)
                .decoration(TextDecoration.ITALIC, false));
        meta.setUnbreakable(true);
        meta.lore(List.of(Component.text("拆弹时间 6s → 3s（本回合）", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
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
        var items = plugin.weaponService() == null ? null : plugin.weaponService().items();
        return items != null && items.isSlotPlaceholder(stack, 4);
    }

    // ------------------------------------------------------------------
    // 下包
    // ------------------------------------------------------------------

    @EventHandler
    public void onPlant(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        MatchSession session = sessionOf(player);
        if (session == null || !session.isDefuse() || session.phase() != MatchPhase.LIVE
                || session.isDead(player.getUniqueId())) {
            return;
        }
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (!isBomb(stack) || plantTask != null) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || !session.isInBombSite(clicked.getLocation())) {
            player.sendActionBar(Component.text("只能把炸弹安放在包点内", NamedTextColor.RED));
            return;
        }
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        plantPlayer = player;
        plantSession = session;
        plantStart = player.getLocation().clone();
        plantLocation = clicked.getLocation().add(0.5, 1.0, 0.5);
        plantElapsed = 0;
        player.sendActionBar(Component.text("安放炸弹… 0%", NamedTextColor.RED));
        plantTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (plantPlayer == null || plantSession == null) {
                cancelPlant();
                return;
            }
            if (!plugin.isEnabled() || plantSession.phase() != MatchPhase.LIVE || !plantPlayer.isOnline()
                    || plantPlayer.isDead() || plantSession.isDead(plantPlayer.getUniqueId())
                    || !isBomb(plantPlayer.getInventory().getItemInMainHand())
                    || plantPlayer.getLocation().distanceSquared(plantStart) > 0.36) {
                cancelPlant("安放被打断");
                return;
            }
            plantElapsed++;
            if (plantElapsed >= PLANT_TICKS) {
                // 必须在 cancelPlant() 清状态前捕获；否则 finishPlant 读到 null，永远停在 98%。
                Player finisher = plantPlayer;
                MatchSession finishedSession = plantSession;
                Location finishedLocation = plantLocation;
                cancelPlant();
                finishPlant(finisher, finishedSession, finishedLocation);
                return;
            }
            int percent = (int) Math.min(100, plantElapsed * 100L / PLANT_TICKS);
            plantPlayer.sendActionBar(Component.text("安放炸弹… " + percent + "%", NamedTextColor.RED));
        }, 1L, 1L);
    }

    private void finishPlant(Player player, MatchSession session, Location location) {
        if (player == null || session == null || location == null || !player.isOnline()) {
            return;
        }
        if (!isBomb(player.getInventory().getItemInMainHand())) {
            return;
        }
        player.getInventory().setItemInMainHand(null);
        player.getInventory().setItem(4, placeholderItem());
        TNTPrimed tnt = player.getWorld().spawn(location, TNTPrimed.class, entity -> {
            entity.setFuseTicks(BOMB_FUSE_TICKS);
            entity.setYield(0f);
            entity.getPersistentDataContainer().set(bombKey, PersistentDataType.BYTE, (byte) 1);
        });
        bombEntity = tnt.getUniqueId();
        bombSession = session;
        planter = player.getUniqueId();
        session.setBombPlanted(true);
        session.setBombSecondsLeft(BOMB_FUSE_TICKS / 20);
        session.awardPlant(player.getUniqueId());
        startBombTimer(session);
        for (var p : session.players()) {
            p.player().sendMessage(Component.text("炸弹已安放！", NamedTextColor.RED));
            // 02 §5.5：下包后立刻给全体本局玩家一次 arrow.hit_player。
            p.player().playSound(p.player().getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 0.9f, 1.2f);
        }
    }

    private void cancelPlant() {
        cancelPlant(null);
    }

    private void cancelPlant(String message) {
        if (plantTask != null) {
            plantTask.cancel();
            plantTask = null;
        }
        if (message != null && plantPlayer != null && plantPlayer.isOnline()) {
            plantPlayer.sendActionBar(Component.text(message, NamedTextColor.RED));
        }
        clearPlantState();
    }

    private void clearPlantState() {
        plantPlayer = null;
        plantSession = null;
        plantStart = null;
        plantLocation = null;
        plantElapsed = 0;
    }

    // ------------------------------------------------------------------
    // 拆包
    // ------------------------------------------------------------------

    @EventHandler
    public void onDefuse(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof TNTPrimed tnt) || bombEntity == null
                || !bombEntity.equals(tnt.getUniqueId())) {
            return;
        }
        Player player = event.getPlayer();
        MatchSession session = bombSession;
        TeamColor team = session == null ? null : session.teamOf(player.getUniqueId());
        if (session == null || session.phase() != MatchPhase.LIVE
                || team == null || team == session.attackTeam()
                || session.isDead(player.getUniqueId())) {
            return;
        }
        if (!player.isSneaking() || defuseTask != null) {
            return;
        }
        event.setCancelled(true);
        defusePlayer = player;
        defuseSession = session;
        defuseStart = player.getLocation().clone();
        defuseTnt = tnt.getUniqueId();
        defuseElapsed = 0;
        int total = session.hasKit(player.getUniqueId()) ? KIT_DEFUSE_TICKS : DEFUSE_TICKS;
        player.sendActionBar(Component.text("拆弹中… 0%", NamedTextColor.GREEN));
        defuseTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (defusePlayer == null || defuseSession == null) {
                cancelDefuse();
                return;
            }
            if (!plugin.isEnabled() || defuseSession.phase() != MatchPhase.LIVE || !defusePlayer.isOnline()
                    || defusePlayer.isDead() || defuseSession.isDead(defusePlayer.getUniqueId())
                    || !defusePlayer.isSneaking()
                    || defusePlayer.getLocation().distanceSquared(defuseStart) > 0.36) {
                cancelDefuse("拆弹被打断");
                return;
            }
            if (!(Bukkit.getEntity(defuseTnt) instanceof TNTPrimed current) || !current.isValid()) {
                cancelDefuse("炸弹已不存在");
                return;
            }
            defuseElapsed++;
            if (defuseElapsed >= total) {
                Player finisher = defusePlayer;
                MatchSession finishedSession = defuseSession;
                cancelDefuse();
                finishDefuse(finisher, finishedSession, current);
                return;
            }
            int percent = (int) Math.min(100, defuseElapsed * 100L / total);
            defusePlayer.sendActionBar(Component.text("拆弹中… " + percent + "%", NamedTextColor.GREEN));
        }, 1L, 1L);
    }

    private void finishDefuse(Player player, MatchSession session, TNTPrimed tnt) {
        if (player == null || session == null || tnt == null) {
            return;
        }
        tnt.remove();
        bombEntity = null;
        bombSession = null;
        session.setBombPlanted(false);
        session.awardDefuse(player.getUniqueId());
        stopBombTimer();
        session.endRound(session.attackTeam().opposite());
    }

    private void cancelDefuse() {
        cancelDefuse(null);
    }

    private void cancelDefuse(String message) {
        if (defuseTask != null) {
            defuseTask.cancel();
            defuseTask = null;
        }
        if (message != null && defusePlayer != null && defusePlayer.isOnline()) {
            defusePlayer.sendActionBar(Component.text(message, NamedTextColor.RED));
        }
        defusePlayer = null;
        defuseSession = null;
        defuseStart = null;
        defuseTnt = null;
        defuseElapsed = 0;
    }

    // ------------------------------------------------------------------
    // 递包
    // ------------------------------------------------------------------

    @EventHandler
    public void onGiveBomb(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof Player target) || target.equals(event.getPlayer())) {
            return;
        }
        Player giver = event.getPlayer();
        MatchSession session = sessionOf(giver);
        if (session == null || !session.isDefuse() || session.phase() != MatchPhase.LIVE) {
            return;
        }
        if (!isBomb(giver.getInventory().getItemInMainHand())) {
            return;
        }
        if (session.teamOf(giver.getUniqueId()) != session.attackTeam()
                || session.teamOf(target.getUniqueId()) != session.attackTeam()
                || session.isDead(target.getUniqueId())
                || !target.isOnline()) {
            return;
        }
        if (isBomb(target.getInventory().getItem(4))) {
            return;
        }
        event.setCancelled(true);
        giver.getInventory().setItem(4, placeholderItem());
        target.getInventory().setItem(4, bombItem());
        giver.sendMessage(Component.text("已把炸弹交给 " + target.getName(), NamedTextColor.RED));
        target.sendMessage(Component.text("你拿到了炸弹。", NamedTextColor.RED));
    }

    // ------------------------------------------------------------------
    // 爆炸
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplode(EntityExplodeEvent event) {
        if (bombEntity == null || !bombEntity.equals(event.getEntity().getUniqueId())) {
            return;
        }
        event.blockList().clear();
        event.setYield(0f);
        // 只清方块不够：原版爆炸仍会对实体结算一次伤害，会和下面的 12 格自定义伤害叠加。
        // 取消原版爆炸，自己结算；随后手动移除 TNT，避免残留。
        event.setCancelled(true);
        MatchSession session = bombSession;
        Location location = event.getLocation();
        UUID owner = planter;
        bombEntity = null;
        bombSession = null;
        planter = null;
        stopBombTimer();
        if (session == null) {
            event.getEntity().remove();
            return;
        }
        // 先结算伤害；bombPlanted 仍为 true，保证“全员死亡时爆炸优先判进攻方胜”。
        applyExplosionDamage(session, location, owner);
        session.setBombPlanted(false);
        session.endRound(session.attackTeam());
        for (var p : session.players()) {
            p.player().playSound(location, Sound.ENTITY_ENDER_DRAGON_DEATH, 1.0f, 1.0f);
        }
        event.getEntity().remove();
    }

    private void applyExplosionDamage(MatchSession session, Location center, UUID owner) {
        Player attacker = owner == null ? null : Bukkit.getPlayer(owner);
        for (var ext : session.players()) {
            Player victim = ext.player();
            if (!victim.isOnline() || victim.isDead() || session.teamOf(victim.getUniqueId()) == null) {
                continue;
            }
            if (victim.getWorld() != center.getWorld()) {
                continue;
            }
            double distance = victim.getLocation().distance(center);
            if (distance > BOMB_DAMAGE_RADIUS) {
                continue;
            }
            double ratio = distance / BOMB_DAMAGE_RADIUS;
            double damage = Math.max(BOMB_DAMAGE_EDGE,
                    BOMB_DAMAGE_CENTER - (BOMB_DAMAGE_CENTER - BOMB_DAMAGE_EDGE) * ratio);
            session.markWeapon(victim.getUniqueId(), "炸弹");
            session.markDamaged(victim.getUniqueId());
            victim.setNoDamageTicks(0);
            if (attacker != null) {
                victim.damage(damage, attacker);
            } else {
                victim.damage(damage);
            }
        }
    }

    // ------------------------------------------------------------------
    // 丢失/退出/掉落
    // ------------------------------------------------------------------

    /**
     * 携带者掉线：按 02 §5.4 在其位置生成带包尸体；位置不可用则随机给存活进攻方。
     * 由 McgoQuitStrategy 在删物品前调用。
     */
    public void onCarrierQuit(Player player) {
        MatchSession session = sessionOf(player);
        if (session == null || !session.isDefuse()) {
            return;
        }
        boolean live = session.phase() == MatchPhase.LIVE;
        if (!live && session.phase() != MatchPhase.PREP && session.phase() != MatchPhase.OVERTIME_PREP) {
            return;
        }
        if (!isBomb(player.getInventory().getItem(4))) {
            return;
        }
        player.getInventory().setItem(4, null);
        boolean placed = false;
        if (live && plugin.corpseService() != null && player.getWorld() != null) {
            placed = plugin.corpseService().spawnBombCorpse(player, player.getLocation(), session);
        }
        if (!placed) {
            for (var ext : session.players()) {
                Player candidate = ext.player();
                if (!candidate.getUniqueId().equals(player.getUniqueId())
                        && session.teamOf(candidate.getUniqueId()) == session.attackTeam()
                        && !session.isDead(candidate.getUniqueId()) && !candidate.isDead()) {
                    candidate.getInventory().setItem(4, bombItem());
                    candidate.sendMessage(Component.text("携带者离开，炸弹转交给你。", NamedTextColor.RED));
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        MatchSession session = sessionOf(event.getPlayer());
        if (session == null) {
            return;
        }
        ItemStack stack = event.getItemDrop().getItemStack();
        if (isBomb(stack) || isPlaceholder(stack) || isKit(stack)) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("这个物品不能丢弃", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (sessionOf(player) == null) {
            return;
        }
        for (ItemStack stack : event.getNewItems().values()) {
            if (isBomb(stack) || isPlaceholder(stack) || isKit(stack)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        MatchSession session = sessionOf(player);
        if (session == null) {
            return;
        }
        if (isBomb(event.getCurrentItem()) || isPlaceholder(event.getCurrentItem())
                || isKit(event.getCurrentItem()) || isBomb(event.getCursor())
                || isPlaceholder(event.getCursor()) || isKit(event.getCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (plantPlayer != null && plantPlayer.getUniqueId().equals(player.getUniqueId())) {
            cancelPlant();
        }
        if (defusePlayer != null && defusePlayer.getUniqueId().equals(player.getUniqueId())) {
            cancelDefuse();
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (plantPlayer != null && plantPlayer.getUniqueId().equals(player.getUniqueId()) && plantTask != null) {
            cancelPlant("受伤，安放被打断");
        }
        if (defusePlayer != null && defusePlayer.getUniqueId().equals(player.getUniqueId()) && defuseTask != null) {
            cancelDefuse("受伤，拆弹被打断");
        }
    }

    // ------------------------------------------------------------------
    // 计时/清理
    // ------------------------------------------------------------------

    private void startBombTimer(MatchSession session) {
        stopBombTimer();
        bombTicks = BOMB_FUSE_TICKS;
        bossBar = BossBar.bossBar(Component.text("炸弹  " + (bombTicks / 20) + "s", NamedTextColor.RED),
                1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        bossBarSession = session;
        for (var p : session.players()) {
            p.player().showBossBar(bossBar);
        }
        bombTimerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (bombTicks <= 0) {
                stopBombTimer();
                return;
            }
            bombTicks--;
            session.setBombSecondsLeft((bombTicks + 19) / 20);
            if (bossBar != null) {
                bossBar.progress(Math.max(0f, bombTicks / (float) BOMB_FUSE_TICKS));
                if (bombTicks % 5 == 0) {
                    bossBar.name(Component.text("炸弹将在 " + (bombTicks / 20) + "s 后爆炸",
                            NamedTextColor.RED));
                }
            }
            int interval = beepInterval(bombTicks);
            if (bombTicks % interval == 0) {
                for (var p : session.players()) {
                    p.player().playSound(p.player().getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER,
                            0.8f, bombTicks < 200 ? 1.6f : 1.0f);
                }
            }
        }, 1L, 1L);
    }

    /** 02 §5.5：剩余 >20s 每 20t、>10s 15t、>8s 10t、>6s 8t、>4s 6t、>2s 4t、否则 2t。 */
    private int beepInterval(int ticksLeft) {
        int seconds = ticksLeft / 20;
        if (seconds > 20) {
            return 20;
        }
        if (seconds > 10) {
            return 15;
        }
        if (seconds > 8) {
            return 10;
        }
        if (seconds > 6) {
            return 8;
        }
        if (seconds > 4) {
            return 6;
        }
        if (seconds > 2) {
            return 4;
        }
        return 2;
    }

    private void stopBombTimer() {
        if (bombTimerTask != null) {
            bombTimerTask.cancel();
            bombTimerTask = null;
        }
        if (bossBar != null) {
            MatchSession session = bossBarSession;
            if (session != null) {
                for (var p : session.players()) {
                    p.player().hideBossBar(bossBar);
                }
            }
            bossBar = null;
        }
        bossBarSession = null;
    }

    /** 删除玩家身上的炸弹/占位符/拆弹器（退出/结束，避免带出对局）。 */
    public void removeItems(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (isBomb(stack) || isPlaceholder(stack) || isKit(stack)) {
                inventory.setItem(slot, null);
            }
        }
        ItemStack offhand = inventory.getItemInOffHand();
        if (isBomb(offhand) || isPlaceholder(offhand) || isKit(offhand)) {
            inventory.setItemInOffHand(null);
        }
    }

    /**
     * 清理本局炸弹/占位符/拆弹器与任务。
     * 只清理属于 {@code session} 的状态，避免多房间时误删别的局。
     */
    public void cleanup(MatchSession session) {
        if (plantSession != null && (session == null || plantSession == session)) {
            cancelPlant();
        }
        if (defuseSession != null && (session == null || defuseSession == session)) {
            cancelDefuse();
        }
        if (bombSession != null && (session == null || bombSession == session)) {
            stopBombTimer();
            if (bombEntity != null) {
                var entity = Bukkit.getEntity(bombEntity);
                if (entity != null) {
                    entity.remove();
                }
            }
            bombEntity = null;
            bombSession = null;
            planter = null;
        }
        if (session != null) {
            session.setBombPlanted(false);
            session.setBombSecondsLeft(0);
            for (var player : session.players()) {
                ItemStack slot = player.player().getInventory().getItem(4);
                if (isBomb(slot) || isPlaceholder(slot) || isKit(slot)) {
                    player.player().getInventory().setItem(4, null);
                }
            }
        }
    }

    private MatchSession sessionOf(Player player) {
        var game = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
        return game instanceof McGOGame mcgo ? mcgo.session() : null;
    }
}
