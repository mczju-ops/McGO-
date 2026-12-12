package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.GameState;
import com.github.mczjuops.mczjugamecore.game.kit.hud.Sidebar;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.config.Messages;
import io.mczju.mcgo.combat.DamageKind;
import io.mczju.mcgo.game.mode.Mode;
import io.mczju.mcgo.player.McGOPlayerData;
import io.mczju.mcgo.ui.GameMenu;
import io.mczju.mcgo.weapon.WeaponSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 一局 McGO 的会话层：房间参数 + 阶段 + 队伍 + 房主 + 侧边栏 + 爆破回合。
 *
 * <p>M4 定稿后的阶段：
 * <pre>
 * 爆破：PREP(20s) → LIVE(115s) → ROUND_END(8s) → PREP …（半场只换攻防，无额外等待）
 *       双方各 winRounds-1 胜 → OVERTIME_PREP(15s) → LIVE → ENDED
 * 死斗：LIVE（无时限/无结算）
 * TDM ：COUNTDOWN(10s) → LIVE(10min) → ENDED
 * </pre>
 * 所有方法都必须在主线程调用。
 */
public final class MatchSession {

    private static final int DEFUSE_BUY_SECONDS = 20;
    private static final int ROUND_END_SECONDS = 8;
    private static final int OVERTIME_PREP_SECONDS = 15;
    private static final int MATCH_END_SECONDS = 15;
    private static final int TDM_SECONDS = 10 * 60;

    private final McGOGame game;
    private final McGORoom room;
    /** 队伍模型交给 MGC 的 TeamSession；这里只保留 GameTeam 与映射。 */
    private final com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam redTeam =
            new com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam("red", "红队",
                    NamedTextColor.RED, org.bukkit.Material.RED_CONCRETE);
    private final com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam blueTeam =
            new com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam("blue", "蓝队",
                    NamedTextColor.BLUE, org.bukkit.Material.BLUE_CONCRETE);
    private com.github.mczjuops.mczjugamecore.game.kit.team.TeamSession teamSession;
    /** 爆破开局时锁定的队伍归属；半场只换攻防，绝不改这里。 */
    private final Map<UUID, TeamColor> lockedTeams = new HashMap<>();
    private final Set<UUID> ready = new HashSet<>();
    private final Set<UUID> left = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, Integer> deaths = new HashMap<>();
    private final Map<UUID, Integer> money = new HashMap<>();
    private final Set<UUID> kits = new HashSet<>();
    private final Map<UUID, Integer> armorLevel = new HashMap<>();
    private final Set<UUID> dead = new HashSet<>();
    /** 最近一次击杀使用的武器/爆炸物，供自定义击杀播报读取。 */
    private final Map<UUID, String> lastWeapon = new HashMap<>();
    private final Set<UUID> headshotVictims = new HashSet<>();
    /** 最近受伤 tick；FFA 脱战 8s 后的呼吸回血。 */
    private final Map<UUID, Integer> lastDamageTick = new HashMap<>();
    private final Map<UUID, Integer> nextBreathHealTick = new HashMap<>();
    /** FFA/TDM 已在等待区、正在选枪的玩家；此状态不能开火/被命中。 */
    private final Set<UUID> awaitingLoadout = new HashSet<>();
    /** 上次确认的武器；关闭选枪界面时用它兜底，没有则用默认手枪。 */
    private final Map<UUID, String> lastLoadout = new HashMap<>();
    private final Map<UUID, Integer> loadoutDeadline = new HashMap<>();
    /** 出生保护到期 tick；只挡伤害，不用无敌标记（避免落盘/外泄）。 */
    private final Map<UUID, Integer> spawnProtectionUntil = new HashMap<>();
    /** 爆破中途加入的观战者；下一回合准备时转正（02 §6）。 */
    private final Set<UUID> spectators = new HashSet<>();
    /** 生化：僵尸阵营 / 本回合永久出局。 */
    private final Set<UUID> bioZombies = new HashSet<>();
    private final Set<UUID> bioEliminated = new HashSet<>();
    private BukkitTask bioTask;
    private int bioSecondsLeft;
    /** 本回合开局人类数（暴走阈值用）。 */
    private int bioInitialHumans;
    /** 本回合是否已经发过暴走强化剂。 */
    private boolean bioBerserkGiven;
    /** 本局开局的玩家名单（UUID → 名字）：出局/旁观后 MGC 的 getPlayers 可能少人，结算要用这份快照。 */
    private final Map<UUID, String> matchRoster = new HashMap<>();
    /** 侧边栏标题在创建时写死，记录它对应的模式，模式一变就重建。 */
    private final Map<UUID, Mode> sidebarModes = new HashMap<>();
    /** 本回合已经进过地图的玩家（用于「剩 10 秒不要再传送一次」）。 */
    private final Set<UUID> bioEntered = new HashSet<>();
    private final Map<TeamColor, Integer> teamKills = new HashMap<>();
    private final Map<UUID, Sidebar> sidebars = new HashMap<>();
    private final Map<UUID, List<Component>> sidebarLines = new HashMap<>();
    /** 生化积分（其他模式不用；由 0015 写入）。 */
    private final Map<UUID, Integer> points = new HashMap<>();
    /** Tab 行签名缓存：只有变化才重发 playerListName。 */
    private final Map<UUID, String> tabCache = new HashMap<>();
    private final NameTagService nameTags = new NameTagService();
    private boolean nameTagsDirty = true;
    private final Map<UUID, PlayerSnapshot> snapshots = new HashMap<>();
    /** FFA 在线计费锚点（tick）；每满 3 分钟发一次。 */
    private final Map<UUID, Long> ffaAnchor = new HashMap<>();
    private final Random random = new Random();
    private BukkitTask ffaRewardTask;

    private MatchPhase phase = MatchPhase.WAITING;
    /** 本局的模式枚举（构造时由房间字符串解析，写错直接抛错）。 */
    private Mode modeType;
    private UUID owner;
    private boolean transferSelecting;
    private int countdownSeconds = 10;

    private BukkitTask countdownTask;
    private BukkitTask sidebarTask;
    private BukkitTask tabTask;
    private BukkitTask matchEndTask;
    private BukkitTask roundTask;
    private int roundNumber = 1;
    private int redWins;
    private int blueWins;
    private boolean halfSwapped;
    private TeamColor attackTeam = TeamColor.RED;
    private boolean bombPlanted;
    private int redRewardRound = 1;
    private int blueRewardRound = 1;

    /** 当前 PREP/ROUND_END 的结束 tick；侧边栏倒计时用。 */
    private long phaseDeadlineTick;
    /** 当前 LIVE 的结束 tick；已下包后侧边栏改用炸弹倒计时。 */
    private long roundDeadlineTick;
    /** 炸弹剩余秒数，由 BombService 每秒回写。 */
    private int bombSecondsLeft;

    private record PlayerSnapshot(double health, int food, float saturation,
                                  double absorption, GameMode gameMode, double maxAbsorption,
                                  PotionEffect speed, PotionEffect nightVision,
                                  PotionEffect absorptionEffect) {
    }

    public MatchSession(McGOGame game, McGORoom room) {
        this.game = game;
        this.room = room;
        // 房间模式是字符串（MGC 字段限制），在这里一次性解析成枚举；
        // 写错模式直接抛错，避免 1.0 那种「静默落回 TDM」的排查地狱。
        this.modeType = Mode.fromRoomValue(room.mode);
    }

    public McGOGame game() {
        return game;
    }

    public McGORoom room() {
        return room;
    }

    public MatchPhase phase() {
        return phase;
    }

    public String mode() {
        return modeType.name();
    }

    /** 模式枚举真值；新代码一律用它，不要再比 {@link #mode()} 的字符串。 */
    public Mode modeType() {
        return modeType;
    }

    public boolean isFfa() {
        return modeType == Mode.FFA;
    }

    public boolean isTdm() {
        return modeType == Mode.TDM;
    }

    /**
     * 爆破与幽灵共用同一套回合骨架（PREP → LIVE → 下包/拆包 → ROUND_END → 半场交换）。
     * 幽灵只在装备、隐身、补给上有差异，所以这里把 GHOST 也算作「爆破形态」。
     */
    public boolean isDefuse() {
        return modeType == Mode.DEFUSE || modeType == Mode.GHOST;
    }

    public boolean isGhost() {
        return modeType == Mode.GHOST;
    }

    /** 本回合是否为进攻侧（只跟 attackTeam 有关，与红蓝队颜色解耦）。 */
    public boolean isAttacker(UUID uuid) {
        TeamColor team = teamOf(uuid);
        return team != null && team == attackTeam;
    }

    public boolean canBuy() {
        return switch (modeType.buyPolicy()) {
            case FREE -> phase == MatchPhase.LIVE;
            case ROUND_ECONOMY, BUDGET -> phase == MatchPhase.PREP || phase == MatchPhase.OVERTIME_PREP;
            case NONE -> false;
        };
    }

    /** FFA/TDM 的购买界面金币无限。 */
    public boolean infiniteMoney() {
        return modeType.buyPolicy() == Mode.BuyPolicy.FREE;
    }

    public TeamColor attackTeam() {
        return attackTeam;
    }

    public boolean bombPlanted() {
        return bombPlanted;
    }

    public void setBombPlanted(boolean value) {
        this.bombPlanted = value;
    }

    public void setBombSecondsLeft(int seconds) {
        this.bombSecondsLeft = Math.max(0, seconds);
    }

    public int killsOf(UUID uuid) {
        return kills.getOrDefault(uuid, 0);
    }

    public int deathsOf(UUID uuid) {
        return deaths.getOrDefault(uuid, 0);
    }

    /** 生化积分（其他模式恒 0）。 */
    public int pointsOf(UUID uuid) {
        return points.getOrDefault(uuid, 0);
    }

    public void addPoint(UUID uuid, int delta) {
        points.merge(uuid, delta, Integer::sum);
    }

    public int teamKills(TeamColor team) {
        return teamKills.getOrDefault(team, 0);
    }

    public void markDead(UUID uuid) {
        dead.add(uuid);
    }

    public boolean isDead(UUID uuid) {
        return dead.contains(uuid);
    }

    public boolean isAwaitingLoadout(UUID uuid) {
        return awaitingLoadout.contains(uuid);
    }

    private void markAwaitingLoadout(UUID uuid) {
        awaitingLoadout.add(uuid);
        loadoutDeadline.put(uuid, Bukkit.getCurrentTick() + 30 * 20);
    }

    public void markWeapon(UUID victim, String weapon) {
        if (victim != null && weapon != null && !weapon.isBlank()) {
            lastWeapon.put(victim, weapon);
        }
    }

    public String weaponOf(UUID victim) {
        return lastWeapon.get(victim);
    }

    public void markDamaged(UUID uuid) {
        if (uuid == null) {
            return;
        }
        int now = Bukkit.getCurrentTick();
        lastDamageTick.put(uuid, now);
        nextBreathHealTick.remove(uuid);
    }

    /** 死亡/进入局内时重置呼吸回血计时。 */
    private void resetBreath(UUID uuid) {
        int now = Bukkit.getCurrentTick();
        lastDamageTick.put(uuid, now);
        nextBreathHealTick.remove(uuid);
    }

    /**
     * 锁饥饿 + 仅 FFA 呼吸回血。
     * 所有模式食物锁 20/5/0；自然回血由 PlayerSurvivalListener 拦截。
     * FFA：脱战 8s 后每 2.5s 回 1 HP（对齐 ACP 的 Regeneration I 节奏）。
     */
    private void tickSurvival(long nowTick) {
        if (players().isEmpty()) {
            return;
        }
        for (PlayerExt ext : players()) {
            Player player = ext.player();
            if (!player.isOnline() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            player.setFoodLevel(20);
            player.setSaturation(5f);
            player.setExhaustion(0f);
            if (!isFfa() || phase != MatchPhase.LIVE || dead.contains(player.getUniqueId())
                    || awaitingLoadout.contains(player.getUniqueId())) {
                continue;
            }
            int lastDamage = lastDamageTick.getOrDefault(player.getUniqueId(), (int) nowTick);
            if (nowTick - lastDamage < 8 * 20L) {
                continue;
            }
            double max = player.getAttribute(Attribute.MAX_HEALTH) == null ? 20.0
                    : player.getAttribute(Attribute.MAX_HEALTH).getValue();
            if (player.getHealth() >= max) {
                continue;
            }
            int next = nextBreathHealTick.getOrDefault(player.getUniqueId(), (int) nowTick);
            if (nowTick >= next) {
                player.setHealth(Math.min(max, player.getHealth() + 1.0));
                nextBreathHealTick.put(player.getUniqueId(), (int) nowTick + 50);
            }
        }
    }

    public void markHeadshot(UUID victim) {
        if (victim != null) {
            headshotVictims.add(victim);
        }
    }

    public boolean consumeHeadshot(UUID victim) {
        return headshotVictims.remove(victim);
    }

    public void clearHeadshot(UUID victim) {
        headshotVictims.remove(victim);
    }

    /** 自定义击杀播报；只发给本局参与者（含观战），不显示原版“XX died”。 */
    public void broadcastKill(UUID killer, UUID victim, String weapon, boolean headshot) {
        Player victimPlayer = Bukkit.getPlayer(victim);
        String victimName = victimPlayer == null ? "玩家" : victimPlayer.getName();
        Component line;
        if (killer == null || killer.equals(victim)) {
            line = tr("kill.self")
                    .append(Component.text(victimName, NamedTextColor.WHITE))
                    .append(tr("kill.fell"));
        } else {
            Player killerPlayer = Bukkit.getPlayer(killer);
            String killerName = killerPlayer == null ? "玩家" : killerPlayer.getName();
            TeamColor killerTeam = teamOf(killer);
            TeamColor victimTeam = teamOf(victim);
            String weaponName = weapon == null || weapon.isBlank() ? trRaw("kill.unknown-weapon") : weapon;
            String icon = "小刀".equals(weaponName) ? trRaw("kill.knife-icon")
                    : (isExplosiveName(weaponName) ? trRaw("kill.explosive-icon") : "");
            Component linePart = tr("kill.prefix")
                    .append(Component.text(killerName,
                            killerTeam == null ? NamedTextColor.WHITE : killerTeam.color()))
                    .append(tr("kill.arrow"))
                    .append(Component.text(icon + weaponName, NamedTextColor.WHITE));
            if (headshot) {
                linePart = linePart.append(tr("kill.headshot"));
            }
            line = linePart.append(Component.text(" ", NamedTextColor.GRAY))
                    .append(Component.text(victimName,
                            victimTeam == null ? NamedTextColor.WHITE : victimTeam.color()));
        }
        for (PlayerExt ext : players()) {
            ext.player().sendMessage(line);
        }
        lastWeapon.remove(victim);
    }

    private boolean isExplosiveName(String weapon) {
        return weapon.contains("手雷") || weapon.contains("闪光") || weapon.contains("毒气")
                || weapon.contains("炸弹");
    }

    public void markSpawnProtected(UUID uuid, int ticks) {
        spawnProtectionUntil.put(uuid, Bukkit.getCurrentTick() + Math.max(0, ticks));
    }

    public boolean isSpawnProtected(UUID uuid) {
        Integer until = spawnProtectionUntil.get(uuid);
        if (until == null) {
            return false;
        }
        if (Bukkit.getCurrentTick() >= until) {
            spawnProtectionUntil.remove(uuid);
            return false;
        }
        return true;
    }

    /** 只有活着、已选枪、且在战斗阶段的玩家才能开火/被命中。 */
    public boolean isCombatReady(UUID uuid) {
        return phase == MatchPhase.LIVE && !dead.contains(uuid) && !awaitingLoadout.contains(uuid);
    }

    public void clearDead(UUID uuid) {
        dead.remove(uuid);
    }

    public int armorLevel(UUID uuid) {
        return armorLevel.getOrDefault(uuid, 0);
    }

    public void setArmor(UUID uuid, int level) {
        if (level <= 0) {
            armorLevel.remove(uuid);
        } else {
            armorLevel.put(uuid, Math.min(2, level));
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && isDefuse()) {
            applyAbsorptionEffect(player);
        }
    }

    public boolean hasKit(UUID uuid) {
        return kits.contains(uuid);
    }

    public void giveKit(UUID uuid) {
        kits.add(uuid);
    }

    public void removeKit(UUID uuid) {
        kits.remove(uuid);
    }

    public int moneyOf(UUID uuid) {
        return infiniteMoney() ? 999_999 : money.getOrDefault(uuid, 0);
    }

    public boolean spend(UUID uuid, int amount) {
        if (infiniteMoney()) {
            return amount >= 0;
        }
        if (amount < 0) {
            return false;
        }
        int current = moneyOf(uuid);
        if (amount == 0) {
            return true;
        }
        if (current < amount) {
            return false;
        }
        money.put(uuid, current - amount);
        return true;
    }

    public void awardPlant(UUID uuid) {
        TeamColor team = teamOf(uuid);
        int reward = team == null ? 1 : rewardRound(team);
        addMoney(uuid, EconomyRules.plantReward(reward));
        McGOPlayerData data = dataOf(uuid);
        if (data != null) {
            data.plants++;
            data.touch();
        }
    }

    public void awardDefuse(UUID uuid) {
        TeamColor team = teamOf(uuid);
        int reward = team == null ? 1 : rewardRound(team);
        addMoney(uuid, EconomyRules.defuseReward(reward));
        McGOPlayerData data = dataOf(uuid);
        if (data != null) {
            data.defuses++;
            data.touch();
        }
    }

    /** 局内转账：仅爆破、仅同队、金额必须为正；不做手续费。 */
    public boolean transferMoney(UUID from, UUID to, int amount) {
        if (!isDefuse() || amount <= 0 || from == null || to == null || from.equals(to)) {
            return false;
        }
        TeamColor fromTeam = teamOf(from);
        TeamColor toTeam = teamOf(to);
        if (fromTeam == null || fromTeam != toTeam) {
            return false;
        }
        int balance = moneyOf(from);
        if (balance < amount) {
            return false;
        }
        money.put(from, balance - amount);
        addMoney(to, amount);
        updateSidebar();
        return true;
    }

    public void addMoney(UUID uuid, int amount) {
        if (amount <= 0) {
            return;
        }
        money.put(uuid, EconomyRules.add(moneyOf(uuid), amount));
    }

    private int rewardRound(TeamColor team) {
        return team == TeamColor.RED ? redRewardRound : blueRewardRound;
    }

    private void awardRoundEconomy(TeamColor winner) {
        for (PlayerExt player : players()) {
            TeamColor team = teamOf(player.getUniqueId());
            if (team == null) {
                continue;
            }
            int reward = rewardRound(team);
            int amount = team == winner
                    ? EconomyRules.winReward(reward)
                    : EconomyRules.lossReward(reward);
            addMoney(player.getUniqueId(), amount);
        }
        redRewardRound++;
        blueRewardRound++;
    }

    private void resetHalfEconomy() {
        for (PlayerExt player : players()) {
            if (hasTeam(player.getUniqueId())) {
                money.put(player.getUniqueId(), EconomyRules.START_COINS);
            }
        }
        redRewardRound = 1;
        blueRewardRound = 1;
    }

    public UUID owner() {
        return owner;
    }

    public boolean isOwner(UUID uuid) {
        return owner != null && owner.equals(uuid);
    }

    public boolean transferSelecting() {
        return transferSelecting;
    }

    public void setTransferSelecting(boolean value) {
        if (value && phase != MatchPhase.WAITING) {
            return;
        }
        this.transferSelecting = value;
    }

    public TeamColor teamOf(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return fromGameTeam(teamSession().teamOf(uuid));
    }

    public boolean isReady(UUID uuid) {
        return ready.contains(uuid);
    }

    public boolean isSpectator(UUID uuid) {
        return spectators.contains(uuid);
    }

    public int teamCount(TeamColor team) {
        return teamSession().membersOf(gameTeam(team)).size();
    }

    // ------------------------------------------------------------------
    // MGC TeamSession 适配层
    // ------------------------------------------------------------------

    private com.github.mczjuops.mczjugamecore.game.kit.team.TeamSession teamSession() {
        if (teamSession == null) {
            var existing = com.github.mczjuops.mczjugamecore.game.kit.team.TeamSession.of(game);
            teamSession = existing != null ? existing
                    : new com.github.mczjuops.mczjugamecore.game.kit.team.TeamSession(game,
                    java.util.List.of(redTeam, blueTeam));
            // 前缀与友伤由我们自己控制：前缀走 TabManager，友伤由房间开关决定。
            teamSession.tabPrefixes(false);
            teamSession.friendlyFire(friendlyFireEnabled());
            // 语音组由 MatchSession 在对局开始/人员变动/结束时显式 sync，不在 assign 时自动触发。
            teamSession.voiceGroups(true);
        }
        return teamSession;
    }

    private com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam gameTeam(TeamColor team) {
        return team == TeamColor.RED ? redTeam : blueTeam;
    }

    private TeamColor fromGameTeam(com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam team) {
        if (team == null) {
            return null;
        }
        return "red".equalsIgnoreCase(team.id()) ? TeamColor.RED : TeamColor.BLUE;
    }

    private boolean hasTeam(UUID uuid) {
        return teamSession().hasTeam(uuid);
    }

    private void assignTeam(UUID uuid, TeamColor team) {
        if (uuid == null || team == null) {
            return;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) {
            return;
        }
        teamSession().assign(new PlayerExt(player), gameTeam(team));
    }

    private void unassignTeam(UUID uuid) {
        Player player = uuid == null ? null : Bukkit.getPlayer(uuid);
        if (player != null) {
            teamSession().unassign(new PlayerExt(player));
        }
    }

    /** 清空队伍账本（开局重新分组时用）；下次访问会重建 TeamSession。 */
    private void resetTeams() {
        if (teamSession != null) {
            teamSession.reset();
            teamSession = null;
        }
    }

    // ------------------------------------------------------------------
    // 队伍语音（Simple Voice Chat，经 MGC TeamSession）
    // ------------------------------------------------------------------

    /**
     * 对局开始/对局中人员变动时重建队伍语音组。
     *
     * <p>只在 {@link TeamVoicePolicy#shouldSync} 为真时执行；WAITING/COUNTDOWN 不接管，
     * 让玩家继续用公共麦。MGC 的 {@code syncVoiceGroups()} 会先清旧组再按当前在线成员建组，
     * 所以不能在每个 assign 后调用，否则整局玩家会反复进出语音组。
     */
    private void syncTeamVoice() {
        if (!TeamVoicePolicy.shouldSync(modeType, phase)) {
            return;
        }
        try {
            teamSession().syncVoiceGroups();
        } catch (RuntimeException error) {
            warnVoice("同步队伍语音失败", error);
        }
    }

    /** 对局结束/中止/换局前清掉本局创建的语音组；只清 MGC 账本里的组。 */
    private void clearTeamVoice() {
        if (teamSession == null) {
            return;
        }
        try {
            teamSession.cleanupVoiceGroups();
        } catch (RuntimeException error) {
            warnVoice("清理队伍语音失败", error);
        }
    }

    private void warnVoice(String message, RuntimeException error) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            plugin.getLogger().warning(message + "：" + error.getMessage());
        }
    }

    public List<PlayerExt> players() {
        return new ArrayList<>(game.getPlayers());
    }

    public String ownerName() {
        if (owner == null) {
            return "无";
        }
        Player player = Bukkit.getPlayer(owner);
        return player == null ? owner.toString().substring(0, 8) : player.getName();
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    public void start() {
        if (phase == MatchPhase.LIVE || phase == MatchPhase.COUNTDOWN) {
            return;
        }
        // 上一局如果异常残留了语音组，先清掉；本局真正接管要等到对局内阶段。
        clearTeamVoice();
        // 房间模式可能在「上一局结束后、这一局开始前」被改过：session 的枚举要在这里重新同步，
        // 否则这一局还会按旧模式跑（用户 2026-12-11 实测到的遗留 bug）。
        syncModeFromRoom();
        refreshFriendlyFire();
        matchRoster.clear();
        for (PlayerExt ext : players()) {
            matchRoster.put(ext.getUniqueId(), ext.getName());
        }
        ensureTabTask();
        if (isBio()) {
            startBio();
            return;
        }
        if (isFfa()) {
            // 房主点开始后直接进入对局；不再额外等 10s 倒计时。
            beginLive();
            return;
        }
        if (isDefuse()) {
            startDefuse();
            return;
        }
        phase = MatchPhase.COUNTDOWN;
        countdownSeconds = 10;
        ensureSidebar();
        countdownTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), () -> {
            if (phase != MatchPhase.COUNTDOWN) {
                return;
            }
            if (countdownSeconds <= 0) {
                beginLive();
                return;
            }
            for (PlayerExt player : players()) {
                player.player().showTitle(Title.title(
                        Component.text(countdownSeconds, NamedTextColor.GOLD),
                        Component.text("准备", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200))
                ));
            }
            countdownSeconds--;
        }, 0L, 20L);
    }

    private void beginLive() {
        if (phase == MatchPhase.ENDED) {
            return;
        }
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        phase = MatchPhase.LIVE;
        if (!isFfa()) {
            assignBalanced();
        }
        // 对局开始：TDM / 幽灵在这里建立红蓝队伍语音组；FFA 由规则层自动跳过。
        syncTeamVoice();
        nameTagsDirty = true;
        for (PlayerExt player : players()) {
            if (isFfa() || isTdm()) {
                // 死斗/TDM 首次进入也要先选枪，不能直接丢进战斗区。
                markAwaitingLoadout(player.getUniqueId());
                Location wait = respawnLocation(player.player());
                if (wait != null) {
                    player.player().teleport(wait);
                }
            } else {
                Location spawn = combatSpawn(player.player());
                if (spawn != null) {
                    player.player().teleport(spawn);
                }
                markSpawnProtected(player.getUniqueId(), 30);
            }
            applyMatchEffects(player.player());
        }
        ensureSidebar();
        for (PlayerExt player : players()) {
            player.player().showTitle(Title.title(
                    Component.text("开始", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.text(isFfa() ? "自由击杀" : "祝好运", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(1), Duration.ofMillis(300))
            ));
        }
        if (isFfa() || isTdm()) {
            // 下一 tick 再开 GUI，避免 MGC 的 join/start 流程把界面立刻关掉。
            McGOPlugin loadoutPlugin = McGOPlugin.getInstance();
            if (loadoutPlugin != null) {
                Bukkit.getScheduler().runTask(loadoutPlugin, () -> {
                    for (PlayerExt player : players()) {
                        if (isFfa() || isTdm()) {
                            openLoadout(player.player());
                        }
                    }
                });
            }
        }
        if (isTdm()) {
            roundDeadlineTick = Bukkit.getCurrentTick() + TDM_SECONDS * 20L;
        }
        if (isFfa()) {
            long now = Bukkit.getCurrentTick();
            for (PlayerExt player : players()) {
                ffaAnchor.putIfAbsent(player.getUniqueId(), now);
            }
            if (ffaRewardTask == null) {
                ffaRewardTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(),
                        this::rewardFfaOnline, 20L, 20L);
            }
        }
        updateSidebar();
        if (isTdm() && matchEndTask == null) {
            matchEndTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
                if (game.getState() == GameState.RUNNING) {
                    TeamColor winner = teamKills(TeamColor.RED) >= teamKills(TeamColor.BLUE)
                            ? TeamColor.RED : TeamColor.BLUE;
                    finishMatchStats(winner);
                    MCZJUGameCore.getGameManager().endGame(game);
                }
            }, TDM_SECONDS * 20L);
        }
    }

    // ------------------------------------------------------------------
    // 爆破回合
    // ------------------------------------------------------------------

    private void startDefuse() {
        if (phase == MatchPhase.LIVE || phase == MatchPhase.ENDED) {
            return;
        }
        assignBalanced();
        roundNumber = 1;
        redWins = 0;
        blueWins = 0;
        halfSwapped = false;
        // 开局锁定队伍归属：半场只翻 attackTeam，绝不动这个快照。
        lockedTeams.clear();
        for (PlayerExt player : players()) {
            TeamColor team = teamOf(player.getUniqueId());
            if (team != null) {
                lockedTeams.put(player.getUniqueId(), team);
            }
        }
        // 02 §5.1：开局随机决定谁先进攻；red/blue 出生点只表示攻防侧，不是队伍颜色。
        attackTeam = random.nextBoolean() ? TeamColor.RED : TeamColor.BLUE;
        for (PlayerExt player : players()) {
            money.put(player.getUniqueId(), EconomyRules.START_COINS);
        }
        redRewardRound = 1;
        blueRewardRound = 1;
        beginPrep(DEFUSE_BUY_SECONDS, MatchPhase.PREP, "第 1 回合");
        // 爆破进 PREP 即算进入对局：此时建红蓝队伍语音组，等待区/倒计时不接管。
        syncTeamVoice();
    }

    /**
     * 进入购买/准备阶段。存活者保留武器、只补满弹药；本回合死亡者拿默认装备。
     *
     * @param seconds 准备秒数（PREP 20 / 加时 15）
     * @param targetPhase PREP 或 OVERTIME_PREP
     * @param label 回合标题
     */
    private void beginPrep(int seconds, MatchPhase targetPhase, String label) {
        if (phase == MatchPhase.ENDED) {
            return;
        }
        // 幽灵没有购买/准备阶段：直接进图（1 tick 只用来完成 respawn/发装/炸弹分发）。
        final int prepSeconds = isGhost() ? 1 : seconds;
        final String prepLabel = isGhost() ? ("第 " + roundNumber + " 回合") : label;
        phase = targetPhase;
        phaseDeadlineTick = Bukkit.getCurrentTick() + prepSeconds * 20L;
        nameTagsDirty = true;
        if (isDefuse()) {
            // 爆破中队伍归属是锁定的：每个 PREP 都按开局快照恢复，避免任何路径把队伍换掉。
            restoreLockedTeams();
        }
        Set<UUID> promoted = promoteSpectators();
        reviveSpectators();
        Set<UUID> diedThisRound = new HashSet<>(dead);
        diedThisRound.addAll(promoted);
        dead.clear();
        // 对局中人员变动：爆破下一回合有观战者转正时，重算红蓝队伍语音。
        if (!promoted.isEmpty()) {
            syncTeamVoice();
        }

        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }
        // 上一回合的尸体在这里才清；留出 8s ROUND_END 给玩家看到击杀点。
        if (plugin.corpseService() != null) {
            plugin.corpseService().cleanup(this);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (phase != targetPhase || !plugin.isEnabled()) {
                return;
            }
            for (PlayerExt ext : players()) {
                Player player = ext.player();
                if (player.isDead()) {
                    player.spigot().respawn();
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (phase == targetPhase && player.isOnline()) {
                            prepareRespawn(player);
                            player.showTitle(Title.title(
                                    Component.text(prepLabel, NamedTextColor.GOLD, TextDecoration.BOLD),
                                    Component.text("准备 " + prepSeconds + "s", NamedTextColor.GRAY),
                                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1200),
                                            Duration.ofMillis(200))));
                            openPrepBuy(player);
                        }
                    }, 2L);
                    continue;
                }
                if (diedThisRound.contains(player.getUniqueId())) {
                    prepareRespawn(player);
                } else {
                    prepareRoundSurvivor(player);
                }
                player.showTitle(Title.title(
                        Component.text(prepLabel, NamedTextColor.GOLD, TextDecoration.BOLD),
                        Component.text((targetPhase == MatchPhase.OVERTIME_PREP ? "加时 · " : "") + "准备 "
                                + prepSeconds + "s", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(200))
                ));
                openPrepBuy(player);
            }
            // 等死亡玩家完成 respawn 后再发炸弹/占位符，避免携带者被当成“已死亡”跳过。
            if (plugin.bombService() != null) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (phase == targetPhase && plugin.isEnabled()) {
                        plugin.bombService().prepareRound(this);
                        updateSidebar();
                    }
                }, 2L);
            }
            updateSidebar();
        }, 1L);

        updateSidebar();
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }
        roundTask = Bukkit.getScheduler().runTaskLater(plugin, this::beginRound, prepSeconds * 20L);
    }

    /** 爆破下一回合准备时，把观战者按队伍空位转正（02 §6）。 */
    private Set<UUID> promoteSpectators() {
        if (spectators.isEmpty() || !isDefuse()) {
            return java.util.Set.of();
        }
        Set<UUID> promoted = new HashSet<>();
        boolean redOpen = teamCount(TeamColor.RED) < teamCap();
        boolean blueOpen = teamCount(TeamColor.BLUE) < teamCap();
        for (PlayerExt ext : players()) {
            UUID uuid = ext.getUniqueId();
            if (!spectators.contains(uuid)) {
                continue;
            }
            if (!redOpen && !blueOpen) {
                ext.player().sendMessage(Component.text("队伍已满，继续观战。", NamedTextColor.YELLOW));
                continue;
            }
            assignTeam(uuid);
            spectators.remove(uuid);
            money.putIfAbsent(uuid, EconomyRules.START_COINS);
            ext.player().setGameMode(GameMode.ADVENTURE);
            promoted.add(uuid);
            ext.player().sendMessage(Component.text("下一回合转正，开始购买。", NamedTextColor.GREEN));
            redOpen = teamCount(TeamColor.RED) < teamCap();
            blueOpen = teamCount(TeamColor.BLUE) < teamCap();
        }
        nameTagsDirty = true;
        return promoted;
    }

    /**
     * 切换房间模式后的「软重置」：不等同于解散房间，只清掉上一模式留下的会话状态
     * （侧边栏/Tab 缓存/队伍/统计），下次开局就是干净的新模式。
     */
    public void resetForModeChange() {
        if (phase != MatchPhase.WAITING && phase != MatchPhase.ENDED) {
            return;
        }
        if (spectatorSession != null) {
            for (PlayerExt ext : players()) {
                if (spectatorSession.isSpectating(ext.getUniqueId())) {
                    spectatorSession.release(ext);
                }
            }
            spectatorSession = null;
        }
        for (PlayerExt ext : players()) {
            Sidebar sidebar = sidebars.remove(ext.getUniqueId());
            if (sidebar != null && ext.player().isOnline()) {
                sidebar.detach(ext.player());
            }
            resetTab(ext.player());
        }
        sidebars.clear();
        sidebarLines.clear();
        sidebarModes.clear();
        tabCache.clear();
        if (tabTask != null) {
            tabTask.cancel();
            tabTask = null;
        }
        if (sidebarTask != null) {
            sidebarTask.cancel();
            sidebarTask = null;
        }
        resetTeams();
        ready.clear();
        dead.clear();
        spectators.clear();
        teamKills.clear();
        kits.clear();
        armorLevel.clear();
        kills.clear();
        deaths.clear();
        money.clear();
        points.clear();
        syncModeFromRoom();
    }

    private void syncModeFromRoom() {
        Mode current = Mode.fromRoomValue(room.mode);
        modeType = current;
    }

    /** 准备阶段弹购买界面；幽灵模式完全禁止购买（13 §4.3）。 */
    private void openPrepBuy(Player player) {
        if (isGhost()) {
            player.sendMessage(Component.text("幽灵模式不提供购买", NamedTextColor.RED));
            return;
        }
        io.mczju.mcgo.ui.BuyMenu.open(player, game, "PISTOL");
    }

    private void beginRound() {
        if (phase != MatchPhase.PREP && phase != MatchPhase.OVERTIME_PREP) {
            return;
        }
        phase = MatchPhase.LIVE;
        long seconds = Math.max(60L, Math.min(300L, room.roundSeconds == null ? 115L : room.roundSeconds));
        roundDeadlineTick = Bukkit.getCurrentTick() + seconds * 20L;
        McGOPlugin currentPlugin = McGOPlugin.getInstance();
        if (currentPlugin != null && currentPlugin.roomBindings() != null) {
            for (PlayerExt player : players()) {
                TeamColor team = teamOf(player.getUniqueId());
                if (team == null) {
                    continue;
                }
                // 爆破里 red/blue 出生点代表进攻/防守侧，不跟队伍颜色绑定；
                // 换边只换攻防，所以红队下半场用 blue 侧（防守）出生点。
                String side = isDefuse()
                        ? (team == attackTeam ? "red" : "blue")
                        : (team == TeamColor.RED ? "red" : "blue");
                Location spawn = currentPlugin.roomBindings().randomSpawn(room.getRoomName(), side, random);
                if (spawn == null) {
                    spawn = combatSpawn(player.player());
                }
                if (spawn != null) {
                    player.player().teleport(spawn);
                }
                markSpawnProtected(player.getUniqueId(), 30);
            }
        }
        if (isGhost()) {
            McGOPlugin ghostPlugin = McGOPlugin.getInstance();
            if (ghostPlugin != null && ghostPlugin.supply() != null) {
                // 幽灵首回合：玩家已被传送到出生点，区块已加载，这时刷补给才能成功。
                ghostPlugin.supply().cleanup(room.getRoomName());
                ghostPlugin.supply().spawnWave(room.getRoomName(), 5,
                        io.mczju.mcgo.game.supply.SupplyService.Audience.DEFENDER, 0);
            }
            if (ghostPlugin != null && ghostPlugin.ghost() != null) {
                ghostPlugin.ghost().beginRound(this);
            }
        }
        for (PlayerExt player : players()) {
            applyAbsorptionEffect(player.player());
            if (player.player().getOpenInventory().getTopInventory().getHolder()
                    instanceof io.mczju.mcgo.ui.McGoMenuHolder menu
                    && menu.type() == io.mczju.mcgo.ui.McGoMenuHolder.Type.BUY) {
                player.player().closeInventory();
            }
            player.player().showTitle(Title.title(
                    Component.text("开始", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.empty(),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(200))
            ));
        }
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }
        roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            if (phase != MatchPhase.LIVE) {
                return;
            }
            RoundOutcome.Outcome outcome = RoundOutcome.decide(false, false,
                    aliveOf(attackTeam), aliveOf(attackTeam.opposite()), true, bombPlanted);
            if (outcome == RoundOutcome.Outcome.DEFENDERS_WIN) {
                endRound(attackTeam.opposite());
            } else if (outcome == RoundOutcome.Outcome.ATTACKERS_WIN) {
                endRound(attackTeam);
            }
        }, seconds * 20L);
        updateSidebar();
    }

    public void onDefuseDeath(Player victim) {
        if (isGhost()) {
            McGOPlugin ghostPlugin = McGOPlugin.getInstance();
            if (ghostPlugin != null && ghostPlugin.ghost() != null) {
                ghostPlugin.ghost().onDeath(victim);
            }
        }
        if (!isDefuse() || phase != MatchPhase.LIVE) {
            return;
        }
        int attackersAlive = 0;
        int defendersAlive = 0;
        for (PlayerExt player : players()) {
            UUID uuid = player.getUniqueId();
            if (uuid.equals(victim.getUniqueId()) || dead.contains(uuid)
                    || player.player().isDead()) {
                continue;
            }
            TeamColor team = teamOf(uuid);
            if (team == attackTeam) {
                attackersAlive++;
            } else if (team == attackTeam.opposite()) {
                defendersAlive++;
            }
        }
        // 已下包后即使进攻方全灭也不能结束：必须拆包或等爆炸。
        if (bombPlanted && attackersAlive <= 0) {
            updateSidebar();
            return;
        }
        RoundOutcome.Outcome outcome = RoundOutcome.decide(false, false, attackersAlive,
                defendersAlive, false, bombPlanted);
        if (outcome == RoundOutcome.Outcome.ATTACKERS_WIN) {
            endRound(attackTeam);
        } else if (outcome == RoundOutcome.Outcome.DEFENDERS_WIN) {
            // 已下包后进攻方全灭不判负：必须由防守方拆包或等爆炸。
            endRound(attackTeam.opposite());
        }
    }

    public void endRound(TeamColor winner) {
        if (phase != MatchPhase.LIVE) {
            return;
        }
        phase = MatchPhase.ROUND_END;
        phaseDeadlineTick = Bukkit.getCurrentTick() + ROUND_END_SECONDS * 20L;
        McGOPlugin current = McGOPlugin.getInstance();
        if (isGhost() && current != null && current.ghost() != null) {
            current.ghost().endRound(this);
        }
        if (current != null && current.bombService() != null) {
            current.bombService().cleanup(this);
        }
        // 尸体保留到下一回合 PREP 开始（ROUND_END 8s 内仍可见），不在这里立刻删。
        if (current != null && current.grenades() != null) {
            current.grenades().cleanup(this);
        }
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }
        if (winner == TeamColor.RED) {
            redWins++;
        } else {
            blueWins++;
        }
        awardRoundEconomy(winner);
        kits.clear();
        armorLevel.clear();
        for (PlayerExt player : players()) {
            clearAbsorptionEffect(player.player());
            if (isDefuse() && current != null && current.grenades() != null) {
                // 06 §6：爆破未使用的投掷物不跨回合保留。
                current.grenades().removeItems(player.player());
            }
            player.player().showTitle(Title.title(
                    Component.text(winner.displayName() + " 获胜", winner.color(), TextDecoration.BOLD),
                    Component.text("第 " + roundNumber + " 回合结束", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(300))
            ));
        }
        updateSidebar();

        RoundFlow.Next next = RoundFlow.afterRound(roundNumber, winRounds(), redWins, blueWins, halfSwapped);
        if (next == RoundFlow.Next.MATCH_END) {
            endMatch();
            return;
        }
        roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(),
                () -> afterRound(next), ROUND_END_SECONDS * 20L);
    }

    private void afterRound(RoundFlow.Next next) {
        if (phase == MatchPhase.ENDED) {
            return;
        }
        if (next == RoundFlow.Next.HALF_SWAP) {
            halfSwapped = true;
            // 只换攻防，不改队伍：先按开局快照恢复，再翻 attackTeam。
            restoreLockedTeams();
            attackTeam = attackTeam.opposite();
            resetHalfEconomy();
            roundNumber++;
            // 02 §5.7：半场交换时血量/装备清空，资金与奖励计数重置；不再额外等待。
            for (PlayerExt player : players()) {
                prepareRespawn(player.player());
            }
            updateSidebar();
            beginPrep(DEFUSE_BUY_SECONDS, MatchPhase.PREP, "半场交换 · 第 " + roundNumber + " 回合");
            return;
        }
        if (next == RoundFlow.Next.OVERTIME) {
            attackTeam = random.nextBoolean() ? TeamColor.RED : TeamColor.BLUE;
            roundNumber++;
            beginPrep(OVERTIME_PREP_SECONDS, MatchPhase.OVERTIME_PREP, "加时");
            return;
        }
        roundNumber++;
        beginPrep(DEFUSE_BUY_SECONDS, MatchPhase.PREP, "第 " + roundNumber + " 回合");
    }

    /** 半场时把队伍归属强制恢复为开局快照；只对仍在局内的玩家生效。 */
    private void restoreLockedTeams() {
        for (PlayerExt player : players()) {
            TeamColor locked = lockedTeams.get(player.getUniqueId());
            if (locked != null) {
                assignTeam(player.getUniqueId(), locked);
                updateTab(player);
            }
        }
        nameTagsDirty = true;
    }

    private void endMatch() {
        phase = MatchPhase.ENDED;
        // 对局结束：清掉本局语音组，回公共麦；不要留到结算界面。
        clearTeamVoice();
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }
        TeamColor matchWinner = redWins >= blueWins ? TeamColor.RED : TeamColor.BLUE;
        finishMatchStats(matchWinner);
        Component title = Component.text(matchWinner.displayName() + " 获胜",
                matchWinner.color(), TextDecoration.BOLD);
        for (PlayerExt player : players()) {
            player.player().showTitle(Title.title(title, Component.text("对局结束", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ofMillis(500))));
            player.player().sendMessage(Component.text("对局结束：" + matchWinner.displayName()
                    + " 获胜！", matchWinner.color()));
        }
        updateSidebar();
        if (isGhost()) {
            openGhostResults(matchWinner);
        }
        matchEndTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(),
                () -> MCZJUGameCore.getGameManager().endGame(game), MATCH_END_SECONDS * 20L);
    }

    /** 幽灵对局结束的结算界面：按击杀排序，标注攻/守与胜负。 */
    private void openGhostResults(TeamColor winner) {
        List<io.mczju.mcgo.ui.GhostResultMenu.Row> rows = new ArrayList<>();
        for (Map.Entry<UUID, String> entry : matchRoster.entrySet()) {
            UUID uuid = entry.getKey();
            TeamColor team = teamOf(uuid);
            boolean attacker = team != null && team == attackTeam;
            rows.add(new io.mczju.mcgo.ui.GhostResultMenu.Row(uuid, entry.getValue(),
                    killsOf(uuid), deathsOf(uuid), attacker ? "进攻（幽灵）" : "防守", team == winner));
        }
        rows.sort(Comparator.comparingInt(io.mczju.mcgo.ui.GhostResultMenu.Row::kills).reversed()
                .thenComparing(io.mczju.mcgo.ui.GhostResultMenu.Row::name));
        String subtitle = "红 " + redWins + " : " + blueWins + " 蓝";
        McGOPlugin plugin = McGOPlugin.getInstance();
        for (Map.Entry<UUID, String> entry : matchRoster.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline() && player.isDead()) {
                com.github.mczjuops.mczjugamecore.utils.PlayerModeSwitch.forceRespawn(player, () -> {
                });
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Map.Entry<UUID, String> entry : matchRoster.entrySet()) {
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player == null || !player.isOnline()) {
                    continue;
                }
                io.mczju.mcgo.ui.McGoMenuHolder holder = new io.mczju.mcgo.ui.McGoMenuHolder(
                        io.mczju.mcgo.ui.McGoMenuHolder.Type.GHOST_RESULT, game, room);
                io.mczju.mcgo.ui.GhostResultMenu.open(player, holder, rows, subtitle);
            }
        }, 4L);
    }

    private void finishMatchStats(TeamColor winner) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        for (PlayerExt player : players()) {
            TeamColor team = teamOf(player.getUniqueId());
            if (team == null) {
                continue;
            }
            McGOPlayerData data = dataOf(player.getUniqueId());
            if (data != null) {
                // 先补 M5 初始币，再累加场次；否则首局会被 matches != 0 挡住初始 5000。
                data.ensureDefaults();
                data.matches++;
                if (team == winner) {
                    data.wins++;
                }
                data.touch();
            }
            if (plugin != null && plugin.goCoins() != null) {
                plugin.goCoins().rewardMatch(player.getUniqueId(), killsOf(player.getUniqueId()),
                        team == winner, (isTdm() ? "TDM" : "爆破") + (team == winner ? "胜利" : "完成"));
                plugin.goCoins().save(player.getUniqueId());
            }
        }
    }

    private void rewardFfaOnline() {
        if (!isFfa() || phase == MatchPhase.ENDED) {
            return;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.goCoins() == null) {
            return;
        }
        long now = Bukkit.getCurrentTick();
        for (PlayerExt player : players()) {
            Long anchor = ffaAnchor.putIfAbsent(player.getUniqueId(), now);
            if (anchor == null) {
                continue;
            }
            long minutes = (now - anchor) / (3L * 60L * 20L);
            if (minutes <= 0) {
                continue;
            }
            long amount = plugin.goCoins().rewardFfa(player.getUniqueId(), minutes, "FFA在线");
            if (amount > 0) {
                ffaAnchor.put(player.getUniqueId(), anchor + minutes * 3L * 60L * 20L);
            }
        }
    }

    private void rewardFfaOnLeave(UUID uuid) {
        if (!isFfa()) {
            return;
        }
        Long anchor = ffaAnchor.remove(uuid);
        if (anchor == null) {
            return;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.goCoins() == null) {
            return;
        }
        long minutes = (Bukkit.getCurrentTick() - anchor) / (3L * 60L * 20L);
        if (minutes > 0) {
            plugin.goCoins().rewardFfa(uuid, minutes, "FFA离开补发");
            plugin.goCoins().save(uuid);
        }
    }

    private int winRounds() {
        long value = room.winRounds == null ? 7L : room.winRounds;
        return (int) Math.max(5L, Math.min(9L, value));
    }

    private int totalRounds() {
        return winRounds() * 2 - 1;
    }

    public void stop() {
        phase = MatchPhase.ENDED;
        // 中止/关服/正常结束都走这里：只清本局账本里的语音组，不碰别的插件。
        clearTeamVoice();
        if (spectatorSession != null) {
            for (PlayerExt ext : players()) {
                if (spectatorSession.isSpectating(ext.getUniqueId())) {
                    spectatorSession.release(ext);
                }
            }
        }
        if (isFfa()) {
            for (PlayerExt player : players()) {
                rewardFfaOnLeave(player.getUniqueId());
            }
            ffaAnchor.clear();
        }
        if (ffaRewardTask != null) {
            ffaRewardTask.cancel();
            ffaRewardTask = null;
        }
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (sidebarTask != null) {
            sidebarTask.cancel();
            sidebarTask = null;
        }
        if (tabTask != null) {
            tabTask.cancel();
            tabTask = null;
        }
        if (bioTask != null) {
            bioTask.cancel();
            bioTask = null;
        }
        if (matchEndTask != null) {
            matchEndTask.cancel();
            matchEndTask = null;
        }
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }
        awaitingLoadout.clear();
        loadoutDeadline.clear();
        lastLoadout.clear();
        lastWeapon.clear();
        headshotVictims.clear();
        lastDamageTick.clear();
        nextBreathHealTick.clear();
        spawnProtectionUntil.clear();
        for (Map.Entry<UUID, Sidebar> entry : sidebars.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                entry.getValue().detach(player);
            }
        }
        sidebars.clear();
        sidebarLines.clear();
        tabCache.clear();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null) {
            if (plugin.supply() != null) {
                plugin.supply().cleanup(room.getRoomName());
            }
            for (PlayerExt player : players()) {
                if (!player.player().isOnline()) {
                    continue;
                }
                resetTab(player.player());
                if (isBio()) {
                    io.mczju.mcgo.game.bio.BioKit.restore(player.player());
                }
                if (plugin.weaponService() != null) {
                    plugin.weaponService().resetCombatState(player.player());
                    plugin.weaponService().removeMcgoItems(player.player());
                }
                if (plugin.bombService() != null) {
                    plugin.bombService().removeItems(player.player());
                }
                if (plugin.grenades() != null) {
                    plugin.grenades().removeItems(player.player());
                }
                if (plugin.armorService() != null) {
                    plugin.armorService().remove(player.player());
                }
                if (plugin.isEnabled()) {
                    // 对局结束/中止：回房间绑定的 return point，不再留在战斗区。
                    teleportToReturn(player.player());
                }
            }
            if (plugin.bombService() != null) {
                plugin.bombService().cleanup(this);
            }
            if (plugin.corpseService() != null) {
                plugin.corpseService().cleanup(this);
            }
            if (plugin.grenades() != null) {
                plugin.grenades().cleanup(this);
            }
        }
        for (PlayerExt player : players()) {
            restoreSnapshot(player.player());
        }
        snapshots.clear();
    }

    private void teleportToReturn(Player player) {
        Location target = returnLocation(player);
        if (target != null) {
            player.teleport(target);
        }
    }

    private Location returnLocation(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null && binding.returnPoint != null
                    && binding.returnPoint.getWorld() != null) {
                return binding.returnPoint;
            }
        }
        if (room.returnLocation != null && room.returnLocation.getWorld() != null) {
            return room.returnLocation;
        }
        if (plugin != null && plugin.config() != null) {
            Location lobby = plugin.config().lobbySpawn();
            if (lobby != null) {
                return lobby;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 玩家进出
    // ------------------------------------------------------------------

    public void onJoin(PlayerExt player) {
        Player bukkitPlayer = player.player();
        left.remove(player.getUniqueId());
        // 中途加入的玩家也要进结算名单，否则结算界面只显示开局的人。
        matchRoster.put(player.getUniqueId(), player.getName());
        captureSnapshot(bukkitPlayer);
        if (owner == null) {
            owner = player.getUniqueId();
            bukkitPlayer.sendMessage(Component.text("你成为了房主。", NamedTextColor.GOLD));
        }
        boolean midDefuse = isDefuse() && phase != MatchPhase.WAITING && phase != MatchPhase.ENDED;
        nameTagsDirty = true;
        resetBreath(player.getUniqueId());
        ensureSidebar();
        Sidebar personal = sidebars.get(player.getUniqueId());
        if (personal != null) {
            personal.attach(bukkitPlayer);
        }
        if (isDefuse()) {
            money.putIfAbsent(player.getUniqueId(), EconomyRules.START_COINS);
        }
        updateTab(player);

        if (midDefuse) {
            // 02 §6：爆破进行中加入先进 SPECTATOR，下一回合再转正。
            spectators.add(player.getUniqueId());
            dead.remove(player.getUniqueId());
            bukkitPlayer.setGameMode(GameMode.SPECTATOR);
            Location location = spectatorLocation(bukkitPlayer);
            if (location != null) {
                bukkitPlayer.teleport(location);
            }
            bukkitPlayer.sendMessage(Component.text("对局进行中：本回合观战，下一回合转正。",
                    NamedTextColor.YELLOW));
            updateSidebar();
            return;
        }
        // 局内一律冒险模式：禁止拆/放方块，枪械仍可左右键。
        bukkitPlayer.setGameMode(GameMode.ADVENTURE);
        bukkitPlayer.setFoodLevel(20);
        bukkitPlayer.setSaturation(5f);
        bukkitPlayer.setExhaustion(0f);
        if (!isFfa() && !isBio() && phase != MatchPhase.WAITING && phase != MatchPhase.ENDED) {
            assignTeam(player.getUniqueId());
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().removeMcgoItems(bukkitPlayer);
            if (plugin.bombService() != null) {
                plugin.bombService().removeItems(bukkitPlayer);
            }
            if (plugin.grenades() != null) {
                plugin.grenades().removeItems(bukkitPlayer);
            }
            plugin.weaponService().items().giveDefaultLoadout(bukkitPlayer, plugin.weapons());
        }
        GameMenu.give(bukkitPlayer);
        if (phase != MatchPhase.WAITING) {
            applyMatchEffects(bukkitPlayer);
        }
        if ((isFfa() || isTdm()) && phase == MatchPhase.LIVE) {
            if (isFfa()) {
                ffaAnchor.putIfAbsent(player.getUniqueId(), (long) Bukkit.getCurrentTick());
            }
            markAwaitingLoadout(player.getUniqueId());
            dead.remove(player.getUniqueId());
            Location wait = respawnLocation(bukkitPlayer);
            if (wait != null) {
                bukkitPlayer.teleport(wait);
            }
            openLoadout(bukkitPlayer);
        } else if (phase == MatchPhase.LIVE) {
            Location spawn = combatSpawn(bukkitPlayer);
            if (spawn != null) {
                bukkitPlayer.teleport(spawn);
            }
        }
        // 对局中人员变动：TDM/幽灵中途加入会在这里分到队伍，重算一次队伍语音。
        syncTeamVoice();
        updateSidebar();
    }

    /** 旁观者锚点（死亡观战 / 中途加入共用）。 */
    public Location spectatorPoint(Player player) {
        return spectatorLocation(player);
    }

    private Location spectatorLocation(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null && binding.spectator != null) {
                return binding.spectator;
            }
        }
        if (room.waitLocation != null && room.waitLocation.getWorld() != null) {
            return room.waitLocation;
        }
        return player.getWorld().getSpawnLocation();
    }

    public void onLeave(PlayerExt player) {
        UUID uuid = player.getUniqueId();
        // 未开局就退出房间时，MGC 可能重复触发 leave / 或在 left 里已有记录；
        // Tab 页眉页脚必须先无条件清掉，否则会残留到下一个游戏。
        tabCache.remove(uuid);
        resetTab(player.player());
        if (!left.add(uuid)) {
            return;
        }
        McGOPlugin leavePlugin = McGOPlugin.getInstance();
        if (leavePlugin != null && leavePlugin.ghost() != null) {
            leavePlugin.ghost().forget(player.player());
        }
        rewardFfaOnLeave(uuid);
        restoreSnapshot(player.player());
        List<PlayerExt> remaining = players().stream()
                .filter(p -> !p.getUniqueId().equals(uuid))
                .toList();
        boolean onRoster = hasTeam(uuid) || dead.contains(uuid)
                || spectators.contains(uuid) || kills.containsKey(uuid) || money.containsKey(uuid);
        TeamColor team = teamOf(uuid);
        boolean live = phase == MatchPhase.LIVE;
        // FFA 的房间生命周期由 McgoQuitStrategy 依据 MGC 玩家表决定；这里不要提前 abort。
        if (!isFfa() && remaining.isEmpty()
                && phase != MatchPhase.ENDED && game.getState() == GameState.RUNNING) {
            McGOPlugin plugin = McGOPlugin.getInstance();
            if (plugin != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin,
                        () -> MCZJUGameCore.getGameManager().abortGame(game));
            }
            return;
        }
        QuitRules.Decision decision = QuitRules.decide(remaining.size(),
                live && game.getState() == GameState.RUNNING, onRoster);
        if (!isFfa() && decision == QuitRules.Decision.ABORT_MATCH) {
            McGOPlugin plugin = McGOPlugin.getInstance();
            if (plugin != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin,
                        () -> MCZJUGameCore.getGameManager().abortGame(game));
            }
            return;
        }

        if (teamSession != null) {
            teamSession.onPlayerQuit(player);
        }
        unassignTeam(uuid);
        lockedTeams.remove(uuid);
        ready.remove(uuid);
        dead.remove(uuid);
        awaitingLoadout.remove(uuid);
        loadoutDeadline.remove(uuid);
        lastLoadout.remove(uuid);
        lastWeapon.remove(uuid);
        headshotVictims.remove(uuid);
        lastDamageTick.remove(uuid);
        nextBreathHealTick.remove(uuid);
        spawnProtectionUntil.remove(uuid);
        spectators.remove(uuid);
        armorLevel.remove(uuid);
        kits.remove(uuid);
        kills.remove(uuid);
        deaths.remove(uuid);
        money.remove(uuid);
        nameTagsDirty = true;
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && player.player().isOnline()) {
            plugin.weaponService().resetCombatState(player.player());
            plugin.weaponService().removeMcgoItems(player.player());
            if (plugin.bombService() != null) {
                plugin.bombService().removeItems(player.player());
            }
            if (plugin.grenades() != null) {
                plugin.grenades().removeItems(player.player());
            }
        }
        Sidebar personal = sidebars.remove(uuid);
        if (personal != null && player.player().isOnline()) {
            personal.detach(player.player());
        }
        sidebarLines.remove(uuid);
        if (owner != null && owner.equals(uuid)) {
            if (isFfa() && !remaining.isEmpty()) {
                // FFA 没有准备阶段：房主退出后随机转让，房间继续运行。
                List<PlayerExt> pool = new ArrayList<>(remaining);
                java.util.Collections.shuffle(pool);
                owner = pool.get(0).getUniqueId();
            } else {
                owner = remaining.stream()
                        .map(PlayerExt::getUniqueId)
                        .findFirst()
                        .orElse(null);
            }
            Player newOwner = owner == null ? null : Bukkit.getPlayer(owner);
            if (newOwner != null) {
                newOwner.sendMessage(Component.text("你成为了新房主。", NamedTextColor.GOLD));
            }
        }

        if (decision == QuitRules.Decision.REMOVE && isDefuse() && live && team != null) {
            int leftOnTeam = 0;
            for (PlayerExt other : remaining) {
                if (teamOf(other.getUniqueId()) == team) {
                    leftOnTeam++;
                }
            }
            if (leftOnTeam == 0) {
                TeamColor winner = team == TeamColor.RED ? TeamColor.BLUE : TeamColor.RED;
                endRound(winner);
            }
        }
        if (isFfa() && game.getState() == GameState.RUNNING && remaining.isEmpty()) {
            if (plugin != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (game.getState() == GameState.RUNNING && game.getPlayers().isEmpty()) {
                        MCZJUGameCore.getGameManager().endGame(game);
                    }
                });
            }
        }
        // 对局中人员变动：离开者有队伍才需要重算；纯观战者本来就不在队伍组里。
        if (team != null) {
            syncTeamVoice();
        }
        updateSidebar();
    }

    // ------------------------------------------------------------------
    // 队伍/准备/房主
    // ------------------------------------------------------------------

    /** 友伤开关变更后同步到 MGC TeamSession（TeamGuardListener 会据此拦截同队伤害）。 */
    public void refreshFriendlyFire() {
        if (teamSession != null) {
            teamSession.friendlyFire(friendlyFireEnabled());
        }
    }

    /** 友伤开关（房间设置，默认开）；只对爆破/幽灵有意义。 */
    public boolean friendlyFireEnabled() {
        return room.friendlyFire == null || room.friendlyFire;
    }

    public boolean sameTeam(UUID a, UUID b) {
        TeamColor team = teamOf(a);
        return team != null && team == teamOf(b);
    }

    /** 这一对玩家之间是否允许造成伤害（友伤关闭时同队互免）。 */
    public boolean damageAllowedBetween(UUID attacker, UUID victim) {
        return FriendlyFireRules.damageAllowed(friendlyFireEnabled(), sameTeam(attacker, victim));
    }

    /** 观战统一交给 MGC 的 SpectatorSession（死亡屏 → 旁观 → 下一回合复活）。 */
    private com.github.mczjuops.mczjugamecore.game.kit.spectator.SpectatorSession spectatorSession;

    private com.github.mczjuops.mczjugamecore.game.kit.spectator.SpectatorSession spectatorKit() {
        if (spectatorSession == null) {
            spectatorSession = new com.github.mczjuops.mczjugamecore.game.kit.spectator.SpectatorSession(game);
        }
        return spectatorSession;
    }

    /** 本回合死亡 / 永久出局：进入旁观（锚点可指定）。 */
    public void spectate(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        spectatorKit().eliminate(new PlayerExt(player), spectatorLocation(player), "本回合观战");
    }

    public boolean isSpectating(UUID uuid) {
        return spectatorSession != null && spectatorSession.isSpectating(uuid);
    }

    /** 下一回合开始：把所有观战者拉回游戏（MGC 负责模式/位置）。 */
    public void reviveSpectators() {
        if (spectatorSession == null) {
            return;
        }
        for (PlayerExt ext : players()) {
            if (spectatorSession.isSpectating(ext.getUniqueId())) {
                spectatorSession.revive(ext);
            }
        }
    }

    /** 队伍面板的「加入红/蓝」：显式指定目标队伍（不像 switchTeam 那样翻转）。 */
    public void joinTeam(UUID uuid, TeamColor team) {
        if (isFfa() || team == null || phase == MatchPhase.PREP || phase == MatchPhase.OVERTIME_PREP
                || phase == MatchPhase.LIVE || phase == MatchPhase.ROUND_END
                || phase == MatchPhase.ENDED) {
            return;
        }
        TeamColor current = teamOf(uuid);
        if (current == team) {
            return;
        }
        if (teamCount(team) >= teamCap()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.sendMessage(Component.text(team.displayName() + " 已满。", NamedTextColor.RED));
            }
            return;
        }
        assignTeam(uuid, team);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            player.sendMessage(Component.text("已加入 " + team.displayName(), team.color()));
            updateTab(new PlayerExt(player));
        }
        updateSidebar();
    }

    public void switchTeam(UUID uuid) {
        // 02 §5.6：仅 WAITING/COUNTDOWN 可换队；对局中（含 PREP/ROUND_END）禁止。
        if (isFfa() || phase == MatchPhase.PREP || phase == MatchPhase.OVERTIME_PREP
                || phase == MatchPhase.LIVE || phase == MatchPhase.ROUND_END
                || phase == MatchPhase.ENDED) {
            return;
        }
        if (phase == MatchPhase.COUNTDOWN && countdownSeconds <= 3) {
            return; // 03 §6.1：倒计时最后 3s 锁定
        }
        TeamColor current = teamOf(uuid);
        TeamColor next = current == null ? TeamColor.RED : current.opposite();
        if (teamCount(next) >= teamCap()) {
            return;
        }
        assignTeam(uuid, next);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            updateTab(new PlayerExt(player));
            player.sendMessage(Component.text("已加入 " + next.displayName(), next.color()));
        }
        updateSidebar();
    }

    public void toggleReady(UUID uuid) {
        if (phase != MatchPhase.WAITING) {
            return;
        }
        if (!ready.remove(uuid)) {
            ready.add(uuid);
        }
    }

    public void assignTeam(UUID uuid) {
        if (isFfa() || hasTeam(uuid)) {
            return;
        }
        if (teamCount(TeamColor.RED) <= teamCount(TeamColor.BLUE)) {
            assignTeam(uuid, TeamColor.RED);
        } else {
            assignTeam(uuid, TeamColor.BLUE);
        }
        if (isDefuse() && phase != MatchPhase.WAITING && phase != MatchPhase.ENDED) {
            // 中途加入/观战转正的玩家也要锁队，半场不能把他换边。
            lockedTeams.putIfAbsent(uuid, teamOf(uuid));
        }
        nameTagsDirty = true;
    }

    public void assignBalanced() {
        if (isFfa()) {
            return;
        }
        for (PlayerExt player : players()) {
            assignTeam(player.getUniqueId());
        }
    }

    public void randomizeTeams() {
        if (isFfa() || phase != MatchPhase.WAITING) {
            return;
        }
        resetTeams();
        List<PlayerExt> list = players();
        list.sort(Comparator.comparing(PlayerExt::getName));
        java.util.Collections.shuffle(list, random);
        for (int i = 0; i < list.size(); i++) {
            assignTeam(list.get(i).getUniqueId(), i % 2 == 0 ? TeamColor.RED : TeamColor.BLUE);
        }
        nameTagsDirty = true;
        updateSidebar();
    }

    public void balanceTeams() {
        if (isFfa() || phase != MatchPhase.WAITING) {
            return;
        }
        int red = teamCount(TeamColor.RED);
        int blue = teamCount(TeamColor.BLUE);
        while (red - blue > 1) {
            UUID moved = firstPlayerOf(TeamColor.RED);
            if (moved == null) {
                break;
            }
            assignTeam(moved, TeamColor.BLUE);
            red--;
            blue++;
        }
        while (blue - red > 1) {
            UUID moved = firstPlayerOf(TeamColor.BLUE);
            if (moved == null) {
                break;
            }
            assignTeam(moved, TeamColor.RED);
            blue--;
            red++;
        }
        nameTagsDirty = true;
        updateSidebar();
    }

    private UUID firstPlayerOf(TeamColor team) {
        for (UUID uuid : teamSession().membersOf(gameTeam(team))) {
            return uuid;
        }
        return null;
    }

    public void transferOwner(UUID target) {
        if (target == null || phase != MatchPhase.WAITING
                || !game.getPlayers().stream().anyMatch(p -> p.getUniqueId().equals(target))) {
            return;
        }
        owner = target;
        transferSelecting = false;
        for (PlayerExt player : players()) {
            player.player().sendMessage(Component.text(ownerName() + " 成为了新房主。", NamedTextColor.GOLD));
        }
    }

    public long teamCap() {
        return room.teamCap == null ? 5L : Math.max(1L, Math.min(10L, room.teamCap));
    }

    // ------------------------------------------------------------------
    // 侧边栏
    // ------------------------------------------------------------------

    private void ensureSidebar() {
        nameTagsDirty = true;
        String title = trRaw("match.sidebar.title", "mode", modeName());
        for (PlayerExt player : players()) {
            UUID uuid = player.getUniqueId();
            Sidebar existing = sidebars.get(uuid);
            // 房间模式可能在两局之间被改：侧边栏标题是创建时写死的，模式变了必须重建。
            if (existing != null && sidebarModes.get(uuid) != modeType) {
                existing.detach(player.player());
                sidebars.remove(uuid);
                existing = null;
            }
            if (existing == null) {
                Sidebar created = new Sidebar("mcgo_" + uuid.toString().substring(0, 8), title);
                created.attach(player.player());
                sidebars.put(uuid, created);
                sidebarModes.put(uuid, modeType);
            }
        }
        if (sidebarTask == null) {
            sidebarTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(),
                    this::updateSidebar, 5L, 5L);
        }
    }

    public void addKill(UUID killer, UUID victim) {
        deaths.merge(victim, 1, Integer::sum);
        McGOPlayerData victimData = dataOf(victim);
        if (victimData != null) {
            victimData.deaths++;
            victimData.touch();
        }
        if (killer == null || killer.equals(victim)) {
            if (isFfa()) {
                // 02 §3.2：自杀/掉虚空 -1，最低 0。
                kills.put(victim, Math.max(0, killsOf(victim) - 1));
            }
        } else {
            kills.merge(killer, 1, Integer::sum);
            TeamColor team = teamOf(killer);
            if (isDefuse() && team != null && team != teamOf(victim)) {
                // 爆破：友军击杀不给金币（同队误伤/挡枪不算收益）。
                int reward = rewardRound(team);
                addMoney(killer, EconomyRules.killReward(reward));
            }
            if (team != null) {
                teamKills.merge(team, 1, Integer::sum);
            }
            McGOPlayerData killerData = dataOf(killer);
            if (killerData != null) {
                killerData.kills++;
                if (isFfa()) {
                    // 每日榜只统计 FFA；以 04:00 为界：减 4 小时再取日期。
                    String today = LocalDateTime.now().minusHours(4).toLocalDate().toString();
                    if (!today.equals(killerData.dailyDate)) {
                        killerData.dailyDate = today;
                        killerData.dailyKills = 0;
                    }
                    killerData.dailyKills++;
                }
                killerData.touch();
            }
            killFeedback(killer, victim);
        }
        updateSidebar();
    }

    /** 击杀个人粒子/音效：只发给击杀者，不广播给全服。 */
    private void killFeedback(UUID killer, UUID victim) {
        Player killerPlayer = Bukkit.getPlayer(killer);
        Player victimPlayer = Bukkit.getPlayer(victim);
        if (killerPlayer == null || victimPlayer == null) {
            return;
        }
        McGOPlayerData data = McGOPlugin.getInstance() == null
                || McGOPlugin.getInstance().shopService() == null ? null
                : McGOPlugin.getInstance().shopService().data(killerPlayer);
        if (data != null && !data.hitParticlesEnabled) {
            return;
        }
        Location at = victimPlayer.getLocation().add(0, 1.0, 0);
        killerPlayer.spawnParticle(Particle.TOTEM_OF_UNDYING, at, 14, 0.35, 0.5, 0.35, 0.02);
        killerPlayer.spawnParticle(Particle.CRIT, at, 18, 0.4, 0.4, 0.4, 0.05);
        killerPlayer.playSound(killerPlayer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.45f, 1.5f);
    }

    public void addHeadshot(UUID killer) {
        McGOPlayerData data = dataOf(killer);
        if (data != null) {
            data.headshots++;
            data.touch();
        }
    }

    public boolean isInBombSite(Location location) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null) {
            return true;
        }
        if (plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null && !binding.sites.isEmpty()) {
                return plugin.roomBindings().siteContains(room.getRoomName(), location);
            }
        }
        return plugin.maps() == null || plugin.maps().isInSite(room.mapId, location);
    }

    /** 所有模式死亡/进入的落点：等待区，不是战斗出生点。 */
    public Location respawnLocation(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null && binding.waiting != null) {
                return spreadWaiting(binding.waiting);
            }
        }
        if (room.waitLocation != null && room.waitLocation.getWorld() != null) {
            return spreadWaiting(room.waitLocation);
        }
        return player.getWorld().getSpawnLocation();
    }

    /** 等待区落点 ±2 格随机散开，避免所有人叠在一个方块上。 */
    private Location spreadWaiting(Location base) {
        if (base == null) {
            return null;
        }
        Location location = base.clone();
        location.add(random.nextDouble() * 4.0 - 2.0, 0.0, random.nextDouble() * 4.0 - 2.0);
        return location;
    }

    /** 选完枪/回合开始后的战斗出生点。 */
    public Location combatSpawn(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null) {
                if (isDefuse()) {
                    TeamColor team = teamOf(player.getUniqueId());
                    if (team != null) {
                        Location spawn = plugin.roomBindings().randomSpawn(room.getRoomName(),
                                team == TeamColor.RED ? "red" : "blue", random);
                        if (spawn != null) {
                            return spawn;
                        }
                    }
                } else if (isFfa()) {
                    Location spawn = randomFfaSpawn(plugin, player);
                    if (spawn != null) {
                        return spawn;
                    }
                } else {
                    TeamColor team = teamOf(player.getUniqueId());
                    if (team != null) {
                        Location spawn = plugin.roomBindings().randomSpawn(room.getRoomName(),
                                team == TeamColor.RED ? "red" : "blue", random);
                        if (spawn != null) {
                            return spawn;
                        }
                    }
                }
            }
        }
        return respawnLocation(player);
    }

    /** FFA 复活点随机，尽量排除 3 格内有敌人的点（全被占则退回随机）。 */
    private Location randomFfaSpawn(McGOPlugin plugin, Player player) {
        var binding = plugin.roomBindings().get(room.getRoomName());
        if (binding == null) {
            return null;
        }
        var spawns = binding.spawns("ffa");
        if (spawns.isEmpty()) {
            return null;
        }
        List<Location> candidates = new ArrayList<>(spawns);
        java.util.Collections.shuffle(candidates, random);
        for (Location candidate : candidates) {
            boolean nearEnemy = false;
            for (PlayerExt other : players()) {
                Player enemy = other.player();
                if (enemy.getUniqueId().equals(player.getUniqueId())
                        || enemy.getWorld() != candidate.getWorld()) {
                    continue;
                }
                if (enemy.getLocation().distanceSquared(candidate) <= 9.0) {
                    nearEnemy = true;
                    break;
                }
            }
            if (!nearEnemy) {
                return candidate;
            }
        }
        return candidates.get(0);
    }

    public void prepareRespawn(Player player) {
        Location location = respawnLocation(player);
        if (location != null) {
            player.teleport(location);
        }
        Sidebar personal = sidebars.get(player.getUniqueId());
        if (personal != null) {
            personal.attach(player);
        }
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(5f);
        player.setExhaustion(0f);
        player.setGameMode(GameMode.ADVENTURE);
        resetBreath(player.getUniqueId());
        applyMatchEffects(player);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().resetCombatState(player);
            plugin.weaponService().removeMcgoItems(player);
            if (plugin.bombService() != null) {
                plugin.bombService().removeItems(player);
            }
            if (plugin.grenades() != null) {
                plugin.grenades().removeItems(player);
            }
            plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
        }
        GameMenu.give(player);
        if (isDefuse() && plugin != null && plugin.armorService() != null) {
            TeamColor team = teamOf(player.getUniqueId());
            if (team != null) {
                plugin.armorService().apply(player, team);
            }
        }
        if (isGhost() && plugin != null && plugin.ghost() != null) {
            plugin.ghost().prepare(player, this);
        }
        if (isFfa() || isTdm()) {
            markAwaitingLoadout(player.getUniqueId());
            openLoadout(player);
        }
        player.sendActionBar(tr("match.actionbar.respawned"));
    }

    /** 打开 FFA/TDM 的免费选枪界面；选完后才传送到战斗出生点。 */
    public void openLoadout(Player player) {
        if (!isFfa() && !isTdm()) {
            return;
        }
        if (!player.isOnline() || phase != MatchPhase.LIVE) {
            return;
        }
        if (!awaitingLoadout.contains(player.getUniqueId())) {
            player.sendMessage(tr("loadout.only-waiting"));
            return;
        }
        // FFA/TDM 统一使用爆破式购买界面，金币由 session 显示为无限。
        openPrepBuy(player);
    }

    /** 局内菜单的「重新购买武器」：死斗随时可用；生化只在 PREP 阶段。 */
    public void reselectWeapon(Player player) {
        if (isBio()) {
            if (phase != MatchPhase.PREP) {
                player.sendMessage(Component.text("生化只有回合准备阶段能购买。", NamedTextColor.RED));
                return;
            }
            markAwaitingLoadout(player.getUniqueId());
            openPrepBuy(player);
            return;
        }
        if (!isFfa()) {
            player.sendMessage(Component.text("只有个人死斗/生化可以重新购买武器。", NamedTextColor.RED));
            return;
        }
        if (!awaitingLoadout.contains(player.getUniqueId())) {
            markAwaitingLoadout(player.getUniqueId());
            Location wait = respawnLocation(player);
            if (wait != null) {
                player.teleport(wait);
            }
        }
        openLoadout(player);
    }

    /** 从购买界面直接出战：保留已买武器，不再重置背包。 */
    public void spawnWithCurrentLoadout(Player player) {
        if ((!isFfa() && !isTdm() && !isBio()) || !awaitingLoadout.contains(player.getUniqueId())) {
            return;
        }
        awaitingLoadout.remove(player.getUniqueId());
        loadoutDeadline.remove(player.getUniqueId());
        dead.remove(player.getUniqueId());
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(5f);
        player.setExhaustion(0f);
        resetBreath(player.getUniqueId());
        applyMatchEffects(player);
        GameMenu.give(player);
        Location spawn = isBio() ? bioSpawn(player) : combatSpawn(player);
        if (spawn != null) {
            player.teleport(spawn);
        }
        if (isBio()) {
            bioEntered.add(player.getUniqueId());
        }
        markSpawnProtected(player.getUniqueId(), 30);
        player.closeInventory();
        player.sendActionBar(tr("match.actionbar.respawned"));
        updateSidebar();
    }

    /** 选枪确认：替换主武器并传送到随机战斗出生点。 */
    public void spawnWithLoadout(Player player, String weaponId) {
        if (!isFfa() && !isTdm()) {
            return;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null || plugin.weapons() == null) {
            return;
        }
        WeaponSpec spec = plugin.weapons().weapon(weaponId);
        if (spec == null) {
            return;
        }
        awaitingLoadout.remove(player.getUniqueId());
        loadoutDeadline.remove(player.getUniqueId());
        lastLoadout.put(player.getUniqueId(), weaponId);
        dead.remove(player.getUniqueId());
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(5f);
        player.setExhaustion(0f);
        resetBreath(player.getUniqueId());
        applyMatchEffects(player);
        if (plugin.weaponService() != null) {
            plugin.weaponService().resetCombatState(player);
            plugin.weaponService().removeMcgoItems(player);
            if (plugin.grenades() != null) {
                plugin.grenades().removeItems(player);
            }
            plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
            player.getInventory().setItem(0,
                    plugin.weaponService().items().createWeapon(spec, spec.magazine(), false));
        }
        GameMenu.give(player);
        Location spawn = combatSpawn(player);
        if (spawn != null) {
            player.teleport(spawn);
        }
        markSpawnProtected(player.getUniqueId(), 30);
        player.closeInventory();
        player.sendActionBar(tr("match.actionbar.selected", "weapon", spec.name()));
        updateSidebar();
    }

    /** 关闭选枪界面的兜底：上次武器，首次为 Block-19。 */
    public String lastLoadoutOrDefault(UUID uuid) {
        String id = lastLoadout.get(uuid);
        if (id != null) {
            return id;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        return plugin != null && plugin.weapons() != null
                ? plugin.weapons().defaultPistol() : "block19";
    }

    /**
     * 回合准备时对存活者：保留武器、补满弹药、回血、传回等待区。
     * 与 {@link #prepareRespawn} 的区别是**不删除已购买的武器**。
     */
    private void prepareRoundSurvivor(Player player) {
        player.setGameMode(GameMode.ADVENTURE);
        Location location = respawnLocation(player);
        if (location != null) {
            player.teleport(location);
        }
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(5f);
        player.setExhaustion(0f);
        resetBreath(player.getUniqueId());
        applyMatchEffects(player);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null) {
            plugin.weaponService().resetCombatState(player);
            refillAmmo(plugin, player);
            plugin.weaponService().items().fillEmptySlots(player);
        }
        if (isDefuse() && plugin != null && plugin.armorService() != null) {
            TeamColor team = teamOf(player.getUniqueId());
            if (team != null) {
                plugin.armorService().apply(player, team);
            }
        }
        if (isGhost() && plugin != null && plugin.ghost() != null) {
            plugin.ghost().prepare(player, this);
        }
        player.sendActionBar(tr("match.actionbar.prepare"));
    }

    private void refillAmmo(McGOPlugin plugin, Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            refillOne(plugin, player, stack);
        }
        refillOne(plugin, player, inventory.getItemInOffHand());
    }

    private void refillOne(McGOPlugin plugin, Player player, ItemStack stack) {
        if (!plugin.weaponService().items().isWeapon(stack)) {
            return;
        }
        String id = plugin.weaponService().items().weaponId(stack);
        WeaponSpec spec = plugin.weapons().weapon(id);
        if (spec == null) {
            return;
        }
        plugin.weaponService().items().setAmmo(stack, spec.magazine());
        plugin.weaponService().items().updateLore(stack, spec, spec.magazine(), false);
    }

    /**
     * 对局增益：速度 II + 夜视，并刷新防弹衣吸收。
     *
     * <p>防弹衣必须用真正的 `ABSORPTION` 药水效果，不能只 `setAbsorptionAmount`：
     * 26.2 的 `MAX_ABSORPTION` 会限制吸收上限，且客户端只在有效果时才显示黄心。
     */
    private void applyMatchEffects(Player player) {
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                PotionEffect.INFINITE_DURATION, 1, false, false, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,
                PotionEffect.INFINITE_DURATION, 0, false, false, true));
        applyAbsorptionEffect(player);
    }

    private void applyAbsorptionEffect(Player player) {
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        // 死斗/TDM 免费自带甲 II；爆破与生化按「本回合是否买了防弹衣」给（0 = 没有甲）。
        int level = (isDefuse() || isBio()) ? armorLevel(player.getUniqueId()) : 2;
        applyAbsorption(player, level);
    }

    /** 购买/退款防弹衣后立刻刷新吸收（含 ABSORPTION 效果与 MAX_ABSORPTION）。 */
    public void refreshArmor(Player player) {
        applyAbsorptionEffect(player);
    }

    private void applyAbsorption(Player player, int level) {
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        if (level <= 0) {
            player.setAbsorptionAmount(0);
            return;
        }
        // 默认 MAX_ABSORPTION 为 0，会夹掉所有吸收；抬高到 32（甲 II 的 12 有足够余量）。
        AttributeInstance maxAbsorption = player.getAttribute(Attribute.MAX_ABSORPTION);
        if (maxAbsorption != null && maxAbsorption.getBaseValue() < 32.0) {
            maxAbsorption.setBaseValue(32.0);
        }
        int amplifier = Math.min(2, level);
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,
                PotionEffect.INFINITE_DURATION, amplifier, false, false, true));
        player.setAbsorptionAmount(level >= 2 ? 12.0 : 8.0);
    }

    private void clearAbsorptionEffect(Player player) {
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        player.setAbsorptionAmount(0);
    }

    private void captureSnapshot(Player player) {
        AttributeInstance maxAbsorption = player.getAttribute(Attribute.MAX_ABSORPTION);
        snapshots.computeIfAbsent(player.getUniqueId(), id -> new PlayerSnapshot(
                player.getHealth(), player.getFoodLevel(), player.getSaturation(),
                player.getAbsorptionAmount(), player.getGameMode(),
                maxAbsorption == null ? 0 : maxAbsorption.getBaseValue(),
                player.getPotionEffect(PotionEffectType.SPEED),
                player.getPotionEffect(PotionEffectType.NIGHT_VISION),
                player.getPotionEffect(PotionEffectType.ABSORPTION)));
    }

    private void restoreSnapshot(Player player) {
        PlayerSnapshot snapshot = snapshots.remove(player.getUniqueId());
        if (snapshot == null || !player.isOnline()) {
            return;
        }
        player.removePotionEffect(PotionEffectType.SPEED);
        player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        AttributeInstance maxAbsorption = player.getAttribute(Attribute.MAX_ABSORPTION);
        if (maxAbsorption != null) {
            maxAbsorption.setBaseValue(snapshot.maxAbsorption());
        }
        player.setGameMode(snapshot.gameMode());
        if (snapshot.speed() != null) {
            player.addPotionEffect(snapshot.speed());
        }
        if (snapshot.nightVision() != null) {
            player.addPotionEffect(snapshot.nightVision());
        }
        if (snapshot.absorptionEffect() != null) {
            player.addPotionEffect(snapshot.absorptionEffect());
        }
        player.setAbsorptionAmount(snapshot.absorption());
        player.setFoodLevel(snapshot.food());
        player.setSaturation(snapshot.saturation());
        double max = player.getMaxHealth();
        player.setHealth(Math.max(1.0, Math.min(max, snapshot.health())));
    }

    private McGOPlayerData dataOf(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) {
            return null;
        }
        try {
            return new PlayerExt(player).getData(McGOPlayerData.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void updateTab(PlayerExt ext) {
        refreshTab();
    }

    /** 生化个人排名（1 起；未上榜给人数）。 */
    private int bioRankOf(UUID uuid) {
        Map<UUID, Integer> ranks = bioRanks(players());
        Integer rank = ranks.get(uuid);
        return rank == null ? players().size() : rank;
    }

    /** 侧边栏的「下次补给」提示：60 秒 / 120 秒两批。 */
    private String bioSupplyHint() {
        if (phase != MatchPhase.LIVE) {
            return "补给：进入战斗后刷新";
        }
        if (bioSecondsLeft > 120) {
            return "下次补给 " + formatSeconds(bioSecondsLeft - 120);
        }
        if (bioSecondsLeft > 60) {
            return "下次补给 " + formatSeconds(bioSecondsLeft - 60);
        }
        return "补给已全部刷新";
    }

    /**
     * 每 20t 刷一次 Tab：名字交给 MGC 的 {@code TabManager}（setPrefix/setSuffix），
     * 不再直接写 {@code playerListName}——那会和 TabManager 的托管名字互相覆盖。
     */
    private void refreshTab() {
        if (phase == MatchPhase.ENDED) {
            return;
        }
        List<PlayerExt> roster = players();
        if (roster.isEmpty()) {
            return;
        }
        Map<UUID, Integer> ranks = modeType == Mode.BIOCHEM ? bioRanks(roster) : Map.of();
        Component header = tabHeader();
        Component footer = tabFooter(roster);
        String roomTag = game.getGameRoom() == null ? "?" : game.getGameRoom().getRoomName();
        var tab = MCZJUGameCore.getTabManager();
        for (PlayerExt ext : roster) {
            Player player = ext.player();
            if (player == null || !player.isOnline()) {
                continue;
            }
            UUID uuid = ext.getUniqueId();
            boolean dead = isDead(uuid);
            boolean spectator = isSpectator(uuid);
            boolean zombie = modeType == Mode.BIOCHEM && bioZombies.contains(uuid);
            int value = modeType == Mode.BIOCHEM ? pointsOf(uuid) : killsOf(uuid);
            int rank = ranks.getOrDefault(uuid, 0);
            String signature = roomTag + '|' + teamOf(uuid) + '|' + dead + '|' + spectator
                    + '|' + zombie + '|' + value + '|' + rank;
            if (!signature.equals(tabCache.get(uuid))) {
                tabCache.put(uuid, signature);
                tab.setPrefix(game, ext, tabPrefix(roomTag, ext, dead, spectator, zombie));
                tab.setSuffix(game, ext, tabSuffix(dead, value, rank));
            }
            player.sendPlayerListHeaderAndFooter(header, footer);
        }
    }

    /** 前缀：[房间] + 阵营标签（红/蓝/人类/僵尸）。 */
    private Component tabPrefix(String roomTag, PlayerExt ext, boolean dead, boolean spectator,
                                boolean zombie) {
        NamedTextColor tagColor = zombie ? NamedTextColor.GREEN
                : modeType == Mode.BIOCHEM ? NamedTextColor.WHITE
                : teamOf(ext.getUniqueId()) == null ? NamedTextColor.WHITE
                : teamOf(ext.getUniqueId()).color();
        String tag = zombie ? "[僵尸] "
                : modeType == Mode.BIOCHEM ? "[人类] "
                : modeType == Mode.FFA ? ""
                : teamOf(ext.getUniqueId()) == null ? "[未分队] "
                : teamOf(ext.getUniqueId()) == TeamColor.RED ? "[红] " : "[蓝] ";
        return Component.text("[" + roomTag + "] ", NamedTextColor.GOLD)
                .append(Component.text(tag, tagColor))
                .decoration(TextDecoration.STRIKETHROUGH, dead || spectator);
    }

    /** 后缀：击杀/积分 + 生化排名。 */
    private Component tabSuffix(boolean dead, int value, int rank) {
        Component suffix = Component.text(TabColumns.number(value, TabColumns.SCORE_WIDTH),
                NamedTextColor.WHITE);
        if (modeType == Mode.BIOCHEM && rank > 0) {
            suffix = suffix.append(Component.text(TabColumns.rank(rank), NamedTextColor.GRAY));
        }
        return suffix.decoration(TextDecoration.STRIKETHROUGH, dead);
    }

    private Component tabHeader() {
        String room = game.getGameRoom() == null ? "?" : game.getGameRoom().getRoomName();
        String second = switch (modeType) {
            case FFA -> "房间 " + players().size() + " 人 · 无时限";
            case TDM -> "红 " + teamKills(TeamColor.RED) + " : " + teamKills(TeamColor.BLUE) + " 蓝";
            case DEFUSE, GHOST -> "红 " + redWins + " : " + blueWins + " 蓝 · 第 " + roundNumber + " 回合";
            case BIOCHEM -> "第 " + roundNumber + " 回合";
        };
        return Component.text("⚔ " + modeType.displayName() + " · " + room, NamedTextColor.GOLD)
                .append(Component.newline())
                .append(Component.text(second, NamedTextColor.GRAY));
    }

    private Component tabFooter(List<PlayerExt> roster) {
        if (modeType != Mode.BIOCHEM) {
            return Component.text("按 Tab 查看 · /mcgo help", NamedTextColor.DARK_GRAY);
        }
        List<PlayerExt> top = new ArrayList<>(roster);
        top.sort(Comparator.comparingInt((PlayerExt ext) -> pointsOf(ext.getUniqueId())).reversed());
        StringBuilder builder = new StringBuilder("积分榜");
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            PlayerExt ext = top.get(i);
            builder.append("  ").append(i + 1).append(' ').append(ext.getName())
                    .append(' ').append(pointsOf(ext.getUniqueId()));
        }
        return Component.text(builder.toString(), NamedTextColor.GRAY);
    }

    /** 生化排名：按积分降序、并列同名次。 */
    private Map<UUID, Integer> bioRanks(List<PlayerExt> roster) {
        List<PlayerExt> sorted = new ArrayList<>(roster);
        sorted.sort(Comparator.comparingInt((PlayerExt ext) -> pointsOf(ext.getUniqueId()))
                .reversed().thenComparing(PlayerExt::getName));
        Map<UUID, Integer> ranks = new HashMap<>();
        int lastPoints = Integer.MIN_VALUE;
        int lastRank = 0;
        for (int i = 0; i < sorted.size(); i++) {
            PlayerExt ext = sorted.get(i);
            int value = pointsOf(ext.getUniqueId());
            int rank = value == lastPoints ? lastRank : i + 1;
            ranks.put(ext.getUniqueId(), rank);
            lastPoints = value;
            lastRank = rank;
        }
        return ranks;
    }

    private void ensureTabTask() {
        if (tabTask != null) {
            return;
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null) {
            return;
        }
        tabTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshTab, 20L, 20L);
    }

    /** 退出房间/未开局离开时补清 Tab（不留页眉页脚到下一个游戏）。 */
    public void clearTab(Player player) {
        resetTab(player);
    }

    /** 离开对局/结束时把 Tab 还原成原版名字，别把 [房间] 前缀带回大厅。 */
    private void resetTab(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        // 名字归 MGC TabManager 管：清掉我们的装饰，由它恢复托管状态。
        MCZJUGameCore.getTabManager().resetPlayer(game, new PlayerExt(player));
        player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
    }

    private void updateSidebar() {
        try {
            updateSidebarInternal();
        } catch (Throwable error) {
            // 侧边栏任务一旦抛异常就会被 Bukkit 取消，右侧栏从此永久消失。
            // 这里兜住异常，保证 5t 后还能继续尝试更新。
            McGOPlugin sidePlugin = McGOPlugin.getInstance();
            if (sidePlugin != null) {
                sidePlugin.getLogger().warning("侧边栏更新失败：" + error);
            }
        }
    }

    private void updateSidebarInternal() {
        if (sidebars.isEmpty()) {
            return;
        }
        if (nameTagsDirty) {
            nameTags.refreshAll(this);
            nameTagsDirty = false;
        }
        long nowTick = Bukkit.getCurrentTick();
        tickSurvival(nowTick);
        for (PlayerExt player : players()) {
            Sidebar personal = sidebars.get(player.getUniqueId());
            if (personal == null) {
                continue;
            }
            UUID uuid = player.getUniqueId();
            if (awaitingLoadout.contains(uuid)
                    && nowTick >= loadoutDeadline.getOrDefault(uuid, (int) nowTick)) {
                loadoutDeadline.remove(uuid);
                McGOPlugin autoPlugin = McGOPlugin.getInstance();
                if (autoPlugin != null) {
                    Bukkit.getScheduler().runTask(autoPlugin, () -> {
                        if (player.player().isOnline() && awaitingLoadout.contains(uuid)) {
                            spawnWithCurrentLoadout(player.player());
                        }
                    });
                }
            }
            if (phase == MatchPhase.LIVE && nowTick % 20 == 0
                    && player.player().getHealth() <= 6.0
                    && McGOPlugin.getInstance() != null
                    && McGOPlugin.getInstance().shopService() != null) {
                McGOPlayerData d = McGOPlugin.getInstance().shopService().data(player.player());
                if (d != null && d.lowHealthWarning) {
                    lowHealthFeedback(player.player());
                }
            }
            List<Component> lines = buildSidebarLines(uuid);
            List<Component> previous = sidebarLines.put(uuid, lines);
            if (!lines.equals(previous)) {
                personal.update(lines);
            }
        }
    }

    /** 低血量：屏幕边缘红粒子 + 心跳；只用本人客户端粒子。 */
    private void lowHealthFeedback(Player player) {
        player.sendActionBar(tr("match.actionbar.low-health"));
        // 用户 2026-12-09：低血量只保留心跳，不再有屏幕边缘粒子。
        player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 0.35f, 1.15f);
    }

    private Component tr(String key, String... replacements) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        Messages messages = plugin == null ? null : plugin.messages();
        return messages == null ? Component.text(key) : messages.text(key, replacements);
    }

    private String trRaw(String key, String... replacements) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        Messages messages = plugin == null ? null : plugin.messages();
        if (messages == null) {
            return key;
        }
        String raw = messages.raw(key);
        if (raw == null) {
            return key;
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            raw = raw.replace("{" + replacements[i] + "}", replacements[i + 1]);
        }
        return raw;
    }

    private List<Component> buildSidebarLines(UUID uuid) {
        List<Component> lines = new ArrayList<>();
        if (isBio()) {
            int humans = bioAliveHumans().size();
            int zombies = bioAliveZombies().size();
            lines.add(Component.text("人类 ", NamedTextColor.WHITE)
                    .append(Component.text(humans, NamedTextColor.GREEN))
                    .append(Component.text("   :   ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(zombies, NamedTextColor.RED))
                    .append(Component.text(" 僵尸", NamedTextColor.DARK_GREEN)));
            lines.add(Component.text("第 " + roundNumber + " / " + bioTotalRounds() + " 回合",
                    NamedTextColor.GRAY));
            lines.add(Sidebar.divider());
            boolean out = bioEliminated.contains(uuid);
            boolean zombie = bioZombies.contains(uuid);
            lines.add(Component.text(out ? "你是 已出局（观战）" : zombie ? "你是 僵尸" : "你是 人类",
                    out ? NamedTextColor.GRAY : zombie ? NamedTextColor.GREEN : NamedTextColor.WHITE));
            lines.add(Component.text("积分 " + pointsOf(uuid) + " · 第 " + bioRankOf(uuid) + " 名",
                    NamedTextColor.GOLD));
            lines.add(Sidebar.divider());
            lines.add(Component.text(phase == MatchPhase.PREP
                            ? "感染倒计时 " + formatSeconds(bioSecondsLeft)
                            : "本回合剩余 " + formatSeconds(bioSecondsLeft),
                    phase == MatchPhase.PREP ? NamedTextColor.YELLOW : NamedTextColor.WHITE));
            lines.add(Component.text(bioSupplyHint(), NamedTextColor.AQUA));
            return lines;
        }
        if (isFfa()) {
            lines.add(tr("match.sidebar.kill", "kills", String.valueOf(killsOf(uuid))));
            lines.add(Sidebar.divider());
            if (awaitingLoadout.contains(uuid)) {
                lines.add(tr("match.sidebar.choosing"));
            } else if (dead.contains(uuid)) {
                lines.add(tr("match.sidebar.respawning"));
            } else {
                lines.add(tr("match.sidebar.deaths",
                        "deaths", String.valueOf(deathsOf(uuid)),
                        "online", String.valueOf(players().size())));
            }
            return lines;
        }
        if (isDefuse()) {
            lines.add(tr("match.sidebar.score",
                    "red", String.valueOf(redWins), "blue", String.valueOf(blueWins)));
            lines.add(tr("match.sidebar.round",
                    "rounds", String.valueOf(totalRounds()),
                    "wins", String.valueOf(winRounds()),
                    "round", String.valueOf(roundNumber)));
            lines.add(Sidebar.divider());
            TeamColor mine = teamOf(uuid);
            boolean watching = spectators.contains(uuid);
            String team = watching ? trRaw("match.sidebar.roles.spectator")
                    : mine == null ? trRaw("match.sidebar.roles.unassigned")
                    : trRaw(mine == TeamColor.RED ? "team.red" : "team.blue");
            String role = watching ? trRaw("match.sidebar.roles.spectator")
                    : mine == null ? trRaw("match.sidebar.roles.unassigned")
                    : trRaw(mine == attackTeam ? "match.sidebar.roles.attacking" : "match.sidebar.roles.defending");
            lines.add(trRawComponent("match.sidebar.role", "team", team, "role", role));
            lines.add(tr("match.sidebar.alive",
                    "alive", String.valueOf(aliveCount()), "roster", String.valueOf(rosterCount())));
            lines.add(Sidebar.divider());
            if (isGhost()) {
                lines.add(Component.text("补给：防守方 5 份", NamedTextColor.AQUA));
            } else {
                lines.add(tr("match.sidebar.coins", "coins", String.valueOf(moneyOf(uuid))));
            }
            lines.add(tr("match.sidebar.kd",
                    "kills", String.valueOf(killsOf(uuid)), "deaths", String.valueOf(deathsOf(uuid))));
            lines.add(Sidebar.divider());
            lines.add(timerLine());
            return lines;
        }
        lines.add(tr("match.sidebar.score",
                "red", String.valueOf(teamKills(TeamColor.RED)),
                "blue", String.valueOf(teamKills(TeamColor.BLUE))));
        lines.add(tr("match.sidebar.remaining",
                "time", formatSeconds(remainingSeconds(roundDeadlineTick))));
        lines.add(Sidebar.divider());
        lines.add(tr("match.sidebar.kd",
                "kills", String.valueOf(killsOf(uuid)), "deaths", String.valueOf(deathsOf(uuid))));
        lines.add(tr("match.sidebar.alive",
                "alive", String.valueOf(aliveCount()), "roster", String.valueOf(rosterCount())));
        lines.add(Sidebar.divider());
        lines.add(tr("match.sidebar.target"));
        return lines;
    }

    private Component trRawComponent(String key, String... replacements) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        Messages messages = plugin == null ? null : plugin.messages();
        if (messages == null) {
            return Component.text(key);
        }
        String raw = messages.raw(key);
        if (raw == null) {
            return Component.text(key);
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            raw = raw.replace("{" + replacements[i] + "}", replacements[i + 1]);
        }
        return messages.text(key, replacements);
    }

    private Component timerLine() {
        if (phase == MatchPhase.PREP || phase == MatchPhase.OVERTIME_PREP) {
            return tr("match.sidebar.buy",
                    "time", formatSeconds(remainingSeconds(phaseDeadlineTick)));
        }
        if (phase == MatchPhase.ROUND_END) {
            return tr("match.sidebar.round-end",
                    "time", formatSeconds(remainingSeconds(phaseDeadlineTick)));
        }
        if (phase == MatchPhase.ENDED) {
            return tr("match.sidebar.ended");
        }
        if (bombPlanted) {
            return tr("match.sidebar.bomb", "time", formatSeconds(bombSecondsLeft));
        }
        return tr("match.sidebar.round-left",
                "time", formatSeconds(remainingSeconds(roundDeadlineTick)));
    }

    private int aliveCount() {
        int count = 0;
        for (PlayerExt player : players()) {
            UUID uuid = player.getUniqueId();
            if (hasTeam(uuid) && !dead.contains(uuid) && !awaitingLoadout.contains(uuid)) {
                count++;
            }
        }
        return count;
    }

    private int aliveOf(TeamColor team) {
        int count = 0;
        for (PlayerExt player : players()) {
            UUID uuid = player.getUniqueId();
            if (teamOf(uuid) == team && !dead.contains(uuid)
                    && !awaitingLoadout.contains(uuid) && !player.player().isDead()) {
                count++;
            }
        }
        return count;
    }

    private int rosterCount() {
        int count = 0;
        for (PlayerExt player : players()) {
            if (hasTeam(player.getUniqueId())) {
                count++;
            }
        }
        return count;
    }

    private int remainingSeconds(long deadlineTick) {
        long ticks = deadlineTick - Bukkit.getCurrentTick();
        if (ticks <= 0) {
            return 0;
        }
        return (int) ((ticks + 19) / 20);
    }

    private String formatSeconds(int totalSeconds) {
        int seconds = Math.max(0, totalSeconds);
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    // ------------------------------------------------------------------
    // 生化（0015）
    // ------------------------------------------------------------------

    public boolean isBio() {
        return modeType == Mode.BIOCHEM;
    }

    public boolean isZombie(UUID uuid) {
        return bioZombies.contains(uuid);
    }

    public boolean isBioEliminated(UUID uuid) {
        return bioEliminated.contains(uuid);
    }

    private int bioTotalRounds() {
        long rounds = room.winRounds == null ? 9L : room.winRounds;
        return (int) Math.max(5L, Math.min(13L, rounds));
    }

    /** 生化一局的开场：清理装备、发白色皮革甲、每人 3000 预算、进 30s 准备。 */
    public void startBio() {
        roundNumber = 1;
        bioZombies.clear();
        bioEliminated.clear();
        phase = MatchPhase.PREP;
        bioSecondsLeft = 30;
        bioBerserkGiven = false;
        bioEntered.clear();
        McGOPlugin plugin = McGOPlugin.getInstance();
        for (PlayerExt ext : players()) {
            if (ext.player().isOnline()) {
                prepareBioPlayer(ext.player());
            }
        }
        ensureSidebar();
        ensureTabTask();
        if (bioTask != null) {
            bioTask.cancel();
        }
        bioTask = Bukkit.getScheduler().runTaskTimer(plugin, this::bioTick, 0L, 20L);
    }

    /**
     * 生化每回合的准备：先发 Block-19 + 小刀 + 白色皮革甲，再弹购买界面，玩家留在等待区买；
     * 关掉界面（或点「进入地图」）就传送到生化重生点；20 秒没买完由 {@link #bioTick()} 强制送进图。
     */
    private void prepareBioPlayer(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        player.setGameMode(GameMode.ADVENTURE);
        clearMatchItems(player);
        // 生化每回合重置防弹衣：上一回合买的甲不带入下一回合（钱也清零重发 3000）。
        armorLevel.remove(player.getUniqueId());
        clearAbsorptionEffect(player);
        if (plugin != null) {
            io.mczju.mcgo.game.bio.BioKit.applyHuman(plugin, player);
            if (plugin.weaponService() != null && plugin.weapons() != null) {
                // 初始就有手枪 + 小刀（1 号槽手枪、3 号槽小刀、2/4/5 号槽占位符）。
                plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
            }
        }
        money.put(player.getUniqueId(), 3000);
        Location wait = respawnLocation(player);
        if (wait != null) {
            player.teleport(wait);
        }
        applyMatchEffects(player);
        markAwaitingLoadout(player.getUniqueId());
        if (plugin != null) {
            openPrepBuy(player);
        }
    }

    private void bioTick() {
        if (phase == MatchPhase.PREP) {
            // 前 20 秒是购买时间；剩 10 秒时把还在等待区的人强制送进地图（含没买完的）。
            if (bioSecondsLeft == 10) {
                for (PlayerExt ext : players()) {
                    Player player = ext.player();
                    if (player.isOnline() && awaitingLoadout.contains(ext.getUniqueId())
                            && !bioEntered.contains(ext.getUniqueId())) {
                        spawnWithCurrentLoadout(player);
                    }
                }
                msgAll(Component.text("购买时间结束，已进入地图", NamedTextColor.YELLOW));
            }
            if (bioSecondsLeft <= 10 && bioSecondsLeft > 0) {
                for (PlayerExt ext : players()) {
                    Player player = ext.player();
                    player.showTitle(Title.title(
                            Component.text(bioSecondsLeft, NamedTextColor.GOLD),
                            Component.text("僵尸即将出现", NamedTextColor.RED),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(200))));
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.2f);
                }
            }
            if (bioSecondsLeft <= 0) {
                beginBioLive();
                return;
            }
            bioSecondsLeft--;
            return;
        }
        if (phase != MatchPhase.LIVE) {
            return;
        }
        if (bioSecondsLeft == 120 || bioSecondsLeft == 60) {
            McGOPlugin plugin = McGOPlugin.getInstance();
            if (plugin != null && plugin.supply() != null) {
                plugin.supply().spawnWave(room.getRoomName(), 5,
                        io.mczju.mcgo.game.supply.SupplyService.Audience.HUMAN);
            }
        }
        if (bioSecondsLeft <= 0) {
            endBioRound(true);
            return;
        }
        bioSecondsLeft--;
    }

    private void beginBioLive() {
        McGOPlugin plugin = McGOPlugin.getInstance();
        phase = MatchPhase.LIVE;
        bioSecondsLeft = 150;
        // 人类已经在倒计时前被送进地图；感染时**原地**变僵尸，不再统一传送（否则阵型全乱）。
        bioInitialHumans = players().size();
        int zombieCount = io.mczju.mcgo.game.bio.ZombiePicker.count(players().size(), 20, 1);
        List<PlayerExt> pool = new ArrayList<>(players());
        java.util.Collections.shuffle(pool, random);
        for (int i = 0; i < zombieCount && i < pool.size(); i++) {
            convertToZombie(pool.get(i).player());
        }
        for (PlayerExt ext : players()) {
            Player player = ext.player();
            player.showTitle(Title.title(Component.text("感染开始", NamedTextColor.RED),
                    Component.text("人类 " + bioAliveHumans().size() + " · 僵尸 "
                            + bioAliveZombies().size(), NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(300))));
        }
    }

    /** 人类被击杀 → 原地变成僵尸。由 BioListener 在致死伤害结算前调用。 */
    public void convertToZombie(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (bioZombies.contains(uuid)) {
            return;
        }
        bioZombies.add(uuid);
        bioEliminated.remove(uuid);
        McGOPlugin plugin = McGOPlugin.getInstance();
        clearMatchItems(player);
        if (plugin != null && plugin.weaponService() != null) {
            io.mczju.mcgo.game.bio.BioKit.applyZombie(plugin, player, plugin.weaponService().items());
        }
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(20.0);
        markSpawnProtected(uuid, 30);
        player.showTitle(Title.title(Component.text("你被感染了", NamedTextColor.RED),
                Component.text("人类还剩 " + bioAliveHumans().size(), NamedTextColor.GRAY),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
        msgAll(Component.text("[感染] ", NamedTextColor.RED)
                .append(Component.text(player.getName(), NamedTextColor.WHITE))
                .append(Component.text(" 变成了僵尸", NamedTextColor.RED)));
        checkBioEnd();
    }

    /** 僵尸死亡：被小刀/生化手雷 → 永久出局；否则 1.5 秒后在生化重生点复活。 */
    public void onBioDeath(Player victim) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        UUID uuid = victim.getUniqueId();
        DamageKind kind = plugin != null && plugin.weaponService() != null
                ? plugin.weaponService().lastKind(victim) : null;
        boolean permanent = kind == DamageKind.KNIFE || kind == DamageKind.TRUE;
        if (!bioZombies.contains(uuid)) {
            convertToZombie(victim);
            return;
        }
        if (permanent) {
            if (bioEliminated.contains(uuid)) {
                return;
            }
            bioEliminated.add(uuid);
            // 统一走 MGC SpectatorSession：死亡屏 → 旁观，下一回合 revive。
            spectate(victim);
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!victim.isOnline()) {
                    return;
                }
                victim.spigot().respawn();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!victim.isOnline()) {
                        return;
                    }
                    bioZombies.add(uuid);
                    clearMatchItems(victim);
                    if (plugin != null && plugin.weaponService() != null) {
                        io.mczju.mcgo.game.bio.BioKit.applyZombie(plugin, victim, plugin.weaponService().items());
                    }
                    victim.setGameMode(GameMode.ADVENTURE);
                    Location spawn = bioSpawn(victim);
                    if (spawn != null) {
                        victim.teleport(spawn);
                    }
                    markSpawnProtected(uuid, 30);
                }, 2L);
            }, 1L);
        }
        checkBioEnd();
    }

    private void checkBioEnd() {
        if (phase != MatchPhase.LIVE) {
            return;
        }
        if (bioAliveHumans().isEmpty()) {
            endBioRound(false);
            return;
        }
        if (bioAliveZombies().isEmpty()) {
            endBioRound(true);
            return;
        }
        checkBerserk();
    }

    /**
     * 暴走：存活人类 ≤ max(1, floor(开局人类 × 20%)) 时，给每名幸存人类一瓶强化剂（每回合一次）。
     *
     * <p>阈值用「≤」而不是草案的「<」：5 人房 floor(4×0.2)=0，严格小于永远不触发；
     * 改成 ≤ 后小房间自然退化为「最后 1 人暴走」。
     */
    private void checkBerserk() {
        if (bioBerserkGiven || phase != MatchPhase.LIVE) {
            return;
        }
        int alive = bioAliveHumans().size();
        if (!io.mczju.mcgo.game.bio.BerserkRules.shouldTrigger(alive, bioInitialHumans)) {
            return;
        }
        bioBerserkGiven = true;
        McGOPlugin plugin = McGOPlugin.getInstance();
        for (Player player : bioAliveHumans()) {
            player.getInventory().setItem(4, io.mczju.mcgo.game.bio.BioKit.berserkItem(plugin));
            // 按要求只给大字标题，不解释效果。
            player.showTitle(Title.title(
                    Component.text("暴走开启", NamedTextColor.GOLD, TextDecoration.BOLD),
                    Component.empty(),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(300))));
        }
    }

    private List<Player> bioAliveHumans() {
        List<Player> list = new ArrayList<>();
        for (PlayerExt ext : players()) {
            Player player = ext.player();
            if (player == null || !player.isOnline()) {
                continue;
            }
            UUID uuid = ext.getUniqueId();
            if (bioZombies.contains(uuid) || bioEliminated.contains(uuid)) {
                continue;
            }
            list.add(player);
        }
        return list;
    }

    private List<Player> bioAliveZombies() {
        List<Player> list = new ArrayList<>();
        for (UUID uuid : bioZombies) {
            if (bioEliminated.contains(uuid)) {
                continue;
            }
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                list.add(player);
            }
        }
        return list;
    }

    private void endBioRound(boolean humanWin) {
        if (phase != MatchPhase.LIVE) {
            return;
        }
        phase = MatchPhase.ROUND_END;
        if (bioTask != null) {
            bioTask.cancel();
            bioTask = null;
        }
        for (PlayerExt ext : players()) {
            UUID uuid = ext.getUniqueId();
            boolean zombie = bioZombies.contains(uuid);
            if (!bioEliminated.contains(uuid) && zombie != humanWin) {
                addPoint(uuid, 1);
            }
            Player player = ext.player();
            player.showTitle(Title.title(
                    Component.text(humanWin ? "人类守住了" : "僵尸占领了全场",
                            humanWin ? NamedTextColor.GREEN : NamedTextColor.RED),
                    Component.text("第 " + roundNumber + " / " + bioTotalRounds() + " 回合",
                            NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1800), Duration.ofMillis(400))));
        }
        Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            if (roundNumber >= bioTotalRounds()) {
                finishBioMatch();
            } else {
                nextBioRound();
            }
        }, 20L * 8);
    }

    private void nextBioRound() {
        roundNumber++;
        bioZombies.clear();
        bioEliminated.clear();
        phase = MatchPhase.PREP;
        bioSecondsLeft = 30;
        bioBerserkGiven = false;
        bioEntered.clear();
        reviveSpectators();
        McGOPlugin plugin = McGOPlugin.getInstance();
        for (PlayerExt ext : players()) {
            if (ext.player().isOnline()) {
                prepareBioPlayer(ext.player());
            }
        }
        if (bioTask == null && plugin != null) {
            bioTask = Bukkit.getScheduler().runTaskTimer(plugin, this::bioTick, 0L, 20L);
        }
    }

    private void finishBioMatch() {
        phase = MatchPhase.ENDED;
        List<BioScore> scores = bioScores();
        BioScore winner = scores.isEmpty() ? null : scores.get(0);
        String winnerName = winner == null ? "无人" : winner.name();
        int bestPoints = winner == null ? 0 : winner.points();
        for (Map.Entry<UUID, String> entry : matchRoster.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                continue;
            }
            player.showTitle(Title.title(Component.text("生化结束", NamedTextColor.GOLD),
                    Component.text(winnerName + " 获胜（" + bestPoints + " 分）", NamedTextColor.WHITE),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(3000), Duration.ofMillis(500))));
            if (player.isDead()) {
                com.github.mczjuops.mczjugamecore.utils.PlayerModeSwitch.forceRespawn(player, () -> {
                });
            }
        }
        McGOPlugin plugin = McGOPlugin.getInstance();
        // 死亡屏里的玩家先复活，4 tick 后再开结算，否则最后阵亡的人看不到界面。
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Map.Entry<UUID, String> entry : matchRoster.entrySet()) {
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player == null || !player.isOnline()) {
                    continue;
                }
                io.mczju.mcgo.ui.McGoMenuHolder holder = new io.mczju.mcgo.ui.McGoMenuHolder(
                        io.mczju.mcgo.ui.McGoMenuHolder.Type.BIO_RESULT, game, room);
                io.mczju.mcgo.ui.BioResultMenu.open(player, holder, scores, bioTotalRounds());
            }
        }, 4L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (plugin != null && plugin.isEnabled()) {
                com.github.mczjuops.mczjugamecore.MCZJUGameCore.getGameManager().endGame(game);
            }
        }, 20L * 15);
    }

    /** 生化成绩单：按积分降序（并列按名字），供结算界面使用。 */
    public record BioScore(UUID uuid, String name, int points, int kills, boolean zombie, boolean eliminated) {
    }

    public List<BioScore> bioScores() {
        List<BioScore> list = new ArrayList<>();
        for (Map.Entry<UUID, String> entry : matchRoster.entrySet()) {
            UUID uuid = entry.getKey();
            list.add(new BioScore(uuid, entry.getValue(), pointsOf(uuid), killsOf(uuid),
                    bioZombies.contains(uuid), bioEliminated.contains(uuid)));
        }
        list.sort(Comparator.comparingInt(BioScore::points).reversed()
                .thenComparing(BioScore::name));
        return list;
    }

    private Location bioSpawn(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            Location spawn = plugin.roomBindings().randomSpawn(room.getRoomName(), "bio", random);
            if (spawn != null) {
                return spawn;
            }
            spawn = plugin.roomBindings().randomSpawn(room.getRoomName(), "ffa", random);
            if (spawn != null) {
                return spawn;
            }
        }
        return respawnLocation(player);
    }

    private Location spectatorSpawn(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null && binding.spectator != null) {
                return binding.spectator;
            }
        }
        return respawnLocation(player);
    }

    private void clearMatchItems(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin == null) {
            return;
        }
        if (plugin.weaponService() != null) {
            plugin.weaponService().resetCombatState(player);
            plugin.weaponService().removeMcgoItems(player);
        }
        if (plugin.grenades() != null) {
            plugin.grenades().removeItems(player);
        }
        if (plugin.bombService() != null) {
            plugin.bombService().removeItems(player);
        }
    }

    private void msgAll(Component message) {
        for (PlayerExt ext : players()) {
            if (ext.player() != null && ext.player().isOnline()) {
                ext.player().sendMessage(message);
            }
        }
    }

    private String modeName() {
        return switch (modeType) {
            case FFA -> trRaw("match.mode.ffa");
            case DEFUSE -> trRaw("match.mode.defuse");
            case TDM -> trRaw("match.mode.tdm");
            // 1.1 新模式：文案键还没进 messages.yml，先用枚举里的中文名，避免缺键显示成 key。
            case BIOCHEM, GHOST -> modeType.displayName();
        };
    }

    private String phaseName() {
        return switch (phase) {
            case WAITING -> "等待";
            case COUNTDOWN -> "倒计时 " + Math.max(0, countdownSeconds + 1);
            case PREP -> "准备";
            case OVERTIME_PREP -> "加时准备";
            case LIVE -> "进行中";
            case ROUND_END -> "回合结束";
            case ENDED -> "结束";
        };
    }
}
