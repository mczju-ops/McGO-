package io.mczju.mcgo.game.supply;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.AbstractGame;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.MatchSession;
import io.mczju.mcgo.map.RoomBindingService;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 补给子系统（docs/design/13 §2.4）：
 * 在房间绑定的 {@code supply} 点上生成「氧化铜箱子」展示实体，玩家走到 1.5 格内自动拾取。
 *
 * <p>安全约定：
 * <ul>
 *   <li>实体全部带 {@code mcgo:supply} PDC 并登记 {@link SupplyLedger}，**只按 UUID 删自己的实体**；</li>
 *   <li>重启兜底只在「已绑定的补给点 ±4 格 + PDC」范围内扫，绝不按世界/类型批量删；</li>
 *   <li>拾取判定只遍历**本局玩家**，不扫世界。</li>
 * </ul>
 *
 * <p>当前阶段（0014）：只做「点位 → 生成 → 走近拾取 → 超时/回合/关服清理」的闭环，
 * 由 {@code /mcgoop supply test} 手动触发；生化/幽灵的自动刷新由 0015/0016 调 {@link #spawnWave}。
 */
public final class SupplyService {

    /** 谁可以捡；AI: 0015 生化用 HUMAN，0016 幽灵用 DEFENDER。 */
    public enum Audience {
        ANY,
        /** 只有生化的人类能捡（僵尸走过不触发）。 */
        HUMAN,
        /** 只有幽灵的防守方能捡。 */
        DEFENDER,
        /** 只有进攻方能捡（爆破/幽灵掉落的炸弹补给）。 */
        ATTACKER
    }

    /** 一个补给箱：两个展示实体 + 内容 + 过期 tick + 所在方块。 */
    public record Crate(String room, int batch, UUID displayId, UUID textId,
                        ItemStack item, String label, long expireTick, Audience audience,
                        int blockX, int blockY, int blockZ) {
    }

    private final McGOPlugin plugin;
    private final NamespacedKey supplyKey;
    private final NamespacedKey armorKey;
    private final SupplyLedger ledger = new SupplyLedger();
    /** 房间 → 当前箱子。 */
    private final Map<String, List<Crate>> byRoom = new ConcurrentHashMap<>();
    /** 暂时删不掉的实体（区块未加载），每秒重试。 */
    private final List<UUID> pending = new ArrayList<>();
    private BukkitTask task;

    public SupplyService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.supplyKey = new NamespacedKey(plugin, "supply");
        this.armorKey = new NamespacedKey(plugin, "supply_armor");
    }

    public void start() {
        if (task != null) {
            return;
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
        // 重启兜底：5 秒后扫一次已绑定的补给点（只扫已加载区块，±4 格 + PDC 归属）。
        Bukkit.getScheduler().runTaskLater(plugin, this::sweepLoaded, 100L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        cleanupAll();
    }

    public SupplyLedger ledger() {
        return ledger;
    }

    public int spawnWave(String room, int count) {
        return spawnWave(room, count, Audience.ANY);
    }

    /**
     * 在一个房间刷一批补给。
     *
     * @param count    最多刷几个（从已绑定的 supply 点里随机取，不重复）
     * @param audience 谁能捡
     * @return 实际生成数量
     */
    public int spawnWave(String room, int count, Audience audience) {
        return spawnWave(room, count, audience, 20 * 30);
    }

    /**
     * @param ttlTicks 存活 tick；{@code <= 0} 表示存活到本回合结束（幽灵：整回合不消失）
     */
    public int spawnWave(String room, int count, Audience audience, int ttlTicks) {
        if (room == null || count <= 0) {
            return 0;
        }
        RoomBindingService.Binding binding = plugin.roomBindings() == null
                ? null : plugin.roomBindings().get(room);
        if (binding == null) {
            return 0;
        }
        List<Location> points = new ArrayList<>(binding.spawns("supply"));
        if (points.isEmpty()) {
            return 0;
        }
        int amount = Math.min(count, points.size());
        List<Integer> picked = SupplyPicker.pickIndices(points.size(), amount);
        List<Crate> crates = byRoom.computeIfAbsent(room, key -> new ArrayList<>());
        int batch = nextBatch(room);
        long expire = ttlTicks <= 0 ? Long.MAX_VALUE / 4 : Bukkit.getCurrentTick() + ttlTicks;
        int spawned = 0;
        for (int index : picked) {
            Location point = points.get(index);
            World world = point.getWorld();
            if (world == null || !world.isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4)) {
                // 区块没加载就不生成（不为补给主动加载区块）。
                continue;
            }
            ItemStack item = randomItem(room, audience);
            if (item == null) {
                continue;
            }
            String label = labelOf(item);
            if (createCrate(room, batch, point, item, label, expire, audience, crates)) {
                spawned++;
            }
        }
        if (spawned > 0) {
            MatchSession session = sessionOf(room);
            if (session != null) {
                Component notice = Component.text("补给已发放", NamedTextColor.AQUA);
                for (var ext : session.players()) {
                    if (ext.player() != null && ext.player().isOnline()) {
                        ext.player().sendMessage(notice);
                    }
                }
            }
        }
        return spawned;
    }

    /**
     * 在指定位置直接生成一个补给箱（爆破/幽灵掉落的炸弹改走补给，能从箱子里捡回来）。
     *
     * @return 是否生成成功（区块未加载会失败，调用方需回退）
     */
    public boolean spawnAt(String room, Location point, ItemStack item, Audience audience) {
        if (room == null || point == null || item == null || point.getWorld() == null) {
            return false;
        }
        World world = point.getWorld();
        if (!world.isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4)) {
            return false;
        }
        List<Crate> crates = byRoom.computeIfAbsent(room, key -> new ArrayList<>());
        return createCrate(room, nextBatch(room), point, item, labelOf(item),
                Long.MAX_VALUE / 4, audience, crates);
    }

    private boolean createCrate(String room, int batch, Location point, ItemStack item, String label,
                                long expire, Audience audience, List<Crate> crates) {
        World world = point.getWorld();
        if (world == null) {
            return false;
        }
        // BlockDisplay 的锚点是方块**最小角**（0,0,0），不是中心：
        // 实体放在点位坐标（方块中心）会偏半格，看起来像「一个角钉在中心」。
        int[] corner = SupplyAnchor.cornerOf(point.getX(), point.getY(), point.getZ());
        int bx = corner[0];
        int by = corner[1];
        int bz = corner[2];
        Location blockCorner = new Location(world, bx, by, bz);
        String tag = room + "|" + batch;
        BlockDisplay display = world.spawn(blockCorner, BlockDisplay.class, entity -> {
            entity.setBlock(crateBlock());
            // 固定朝向：不跟着玩家转（Y/Z 都不转）。
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setPersistent(false);
            entity.getPersistentDataContainer().set(supplyKey, PersistentDataType.STRING, tag);
        });
        Location textAnchor = new Location(world, bx + 0.5, by + SupplyAnchor.TEXT_HEIGHT, bz + 0.5);
        TextDisplay text = world.spawn(textAnchor, TextDisplay.class, entity -> {
            entity.text(Component.text(label, NamedTextColor.AQUA));
            // 文字只绕 Y 轴面向玩家，不上下倾斜。
            entity.setBillboard(Display.Billboard.VERTICAL);
            entity.setPersistent(false);
            entity.getPersistentDataContainer().set(supplyKey, PersistentDataType.STRING, tag);
        });
        crates.add(new Crate(room, batch, display.getUniqueId(), text.getUniqueId(),
                item, label, expire, audience, bx, by, bz));
        ledger.register(display.getUniqueId(), tag);
        ledger.register(text.getUniqueId(), tag);
        return true;
    }

    /** 删掉某房间的所有补给箱（回合结束 / 对局结束 / 中止）。 */
    public int cleanup(String room) {
        List<Crate> crates = byRoom.remove(room);
        if (crates == null) {
            return 0;
        }
        int removed = 0;
        for (Crate crate : crates) {
            removed += removeEntity(crate.displayId());
            removed += removeEntity(crate.textId());
        }
        return removed;
    }

    public void cleanupAll() {
        int removed = 0;
        for (String room : new ArrayList<>(byRoom.keySet())) {
            removed += cleanup(room);
        }
        pending.clear();
        ledger.clear();
        if (removed > 0) {
            plugin.getLogger().info("补给清理：删除 " + removed + " 个展示实体");
        }
    }

    public int activeCrates() {
        return byRoom.values().stream().mapToInt(List::size).sum();
    }

    // ------------------------------------------------------------------

    private void tick() {
        long now = Bukkit.getCurrentTick();
        for (Map.Entry<String, List<Crate>> entry : byRoom.entrySet()) {
            List<Crate> crates = entry.getValue();
            MatchSession session = sessionOf(entry.getKey());
            for (Crate crate : new ArrayList<>(crates)) {
                if (now >= crate.expireTick()) {
                    removeCrate(crates, crate);
                    continue;
                }
                if (session == null) {
                    continue;
                }
                Player picker = findPicker(session, crate);
                if (picker != null) {
                    give(picker, crate, session);
                    removeCrate(crates, crate);
                }
            }
        }
        retryPending();
    }

    private Player findPicker(MatchSession session, Crate crate) {
        // 只有「脚踩在绑定那一格」才拾取（不再用 1.5 格半径，否则隔着一格也能捡）。
        for (var ext : session.players()) {
            Player player = ext.player();
            if (player == null || !player.isOnline() || player.isDead()) {
                continue;
            }
            if (!allowed(session, crate.audience(), player.getUniqueId())) {
                continue;
            }
            // 幽灵：已经有主武器的防守方不能捡（5 人 5 份，多捡会让别人没枪）。
            if (crate.audience() == Audience.DEFENDER && hasPrimaryWeapon(player)) {
                continue;
            }
            Location feet = player.getLocation();
            if (SupplyAnchor.isStandingOn(feet.getX(), feet.getY(), feet.getZ(),
                    crate.blockX(), crate.blockY(), crate.blockZ())) {
                return player;
            }
        }
        return null;
    }

    /** 阵营过滤：生化只有人类能捡；幽灵只有防守方能捡。 */
    private boolean allowed(MatchSession session, Audience audience, UUID uuid) {
        return switch (audience) {
            case ANY -> true;
            case HUMAN -> session.isBio() && !session.isZombie(uuid) && !session.isBioEliminated(uuid);
            case DEFENDER -> session.isGhost() && !session.isAttacker(uuid);
            case ATTACKER -> session.isDefuse() && session.isAttacker(uuid);
        };
    }

    /** 1 号槽是否已经有「主武器」（手枪不算；幽灵补给用：有步枪/霰弹等就拒绝拾取）。 */
    private boolean hasPrimaryWeapon(Player player) {
        var items = plugin.weaponService() == null ? null : plugin.weaponService().items();
        if (items == null || plugin.weapons() == null) {
            return false;
        }
        ItemStack main = player.getInventory().getItem(0);
        if (!items.isWeapon(main)) {
            return false;
        }
        WeaponSpec spec = plugin.weapons().weapon(items.weaponId(main));
        return spec != null && !"PISTOL".equalsIgnoreCase(spec.category());
    }

    private void give(Player player, Crate crate, MatchSession session) {
        ItemStack item = crate.item().clone();
        // 防弹衣：不进背包，直接给吸收（甲 II = 12 点），并刷新 MAX_ABSORPTION。
        if (item.hasItemMeta()) {
            Integer armor = item.getItemMeta().getPersistentDataContainer()
                    .get(armorKey, PersistentDataType.INTEGER);
            if (armor != null) {
                session.setArmor(player.getUniqueId(), armor);
                session.refreshArmor(player);
                player.sendActionBar(Component.text("拾取：" + crate.label(), NamedTextColor.AQUA));
                player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.4f);
                return;
            }
        }
        var items = plugin.weaponService() == null ? null : plugin.weaponService().items();
        if (items != null && items.isWeapon(item)) {
            // 生化/幽灵都是「换主武器」：直接替换 1 号槽，旧枪删除（不掉落）。
            player.getInventory().setItem(0, item);
        } else if (plugin.bombService() != null && plugin.bombService().isBomb(item)) {
            // 掉落的炸弹捡回来要回 5 号槽，才能继续下包。
            player.getInventory().setItem(4, item);
        } else if (plugin.grenades() != null && plugin.grenades().type(item) != null) {
            // 手雷固定进 4 号槽（同种叠加）。
            player.getInventory().setItem(3, item);
        } else {
            player.getInventory().addItem(item);
        }
        player.sendActionBar(Component.text("拾取：" + crate.label(), NamedTextColor.AQUA));
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.4f);
    }

    private void removeCrate(List<Crate> crates, Crate crate) {
        crates.remove(crate);
        int removed = removeEntity(crate.displayId()) + removeEntity(crate.textId());
        if (removed < 2) {
            // 有实体没删掉：留给 pending 重试，宁可多试也不留残骸。
            pending.add(crate.displayId());
            pending.add(crate.textId());
        }
    }

    private int removeEntity(UUID uuid) {
        Entity entity = Bukkit.getEntity(uuid);
        if (entity == null) {
            return 0;
        }
        entity.remove();
        ledger.unregister(uuid);
        return 1;
    }

    private void retryPending() {
        if (pending.isEmpty()) {
            return;
        }
        for (UUID uuid : new ArrayList<>(pending)) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) {
                entity.remove();
                pending.remove(uuid);
                ledger.unregister(uuid);
            }
        }
        if (pending.size() > 100) {
            plugin.getLogger().warning("补给箱有 " + pending.size() + " 个实体删不掉，检查区块加载状态");
            pending.clear();
        }
    }

    /** 重启兜底：已绑定补给点 ±4 格 + PDC 归属，只删自己的展示实体。 */
    public int sweepLoaded() {
        if (plugin.roomBindings() == null) {
            return 0;
        }
        int removed = 0;
        for (String room : plugin.roomBindings().rooms()) {
            RoomBindingService.Binding binding = plugin.roomBindings().get(room);
            if (binding == null) {
                continue;
            }
            for (Location point : binding.spawns("supply")) {
                World world = point.getWorld();
                if (world == null || !world.isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4)) {
                    continue;
                }
                for (Entity entity : point.getNearbyEntities(4, 4, 4)) {
                    if (entity.getPersistentDataContainer().has(supplyKey, PersistentDataType.STRING)) {
                        entity.remove();
                        removed++;
                    }
                }
            }
        }
        if (removed > 0) {
            plugin.getLogger().info("补给兜底清理：删除 " + removed + " 个残留展示实体");
        }
        return removed;
    }

    private MatchSession sessionOf(String room) {
        AbstractGame game = MCZJUGameCore.getGameManager().getGame(McGOGame.ID, room);
        if (game instanceof McGOGame mcgo && mcgo.session() != null) {
            return mcgo.session();
        }
        // 兜底：按在线玩家自己的 game 反查（避免房间/游戏实例不是同一个对象时所有箱子都捡不了）。
        for (Player player : Bukkit.getOnlinePlayers()) {
            AbstractGame playerGame = new com.github.mczjuops.mczjugamecore.player.PlayerExt(player).getGame();
            if (playerGame instanceof McGOGame mcgo && mcgo.getGameRoom() != null
                    && room.equals(mcgo.getGameRoom().getRoomName()) && mcgo.session() != null) {
                return mcgo.session();
            }
        }
        return null;
    }

    private int nextBatch(String room) {
        List<Crate> crates = byRoom.get(room);
        return crates == null ? 1 : crates.stream().mapToInt(Crate::batch).max().orElse(0) + 1;
    }

    private BlockData crateBlock() {
        for (String name : new String[]{"OXIDIZED_COPPER_CHEST", "COPPER_CHEST", "CHEST"}) {
            Material material = Material.matchMaterial(name);
            if (material != null && material.isBlock()) {
                return material.createBlockData();
            }
        }
        return Material.CHEST.createBlockData();
    }

    private ItemStack randomItem(String room, Audience audience) {
        if (plugin.weapons() == null || plugin.weaponService() == null) {
            return null;
        }
        // 幽灵补给：magma1014 / evoker8 / him416c / bridgekeeper / nether（13 §4.5）。
        if (audience == Audience.DEFENDER) {
            List<WeaponSpec> ghostPool = new ArrayList<>();
            for (String id : new String[]{"magma1014", "evoker8", "him416c", "bridgekeeper", "nether"}) {
                WeaponSpec spec = plugin.weapons().weapon(id);
                if (spec != null) {
                    ghostPool.add(spec);
                }
            }
            if (ghostPool.isEmpty()) {
                return null;
            }
            WeaponSpec spec = ghostPool.get(
                    java.util.concurrent.ThreadLocalRandom.current().nextInt(ghostPool.size()));
            // 幽灵补给枪：满弹匣 + 1 个弹匣备弹（总 2 匣）。
            return plugin.weaponService().items().createGhostWeapon(spec);
        }
        // 生化补给池（13 §3.8 权重）：quartz20 / creeper20 / mace15 / awither10 /
        // bridgekeeper10 / evoker8 10 / 生化手雷15 / 防弹衣 II 10（总权重 110）。
        String[] ids = {"quartz191", "creeper47", "mace1", "awither", "bridgekeeper", "evoker8",
                "bio_grenade", "armor2"};
        int[] weights = {20, 20, 15, 10, 10, 10, 15, 10};
        int pick = SupplyWeights.pick(weights, java.util.concurrent.ThreadLocalRandom.current()
                .nextInt(SupplyWeights.total(weights)));
        String id = ids[pick];
        if ("bio_grenade".equals(id)) {
            return plugin.grenades() == null ? null
                    : plugin.grenades().item(io.mczju.mcgo.game.GrenadeService.Type.BIO, 2);
        }
        if ("armor2".equals(id)) {
            return armorItem();
        }
        WeaponSpec spec = plugin.weapons().weapon(id);
        if (spec == null) {
            return null;
        }
        return plugin.weaponService().items().createWeapon(spec, spec.magazine(), false);
    }

    /** 防弹衣 II：拾取时不进背包，直接给吸收 III（12 点）。 */
    private ItemStack armorItem() {
        ItemStack stack = new ItemStack(Material.IRON_CHESTPLATE);
        var meta = stack.getItemMeta();
        meta.displayName(Component.text("防弹衣 II", NamedTextColor.AQUA)
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(java.util.List.of(Component.text("拾取后立刻获得吸收 III", NamedTextColor.GRAY)
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES,
                org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(armorKey, PersistentDataType.INTEGER, 2);
        stack.setItemMeta(meta);
        return stack;
    }

    private String labelOf(ItemStack item) {
        if (item.getItemMeta() != null && item.getItemMeta().hasDisplayName()) {
            return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(item.getItemMeta().displayName());
        }
        return item.getType().name();
    }
}
