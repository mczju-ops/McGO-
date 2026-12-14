package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.AbstractGame;
import com.github.mczjuops.mczjugamecore.game.GameState;
import com.github.mczjuops.mczjugamecore.game.kit.hud.Sidebar;
import com.github.mczjuops.mczjugamecore.game.kit.spectator.SpectatorSession;
import com.github.mczjuops.mczjugamecore.game.kit.team.GameTeam;
import com.github.mczjuops.mczjugamecore.game.kit.team.TeamSession;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import com.github.mczjuops.mczjugamecore.player.tab.TabManager;
import com.github.mczjuops.mczjugamecore.utils.PlayerModeSwitch;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.combat.DamageKind;
import io.mczju.mcgo.config.Messages;
import io.mczju.mcgo.economy.GoCoinService;
import io.mczju.mcgo.game.bio.BerserkRules;
import io.mczju.mcgo.game.bio.BioEvolutionRules;
import io.mczju.mcgo.game.bio.BioKit;
import io.mczju.mcgo.game.bio.BioPointsRules;
import io.mczju.mcgo.game.bio.HealthBoostRules;
import io.mczju.mcgo.game.bio.ZombiePicker;
import io.mczju.mcgo.game.bio.ZombieSkill;
import io.mczju.mcgo.game.mode.Mode;
import io.mczju.mcgo.game.supply.SupplyService;
import io.mczju.mcgo.map.RoomBindingService;
import io.mczju.mcgo.player.McGOPlayerData;
import io.mczju.mcgo.ui.BioResultMenu;
import io.mczju.mcgo.ui.BuyMenu;
import io.mczju.mcgo.ui.GameMenu;
import io.mczju.mcgo.ui.GhostResultMenu;
import io.mczju.mcgo.ui.McGoMenuHolder;
import io.mczju.mcgo.ui.McGoMenuHolder.Type;
import io.mczju.mcgo.weapon.WeaponSpec;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

public final class MatchSession {
   private static final int DEFUSE_BUY_SECONDS = 20;
   private static final int ROUND_END_SECONDS = 8;
   private static final int OVERTIME_PREP_SECONDS = 15;
   private static final int MATCH_END_SECONDS = 15;
   private static final int TDM_SECONDS = 600;
   private final McGOGame game;
   private final McGORoom room;
   private final GameTeam redTeam;
   private final GameTeam blueTeam;
   private TeamSession teamSession;
   private final Map<UUID, TeamColor> lockedTeams;
   private final Set<UUID> ready;
   private final Set<UUID> left;
   private final Map<UUID, Integer> kills;
   private final Map<UUID, Integer> deaths;
   private final Map<UUID, Integer> money;
   private final Set<UUID> kits;
   private final Map<UUID, Integer> armorLevel;
   private final Set<UUID> dead;
   private final Map<UUID, String> lastWeapon;
   private final Set<UUID> headshotVictims;
   private final Map<UUID, Integer> lastDamageTick;
   private final Map<UUID, Integer> nextBreathHealTick;
   private final Set<UUID> awaitingLoadout;
   private final Map<UUID, String> lastLoadout;
   private final Map<UUID, Integer> loadoutDeadline;
   private final Map<UUID, Integer> spawnProtectionUntil;
   private final Set<UUID> spectators;
   private final Set<UUID> bioZombies;
   private final Set<UUID> bioEliminated;
   private BukkitTask bioTask;
   private int bioSecondsLeft;
   private int bioInitialHumans;
   private boolean bioBerserkGiven;
   private final Map<UUID, String> matchRoster;
   private final Map<UUID, Mode> sidebarModes;
   private final Set<UUID> bioEntered;
   private final Map<TeamColor, Integer> teamKills;
   private final Map<UUID, Sidebar> sidebars;
   private final Map<UUID, List<Component>> sidebarLines;
   private final Map<UUID, Integer> points;
   private final Map<UUID, String> tabCache;
   private final NameTagService nameTags;
   private boolean nameTagsDirty;
   private final Map<UUID, PlayerSnapshot> snapshots;
   private final Map<UUID, Long> ffaAnchor;
   private final Random random;
   private BukkitTask ffaRewardTask;
   private MatchPhase phase;
   private Mode modeType;
   private UUID owner;
   private boolean transferSelecting;
   private int countdownSeconds;
   private BukkitTask countdownTask;
   private BukkitTask sidebarTask;
   private BukkitTask tabTask;
   private BukkitTask matchEndTask;
   private BukkitTask roundTask;
   private int roundNumber;
   private int redWins;
   private int blueWins;
   private int redLossStreak;
   private int blueLossStreak;
   private boolean halfSwapped;
   private TeamColor attackTeam;
   private boolean bombPlanted;
   private int redRewardRound;
   private int blueRewardRound;
   private long phaseDeadlineTick;
   private long roundDeadlineTick;
   private int bombSecondsLeft;
   private SpectatorSession spectatorSession;

   public MatchSession(McGOGame game, McGORoom room) {
      this.redTeam = new GameTeam("red", "红队", NamedTextColor.RED, Material.RED_CONCRETE);
      this.blueTeam = new GameTeam("blue", "蓝队", NamedTextColor.BLUE, Material.BLUE_CONCRETE);
      this.lockedTeams = new HashMap();
      this.ready = new HashSet();
      this.left = new HashSet();
      this.kills = new HashMap();
      this.deaths = new HashMap();
      this.money = new HashMap();
      this.kits = new HashSet();
      this.armorLevel = new HashMap();
      this.dead = new HashSet();
      this.lastWeapon = new HashMap();
      this.headshotVictims = new HashSet();
      this.lastDamageTick = new HashMap();
      this.nextBreathHealTick = new HashMap();
      this.awaitingLoadout = new HashSet();
      this.lastLoadout = new HashMap();
      this.loadoutDeadline = new HashMap();
      this.spawnProtectionUntil = new HashMap();
      this.spectators = new HashSet();
      this.bioZombies = new HashSet();
      this.bioEliminated = new HashSet();
      this.matchRoster = new HashMap();
      this.sidebarModes = new HashMap();
      this.bioEntered = new HashSet();
      this.teamKills = new HashMap();
      this.sidebars = new HashMap();
      this.sidebarLines = new HashMap();
      this.points = new HashMap();
      this.tabCache = new HashMap();
      this.nameTags = new NameTagService();
      this.nameTagsDirty = true;
      this.snapshots = new HashMap();
      this.ffaAnchor = new HashMap();
      this.random = new Random();
      this.phase = MatchPhase.WAITING;
      this.countdownSeconds = 10;
      this.roundNumber = 1;
      this.attackTeam = TeamColor.RED;
      this.redRewardRound = 1;
      this.blueRewardRound = 1;
      this.game = game;
      this.room = room;
      this.modeType = Mode.fromRoomValue(room.mode);
   }

   public McGOGame game() {
      return this.game;
   }

   public McGORoom room() {
      return this.room;
   }

   public MatchPhase phase() {
      return this.phase;
   }

   public String mode() {
      return this.modeType.name();
   }

   public Mode modeType() {
      return this.modeType;
   }

   public boolean isFfa() {
      return this.modeType == Mode.FFA;
   }

   public boolean isTdm() {
      return this.modeType == Mode.TDM;
   }

   public boolean isDefuse() {
      return this.modeType == Mode.DEFUSE || this.modeType == Mode.GHOST;
   }

   public boolean isGhost() {
      return this.modeType == Mode.GHOST;
   }

   public boolean isAttacker(UUID uuid) {
      TeamColor team = this.teamOf(uuid);
      return team != null && team == this.attackTeam;
   }

   public boolean canBuy() {
      boolean var10000;
      switch (this.modeType.buyPolicy()) {
         case FREE:
            var10000 = this.phase == MatchPhase.LIVE;
            break;
         case ROUND_ECONOMY:
         case BUDGET:
            var10000 = this.phase == MatchPhase.PREP || this.phase == MatchPhase.OVERTIME_PREP;
            break;
         case NONE:
            var10000 = false;
            break;
         default:
            throw new MatchException((String)null, (Throwable)null);
      }

      return var10000;
   }

   public boolean infiniteMoney() {
      return this.modeType.buyPolicy() == Mode.BuyPolicy.FREE;
   }

   public TeamColor attackTeam() {
      return this.attackTeam;
   }

   public boolean bombPlanted() {
      return this.bombPlanted;
   }

   public void setBombPlanted(boolean value) {
      this.bombPlanted = value;
   }

   public void setBombSecondsLeft(int seconds) {
      this.bombSecondsLeft = Math.max(0, seconds);
   }

   public int killsOf(UUID uuid) {
      return (Integer)this.kills.getOrDefault(uuid, 0);
   }

   public int deathsOf(UUID uuid) {
      return (Integer)this.deaths.getOrDefault(uuid, 0);
   }

   public int pointsOf(UUID uuid) {
      return (Integer)this.points.getOrDefault(uuid, 0);
   }

   public void addPoint(UUID uuid, int delta) {
      this.points.merge(uuid, delta, Integer::sum);
   }

   public int teamKills(TeamColor team) {
      return (Integer)this.teamKills.getOrDefault(team, 0);
   }

   public void markDead(UUID uuid) {
      this.dead.add(uuid);
   }

   public boolean isDead(UUID uuid) {
      return this.dead.contains(uuid);
   }

   public boolean isAwaitingLoadout(UUID uuid) {
      return this.awaitingLoadout.contains(uuid);
   }

   private void markAwaitingLoadout(UUID uuid) {
      this.awaitingLoadout.add(uuid);
      this.loadoutDeadline.put(uuid, Bukkit.getCurrentTick() + 600);
   }

   public void markWeapon(UUID victim, String weapon) {
      if (victim != null && weapon != null && !weapon.isBlank()) {
         this.lastWeapon.put(victim, weapon);
      }

   }

   public String weaponOf(UUID victim) {
      return (String)this.lastWeapon.get(victim);
   }

   public void markDamaged(UUID uuid) {
      if (uuid != null) {
         int now = Bukkit.getCurrentTick();
         this.lastDamageTick.put(uuid, now);
         this.nextBreathHealTick.remove(uuid);
      }
   }

   private void resetBreath(UUID uuid) {
      int now = Bukkit.getCurrentTick();
      this.lastDamageTick.put(uuid, now);
      this.nextBreathHealTick.remove(uuid);
   }

   private void tickSurvival(long nowTick) {
      if (!this.players().isEmpty()) {
         for(PlayerExt ext : this.players()) {
            Player player = ext.player();
            if (player.isOnline() && !player.isDead() && player.getGameMode() != GameMode.SPECTATOR) {
               player.setFoodLevel(20);
               player.setSaturation(5.0F);
               player.setExhaustion(0.0F);
               if (this.isFfa() && this.phase == MatchPhase.LIVE && !this.dead.contains(player.getUniqueId()) && !this.awaitingLoadout.contains(player.getUniqueId())) {
                  int lastDamage = (Integer)this.lastDamageTick.getOrDefault(player.getUniqueId(), (int)nowTick);
                  if (nowTick - (long)lastDamage >= 160L) {
                     double max = player.getMaxHealth();
                     if (!(player.getHealth() >= max)) {
                        int next = (Integer)this.nextBreathHealTick.getOrDefault(player.getUniqueId(), (int)nowTick);
                        if (nowTick >= (long)next) {
                           player.setHealth(Math.min(max, player.getHealth() + (double)1.0F));
                           this.nextBreathHealTick.put(player.getUniqueId(), (int)nowTick + 50);
                        }
                     }
                  }
               }
            }
         }

      }
   }

   public void markHeadshot(UUID victim) {
      if (victim != null) {
         this.headshotVictims.add(victim);
      }

   }

   public boolean consumeHeadshot(UUID victim) {
      return this.headshotVictims.remove(victim);
   }

   public void clearHeadshot(UUID victim) {
      this.headshotVictims.remove(victim);
   }

   public void broadcastKill(UUID killer, UUID victim, String weapon, boolean headshot) {
      Player victimPlayer = Bukkit.getPlayer(victim);
      String victimName = victimPlayer == null ? "玩家" : victimPlayer.getName();
      Component line;
      if (killer != null && !killer.equals(victim)) {
         Player killerPlayer = Bukkit.getPlayer(killer);
         String killerName = killerPlayer == null ? "玩家" : killerPlayer.getName();
         TeamColor killerTeam = this.teamOf(killer);
         TeamColor victimTeam = this.teamOf(victim);
         String weaponName = weapon != null && !weapon.isBlank() ? weapon : this.trRaw("kill.unknown-weapon");
         String icon = "小刀".equals(weaponName) ? this.trRaw("kill.knife-icon") : (this.isExplosiveName(weaponName) ? this.trRaw("kill.explosive-icon") : "");
         Component linePart = this.tr("kill.prefix").append(Component.text(killerName, killerTeam == null ? NamedTextColor.WHITE : killerTeam.color())).append(this.tr("kill.arrow")).append(Component.text(icon + weaponName, NamedTextColor.WHITE));
         if (headshot) {
            linePart = linePart.append(this.tr("kill.headshot"));
         }

         line = linePart.append(Component.text(" ", NamedTextColor.GRAY)).append(Component.text(victimName, victimTeam == null ? NamedTextColor.WHITE : victimTeam.color()));
      } else {
         line = this.tr("kill.self").append(Component.text(victimName, NamedTextColor.WHITE)).append(this.tr("kill.fell"));
      }

      for(PlayerExt ext : this.players()) {
         ext.player().sendMessage(line);
      }

      this.lastWeapon.remove(victim);
   }

   private boolean isExplosiveName(String weapon) {
      return weapon.contains("手雷") || weapon.contains("闪光") || weapon.contains("毒气") || weapon.contains("炸弹");
   }

   public void markSpawnProtected(UUID uuid, int ticks) {
      this.spawnProtectionUntil.put(uuid, Bukkit.getCurrentTick() + Math.max(0, ticks));
   }

   public boolean isSpawnProtected(UUID uuid) {
      Integer until = (Integer)this.spawnProtectionUntil.get(uuid);
      if (until == null) {
         return false;
      } else if (Bukkit.getCurrentTick() >= until) {
         this.spawnProtectionUntil.remove(uuid);
         return false;
      } else {
         return true;
      }
   }

   public boolean isCombatReady(UUID uuid) {
      return this.phase == MatchPhase.LIVE && !this.dead.contains(uuid) && !this.awaitingLoadout.contains(uuid);
   }

   public void clearDead(UUID uuid) {
      this.dead.remove(uuid);
   }

   public int armorLevel(UUID uuid) {
      return (Integer)this.armorLevel.getOrDefault(uuid, 0);
   }

   public void setArmor(UUID uuid, int level) {
      if (level <= 0) {
         this.armorLevel.remove(uuid);
      } else {
         this.armorLevel.put(uuid, Math.min(2, level));
      }

      Player player = Bukkit.getPlayer(uuid);
      if (player != null && this.isDefuse()) {
         this.applyAbsorptionEffect(player);
      }

   }

   public boolean hasKit(UUID uuid) {
      return this.kits.contains(uuid);
   }

   public void giveKit(UUID uuid) {
      this.kits.add(uuid);
   }

   public void removeKit(UUID uuid) {
      this.kits.remove(uuid);
   }

   public int moneyOf(UUID uuid) {
      return this.infiniteMoney() ? 999999 : (Integer)this.money.getOrDefault(uuid, 0);
   }

   public boolean spend(UUID uuid, int amount) {
      if (this.infiniteMoney()) {
         return amount >= 0;
      } else if (amount < 0) {
         return false;
      } else {
         int current = this.moneyOf(uuid);
         if (amount == 0) {
            return true;
         } else if (current < amount) {
            return false;
         } else {
            this.money.put(uuid, current - amount);
            return true;
         }
      }
   }

   public void awardPlant(UUID uuid) {
      TeamColor team = this.teamOf(uuid);
      int reward = team == null ? 1 : this.rewardRound(team);
      this.addMoney(uuid, EconomyRules.plantReward(reward));
      McGOPlayerData data = this.dataOf(uuid);
      if (data != null) {
         ++data.plants;
         data.touch();
      }

   }

   public void awardDefuse(UUID uuid) {
      TeamColor team = this.teamOf(uuid);
      int reward = team == null ? 1 : this.rewardRound(team);
      this.addMoney(uuid, EconomyRules.defuseReward(reward));
      McGOPlayerData data = this.dataOf(uuid);
      if (data != null) {
         ++data.defuses;
         data.touch();
      }

   }

   public boolean transferMoney(UUID from, UUID to, int amount) {
      if (this.isDefuse() && amount > 0 && from != null && to != null && !from.equals(to)) {
         TeamColor fromTeam = this.teamOf(from);
         TeamColor toTeam = this.teamOf(to);
         if (fromTeam != null && fromTeam == toTeam) {
            int balance = this.moneyOf(from);
            if (balance < amount) {
               return false;
            } else {
               this.money.put(from, balance - amount);
               this.addMoney(to, amount);
               this.updateSidebar();
               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public void addMoney(UUID uuid, int amount) {
      if (amount > 0) {
         this.money.put(uuid, EconomyRules.add(this.moneyOf(uuid), amount));
      }
   }

   private int rewardRound(TeamColor team) {
      return team == TeamColor.RED ? this.redRewardRound : this.blueRewardRound;
   }

   private void awardRoundEconomy(TeamColor winner) {
      TeamColor loser = winner.opposite();
      if (winner == TeamColor.RED) {
         this.redLossStreak = 0;
         ++this.blueLossStreak;
      } else {
         this.blueLossStreak = 0;
         ++this.redLossStreak;
      }
      int loserStreak = loser == TeamColor.RED ? this.redLossStreak : this.blueLossStreak;
      boolean comeback = EconomyRules.shouldComeback(loserStreak);
      if (comeback) {
         if (loser == TeamColor.RED) {
            this.redLossStreak = 0;
         } else {
            this.blueLossStreak = 0;
         }
      }

      for(PlayerExt player : this.players()) {
         TeamColor team = this.teamOf(player.getUniqueId());
         if (team != null) {
            int reward = this.rewardRound(team);
            int amount = team == winner ? EconomyRules.winReward(reward) : EconomyRules.lossReward(reward);
            this.addMoney(player.getUniqueId(), amount);
            if (comeback && team == loser) {
               this.addMoney(player.getUniqueId(), EconomyRules.COME_BACK_REWARD);
               player.player().sendMessage(Component.text(
                       "落后追赶：获得 " + EconomyRules.COME_BACK_REWARD + " 金币",
                       NamedTextColor.GOLD));
            }
         }
      }

      ++this.redRewardRound;
      ++this.blueRewardRound;
   }

   private void resetHalfEconomy() {
      for(PlayerExt player : this.players()) {
         if (this.hasTeam(player.getUniqueId())) {
            this.money.put(player.getUniqueId(), 1000);
         }
      }

      this.redRewardRound = 1;
      this.blueRewardRound = 1;
   }

   public UUID owner() {
      return this.owner;
   }

   public boolean isOwner(UUID uuid) {
      return this.owner != null && this.owner.equals(uuid);
   }

   public boolean transferSelecting() {
      return this.transferSelecting;
   }

   public void setTransferSelecting(boolean value) {
      if (!value || this.phase == MatchPhase.WAITING) {
         this.transferSelecting = value;
      }
   }

   public TeamColor teamOf(UUID uuid) {
      return uuid == null ? null : this.fromGameTeam(this.teamSession().teamOf(uuid));
   }

   public boolean isReady(UUID uuid) {
      return this.ready.contains(uuid);
   }

   public boolean isSpectator(UUID uuid) {
      return this.spectators.contains(uuid);
   }

   public int teamCount(TeamColor team) {
      return this.teamSession().membersOf(this.gameTeam(team)).size();
   }

   private TeamSession teamSession() {
      if (this.teamSession == null) {
         TeamSession existing = TeamSession.of(this.game);
         this.teamSession = existing != null ? existing : new TeamSession(this.game, List.of(this.redTeam, this.blueTeam));
         this.teamSession.tabPrefixes(false);
         this.teamSession.friendlyFire(this.friendlyFireEnabled());
         this.teamSession.voiceGroups(true);
      }

      return this.teamSession;
   }

   private GameTeam gameTeam(TeamColor team) {
      return team == TeamColor.RED ? this.redTeam : this.blueTeam;
   }

   private TeamColor fromGameTeam(GameTeam team) {
      if (team == null) {
         return null;
      } else {
         return "red".equalsIgnoreCase(team.id()) ? TeamColor.RED : TeamColor.BLUE;
      }
   }

   private boolean hasTeam(UUID uuid) {
      return this.teamSession().hasTeam(uuid);
   }

   private void assignTeam(UUID uuid, TeamColor team) {
      if (uuid != null && team != null) {
         Player player = Bukkit.getPlayer(uuid);
         if (player != null) {
            this.teamSession().assign(new PlayerExt(player), this.gameTeam(team));
         }
      }
   }

   private void unassignTeam(UUID uuid) {
      Player player = uuid == null ? null : Bukkit.getPlayer(uuid);
      if (player != null) {
         this.teamSession().unassign(new PlayerExt(player));
      }

   }

   private void resetTeams() {
      if (this.teamSession != null) {
         this.teamSession.reset();
         this.teamSession = null;
      }

   }

   private void syncTeamVoice() {
      if (TeamVoicePolicy.shouldSync(this.modeType, this.phase)) {
         try {
            this.teamSession().syncVoiceGroups();
         } catch (RuntimeException error) {
            this.warnVoice("同步队伍语音失败", error);
         }

      }
   }

   private void clearTeamVoice() {
      if (this.teamSession != null) {
         try {
            this.teamSession.cleanupVoiceGroups();
         } catch (RuntimeException error) {
            this.warnVoice("清理队伍语音失败", error);
         }

      }
   }

   private void warnVoice(String message, RuntimeException error) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null) {
         plugin.getLogger().warning(message + "：" + error.getMessage());
      }

   }

   public List<PlayerExt> players() {
      return new ArrayList(this.game.getPlayers());
   }

   public String ownerName() {
      if (this.owner == null) {
         return "无";
      } else {
         Player player = Bukkit.getPlayer(this.owner);
         return player == null ? this.owner.toString().substring(0, 8) : player.getName();
      }
   }

   public void start() {
      if (this.phase != MatchPhase.LIVE && this.phase != MatchPhase.COUNTDOWN) {
         this.clearTeamVoice();
         this.syncModeFromRoom();
         this.refreshFriendlyFire();
         this.matchRoster.clear();

         for(PlayerExt ext : this.players()) {
            this.setLocatorBarHidden(ext.player(), true);
            this.matchRoster.put(ext.getUniqueId(), ext.getName());
         }

         this.ensureTabTask();
         if (this.isBio()) {
            this.startBio();
         } else if (this.isFfa()) {
            this.beginLive();
         } else if (this.isDefuse()) {
            this.startDefuse();
         } else {
            this.phase = MatchPhase.COUNTDOWN;
            this.countdownSeconds = 10;
            this.ensureSidebar();
            this.countdownTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), () -> {
               if (this.phase == MatchPhase.COUNTDOWN) {
                  if (this.countdownSeconds <= 0) {
                     this.beginLive();
                  } else {
                     for(PlayerExt player : this.players()) {
                        player.player().showTitle(Title.title(Component.text(this.countdownSeconds, NamedTextColor.GOLD), Component.text("准备", NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofMillis(900L), Duration.ofMillis(200L))));
                     }

                     --this.countdownSeconds;
                  }
               }
            }, 0L, 20L);
         }
      }
   }

   private void beginLive() {
      if (this.phase != MatchPhase.ENDED) {
         if (this.countdownTask != null) {
            this.countdownTask.cancel();
            this.countdownTask = null;
         }

         this.phase = MatchPhase.LIVE;
         if (!this.isFfa()) {
            this.assignBalanced();
         }

         this.syncTeamVoice();
         this.nameTagsDirty = true;

         for(PlayerExt player : this.players()) {
            if (!this.isFfa() && !this.isTdm()) {
               Location spawn = this.combatSpawn(player.player());
               if (spawn != null) {
                  player.player().teleport(spawn);
               }

               this.markSpawnProtected(player.getUniqueId(), 30);
            } else {
               this.markAwaitingLoadout(player.getUniqueId());
               Location wait = this.respawnLocation(player.player());
               if (wait != null) {
                  player.player().teleport(wait);
               }
            }

            this.applyMatchEffects(player.player());
         }

         this.ensureSidebar();

         for(PlayerExt player : this.players()) {
            player.player().showTitle(Title.title(Component.text("开始", NamedTextColor.GREEN, new TextDecoration[]{TextDecoration.BOLD}), Component.text(this.isFfa() ? "自由击杀" : "祝好运", NamedTextColor.GRAY), Times.times(Duration.ofMillis(150L), Duration.ofSeconds(1L), Duration.ofMillis(300L))));
         }

         if (this.isFfa() || this.isTdm()) {
            McGOPlugin loadoutPlugin = McGOPlugin.getInstance();
            if (loadoutPlugin != null) {
               Bukkit.getScheduler().runTask(loadoutPlugin, () -> {
                  for(PlayerExt player : this.players()) {
                     if (this.isFfa() || this.isTdm()) {
                        this.openLoadout(player.player());
                     }
                  }

               });
            }
         }

         if (this.isTdm()) {
            this.roundDeadlineTick = (long)Bukkit.getCurrentTick() + 12000L;
         }

         if (this.isFfa()) {
            long now = (long)Bukkit.getCurrentTick();

            for(PlayerExt player : this.players()) {
               this.ffaAnchor.putIfAbsent(player.getUniqueId(), now);
            }

            if (this.ffaRewardTask == null) {
               this.ffaRewardTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), this::rewardFfaOnline, 20L, 20L);
            }
         }

         this.updateSidebar();
         if (this.isTdm() && this.matchEndTask == null) {
            this.matchEndTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
               if (this.game.getState() == GameState.RUNNING) {
                  TeamColor winner = this.teamKills(TeamColor.RED) >= this.teamKills(TeamColor.BLUE) ? TeamColor.RED : TeamColor.BLUE;
                  this.finishMatchStats(winner);
                  MCZJUGameCore.getGameManager().endGame(this.game);
               }

            }, 12000L);
         }

      }
   }

   private void startDefuse() {
      if (this.phase != MatchPhase.LIVE && this.phase != MatchPhase.ENDED) {
         this.assignBalanced();
         this.roundNumber = 1;
         this.redWins = 0;
         this.blueWins = 0;
         this.redLossStreak = 0;
         this.blueLossStreak = 0;
         this.halfSwapped = false;
         this.lockedTeams.clear();

         for(PlayerExt player : this.players()) {
            TeamColor team = this.teamOf(player.getUniqueId());
            if (team != null) {
               this.lockedTeams.put(player.getUniqueId(), team);
            }
         }

         this.attackTeam = this.random.nextBoolean() ? TeamColor.RED : TeamColor.BLUE;

         for(PlayerExt player : this.players()) {
            this.money.put(player.getUniqueId(), 1000);
         }

         this.redRewardRound = 1;
         this.blueRewardRound = 1;
         this.beginPrep(20, MatchPhase.PREP, "第 1 回合");
         this.syncTeamVoice();
      }
   }

   private void beginPrep(int seconds, MatchPhase targetPhase, String label) {
      if (this.phase != MatchPhase.ENDED) {
         int prepSeconds = this.isGhost() ? 1 : seconds;
         String prepLabel = this.isGhost() ? "第 " + this.roundNumber + " 回合" : label;
         this.phase = targetPhase;
         this.phaseDeadlineTick = (long)Bukkit.getCurrentTick() + (long)prepSeconds * 20L;
         this.nameTagsDirty = true;
         if (this.isDefuse()) {
            this.restoreLockedTeams();
         }

         Set<UUID> promoted = this.promoteSpectators();
         this.reviveSpectators();
         Set<UUID> diedThisRound = new HashSet(this.dead);
         diedThisRound.addAll(promoted);
         this.dead.clear();
         if (!promoted.isEmpty()) {
            this.syncTeamVoice();
         }

         McGOPlugin plugin = McGOPlugin.getInstance();
         if (plugin != null && plugin.isEnabled()) {
            if (plugin.corpseService() != null) {
               plugin.corpseService().cleanup(this);
            }

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
               if (this.phase == targetPhase && plugin.isEnabled()) {
                  for(PlayerExt ext : this.players()) {
                     Player player = ext.player();
                     if (player.isDead()) {
                        player.spigot().respawn();
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                           if (this.phase == targetPhase && player.isOnline()) {
                              this.prepareRespawn(player);
                              player.showTitle(Title.title(Component.text(prepLabel, NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}), Component.text("准备 " + prepSeconds + "s", NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofMillis(1200L), Duration.ofMillis(200L))));
                              this.openPrepBuy(player);
                           }

                        }, 2L);
                     } else {
                        if (diedThisRound.contains(player.getUniqueId())) {
                           this.prepareRespawn(player);
                        } else {
                           this.prepareRoundSurvivor(player);
                        }

                        player.showTitle(Title.title(Component.text(prepLabel, NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}), Component.text((targetPhase == MatchPhase.OVERTIME_PREP ? "加时 · " : "") + "准备 " + prepSeconds + "s", NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofMillis(1200L), Duration.ofMillis(200L))));
                        this.openPrepBuy(player);
                     }
                  }

                  if (plugin.bombService() != null) {
                     Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (this.phase == targetPhase && plugin.isEnabled()) {
                           plugin.bombService().prepareRound(this);
                           this.updateSidebar();
                        }

                     }, 2L);
                  }

                  this.updateSidebar();
               }
            }, 1L);
            this.updateSidebar();
            if (this.roundTask != null) {
               this.roundTask.cancel();
               this.roundTask = null;
            }

            this.roundTask = Bukkit.getScheduler().runTaskLater(plugin, this::beginRound, (long)prepSeconds * 20L);
         }
      }
   }

   private Set<UUID> promoteSpectators() {
      if (!this.spectators.isEmpty() && this.isDefuse()) {
         Set<UUID> promoted = new HashSet();
         boolean redOpen = (long)this.teamCount(TeamColor.RED) < this.teamCap();
         boolean blueOpen = (long)this.teamCount(TeamColor.BLUE) < this.teamCap();

         for(PlayerExt ext : this.players()) {
            UUID uuid = ext.getUniqueId();
            if (this.spectators.contains(uuid)) {
               if (!redOpen && !blueOpen) {
                  ext.player().sendMessage(Component.text("队伍已满，继续观战。", NamedTextColor.YELLOW));
               } else {
                  this.assignTeam(uuid);
                  this.spectators.remove(uuid);
                  this.money.putIfAbsent(uuid, 1000);
                  ext.player().setGameMode(GameMode.ADVENTURE);
                  promoted.add(uuid);
                  ext.player().sendMessage(Component.text("下一回合转正，开始购买。", NamedTextColor.GREEN));
                  redOpen = (long)this.teamCount(TeamColor.RED) < this.teamCap();
                  blueOpen = (long)this.teamCount(TeamColor.BLUE) < this.teamCap();
               }
            }
         }

         this.nameTagsDirty = true;
         return promoted;
      } else {
         return Set.of();
      }
   }

   public void resetForModeChange() {
      if (this.phase == MatchPhase.WAITING || this.phase == MatchPhase.ENDED) {
         if (this.spectatorSession != null) {
            for(PlayerExt ext : this.players()) {
               if (this.spectatorSession.isSpectating(ext.getUniqueId())) {
                  this.spectatorSession.release(ext);
               }
            }

            this.spectatorSession = null;
         }

         for(PlayerExt ext : this.players()) {
            Sidebar sidebar = (Sidebar)this.sidebars.remove(ext.getUniqueId());
            if (sidebar != null && ext.player().isOnline()) {
               sidebar.detach(ext.player());
            }

            this.resetTab(ext.player());
         }

         this.sidebars.clear();
         this.sidebarLines.clear();
         this.sidebarModes.clear();
         this.tabCache.clear();
         if (this.tabTask != null) {
            this.tabTask.cancel();
            this.tabTask = null;
         }

         if (this.sidebarTask != null) {
            this.sidebarTask.cancel();
            this.sidebarTask = null;
         }

         this.resetTeams();
         this.ready.clear();
         this.dead.clear();
         this.spectators.clear();
         this.teamKills.clear();
         this.kits.clear();
         this.armorLevel.clear();
         this.kills.clear();
         this.deaths.clear();
         this.money.clear();
         this.points.clear();
         this.syncModeFromRoom();
      }
   }

   private void syncModeFromRoom() {
      Mode current = Mode.fromRoomValue(this.room.mode);
      this.modeType = current;
   }

   private void openPrepBuy(Player player) {
      if (this.isGhost()) {
         player.sendMessage(Component.text("幽灵模式不提供购买", NamedTextColor.RED));
      } else {
         BuyMenu.open(player, this.game, "PISTOL");
      }
   }

   private void beginRound() {
      if (this.phase == MatchPhase.PREP || this.phase == MatchPhase.OVERTIME_PREP) {
         this.phase = MatchPhase.LIVE;
         long seconds = Math.max(60L, Math.min(300L, this.room.roundSeconds == null ? 115L : this.room.roundSeconds));
         this.roundDeadlineTick = (long)Bukkit.getCurrentTick() + seconds * 20L;
         McGOPlugin currentPlugin = McGOPlugin.getInstance();
         if (currentPlugin != null && currentPlugin.roomBindings() != null) {
            for(PlayerExt player : this.players()) {
               TeamColor team = this.teamOf(player.getUniqueId());
               if (team != null) {
                  String side = this.isDefuse() ? (team == this.attackTeam ? "red" : "blue") : (team == TeamColor.RED ? "red" : "blue");
                  Location spawn = currentPlugin.roomBindings().randomSpawn(this.room.getRoomName(), side, this.random);
                  if (spawn == null) {
                     spawn = this.combatSpawn(player.player());
                  }

                  if (spawn != null) {
                     player.player().teleport(spawn);
                  }

                  this.markSpawnProtected(player.getUniqueId(), 30);
               }
            }
         }

         if (this.isGhost()) {
            McGOPlugin ghostPlugin = McGOPlugin.getInstance();
            if (ghostPlugin != null && ghostPlugin.supply() != null) {
               ghostPlugin.supply().cleanup(this.room.getRoomName());
               ghostPlugin.supply().spawnWave(this.room.getRoomName(), 5, SupplyService.Audience.DEFENDER, 0);
            }

            if (ghostPlugin != null && ghostPlugin.ghost() != null) {
               ghostPlugin.ghost().beginRound(this);
            }
         }

         for(PlayerExt player : this.players()) {
            this.applyAbsorptionEffect(player.player());
            InventoryHolder var13 = player.player().getOpenInventory().getTopInventory().getHolder();
            if (var13 instanceof McGoMenuHolder) {
               McGoMenuHolder menu = (McGoMenuHolder)var13;
               if (menu.type() == Type.BUY) {
                  player.player().closeInventory();
               }
            }

            player.player().showTitle(Title.title(Component.text("开始", NamedTextColor.GREEN, new TextDecoration[]{TextDecoration.BOLD}), Component.empty(), Times.times(Duration.ZERO, Duration.ofMillis(800L), Duration.ofMillis(200L))));
         }

         if (this.roundTask != null) {
            this.roundTask.cancel();
            this.roundTask = null;
         }

         this.roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            if (this.phase == MatchPhase.LIVE) {
               RoundOutcome.Outcome outcome = RoundOutcome.decide(false, false, this.aliveOf(this.attackTeam), this.aliveOf(this.attackTeam.opposite()), true, this.bombPlanted);
               if (outcome == RoundOutcome.Outcome.DEFENDERS_WIN) {
                  this.endRound(this.attackTeam.opposite());
               } else if (outcome == RoundOutcome.Outcome.ATTACKERS_WIN) {
                  this.endRound(this.attackTeam);
               }

            }
         }, seconds * 20L);
         this.updateSidebar();
      }
   }

   public void onDefuseDeath(Player victim) {
      if (this.isGhost()) {
         McGOPlugin ghostPlugin = McGOPlugin.getInstance();
         if (ghostPlugin != null && ghostPlugin.ghost() != null) {
            ghostPlugin.ghost().onDeath(victim);
         }
      }

      if (this.isDefuse() && this.phase == MatchPhase.LIVE) {
         int attackersAlive = 0;
         int defendersAlive = 0;

         for(PlayerExt player : this.players()) {
            UUID uuid = player.getUniqueId();
            if (!uuid.equals(victim.getUniqueId()) && !this.dead.contains(uuid) && !player.player().isDead()) {
               TeamColor team = this.teamOf(uuid);
               if (team == this.attackTeam) {
                  ++attackersAlive;
               } else if (team == this.attackTeam.opposite()) {
                  ++defendersAlive;
               }
            }
         }

         if (this.bombPlanted && attackersAlive <= 0) {
            this.updateSidebar();
         } else {
            RoundOutcome.Outcome outcome = RoundOutcome.decide(false, false, attackersAlive, defendersAlive, false, this.bombPlanted);
            if (outcome == RoundOutcome.Outcome.ATTACKERS_WIN) {
               this.endRound(this.attackTeam);
            } else if (outcome == RoundOutcome.Outcome.DEFENDERS_WIN) {
               this.endRound(this.attackTeam.opposite());
            }

         }
      }
   }

   public void endRound(TeamColor winner) {
      if (this.phase == MatchPhase.LIVE) {
         this.phase = MatchPhase.ROUND_END;
         this.phaseDeadlineTick = (long)Bukkit.getCurrentTick() + 160L;
         McGOPlugin current = McGOPlugin.getInstance();
         if (this.isGhost() && current != null && current.ghost() != null) {
            current.ghost().endRound(this);
         }

         if (current != null && current.bombService() != null) {
            current.bombService().cleanup(this);
         }

         if (current != null && current.grenades() != null) {
            current.grenades().cleanup(this);
         }

         if (this.roundTask != null) {
            this.roundTask.cancel();
            this.roundTask = null;
         }

         if (winner == TeamColor.RED) {
            ++this.redWins;
         } else {
            ++this.blueWins;
         }

         this.awardRoundEconomy(winner);
         this.kits.clear();
         this.armorLevel.clear();

         for(PlayerExt player : this.players()) {
            this.clearAbsorptionEffect(player.player());
            if (this.isDefuse() && current != null && current.grenades() != null) {
               current.grenades().removeItems(player.player());
            }

            player.player().showTitle(Title.title(Component.text(winner.displayName() + " 获胜", winner.color(), new TextDecoration[]{TextDecoration.BOLD}), Component.text("第 " + this.roundNumber + " 回合结束", NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofSeconds(1L), Duration.ofMillis(300L))));
         }

         this.updateSidebar();
         RoundFlow.Next next = RoundFlow.afterRound(this.roundNumber, this.winRounds(), this.redWins, this.blueWins, this.halfSwapped);
         if (next == RoundFlow.Next.MATCH_END) {
            this.endMatch();
         } else {
            this.roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> this.afterRound(next), 160L);
         }
      }
   }

   private void afterRound(RoundFlow.Next next) {
      if (this.phase != MatchPhase.ENDED) {
         if (next != RoundFlow.Next.HALF_SWAP) {
            if (next == RoundFlow.Next.OVERTIME) {
               this.attackTeam = this.random.nextBoolean() ? TeamColor.RED : TeamColor.BLUE;
               ++this.roundNumber;
               this.beginPrep(15, MatchPhase.OVERTIME_PREP, "加时");
            } else {
               ++this.roundNumber;
               this.beginPrep(20, MatchPhase.PREP, "第 " + this.roundNumber + " 回合");
            }
         } else {
            this.halfSwapped = true;
            this.restoreLockedTeams();
            this.attackTeam = this.attackTeam.opposite();
            this.resetHalfEconomy();
            ++this.roundNumber;

            for(PlayerExt player : this.players()) {
               this.prepareRespawn(player.player());
            }

            this.updateSidebar();
            this.beginPrep(20, MatchPhase.PREP, "半场交换 · 第 " + this.roundNumber + " 回合");
         }
      }
   }

   private void restoreLockedTeams() {
      for(PlayerExt player : this.players()) {
         TeamColor locked = (TeamColor)this.lockedTeams.get(player.getUniqueId());
         if (locked != null) {
            this.assignTeam(player.getUniqueId(), locked);
            this.updateTab(player);
         }
      }

      this.nameTagsDirty = true;
   }

   private void endMatch() {
      this.phase = MatchPhase.ENDED;
      this.clearTeamVoice();
      if (this.roundTask != null) {
         this.roundTask.cancel();
         this.roundTask = null;
      }

      TeamColor matchWinner = this.redWins >= this.blueWins ? TeamColor.RED : TeamColor.BLUE;
      this.finishMatchStats(matchWinner);
      Component title = Component.text(matchWinner.displayName() + " 获胜", matchWinner.color(), new TextDecoration[]{TextDecoration.BOLD});

      for(PlayerExt player : this.players()) {
         player.player().showTitle(Title.title(title, Component.text("对局结束", NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofSeconds(2L), Duration.ofMillis(500L))));
         player.player().sendMessage(Component.text("对局结束：" + matchWinner.displayName() + " 获胜！", matchWinner.color()));
      }

      this.updateSidebar();
      if (this.isGhost()) {
         this.openGhostResults(matchWinner);
      }

      this.matchEndTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> MCZJUGameCore.getGameManager().endGame(this.game), 300L);
   }

   private void openGhostResults(TeamColor winner) {
      List<GhostResultMenu.Row> rows = new ArrayList();

      for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
         UUID uuid = (UUID)entry.getKey();
         TeamColor team = this.teamOf(uuid);
         boolean attacker = team != null && team == this.attackTeam;
         rows.add(new GhostResultMenu.Row(uuid, (String)entry.getValue(), this.killsOf(uuid), this.deathsOf(uuid), attacker ? "进攻（幽灵）" : "防守", team == winner));
      }

      rows.sort(Comparator.comparingInt(GhostResultMenu.Row::kills).reversed().thenComparing(GhostResultMenu.Row::name));
      String subtitle = "红 " + this.redWins + " : " + this.blueWins + " 蓝";
      McGOPlugin plugin = McGOPlugin.getInstance();

      for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
         Player player = Bukkit.getPlayer((UUID)entry.getKey());
         if (player != null && player.isOnline() && player.isDead()) {
            PlayerModeSwitch.forceRespawn(player, () -> {
            });
         }
      }

      Bukkit.getScheduler().runTaskLater(plugin, () -> {
         for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
            Player player = Bukkit.getPlayer((UUID)entry.getKey());
            if (player != null && player.isOnline()) {
               McGoMenuHolder holder = new McGoMenuHolder(Type.GHOST_RESULT, this.game, this.room);
               GhostResultMenu.open(player, holder, rows, subtitle);
            }
         }

      }, 4L);
   }

   private void finishMatchStats(TeamColor winner) {
      McGOPlugin plugin = McGOPlugin.getInstance();

      for(PlayerExt player : this.players()) {
         TeamColor team = this.teamOf(player.getUniqueId());
         if (team != null) {
            McGOPlayerData data = this.dataOf(player.getUniqueId());
            if (data != null) {
               data.ensureDefaults();
               ++data.matches;
               if (team == winner) {
                  ++data.wins;
               }

               data.touch();
            }

            if (plugin != null && plugin.goCoins() != null) {
               GoCoinService var10000 = plugin.goCoins();
               UUID var10001 = player.getUniqueId();
               int var10002 = this.killsOf(player.getUniqueId());
               boolean var10003 = team == winner;
               String var10004 = this.isTdm() ? "TDM" : "爆破";
               var10000.rewardMatch(var10001, var10002, var10003, var10004 + (team == winner ? "胜利" : "完成"));
               plugin.goCoins().save(player.getUniqueId());
            }
         }
      }

   }

   private void rewardFfaOnline() {
      if (this.isFfa() && this.phase != MatchPhase.ENDED) {
         McGOPlugin plugin = McGOPlugin.getInstance();
         if (plugin != null && plugin.goCoins() != null) {
            long now = (long)Bukkit.getCurrentTick();

            for(PlayerExt player : this.players()) {
               Long anchor = (Long)this.ffaAnchor.putIfAbsent(player.getUniqueId(), now);
               if (anchor != null) {
                  long minutes = (now - anchor) / 3600L;
                  if (minutes > 0L) {
                     long amount = plugin.goCoins().rewardFfa(player.getUniqueId(), minutes, "FFA在线");
                     if (amount > 0L) {
                        this.ffaAnchor.put(player.getUniqueId(), anchor + minutes * 3L * 60L * 20L);
                     }
                  }
               }
            }

         }
      }
   }

   private void rewardFfaOnLeave(UUID uuid) {
      if (this.isFfa()) {
         Long anchor = (Long)this.ffaAnchor.remove(uuid);
         if (anchor != null) {
            McGOPlugin plugin = McGOPlugin.getInstance();
            if (plugin != null && plugin.goCoins() != null) {
               long minutes = ((long)Bukkit.getCurrentTick() - anchor) / 3600L;
               if (minutes > 0L) {
                  plugin.goCoins().rewardFfa(uuid, minutes, "FFA离开补发");
                  plugin.goCoins().save(uuid);
               }

            }
         }
      }
   }

   private int winRounds() {
      long value = this.room.winRounds == null ? 7L : this.room.winRounds;
      return (int)Math.max(5L, Math.min(9L, value));
   }

   private int totalRounds() {
      return this.winRounds() * 2 - 1;
   }

   public void stop() {
      this.phase = MatchPhase.ENDED;
      this.clearTeamVoice();
      if (this.spectatorSession != null) {
         for(PlayerExt ext : this.players()) {
            if (this.spectatorSession.isSpectating(ext.getUniqueId())) {
               this.spectatorSession.release(ext);
            }
         }
      }

      if (this.isFfa()) {
         for(PlayerExt player : this.players()) {
            this.rewardFfaOnLeave(player.getUniqueId());
         }

         this.ffaAnchor.clear();
      }

      if (this.ffaRewardTask != null) {
         this.ffaRewardTask.cancel();
         this.ffaRewardTask = null;
      }

      if (this.countdownTask != null) {
         this.countdownTask.cancel();
         this.countdownTask = null;
      }

      if (this.sidebarTask != null) {
         this.sidebarTask.cancel();
         this.sidebarTask = null;
      }

      if (this.tabTask != null) {
         this.tabTask.cancel();
         this.tabTask = null;
      }

      if (this.bioTask != null) {
         this.bioTask.cancel();
         this.bioTask = null;
      }

      if (this.matchEndTask != null) {
         this.matchEndTask.cancel();
         this.matchEndTask = null;
      }

      if (this.roundTask != null) {
         this.roundTask.cancel();
         this.roundTask = null;
      }

      this.awaitingLoadout.clear();
      this.loadoutDeadline.clear();
      this.lastLoadout.clear();
      this.lastWeapon.clear();
      this.headshotVictims.clear();
      this.lastDamageTick.clear();
      this.nextBreathHealTick.clear();
      this.spawnProtectionUntil.clear();

      for(Map.Entry<UUID, Sidebar> entry : this.sidebars.entrySet()) {
         Player player = Bukkit.getPlayer((UUID)entry.getKey());
         if (player != null) {
            ((Sidebar)entry.getValue()).detach(player);
         }
      }

      this.sidebars.clear();
      this.sidebarLines.clear();
      this.tabCache.clear();
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null) {
         if (plugin.supply() != null) {
            plugin.supply().cleanup(this.room.getRoomName());
         }

         for(PlayerExt player : this.players()) {
            if (player.player().isOnline()) {
               this.resetTab(player.player());
               if (this.isBio()) {
                  if (plugin.zombieSkills() != null) {
                     plugin.zombieSkills().restore(player.player());
                  } else {
                     BioKit.restore(plugin, player.player());
                  }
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
                  this.teleportToReturn(player.player());
               }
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

      for(PlayerExt player : this.players()) {
         this.setLocatorBarHidden(player.player(), false);
         this.restoreSnapshot(player.player());
      }

      for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
         Player player = Bukkit.getPlayer((UUID)entry.getKey());
         if (player != null && player.isOnline()) {
            this.resetTab(player);
         }
      }

      this.snapshots.clear();
   }

   private void teleportToReturn(Player player) {
      Location target = this.returnLocation(player);
      if (target != null) {
         player.teleport(target);
      }

   }

   private Location returnLocation(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.roomBindings() != null) {
         RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
         if (binding != null && binding.returnPoint != null && binding.returnPoint.getWorld() != null) {
            return binding.returnPoint;
         }
      }

      if (this.room.returnLocation != null && this.room.returnLocation.getWorld() != null) {
         return this.room.returnLocation;
      } else {
         if (plugin != null && plugin.config() != null) {
            Location lobby = plugin.config().lobbySpawn();
            if (lobby != null) {
               return lobby;
            }
         }

         return null;
      }
   }

   public void onJoin(PlayerExt player) {
      Player bukkitPlayer = player.player();
      this.setLocatorBarHidden(bukkitPlayer, true);
      this.left.remove(player.getUniqueId());
      this.matchRoster.put(player.getUniqueId(), player.getName());
      this.captureSnapshot(bukkitPlayer);
      if (this.owner == null) {
         this.owner = player.getUniqueId();
         bukkitPlayer.sendMessage(Component.text("你成为了房主。", NamedTextColor.GOLD));
      }

      boolean midDefuse = this.isDefuse() && this.phase != MatchPhase.WAITING && this.phase != MatchPhase.ENDED;
      this.nameTagsDirty = true;
      this.resetBreath(player.getUniqueId());
      this.ensureSidebar();
      Sidebar personal = (Sidebar)this.sidebars.get(player.getUniqueId());
      if (personal != null) {
         personal.attach(bukkitPlayer);
      }

      if (this.isDefuse()) {
         this.money.putIfAbsent(player.getUniqueId(), 1000);
      }

      this.updateTab(player);
      if (this.isBio() && this.phase != MatchPhase.WAITING && this.phase != MatchPhase.ENDED) {
         this.spectators.add(player.getUniqueId());
         this.dead.remove(player.getUniqueId());
         this.bioZombies.remove(player.getUniqueId());
         this.bioEliminated.remove(player.getUniqueId());
         this.bioEntered.remove(player.getUniqueId());
         bukkitPlayer.setGameMode(GameMode.SPECTATOR);
         Location location = this.spectatorLocation(bukkitPlayer);
         if (location != null) {
            bukkitPlayer.teleport(location);
         }

         bukkitPlayer.sendMessage(Component.text("生化对局进行中：本回合观战，下一回合转正。", NamedTextColor.YELLOW));
         this.updateTab(player);
         this.updateSidebar();
      } else if (midDefuse) {
         this.spectators.add(player.getUniqueId());
         this.dead.remove(player.getUniqueId());
         bukkitPlayer.setGameMode(GameMode.SPECTATOR);
         Location location = this.spectatorLocation(bukkitPlayer);
         if (location != null) {
            bukkitPlayer.teleport(location);
         }

         bukkitPlayer.sendMessage(Component.text("对局进行中：本回合观战，下一回合转正。", NamedTextColor.YELLOW));
         this.updateSidebar();
      } else {
         bukkitPlayer.setGameMode(GameMode.ADVENTURE);
         bukkitPlayer.setFoodLevel(20);
         bukkitPlayer.setSaturation(5.0F);
         bukkitPlayer.setExhaustion(0.0F);
         if (!this.isFfa() && !this.isBio() && this.phase != MatchPhase.WAITING && this.phase != MatchPhase.ENDED) {
            this.assignTeam(player.getUniqueId());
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
         if (this.phase != MatchPhase.WAITING) {
            this.applyMatchEffects(bukkitPlayer);
         }

         if ((this.isFfa() || this.isTdm()) && this.phase == MatchPhase.LIVE) {
            if (this.isFfa()) {
               this.ffaAnchor.putIfAbsent(player.getUniqueId(), (long)Bukkit.getCurrentTick());
            }

            this.markAwaitingLoadout(player.getUniqueId());
            this.dead.remove(player.getUniqueId());
            Location wait = this.respawnLocation(bukkitPlayer);
            if (wait != null) {
               bukkitPlayer.teleport(wait);
            }

            this.openLoadout(bukkitPlayer);
         } else if (this.phase == MatchPhase.LIVE) {
            Location spawn = this.combatSpawn(bukkitPlayer);
            if (spawn != null) {
               bukkitPlayer.teleport(spawn);
            }
         }

         this.syncTeamVoice();
         this.updateSidebar();
      }
   }

   public Location spectatorPoint(Player player) {
      return this.spectatorLocation(player);
   }

   private Location spectatorLocation(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.roomBindings() != null) {
         RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
         if (binding != null && binding.spectator != null) {
            return binding.spectator;
         }
      }

      return this.room.waitLocation != null && this.room.waitLocation.getWorld() != null ? this.room.waitLocation : player.getWorld().getSpawnLocation();
   }

   public void onLeave(PlayerExt player) {
      this.setLocatorBarHidden(player.player(), false);
      UUID uuid = player.getUniqueId();
      this.tabCache.remove(uuid);
      this.resetTab(player.player());
      if (this.left.add(uuid)) {
         McGOPlugin leavePlugin = McGOPlugin.getInstance();
         if (leavePlugin != null && leavePlugin.ghost() != null) {
            leavePlugin.ghost().forget(player.player());
         }

         if (leavePlugin != null && leavePlugin.zombieSkills() != null && this.isBio()) {
            leavePlugin.zombieSkills().restore(player.player());
         }

         this.rewardFfaOnLeave(uuid);
         this.restoreSnapshot(player.player());
         List<PlayerExt> remaining = this.players().stream().filter((p) -> !p.getUniqueId().equals(uuid)).toList();
         boolean onRoster = this.hasTeam(uuid) || this.dead.contains(uuid) || this.spectators.contains(uuid) || this.kills.containsKey(uuid) || this.money.containsKey(uuid);
         TeamColor team = this.teamOf(uuid);
         boolean live = this.phase == MatchPhase.LIVE;
         QuitRules.Decision decision = QuitRules.decide(remaining.size(), live && this.game.getState() == GameState.RUNNING, onRoster);
         if (this.teamSession != null) {
            this.teamSession.onPlayerQuit(player);
         }

         this.unassignTeam(uuid);
         this.lockedTeams.remove(uuid);
         this.ready.remove(uuid);
         this.dead.remove(uuid);
         this.awaitingLoadout.remove(uuid);
         this.loadoutDeadline.remove(uuid);
         this.lastLoadout.remove(uuid);
         this.lastWeapon.remove(uuid);
         this.headshotVictims.remove(uuid);
         this.lastDamageTick.remove(uuid);
         this.nextBreathHealTick.remove(uuid);
         this.spawnProtectionUntil.remove(uuid);
         this.spectators.remove(uuid);
         this.armorLevel.remove(uuid);
         this.kits.remove(uuid);
         this.kills.remove(uuid);
         this.deaths.remove(uuid);
         this.money.remove(uuid);
         this.bioZombies.remove(uuid);
         this.bioEliminated.remove(uuid);
         this.bioEntered.remove(uuid);
         this.points.remove(uuid);
         this.nameTagsDirty = true;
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

         Sidebar personal = (Sidebar)this.sidebars.remove(uuid);
         if (personal != null && player.player().isOnline()) {
            personal.detach(player.player());
         }

         this.sidebarLines.remove(uuid);
         if (this.owner != null && this.owner.equals(uuid)) {
            if (this.isFfa() && !remaining.isEmpty()) {
               List<PlayerExt> pool = new ArrayList(remaining);
               Collections.shuffle(pool);
               this.owner = ((PlayerExt)pool.get(0)).getUniqueId();
            } else {
               this.owner = remaining.stream().map(PlayerExt::getUniqueId).findFirst().orElse(null);
            }

            Player newOwner = this.owner == null ? null : Bukkit.getPlayer(this.owner);
            if (newOwner != null) {
               newOwner.sendMessage(Component.text("你成为了新房主。", NamedTextColor.GOLD));
            }
         }

         if (decision == QuitRules.Decision.REMOVE && this.isDefuse() && live && team != null) {
            int leftOnTeam = 0;

            for(PlayerExt other : remaining) {
               if (this.teamOf(other.getUniqueId()) == team) {
                  ++leftOnTeam;
               }
            }

            if (leftOnTeam == 0) {
               TeamColor winner = team == TeamColor.RED ? TeamColor.BLUE : TeamColor.RED;
               this.endRound(winner);
            }
         }

         if (this.isFfa() && this.game.getState() == GameState.RUNNING && remaining.isEmpty() && plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
               if (this.game.getState() == GameState.RUNNING && this.game.getPlayers().isEmpty()) {
                  MCZJUGameCore.getGameManager().endGame(this.game);
               }

            });
         }

         if (team != null) {
            this.syncTeamVoice();
         }

         if (this.isBio() && this.phase == MatchPhase.LIVE && this.game.getState() == GameState.RUNNING && !remaining.isEmpty()) {
            this.checkBioEnd();
         }

         this.updateSidebar();
      }
   }

   public void refreshFriendlyFire() {
      if (this.teamSession != null) {
         this.teamSession.friendlyFire(this.friendlyFireEnabled());
      }

   }

   public boolean friendlyFireEnabled() {
      return this.room.friendlyFire == null || this.room.friendlyFire;
   }

   public boolean sameTeam(UUID a, UUID b) {
      TeamColor team = this.teamOf(a);
      return team != null && team == this.teamOf(b);
   }

   public boolean damageAllowedBetween(UUID attacker, UUID victim) {
      return this.isBio() && !this.bioAllowsDamage(attacker, victim) ? false : FriendlyFireRules.damageAllowed(this.friendlyFireEnabled(), this.sameTeam(attacker, victim));
   }

   private SpectatorSession spectatorKit() {
      if (this.spectatorSession == null) {
         this.spectatorSession = new SpectatorSession(this.game);
      }

      return this.spectatorSession;
   }

   public void spectate(Player player) {
      if (player != null && player.isOnline()) {
         this.spectatorKit().eliminate(new PlayerExt(player), this.spectatorLocation(player), "本回合观战");
      }
   }

   public boolean isSpectating(UUID uuid) {
      return this.spectatorSession != null && this.spectatorSession.isSpectating(uuid);
   }

   public void reviveSpectators() {
      if (this.spectatorSession != null) {
         for(PlayerExt ext : this.players()) {
            if (this.spectatorSession.isSpectating(ext.getUniqueId())) {
               this.spectatorSession.revive(ext);
            }
         }

      }
   }

   public void joinTeam(UUID uuid, TeamColor team) {
      if (!this.isFfa() && team != null && this.phase != MatchPhase.PREP && this.phase != MatchPhase.OVERTIME_PREP && this.phase != MatchPhase.LIVE && this.phase != MatchPhase.ROUND_END && this.phase != MatchPhase.ENDED) {
         TeamColor current = this.teamOf(uuid);
         if (current != team) {
            if ((long)this.teamCount(team) >= this.teamCap()) {
               Player player = Bukkit.getPlayer(uuid);
               if (player != null) {
                  player.sendMessage(Component.text(team.displayName() + " 已满。", NamedTextColor.RED));
               }

            } else {
               this.assignTeam(uuid, team);
               Player player = Bukkit.getPlayer(uuid);
               if (player != null) {
                  player.sendMessage(Component.text("已加入 " + team.displayName(), team.color()));
                  this.updateTab(new PlayerExt(player));
               }

               this.updateSidebar();
            }
         }
      }
   }

   public void switchTeam(UUID uuid) {
      if (!this.isFfa() && this.phase != MatchPhase.PREP && this.phase != MatchPhase.OVERTIME_PREP && this.phase != MatchPhase.LIVE && this.phase != MatchPhase.ROUND_END && this.phase != MatchPhase.ENDED) {
         if (this.phase != MatchPhase.COUNTDOWN || this.countdownSeconds > 3) {
            TeamColor current = this.teamOf(uuid);
            TeamColor next = current == null ? TeamColor.RED : current.opposite();
            if ((long)this.teamCount(next) < this.teamCap()) {
               this.assignTeam(uuid, next);
               Player player = Bukkit.getPlayer(uuid);
               if (player != null) {
                  this.updateTab(new PlayerExt(player));
                  player.sendMessage(Component.text("已加入 " + next.displayName(), next.color()));
               }

               this.updateSidebar();
            }
         }
      }
   }

   public void toggleReady(UUID uuid) {
      if (this.phase == MatchPhase.WAITING) {
         if (!this.ready.remove(uuid)) {
            this.ready.add(uuid);
         }

      }
   }

   public void assignTeam(UUID uuid) {
      if (!this.isFfa() && !this.hasTeam(uuid)) {
         if (this.teamCount(TeamColor.RED) <= this.teamCount(TeamColor.BLUE)) {
            this.assignTeam(uuid, TeamColor.RED);
         } else {
            this.assignTeam(uuid, TeamColor.BLUE);
         }

         if (this.isDefuse() && this.phase != MatchPhase.WAITING && this.phase != MatchPhase.ENDED) {
            this.lockedTeams.putIfAbsent(uuid, this.teamOf(uuid));
         }

         this.nameTagsDirty = true;
      }
   }

   public void assignBalanced() {
      if (!this.isFfa()) {
         for(PlayerExt player : this.players()) {
            this.assignTeam(player.getUniqueId());
         }

      }
   }

   public void randomizeTeams() {
      if (!this.isFfa() && this.phase == MatchPhase.WAITING) {
         this.resetTeams();
         List<PlayerExt> list = this.players();
         list.sort(Comparator.comparing(PlayerExt::getName));
         Collections.shuffle(list, this.random);

         for(int i = 0; i < list.size(); ++i) {
            this.assignTeam(((PlayerExt)list.get(i)).getUniqueId(), i % 2 == 0 ? TeamColor.RED : TeamColor.BLUE);
         }

         this.nameTagsDirty = true;
         this.updateSidebar();
      }
   }

   public void balanceTeams() {
      if (!this.isFfa() && this.phase == MatchPhase.WAITING) {
         int red = this.teamCount(TeamColor.RED);

         int blue;
         for(blue = this.teamCount(TeamColor.BLUE); red - blue > 1; ++blue) {
            UUID moved = this.firstPlayerOf(TeamColor.RED);
            if (moved == null) {
               break;
            }

            this.assignTeam(moved, TeamColor.BLUE);
            --red;
         }

         while(blue - red > 1) {
            UUID moved = this.firstPlayerOf(TeamColor.BLUE);
            if (moved == null) {
               break;
            }

            this.assignTeam(moved, TeamColor.RED);
            --blue;
            ++red;
         }

         this.nameTagsDirty = true;
         this.updateSidebar();
      }
   }

   private UUID firstPlayerOf(TeamColor team) {
      Iterator var2 = this.teamSession().membersOf(this.gameTeam(team)).iterator();
      if (var2.hasNext()) {
         UUID uuid = (UUID)var2.next();
         return uuid;
      } else {
         return null;
      }
   }

   public void transferOwner(UUID target) {
      if (target != null && this.phase == MatchPhase.WAITING && this.game.getPlayers().stream().anyMatch((p) -> p.getUniqueId().equals(target))) {
         this.owner = target;
         this.transferSelecting = false;

         for(PlayerExt player : this.players()) {
            player.player().sendMessage(Component.text(this.ownerName() + " 成为了新房主。", NamedTextColor.GOLD));
         }

      }
   }

   public long teamCap() {
      return this.room.teamCap == null ? 5L : Math.max(1L, Math.min(10L, this.room.teamCap));
   }

   private void ensureSidebar() {
      this.nameTagsDirty = true;
      String title = this.trRaw("match.sidebar.title", "mode", this.modeName());

      for(PlayerExt player : this.players()) {
         UUID uuid = player.getUniqueId();
         Sidebar existing = (Sidebar)this.sidebars.get(uuid);
         if (existing != null && this.sidebarModes.get(uuid) != this.modeType) {
            existing.detach(player.player());
            this.sidebars.remove(uuid);
            existing = null;
         }

         if (existing == null) {
            Sidebar created = new Sidebar("mcgo_" + uuid.toString().substring(0, 8), title);
            created.attach(player.player());
            this.sidebars.put(uuid, created);
            this.sidebarModes.put(uuid, this.modeType);
         }
      }

      if (this.sidebarTask == null) {
         this.sidebarTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), this::updateSidebar, 5L, 5L);
      }

   }

   public void addKill(UUID killer, UUID victim) {
      this.deaths.merge(victim, 1, Integer::sum);
      McGOPlayerData victimData = this.dataOf(victim);
      if (victimData != null) {
         ++victimData.deaths;
         victimData.touch();
      }

      if (killer != null && !killer.equals(victim)) {
         this.kills.merge(killer, 1, Integer::sum);
         TeamColor team = this.teamOf(killer);
         if (this.isDefuse() && team != null && team != this.teamOf(victim)) {
            int reward = this.rewardRound(team);
            this.addMoney(killer, EconomyRules.killReward(reward));
         }

         if (team != null) {
            this.teamKills.merge(team, 1, Integer::sum);
         }

         McGOPlayerData killerData = this.dataOf(killer);
         if (killerData != null) {
            ++killerData.kills;
            if (this.isFfa()) {
               String today = LocalDateTime.now().minusHours(4L).toLocalDate().toString();
               if (!today.equals(killerData.dailyDate)) {
                  killerData.dailyDate = today;
                  killerData.dailyKills = 0;
               }

               ++killerData.dailyKills;
            }

            killerData.touch();
         }

         this.killFeedback(killer, victim);
      } else if (this.isFfa()) {
         this.kills.put(victim, Math.max(0, this.killsOf(victim) - 1));
      }

      this.updateSidebar();
   }

   private void killFeedback(UUID killer, UUID victim) {
      Player killerPlayer = Bukkit.getPlayer(killer);
      Player victimPlayer = Bukkit.getPlayer(victim);
      if (killerPlayer != null && victimPlayer != null) {
         McGOPlayerData data = McGOPlugin.getInstance() != null && McGOPlugin.getInstance().shopService() != null ? McGOPlugin.getInstance().shopService().data(killerPlayer) : null;
         if (data == null || data.hitParticlesEnabled) {
            Location at = victimPlayer.getLocation().add((double)0.0F, (double)1.0F, (double)0.0F);
            killerPlayer.spawnParticle(Particle.TOTEM_OF_UNDYING, at, 14, 0.35, (double)0.5F, 0.35, 0.02);
            killerPlayer.spawnParticle(Particle.CRIT, at, 18, 0.4, 0.4, 0.4, 0.05);
            killerPlayer.playSound(killerPlayer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.45F, 1.5F);
         }
      }
   }

   public void addHeadshot(UUID killer) {
      McGOPlayerData data = this.dataOf(killer);
      if (data != null) {
         ++data.headshots;
         data.touch();
      }

   }

   public boolean isInBombSite(Location location) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin == null) {
         return true;
      } else {
         if (plugin.roomBindings() != null) {
            RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
            if (binding != null && !binding.sites.isEmpty()) {
               return plugin.roomBindings().siteContains(this.room.getRoomName(), location);
            }
         }

         return plugin.maps() == null || plugin.maps().isInSite(this.room.mapId, location);
      }
   }

   public Location respawnLocation(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.roomBindings() != null) {
         RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
         if (binding != null && binding.waiting != null) {
            return this.spreadWaiting(binding.waiting);
         }
      }

      return this.room.waitLocation != null && this.room.waitLocation.getWorld() != null ? this.spreadWaiting(this.room.waitLocation) : player.getWorld().getSpawnLocation();
   }

   private Location spreadWaiting(Location base) {
      if (base == null) {
         return null;
      } else {
         Location location = base.clone();
         location.add(this.random.nextDouble() * (double)4.0F - (double)2.0F, (double)0.0F, this.random.nextDouble() * (double)4.0F - (double)2.0F);
         return location;
      }
   }

   public Location combatSpawn(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.roomBindings() != null) {
         RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
         if (binding != null) {
            if (this.isDefuse()) {
               TeamColor team = this.teamOf(player.getUniqueId());
               if (team != null) {
                  Location spawn = plugin.roomBindings().randomSpawn(this.room.getRoomName(), team == TeamColor.RED ? "red" : "blue", this.random);
                  if (spawn != null) {
                     return spawn;
                  }
               }
            } else if (this.isFfa()) {
               Location spawn = this.randomFfaSpawn(plugin, player);
               if (spawn != null) {
                  return spawn;
               }
            } else {
               TeamColor team = this.teamOf(player.getUniqueId());
               if (team != null) {
                  Location spawn = plugin.roomBindings().randomSpawn(this.room.getRoomName(), team == TeamColor.RED ? "red" : "blue", this.random);
                  if (spawn != null) {
                     return spawn;
                  }
               }
            }
         }
      }

      return this.respawnLocation(player);
   }

   private Location randomFfaSpawn(McGOPlugin plugin, Player player) {
      RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
      if (binding == null) {
         return null;
      } else {
         List<Location> spawns = binding.spawns("ffa");
         if (spawns.isEmpty()) {
            return null;
         } else {
            List<Location> candidates = new ArrayList(spawns);
            Collections.shuffle(candidates, this.random);

            for(Location candidate : candidates) {
               boolean nearEnemy = false;

               for(PlayerExt other : this.players()) {
                  Player enemy = other.player();
                  if (!enemy.getUniqueId().equals(player.getUniqueId()) && enemy.getWorld() == candidate.getWorld() && enemy.getLocation().distanceSquared(candidate) <= (double)9.0F) {
                     nearEnemy = true;
                     break;
                  }
               }

               if (!nearEnemy) {
                  return candidate;
               }
            }

            return (Location)candidates.get(0);
         }
      }
   }

   public void prepareRespawn(Player player) {
      Location location = this.respawnLocation(player);
      if (location != null) {
         player.teleport(location);
      }

      Sidebar personal = (Sidebar)this.sidebars.get(player.getUniqueId());
      if (personal != null) {
         personal.attach(player);
      }

      player.setHealth(player.getMaxHealth());
      player.setFoodLevel(20);
      player.setSaturation(5.0F);
      player.setExhaustion(0.0F);
      player.setGameMode(GameMode.ADVENTURE);
      this.resetBreath(player.getUniqueId());
      this.applyMatchEffects(player);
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
      if (this.isDefuse() && plugin != null && plugin.armorService() != null) {
         TeamColor team = this.teamOf(player.getUniqueId());
         if (team != null) {
            plugin.armorService().apply(player, team);
         }
      }

      if (this.isGhost() && plugin != null && plugin.ghost() != null) {
         plugin.ghost().prepare(player, this);
      }

      if (this.isFfa() || this.isTdm()) {
         this.markAwaitingLoadout(player.getUniqueId());
         this.openLoadout(player);
      }

      player.sendActionBar(this.tr("match.actionbar.respawned"));
   }

   public void openLoadout(Player player) {
      if (this.isFfa() || this.isTdm()) {
         if (player.isOnline() && this.phase == MatchPhase.LIVE) {
            if (!this.awaitingLoadout.contains(player.getUniqueId())) {
               player.sendMessage(this.tr("loadout.only-waiting"));
            } else {
               this.openPrepBuy(player);
            }
         }
      }
   }

   public void reselectWeapon(Player player) {
      if (this.isBio()) {
         if (this.phase != MatchPhase.PREP) {
            player.sendMessage(Component.text("生化只有回合准备阶段能购买。", NamedTextColor.RED));
         } else {
            this.markAwaitingLoadout(player.getUniqueId());
            this.openPrepBuy(player);
         }
      } else if (!this.isFfa()) {
         player.sendMessage(Component.text("只有个人死斗/生化可以重新购买武器。", NamedTextColor.RED));
      } else {
         if (!this.awaitingLoadout.contains(player.getUniqueId())) {
            this.markAwaitingLoadout(player.getUniqueId());
            Location wait = this.respawnLocation(player);
            if (wait != null) {
               player.teleport(wait);
            }
         }

         this.openLoadout(player);
      }
   }

   public void spawnWithCurrentLoadout(Player player) {
      if ((this.isFfa() || this.isTdm() || this.isBio()) && this.awaitingLoadout.contains(player.getUniqueId())) {
         this.awaitingLoadout.remove(player.getUniqueId());
         this.loadoutDeadline.remove(player.getUniqueId());
         this.dead.remove(player.getUniqueId());
         player.setGameMode(GameMode.ADVENTURE);
         player.setHealth(player.getMaxHealth());
         player.setFoodLevel(20);
         player.setSaturation(5.0F);
         player.setExhaustion(0.0F);
         this.resetBreath(player.getUniqueId());
         this.applyMatchEffects(player);
         GameMenu.give(player);
         Location spawn = this.isBio() ? this.bioSpawn(player) : this.combatSpawn(player);
         if (spawn != null) {
            player.teleport(spawn);
         }

         if (this.isBio()) {
            this.bioEntered.add(player.getUniqueId());
         }

         this.markSpawnProtected(player.getUniqueId(), 30);
         player.closeInventory();
         player.sendActionBar(this.tr("match.actionbar.respawned"));
         this.updateSidebar();
      }
   }

   public void spawnWithLoadout(Player player, String weaponId) {
      if (this.isFfa() || this.isTdm()) {
         McGOPlugin plugin = McGOPlugin.getInstance();
         if (plugin != null && plugin.weapons() != null) {
            WeaponSpec spec = plugin.weapons().weapon(weaponId);
            if (spec != null) {
               this.awaitingLoadout.remove(player.getUniqueId());
               this.loadoutDeadline.remove(player.getUniqueId());
               this.lastLoadout.put(player.getUniqueId(), weaponId);
               this.dead.remove(player.getUniqueId());
               player.setGameMode(GameMode.ADVENTURE);
               player.setHealth(player.getMaxHealth());
               player.setFoodLevel(20);
               player.setSaturation(5.0F);
               player.setExhaustion(0.0F);
               this.resetBreath(player.getUniqueId());
               this.applyMatchEffects(player);
               if (plugin.weaponService() != null) {
                  plugin.weaponService().resetCombatState(player);
                  plugin.weaponService().removeMcgoItems(player);
                  if (plugin.grenades() != null) {
                     plugin.grenades().removeItems(player);
                  }

                  plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
                  player.getInventory().setItem(0, plugin.weaponService().items().createWeapon(spec, spec.magazine(), false));
               }

               GameMenu.give(player);
               Location spawn = this.combatSpawn(player);
               if (spawn != null) {
                  player.teleport(spawn);
               }

               this.markSpawnProtected(player.getUniqueId(), 30);
               player.closeInventory();
               player.sendActionBar(this.tr("match.actionbar.selected", "weapon", spec.name()));
               this.updateSidebar();
            }
         }
      }
   }

   public String lastLoadoutOrDefault(UUID uuid) {
      String id = (String)this.lastLoadout.get(uuid);
      if (id != null) {
         return id;
      } else {
         McGOPlugin plugin = McGOPlugin.getInstance();
         return plugin != null && plugin.weapons() != null ? plugin.weapons().defaultPistol() : "block19";
      }
   }

   private void prepareRoundSurvivor(Player player) {
      player.setGameMode(GameMode.ADVENTURE);
      Location location = this.respawnLocation(player);
      if (location != null) {
         player.teleport(location);
      }

      player.setHealth(player.getMaxHealth());
      player.setFoodLevel(20);
      player.setSaturation(5.0F);
      player.setExhaustion(0.0F);
      this.resetBreath(player.getUniqueId());
      this.applyMatchEffects(player);
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.weaponService() != null) {
         plugin.weaponService().resetCombatState(player);
         this.refillAmmo(plugin, player);
         plugin.weaponService().items().fillEmptySlots(player);
      }

      if (this.isDefuse() && plugin != null && plugin.armorService() != null) {
         TeamColor team = this.teamOf(player.getUniqueId());
         if (team != null) {
            plugin.armorService().apply(player, team);
         }
      }

      if (this.isGhost() && plugin != null && plugin.ghost() != null) {
         plugin.ghost().prepare(player, this);
      }

      player.sendActionBar(this.tr("match.actionbar.prepare"));
   }

   private void refillAmmo(McGOPlugin plugin, Player player) {
      PlayerInventory inventory = player.getInventory();

      for(int slot = 0; slot < inventory.getSize(); ++slot) {
         ItemStack stack = inventory.getItem(slot);
         this.refillOne(plugin, player, stack);
      }

      this.refillOne(plugin, player, inventory.getItemInOffHand());
   }

   private void refillOne(McGOPlugin plugin, Player player, ItemStack stack) {
      if (plugin.weaponService().items().isWeapon(stack)) {
         String id = plugin.weaponService().items().weaponId(stack);
         WeaponSpec spec = plugin.weapons().weapon(id);
         if (spec != null) {
            plugin.weaponService().items().setAmmo(stack, spec.magazine());
            plugin.weaponService().items().updateLore(stack, spec, spec.magazine(), false);
         }
      }
   }

   private void applyMatchEffects(Player player) {
      if (player.getGameMode() != GameMode.SPECTATOR) {
         player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, -1, 1, false, false, true));
         player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, -1, 0, false, false, true));
         this.applyAbsorptionEffect(player);
      }
   }

   private void applyAbsorptionEffect(Player player) {
      if (player.getGameMode() != GameMode.SPECTATOR) {
         int level = !this.isDefuse() && !this.isBio() ? 2 : this.armorLevel(player.getUniqueId());
         this.applyAbsorption(player, level);
      }
   }

   public void refreshArmor(Player player) {
      this.applyAbsorptionEffect(player);
   }

   private void applyAbsorption(Player player, int level) {
      player.removePotionEffect(PotionEffectType.ABSORPTION);
      if (level <= 0) {
         player.setAbsorptionAmount((double)0.0F);
      } else {
         AttributeInstance maxAbsorption = player.getAttribute(Attribute.MAX_ABSORPTION);
         if (maxAbsorption != null && maxAbsorption.getBaseValue() < (double)32.0F) {
            maxAbsorption.setBaseValue((double)32.0F);
         }

         int amplifier = Math.min(2, level);
         player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, -1, amplifier, false, false, true));
         player.setAbsorptionAmount(level >= 2 ? (double)12.0F : (double)8.0F);
      }
   }

   private void clearAbsorptionEffect(Player player) {
      player.removePotionEffect(PotionEffectType.ABSORPTION);
      player.setAbsorptionAmount((double)0.0F);
   }

   /** 定位栏只按「是否在 McGO 房间」开关；具体修饰符由 LocatorBarService 管（08 §4.3）。 */
   private void setLocatorBarHidden(Player player, boolean hidden) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin == null || plugin.locatorBar() == null) {
         return;
      }
      if (hidden) {
         plugin.locatorBar().hide(player);
      } else {
         plugin.locatorBar().restore(player);
      }
   }

   private void captureSnapshot(Player player) {
      AttributeInstance maxAbsorption = player.getAttribute(Attribute.MAX_ABSORPTION);
      this.snapshots.computeIfAbsent(player.getUniqueId(), (id) -> new PlayerSnapshot(player.getHealth(), player.getFoodLevel(), player.getSaturation(), player.getAbsorptionAmount(), player.getGameMode(), maxAbsorption == null ? (double)0.0F : maxAbsorption.getBaseValue(), player.getPotionEffect(PotionEffectType.SPEED), player.getPotionEffect(PotionEffectType.NIGHT_VISION), player.getPotionEffect(PotionEffectType.ABSORPTION), player.getPotionEffect(PotionEffectType.HEALTH_BOOST), player.getPotionEffect(PotionEffectType.REGENERATION), player.getPotionEffect(PotionEffectType.JUMP_BOOST), player.getPotionEffect(PotionEffectType.INVISIBILITY), player.getPotionEffect(PotionEffectType.SLOWNESS), player.isInvisible()));
   }

   private void restoreSnapshot(Player player) {
      PlayerSnapshot snapshot = (PlayerSnapshot)this.snapshots.remove(player.getUniqueId());
      if (snapshot != null && player.isOnline()) {
         player.removePotionEffect(PotionEffectType.SPEED);
         player.removePotionEffect(PotionEffectType.NIGHT_VISION);
         player.removePotionEffect(PotionEffectType.ABSORPTION);
         player.removePotionEffect(PotionEffectType.HEALTH_BOOST);
         player.removePotionEffect(PotionEffectType.REGENERATION);
         player.removePotionEffect(PotionEffectType.JUMP_BOOST);
         player.removePotionEffect(PotionEffectType.INVISIBILITY);
         player.removePotionEffect(PotionEffectType.SLOWNESS);
         player.setInvisible(snapshot.invisible());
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

         if (snapshot.healthBoost() != null) {
            player.addPotionEffect(snapshot.healthBoost());
         }

         if (snapshot.regeneration() != null) {
            player.addPotionEffect(snapshot.regeneration());
         }

         if (snapshot.jumpBoost() != null) {
            player.addPotionEffect(snapshot.jumpBoost());
         }

         if (snapshot.invisibility() != null) {
            player.addPotionEffect(snapshot.invisibility());
         }

         if (snapshot.slowness() != null) {
            player.addPotionEffect(snapshot.slowness());
         }

         player.setAbsorptionAmount(snapshot.absorption());
         player.setFoodLevel(snapshot.food());
         player.setSaturation(snapshot.saturation());
         double max = player.getMaxHealth();
         player.setHealth(Math.max((double)1.0F, Math.min(max, snapshot.health())));
      }
   }

   private McGOPlayerData dataOf(UUID uuid) {
      Player player = Bukkit.getPlayer(uuid);
      if (player == null) {
         return null;
      } else {
         try {
            return (McGOPlayerData)(new PlayerExt(player)).getData(McGOPlayerData.class);
         } catch (RuntimeException var4) {
            return null;
         }
      }
   }

   private void updateTab(PlayerExt ext) {
      this.refreshTab();
   }

   private int bioRankOf(UUID uuid) {
      Map<UUID, Integer> ranks = this.bioRanks(this.players());
      Integer rank = (Integer)ranks.get(uuid);
      return rank == null ? this.players().size() : rank;
   }

   private String bioSupplyHint() {
      if (this.phase != MatchPhase.LIVE) {
         return "补给：进入战斗后刷新";
      } else if (this.bioSecondsLeft > 120) {
         return "下次补给 " + this.formatSeconds(this.bioSecondsLeft - 120);
      } else {
         return this.bioSecondsLeft > 60 ? "下次补给 " + this.formatSeconds(this.bioSecondsLeft - 60) : "补给已全部刷新";
      }
   }

   private void refreshTab() {
      if (this.phase != MatchPhase.ENDED) {
         List<PlayerExt> roster = this.players();
         if (!roster.isEmpty()) {
            Map<UUID, Integer> ranks = this.modeType == Mode.BIOCHEM ? this.bioRanks(roster) : Map.of();
            Component header = this.tabHeader();
            Component footer = this.tabFooter(roster);
            String roomTag = this.roomDisplayName();
            TabManager tab = MCZJUGameCore.getTabManager();

            for(PlayerExt ext : roster) {
               Player player = ext.player();
               if (player != null && player.isOnline()) {
                  UUID uuid = ext.getUniqueId();
                  boolean dead = this.isDead(uuid);
                  boolean spectator = this.isSpectator(uuid);
                  boolean zombie = this.modeType == Mode.BIOCHEM && this.bioZombies.contains(uuid);
                  int value = this.modeType == Mode.BIOCHEM ? this.pointsOf(uuid) : this.killsOf(uuid);
                  int rank = (Integer)ranks.getOrDefault(uuid, 0);
                  String signature = roomTag + "|" + String.valueOf(this.teamOf(uuid)) + "|" + dead + "|" + spectator + "|" + zombie + "|" + value + "|" + rank;
                  if (!signature.equals(this.tabCache.get(uuid))) {
                     this.tabCache.put(uuid, signature);
                     tab.setPrefix(this.game, ext, this.tabPrefix(roomTag, ext, dead, spectator, zombie));
                     tab.setSuffix(this.game, ext, this.tabSuffix(dead, value, rank));
                  }

                  player.sendPlayerListHeaderAndFooter(header, footer);
               }
            }

         }
      }
   }

   private Component tabPrefix(String roomTag, PlayerExt ext, boolean dead, boolean spectator, boolean zombie) {
      NamedTextColor tagColor = zombie ? NamedTextColor.GREEN : (this.modeType == Mode.BIOCHEM ? NamedTextColor.WHITE : (this.teamOf(ext.getUniqueId()) == null ? NamedTextColor.WHITE : this.teamOf(ext.getUniqueId()).color()));
      String tag = zombie ? "[僵尸] " : (this.modeType == Mode.BIOCHEM ? "[人类] " : (this.modeType == Mode.FFA ? "" : (this.teamOf(ext.getUniqueId()) == null ? "[未分队] " : (this.teamOf(ext.getUniqueId()) == TeamColor.RED ? "[红] " : "[蓝] "))));
      return ((TextComponent)Component.text("[" + roomTag + "] ", NamedTextColor.GOLD).append(Component.text(tag, tagColor))).decoration(TextDecoration.STRIKETHROUGH, dead || spectator);
   }

   private Component tabSuffix(boolean dead, int value, int rank) {
      Component suffix = Component.text(TabColumns.number(value, 4), NamedTextColor.WHITE);
      if (this.modeType == Mode.BIOCHEM && rank > 0) {
         suffix = suffix.append(Component.text(TabColumns.rank(rank), NamedTextColor.GRAY));
      }

      return suffix.decoration(TextDecoration.STRIKETHROUGH, dead);
   }

   /** Tab 页眉/房间前缀使用 /mcgo 的显示别名；内部房间名不变。 */
   private String roomDisplayName() {
      String room = this.game.getGameRoom() == null ? "?" : this.game.getGameRoom().getRoomName();
      McGOPlugin plugin = McGOPlugin.getInstance();
      return plugin != null && plugin.roomBindings() != null
              ? plugin.roomBindings().displayName(room) : room;
   }

   private Component tabHeader() {
      String room = this.roomDisplayName();
      String var10000;
      switch (this.modeType) {
         case FFA:
            var10000 = "房间 " + this.players().size() + " 人 · 无时限";
            break;
         case TDM:
            var10000 = "红 " + this.teamKills(TeamColor.RED) + " : " + this.teamKills(TeamColor.BLUE) + " 蓝";
            break;
         case DEFUSE:
         case GHOST:
            var10000 = "红 " + this.redWins + " : " + this.blueWins + " 蓝 · 第 " + this.roundNumber + " 回合";
            break;
         case BIOCHEM:
            var10000 = "第 " + this.roundNumber + " 回合";
            break;
         default:
            throw new MatchException((String)null, (Throwable)null);
      }

      String second = var10000;
      return ((TextComponent)Component.text("⚔ " + this.modeType.displayName() + " · " + room, NamedTextColor.GOLD).append(Component.newline())).append(Component.text(second, NamedTextColor.GRAY));
   }

   private Component tabFooter(List<PlayerExt> roster) {
      if (this.modeType != Mode.BIOCHEM) {
         return Component.text("按 Tab 查看 · /mcgo help", NamedTextColor.DARK_GRAY);
      } else {
         List<PlayerExt> top = new ArrayList(roster);
         top.sort(Comparator.comparingInt((PlayerExt extx) -> this.pointsOf(extx.getUniqueId())).reversed());
         StringBuilder builder = new StringBuilder("积分榜");

         for(int i = 0; i < Math.min(3, top.size()); ++i) {
            PlayerExt ext = (PlayerExt)top.get(i);
            builder.append("  ").append(i + 1).append(' ').append(ext.getName()).append(' ').append(this.pointsOf(ext.getUniqueId()));
         }

         return Component.text(builder.toString(), NamedTextColor.GRAY);
      }
   }

   private Map<UUID, Integer> bioRanks(List<PlayerExt> roster) {
      List<PlayerExt> sorted = new ArrayList(roster);
      sorted.sort(Comparator.comparingInt((PlayerExt extx) -> this.pointsOf(extx.getUniqueId())).reversed().thenComparing(PlayerExt::getName));
      Map<UUID, Integer> ranks = new HashMap();
      int lastPoints = Integer.MIN_VALUE;
      int lastRank = 0;

      for(int i = 0; i < sorted.size(); ++i) {
         PlayerExt ext = (PlayerExt)sorted.get(i);
         int value = this.pointsOf(ext.getUniqueId());
         int rank = value == lastPoints ? lastRank : i + 1;
         ranks.put(ext.getUniqueId(), rank);
         lastPoints = value;
         lastRank = rank;
      }

      return ranks;
   }

   private void ensureTabTask() {
      if (this.tabTask == null) {
         McGOPlugin plugin = McGOPlugin.getInstance();
         if (plugin != null) {
            this.tabTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshTab, 20L, 20L);
         }
      }
   }

   public void clearTab(Player player) {
      this.resetTab(player);
   }

   private void resetTab(Player player) {
      if (player != null && player.isOnline()) {
         AbstractGame currentGame = (new PlayerExt(player)).getGame();
         if (currentGame == null || currentGame == this.game) {
            MCZJUGameCore.getTabManager().resetPlayer(this.game, new PlayerExt(player));
            player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
         }
      }
   }

   private void updateSidebar() {
      try {
         this.updateSidebarInternal();
      } catch (Throwable error) {
         McGOPlugin sidePlugin = McGOPlugin.getInstance();
         if (sidePlugin != null) {
            sidePlugin.getLogger().warning("侧边栏更新失败：" + String.valueOf(error));
         }
      }

   }

   private void updateSidebarInternal() {
      if (!this.sidebars.isEmpty()) {
         if (this.nameTagsDirty) {
            this.nameTags.refreshAll(this);
            this.nameTagsDirty = false;
         }

         long nowTick = (long)Bukkit.getCurrentTick();
         this.tickSurvival(nowTick);

         for(PlayerExt player : this.players()) {
            Sidebar personal = (Sidebar)this.sidebars.get(player.getUniqueId());
            if (personal != null) {
               UUID uuid = player.getUniqueId();
               if (this.awaitingLoadout.contains(uuid) && nowTick >= (long)(Integer)this.loadoutDeadline.getOrDefault(uuid, (int)nowTick)) {
                  this.loadoutDeadline.remove(uuid);
                  McGOPlugin autoPlugin = McGOPlugin.getInstance();
                  if (autoPlugin != null) {
                     Bukkit.getScheduler().runTask(autoPlugin, () -> {
                        if (player.player().isOnline() && this.awaitingLoadout.contains(uuid)) {
                           this.spawnWithCurrentLoadout(player.player());
                        }

                     });
                  }
               }

               if (this.phase == MatchPhase.LIVE && nowTick % 20L == 0L && HealthBoostRules.isLowHealth(player.player().getHealth(), player.player().getMaxHealth()) && McGOPlugin.getInstance() != null && McGOPlugin.getInstance().shopService() != null) {
                  McGOPlayerData d = McGOPlugin.getInstance().shopService().data(player.player());
                  if (d != null && d.lowHealthWarning) {
                     this.lowHealthFeedback(player.player());
                  }
               }

               List<Component> lines = this.buildSidebarLines(uuid);
               List<Component> previous = (List)this.sidebarLines.put(uuid, lines);
               if (!lines.equals(previous)) {
                  personal.update(lines);
               }
            }
         }

      }
   }

   private void lowHealthFeedback(Player player) {
      player.sendActionBar(this.tr("match.actionbar.low-health"));
      player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 0.35F, 1.15F);
   }

   private Component tr(String key, String... replacements) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      Messages messages = plugin == null ? null : plugin.messages();
      return (Component)(messages == null ? Component.text(key) : messages.text(key, replacements));
   }

   private String trRaw(String key, String... replacements) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      Messages messages = plugin == null ? null : plugin.messages();
      if (messages == null) {
         return key;
      } else {
         String raw = messages.raw(key);
         if (raw == null) {
            return key;
         } else {
            for(int i = 0; i + 1 < replacements.length; i += 2) {
               raw = raw.replace("{" + replacements[i] + "}", replacements[i + 1]);
            }

            return raw;
         }
      }
   }

   private List<Component> buildSidebarLines(UUID uuid) {
      List<Component> lines = new ArrayList();
      if (this.isBio()) {
         int humans = this.bioAliveHumans().size();
         int zombies = this.bioAliveZombies().size();
         lines.add(((TextComponent)((TextComponent)((TextComponent)Component.text("人类 ", NamedTextColor.WHITE).append(Component.text(humans, NamedTextColor.GREEN))).append(Component.text("   :   ", NamedTextColor.DARK_GRAY))).append(Component.text(zombies, NamedTextColor.RED))).append(Component.text(" 僵尸", NamedTextColor.DARK_GREEN)));
         int var10001 = this.roundNumber;
         lines.add(Component.text("第 " + var10001 + " / " + this.bioTotalRounds() + " 回合", NamedTextColor.GRAY));
         lines.add(Sidebar.divider());
         boolean out = this.bioEliminated.contains(uuid);
         boolean zombie = this.bioZombies.contains(uuid);
         lines.add(Component.text(out ? "你是 已出局（观战）" : (zombie ? "你是 僵尸" : "你是 人类"), out ? NamedTextColor.GRAY : (zombie ? NamedTextColor.GREEN : NamedTextColor.WHITE)));
         var10001 = this.pointsOf(uuid);
         lines.add(Component.text("积分 " + var10001 + " · 第 " + this.bioRankOf(uuid) + " 名", NamedTextColor.GOLD));
         lines.add(Sidebar.divider());
         lines.add(Component.text(this.phase == MatchPhase.PREP ? "感染倒计时 " + this.formatSeconds(this.bioSecondsLeft) : "本回合剩余 " + this.formatSeconds(this.bioSecondsLeft), this.phase == MatchPhase.PREP ? NamedTextColor.YELLOW : NamedTextColor.WHITE));
         lines.add(Component.text(this.bioSupplyHint(), NamedTextColor.AQUA));
         return lines;
      } else if (this.isFfa()) {
         lines.add(this.tr("match.sidebar.kill", "kills", String.valueOf(this.killsOf(uuid))));
         lines.add(Sidebar.divider());
         if (this.awaitingLoadout.contains(uuid)) {
            lines.add(this.tr("match.sidebar.choosing"));
         } else if (this.dead.contains(uuid)) {
            lines.add(this.tr("match.sidebar.respawning"));
         } else {
            lines.add(this.tr("match.sidebar.deaths", "deaths", String.valueOf(this.deathsOf(uuid)), "online", String.valueOf(this.players().size())));
         }

         return lines;
      } else if (this.isDefuse()) {
         lines.add(this.tr("match.sidebar.score", "red", String.valueOf(this.redWins), "blue", String.valueOf(this.blueWins)));
         lines.add(this.tr("match.sidebar.round", "rounds", String.valueOf(this.totalRounds()), "wins", String.valueOf(this.winRounds()), "round", String.valueOf(this.roundNumber)));
         lines.add(Sidebar.divider());
         TeamColor mine = this.teamOf(uuid);
         boolean watching = this.spectators.contains(uuid);
         String team = watching ? this.trRaw("match.sidebar.roles.spectator") : (mine == null ? this.trRaw("match.sidebar.roles.unassigned") : this.trRaw(mine == TeamColor.RED ? "team.red" : "team.blue"));
         String role = watching ? this.trRaw("match.sidebar.roles.spectator") : (mine == null ? this.trRaw("match.sidebar.roles.unassigned") : this.trRaw(mine == this.attackTeam ? "match.sidebar.roles.attacking" : "match.sidebar.roles.defending"));
         lines.add(this.trRawComponent("match.sidebar.role", "team", team, "role", role));
         lines.add(this.tr("match.sidebar.alive", "alive", String.valueOf(this.aliveCount()), "roster", String.valueOf(this.rosterCount())));
         lines.add(Sidebar.divider());
         if (this.isGhost()) {
            lines.add(Component.text("补给：防守方 5 份", NamedTextColor.AQUA));
         } else {
            lines.add(this.tr("match.sidebar.coins", "coins", String.valueOf(this.moneyOf(uuid))));
         }

         lines.add(this.tr("match.sidebar.kd", "kills", String.valueOf(this.killsOf(uuid)), "deaths", String.valueOf(this.deathsOf(uuid))));
         lines.add(Sidebar.divider());
         lines.add(this.timerLine());
         return lines;
      } else {
         lines.add(this.tr("match.sidebar.score", "red", String.valueOf(this.teamKills(TeamColor.RED)), "blue", String.valueOf(this.teamKills(TeamColor.BLUE))));
         lines.add(this.tr("match.sidebar.remaining", "time", this.formatSeconds(this.remainingSeconds(this.roundDeadlineTick))));
         lines.add(Sidebar.divider());
         lines.add(this.tr("match.sidebar.kd", "kills", String.valueOf(this.killsOf(uuid)), "deaths", String.valueOf(this.deathsOf(uuid))));
         lines.add(this.tr("match.sidebar.alive", "alive", String.valueOf(this.aliveCount()), "roster", String.valueOf(this.rosterCount())));
         lines.add(Sidebar.divider());
         lines.add(this.tr("match.sidebar.target"));
         return lines;
      }
   }

   private Component trRawComponent(String key, String... replacements) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      Messages messages = plugin == null ? null : plugin.messages();
      if (messages == null) {
         return Component.text(key);
      } else {
         String raw = messages.raw(key);
         if (raw == null) {
            return Component.text(key);
         } else {
            for(int i = 0; i + 1 < replacements.length; i += 2) {
               raw = raw.replace("{" + replacements[i] + "}", replacements[i + 1]);
            }

            return messages.text(key, replacements);
         }
      }
   }

   private Component timerLine() {
      if (this.phase != MatchPhase.PREP && this.phase != MatchPhase.OVERTIME_PREP) {
         if (this.phase == MatchPhase.ROUND_END) {
            return this.tr("match.sidebar.round-end", "time", this.formatSeconds(this.remainingSeconds(this.phaseDeadlineTick)));
         } else if (this.phase == MatchPhase.ENDED) {
            return this.tr("match.sidebar.ended");
         } else {
            return this.bombPlanted ? this.tr("match.sidebar.bomb", "time", this.formatSeconds(this.bombSecondsLeft)) : this.tr("match.sidebar.round-left", "time", this.formatSeconds(this.remainingSeconds(this.roundDeadlineTick)));
         }
      } else {
         return this.tr("match.sidebar.buy", "time", this.formatSeconds(this.remainingSeconds(this.phaseDeadlineTick)));
      }
   }

   private int aliveCount() {
      int count = 0;

      for(PlayerExt player : this.players()) {
         UUID uuid = player.getUniqueId();
         if (this.hasTeam(uuid) && !this.dead.contains(uuid) && !this.awaitingLoadout.contains(uuid)) {
            ++count;
         }
      }

      return count;
   }

   private int aliveOf(TeamColor team) {
      int count = 0;

      for(PlayerExt player : this.players()) {
         UUID uuid = player.getUniqueId();
         if (this.teamOf(uuid) == team && !this.dead.contains(uuid) && !this.awaitingLoadout.contains(uuid) && !player.player().isDead()) {
            ++count;
         }
      }

      return count;
   }

   private int rosterCount() {
      int count = 0;

      for(PlayerExt player : this.players()) {
         if (this.hasTeam(player.getUniqueId())) {
            ++count;
         }
      }

      return count;
   }

   private int remainingSeconds(long deadlineTick) {
      long ticks = deadlineTick - (long)Bukkit.getCurrentTick();
      return ticks <= 0L ? 0 : (int)((ticks + 19L) / 20L);
   }

   private String formatSeconds(int totalSeconds) {
      int seconds = Math.max(0, totalSeconds);
      return String.format("%02d:%02d", seconds / 60, seconds % 60);
   }

   public boolean isBio() {
      return this.modeType == Mode.BIOCHEM;
   }

   public boolean bioAllowsDamage(UUID attacker, UUID victim) {
      return FriendlyFireRules.bioDamageAllowed(this.isZombie(attacker), this.isZombie(victim));
   }

   public boolean isZombie(UUID uuid) {
      return this.bioZombies.contains(uuid);
   }

   public boolean isBioEliminated(UUID uuid) {
      return this.bioEliminated.contains(uuid);
   }

   private int bioTotalRounds() {
      long rounds = this.room.winRounds == null ? 9L : this.room.winRounds;
      return (int)Math.max(5L, Math.min(13L, rounds));
   }

   public void startBio() {
      this.roundNumber = 1;
      this.bioZombies.clear();
      this.bioEliminated.clear();
      this.spectators.clear();
      this.phase = MatchPhase.PREP;
      this.bioSecondsLeft = 30;
      this.bioBerserkGiven = false;
      this.bioEntered.clear();
      McGOPlugin plugin = McGOPlugin.getInstance();

      for(PlayerExt ext : this.players()) {
         if (ext.player().isOnline()) {
            this.prepareBioPlayer(ext.player());
         }
      }

      this.ensureSidebar();
      this.ensureTabTask();
      if (this.bioTask != null) {
         this.bioTask.cancel();
      }

      this.bioTask = Bukkit.getScheduler().runTaskTimer(plugin, this::bioTick, 0L, 20L);
   }

   private void prepareBioPlayer(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      player.setGameMode(GameMode.ADVENTURE);
      this.clearMatchItems(player);
      this.armorLevel.remove(player.getUniqueId());
      this.clearAbsorptionEffect(player);
      if (plugin != null) {
         if (plugin.zombieSkills() != null) {
            plugin.zombieSkills().restore(player);
         }

         BioKit.applyHuman(plugin, player);
         if (plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
         }
      }

      this.money.put(player.getUniqueId(), 3000);
      Location wait = this.respawnLocation(player);
      if (wait != null) {
         player.teleport(wait);
      }

      this.applyMatchEffects(player);
      this.markAwaitingLoadout(player.getUniqueId());
      if (plugin != null) {
         this.openPrepBuy(player);
      }

   }

   private void bioTick() {
      if (this.phase == MatchPhase.PREP) {
         if (this.bioSecondsLeft == 10) {
            for(PlayerExt ext : this.players()) {
               Player player = ext.player();
               if (player.isOnline() && this.awaitingLoadout.contains(ext.getUniqueId()) && !this.bioEntered.contains(ext.getUniqueId())) {
                  this.spawnWithCurrentLoadout(player);
               }
            }

            this.msgAll(Component.text("购买时间结束，已进入地图", NamedTextColor.YELLOW));
         }

         if (this.bioSecondsLeft <= 10 && this.bioSecondsLeft > 0) {
            for(PlayerExt ext : this.players()) {
               Player player = ext.player();
               player.showTitle(Title.title(Component.text(this.bioSecondsLeft, NamedTextColor.GOLD), Component.text("僵尸即将出现", NamedTextColor.RED), Times.times(Duration.ZERO, Duration.ofMillis(800L), Duration.ofMillis(200L))));
               player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6F, 1.2F);
            }
         }

         if (this.bioSecondsLeft <= 0) {
            this.beginBioLive();
         } else {
            --this.bioSecondsLeft;
         }
      } else if (this.phase == MatchPhase.LIVE) {
         if (this.bioSecondsLeft == 120 || this.bioSecondsLeft == 60) {
            McGOPlugin plugin = McGOPlugin.getInstance();
            if (plugin != null && plugin.supply() != null) {
               plugin.supply().spawnWave(this.room.getRoomName(), 5, SupplyService.Audience.HUMAN);
            }
         }

         if (this.bioSecondsLeft <= 0) {
            this.endBioRound(true);
         } else {
            --this.bioSecondsLeft;
         }
      }
   }

   private void beginBioLive() {
      McGOPlugin plugin = McGOPlugin.getInstance();
      this.phase = MatchPhase.LIVE;
      this.bioSecondsLeft = 150;
      this.bioInitialHumans = this.players().size();
      int zombieCount = ZombiePicker.count(this.players().size(), 20, 1);
      List<PlayerExt> pool = new ArrayList(this.players());
      Collections.shuffle(pool, this.random);

      for(int i = 0; i < zombieCount && i < pool.size(); ++i) {
         this.convertToZombie(((PlayerExt)pool.get(i)).player());
      }

      for(PlayerExt ext : this.players()) {
         Player player = ext.player();
         player.showTitle(Title.title(Component.text("感染开始", NamedTextColor.RED), Component.text("人类 " + this.bioAliveHumans().size() + " · 僵尸 " + this.bioAliveZombies().size(), NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofMillis(1500L), Duration.ofMillis(300L))));
      }

   }

   public void convertToZombie(Player player) {
      this.convertToZombie(player, (UUID)null);
   }

   public void convertToZombie(Player player, UUID infector) {
      if (player != null && player.isOnline()) {
         UUID uuid = player.getUniqueId();
         if (!this.bioZombies.contains(uuid)) {
            this.bioZombies.add(uuid);
            this.bioEliminated.remove(uuid);
            McGOPlugin plugin = McGOPlugin.getInstance();
            this.clearMatchItems(player);
            if (plugin != null && plugin.zombieSkills() != null) {
               ZombieSkill skill = plugin.zombieSkills().selected(player);
               plugin.zombieSkills().applyZombie(player, skill);
            } else if (plugin != null && plugin.weaponService() != null) {
               BioKit.applyZombie(plugin, player, plugin.weaponService().items());
            }

            player.setGameMode(GameMode.ADVENTURE);
            if (!player.isDead()) {
               player.setHealth(player.getMaxHealth());
            }

            this.markSpawnProtected(uuid, 30);
            player.showTitle(Title.title(Component.text("你已被感染", NamedTextColor.RED), Component.text("人类还剩 " + this.bioAliveHumans().size(), NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofMillis(1200L), Duration.ofMillis(300L))));
            Player infectorPlayer = infector == null ? null : Bukkit.getPlayer(infector);
            if (infectorPlayer != null && this.bioZombies.contains(infector)) {
               this.msgAll(((TextComponent)Component.text("[感染] ", NamedTextColor.RED)
                       .append(Component.text(infectorPlayer.getName(), NamedTextColor.GREEN))
                       .append(Component.text(" 感染了 ", NamedTextColor.RED))
                       .append(Component.text(player.getName(), NamedTextColor.WHITE))));
            } else {
               this.msgAll(((TextComponent)Component.text("[感染] ", NamedTextColor.RED)
                       .append(Component.text(player.getName(), NamedTextColor.WHITE))
                       .append(Component.text(" 变成了僵尸", NamedTextColor.RED))));
            }
            if (plugin != null && plugin.zombieSkills() != null && infector != null && !infector.equals(uuid) && this.bioZombies.contains(infector) && BioEvolutionRules.shouldEvolve(true, true, false)) {
               if (infectorPlayer != null && infectorPlayer.isOnline()) {
                  plugin.zombieSkills().evolve(infectorPlayer, plugin.zombieSkills().selected(infectorPlayer));
               }
            }

            this.checkBioEnd();
         }
      }
   }

   public void onBioDeath(Player victim) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      UUID uuid = victim.getUniqueId();
      DamageKind kind = plugin != null && plugin.weaponService() != null ? plugin.weaponService().lastKind(victim) : null;
      boolean permanent = kind == DamageKind.KNIFE || kind == DamageKind.TRUE;
      if (!this.bioZombies.contains(uuid)) {
         this.convertToZombie(victim);
      } else {
         if (plugin != null && plugin.zombieSkills() != null) {
            plugin.zombieSkills().clearOnDeath(victim);
         }

         if (permanent) {
            if (this.bioEliminated.contains(uuid)) {
               return;
            }

            this.bioEliminated.add(uuid);
            if (plugin != null && plugin.zombieSkills() != null) {
               plugin.zombieSkills().restore(victim);
            }

            this.spectate(victim);
         } else {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
               if (victim.isOnline()) {
                  victim.spigot().respawn();
                  Bukkit.getScheduler().runTaskLater(plugin, () -> {
                     if (victim.isOnline()) {
                        this.bioZombies.add(uuid);
                        if (plugin != null && plugin.zombieSkills() != null) {
                           plugin.zombieSkills().respawnZombie(victim);
                        } else {
                           this.clearMatchItems(victim);
                           if (plugin != null && plugin.weaponService() != null) {
                              BioKit.applyZombie(plugin, victim, plugin.weaponService().items());
                           }
                        }

                        victim.setGameMode(GameMode.ADVENTURE);
                        Location spawn = this.bioSpawn(victim);
                        if (spawn != null) {
                           victim.teleport(spawn);
                        }

                        this.markSpawnProtected(uuid, 30);
                     }
                  }, 2L);
               }
            }, 1L);
         }

         this.checkBioEnd();
      }
   }

   private void checkBioEnd() {
      if (this.phase == MatchPhase.LIVE) {
         if (this.bioAliveHumans().isEmpty()) {
            this.endBioRound(false);
         } else if (this.bioAliveZombies().isEmpty()) {
            this.endBioRound(true);
         } else {
            this.checkBerserk();
         }
      }
   }

   private void checkBerserk() {
      if (!this.bioBerserkGiven && this.phase == MatchPhase.LIVE) {
         int alive = this.bioAliveHumans().size();
         if (BerserkRules.shouldTrigger(alive, this.bioInitialHumans)) {
            this.bioBerserkGiven = true;
            McGOPlugin plugin = McGOPlugin.getInstance();

            for(Player player : this.bioAliveHumans()) {
               player.getInventory().setItem(4, BioKit.berserkItem(plugin));
            }
            // 广播给本局所有人：人类可强化时统一提示，不再只给人类弹「暴走开启」。
            for(PlayerExt ext : this.players()) {
               Player player = ext.player();
               if (player != null && player.isOnline()) {
                  player.showTitle(Title.title(
                          Component.text("你已成为最后的幸存者", NamedTextColor.GOLD,
                                  new TextDecoration[]{TextDecoration.BOLD}),
                          Component.text("已获得强化剂，右键使用为同伴复仇", NamedTextColor.YELLOW),
                          Times.times(Duration.ZERO, Duration.ofMillis(2000L), Duration.ofMillis(300L))));
               }
            }

         }
      }
   }

   private List<Player> bioAliveHumans() {
      List<Player> list = new ArrayList();

      for(PlayerExt ext : this.players()) {
         Player player = ext.player();
         if (player != null && player.isOnline()) {
            UUID uuid = ext.getUniqueId();
            if (!this.bioZombies.contains(uuid) && !this.bioEliminated.contains(uuid) && !this.spectators.contains(uuid) && !this.dead.contains(uuid)) {
               list.add(player);
            }
         }
      }

      return list;
   }

   private List<Player> bioAliveZombies() {
      List<Player> list = new ArrayList();

      for(UUID uuid : this.bioZombies) {
         if (!this.bioEliminated.contains(uuid) && !this.spectators.contains(uuid)) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
               list.add(player);
            }
         }
      }

      return list;
   }

   private void endBioRound(boolean humanWin) {
      if (this.phase == MatchPhase.LIVE) {
         this.phase = MatchPhase.ROUND_END;
         if (this.bioTask != null) {
            this.bioTask.cancel();
            this.bioTask = null;
         }

         for(PlayerExt ext : this.players()) {
            UUID uuid = ext.getUniqueId();
            boolean zombie = this.bioZombies.contains(uuid);
            if (BioPointsRules.getsRoundPoint(humanWin, zombie, this.bioEliminated.contains(uuid), this.bioEntered.contains(uuid))) {
               this.addPoint(uuid, 1);
            }

            Player player = ext.player();
            player.showTitle(Title.title(Component.text(humanWin ? "人类守住了" : "僵尸占领了全场", humanWin ? NamedTextColor.GREEN : NamedTextColor.RED), Component.text("第 " + this.roundNumber + " / " + this.bioTotalRounds() + " 回合", NamedTextColor.GRAY), Times.times(Duration.ZERO, Duration.ofMillis(1800L), Duration.ofMillis(400L))));
         }

         Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            if (this.roundNumber >= this.bioTotalRounds()) {
               this.finishBioMatch();
            } else {
               this.nextBioRound();
            }

         }, 160L);
      }
   }

   private void nextBioRound() {
      ++this.roundNumber;
      this.bioZombies.clear();
      this.bioEliminated.clear();
      this.spectators.clear();
      this.phase = MatchPhase.PREP;
      this.bioSecondsLeft = 30;
      this.bioBerserkGiven = false;
      this.bioEntered.clear();
      this.reviveSpectators();
      McGOPlugin plugin = McGOPlugin.getInstance();

      for(PlayerExt ext : this.players()) {
         if (ext.player().isOnline()) {
            this.prepareBioPlayer(ext.player());
         }
      }

      if (this.bioTask == null && plugin != null) {
         this.bioTask = Bukkit.getScheduler().runTaskTimer(plugin, this::bioTick, 0L, 20L);
      }

   }

   private void finishBioMatch() {
      this.phase = MatchPhase.ENDED;
      List<BioScore> scores = this.bioScores();
      BioScore winner = scores.isEmpty() ? null : (BioScore)scores.get(0);
      String winnerName = winner == null ? "无人" : winner.name();
      int bestPoints = winner == null ? 0 : winner.points();
      McGOPlugin plugin = McGOPlugin.getInstance();

      for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
         Player player = Bukkit.getPlayer((UUID)entry.getKey());
         if (player != null && player.isOnline()) {
            if (plugin != null && plugin.goCoins() != null) {
               plugin.goCoins().rewardBioMatch(player.getUniqueId(), "生化完成");
               plugin.goCoins().save(player.getUniqueId());
            }

            player.showTitle(Title.title(Component.text("生化结束", NamedTextColor.GOLD), Component.text(winnerName + " 获胜（" + bestPoints + " 分）", NamedTextColor.WHITE), Times.times(Duration.ZERO, Duration.ofMillis(3000L), Duration.ofMillis(500L))));
            if (player.isDead()) {
               PlayerModeSwitch.forceRespawn(player, () -> {
               });
            }
         }
      }

      Bukkit.getScheduler().runTaskLater(plugin, () -> {
         for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
            Player player = Bukkit.getPlayer((UUID)entry.getKey());
            if (player != null && player.isOnline()) {
               McGoMenuHolder holder = new McGoMenuHolder(Type.BIO_RESULT, this.game, this.room);
               BioResultMenu.open(player, holder, scores, this.bioTotalRounds());
            }
         }

      }, 4L);
      Bukkit.getScheduler().runTaskLater(plugin, () -> {
         if (plugin != null && plugin.isEnabled()) {
            MCZJUGameCore.getGameManager().endGame(this.game);
         }

      }, 300L);
   }

   public List<BioScore> bioScores() {
      List<BioScore> list = new ArrayList();

      for(Map.Entry<UUID, String> entry : this.matchRoster.entrySet()) {
         UUID uuid = (UUID)entry.getKey();
         list.add(new BioScore(uuid, (String)entry.getValue(), this.pointsOf(uuid), this.killsOf(uuid), this.bioZombies.contains(uuid), this.bioEliminated.contains(uuid)));
      }

      list.sort(Comparator.comparingInt(BioScore::points).reversed().thenComparing(BioScore::name));
      return list;
   }

   private Location bioSpawn(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.roomBindings() != null) {
         Location spawn = plugin.roomBindings().randomSpawn(this.room.getRoomName(), "bio", this.random);
         if (spawn != null) {
            return spawn;
         }

         spawn = plugin.roomBindings().randomSpawn(this.room.getRoomName(), "ffa", this.random);
         if (spawn != null) {
            return spawn;
         }
      }

      return this.respawnLocation(player);
   }

   private Location spectatorSpawn(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null && plugin.roomBindings() != null) {
         RoomBindingService.Binding binding = plugin.roomBindings().get(this.room.getRoomName());
         if (binding != null && binding.spectator != null) {
            return binding.spectator;
         }
      }

      return this.respawnLocation(player);
   }

   private void clearMatchItems(Player player) {
      McGOPlugin plugin = McGOPlugin.getInstance();
      if (plugin != null) {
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
   }

   private void msgAll(Component message) {
      for(PlayerExt ext : this.players()) {
         if (ext.player() != null && ext.player().isOnline()) {
            ext.player().sendMessage(message);
         }
      }

   }

   private String modeName() {
      String var10000;
      switch (this.modeType) {
         case FFA:
            var10000 = this.trRaw("match.mode.ffa");
            break;
         case TDM:
            var10000 = this.trRaw("match.mode.tdm");
            break;
         case DEFUSE:
            var10000 = this.trRaw("match.mode.defuse");
            break;
         case GHOST:
         case BIOCHEM:
            var10000 = this.modeType.displayName();
            break;
         default:
            throw new MatchException((String)null, (Throwable)null);
      }

      return var10000;
   }

   private String phaseName() {
      String var10000;
      switch (this.phase) {
         case WAITING -> var10000 = "等待";
         case COUNTDOWN -> var10000 = "倒计时 " + Math.max(0, this.countdownSeconds + 1);
         case PREP -> var10000 = "准备";
         case OVERTIME_PREP -> var10000 = "加时准备";
         case LIVE -> var10000 = "进行中";
         case ROUND_END -> var10000 = "回合结束";
         case ENDED -> var10000 = "结束";
         default -> throw new MatchException((String)null, (Throwable)null);
      }

      return var10000;
   }

   private static record PlayerSnapshot(double health, int food, float saturation, double absorption, GameMode gameMode, double maxAbsorption, PotionEffect speed, PotionEffect nightVision, PotionEffect absorptionEffect, PotionEffect healthBoost, PotionEffect regeneration, PotionEffect jumpBoost, PotionEffect invisibility, PotionEffect slowness, boolean invisible) {
   }

   public static record BioScore(UUID uuid, String name, int points, int kills, boolean zombie, boolean eliminated) {
   }
}
