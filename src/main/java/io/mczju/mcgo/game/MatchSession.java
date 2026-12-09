package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.GameState;
import com.github.mczjuops.mczjugamecore.game.kit.hud.Sidebar;
import com.github.mczjuops.mczjugamecore.player.PlayerExt;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.player.McGOPlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 一局 McGO 的会话层：房间参数 + 阶段 + 队伍 + 房主 + 侧边栏。
 *
 * <p>M1 只做“房间/队伍/倒计时/侧边栏”闭环，不碰地图、武器、经济。
 * 所有方法都必须在主线程调用。
 */
public final class MatchSession {

    private final McGOGame game;
    private final McGORoom room;
    private final Map<UUID, TeamColor> teams = new HashMap<>();
    private final Set<UUID> ready = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, Integer> deaths = new HashMap<>();
    private final Map<UUID, Integer> money = new HashMap<>();
    private final java.util.Set<UUID> kits = new HashSet<>();
    private final Map<UUID, Integer> armorLevel = new HashMap<>();
    private final java.util.Set<UUID> dead = new HashSet<>();
    private final Map<TeamColor, Integer> teamKills = new HashMap<>();
    private final Random random = new Random();

    private MatchPhase phase = MatchPhase.WAITING;
    private UUID owner;
    private boolean transferSelecting;
    private int countdownSeconds = 10;

    private final Map<UUID, Sidebar> sidebars = new HashMap<>();
    private BukkitTask countdownTask;
    private BukkitTask sidebarTask;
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

    public MatchSession(McGOGame game, McGORoom room) {
        this.game = game;
        this.room = room;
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
        return room.mode == null ? "TDM" : room.mode;
    }

    public boolean isFfa() {
        return "FFA".equalsIgnoreCase(mode());
    }

    public boolean isTdm() {
        return "TDM".equalsIgnoreCase(mode());
    }

    public boolean isDefuse() {
        return "DEFUSE".equalsIgnoreCase(mode());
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

    public int killsOf(UUID uuid) {
        return kills.getOrDefault(uuid, 0);
    }

    public int deathsOf(UUID uuid) {
        return deaths.getOrDefault(uuid, 0);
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

    public int armorLevel(UUID uuid) {
        return armorLevel.getOrDefault(uuid, 0);
    }

    public void setArmor(UUID uuid, int level) {
        if (level <= 0) {
            armorLevel.remove(uuid);
        } else {
            armorLevel.put(uuid, Math.min(2, level));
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
        return money.getOrDefault(uuid, 0);
    }

    public boolean spend(UUID uuid, int amount) {
        int current = moneyOf(uuid);
        if (amount <= 0 || current < amount) {
            return false;
        }
        money.put(uuid, current - amount);
        return true;
    }

    public void awardPlant(UUID uuid) {
        awardObjective(uuid);
    }

    public void awardDefuse(UUID uuid) {
        awardObjective(uuid);
    }

    private void awardObjective(UUID uuid) {
        TeamColor team = teams.get(uuid);
        int reward = team == null ? 1 : rewardRound(team);
        addMoney(uuid, Math.min(1500, 300 + 300 * reward));
    }

    public void addMoney(UUID uuid, int amount) {
        if (amount <= 0) {
            return;
        }
        money.put(uuid, Math.min(12000, moneyOf(uuid) + amount));
    }

    private int rewardRound(TeamColor team) {
        return team == TeamColor.RED ? redRewardRound : blueRewardRound;
    }

    private void awardRoundEconomy(TeamColor winner) {
        for (PlayerExt player : players()) {
            TeamColor team = teams.get(player.getUniqueId());
            if (team == null) {
                continue;
            }
            int reward = rewardRound(team);
            int amount = team == winner
                    ? Math.min(3000, 1000 + 500 * reward)
                    : Math.min(1500, 500 + 250 * reward);
            addMoney(player.getUniqueId(), amount);
        }
        redRewardRound++;
        blueRewardRound++;
    }

    private void resetHalfEconomy() {
        for (PlayerExt player : players()) {
            money.put(player.getUniqueId(), 1000);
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
        this.transferSelecting = value;
    }

    public TeamColor teamOf(UUID uuid) {
        return teams.get(uuid);
    }

    public boolean isReady(UUID uuid) {
        return ready.contains(uuid);
    }

    public int teamCount(TeamColor team) {
        int count = 0;
        for (TeamColor value : teams.values()) {
            if (value == team) {
                count++;
            }
        }
        return count;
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
        if (isFfa()) {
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
        McGOPlugin livePlugin = McGOPlugin.getInstance();
        if (livePlugin != null && livePlugin.roomBindings() != null) {
            for (PlayerExt player : players()) {
                TeamColor team = teams.get(player.getUniqueId());
                String type = isFfa() ? "ffa" : (team == TeamColor.RED ? "red" : "blue");
                Location spawn = livePlugin.roomBindings().randomSpawn(room.getRoomName(), type, random);
                if (spawn != null) {
                    player.player().teleport(spawn);
                }
            }
        }
        ensureSidebar();
        for (PlayerExt player : players()) {
            player.player().showTitle(Title.title(
                    Component.text("开始", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.text(isFfa() ? "自由击杀" : "祝好运", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(1), Duration.ofMillis(300))
            ));
        }
        updateSidebar();
        if (isTdm() && matchEndTask == null) {
            long ticks = 10L * 60L * 20L;
            matchEndTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
                if (game.getState() == GameState.RUNNING) {
                    MCZJUGameCore.getGameManager().endGame(game);
                }
            }, ticks);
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
        attackTeam = TeamColor.RED;
        for (PlayerExt player : players()) {
            money.put(player.getUniqueId(), 1000);
        }
        redRewardRound = 1;
        blueRewardRound = 1;
        beginPrep();
    }

    private void beginPrep() {
        phase = MatchPhase.PREP;
        dead.clear();
        for (PlayerExt player : players()) {
            if (player.player().isDead()) {
                player.player().spigot().respawn();
            }
        }
        Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            for (PlayerExt player : players()) {
                prepareRespawn(player.player());
                player.player().showTitle(Title.title(
                        Component.text("第 " + roundNumber + " 回合", NamedTextColor.GOLD,
                                TextDecoration.BOLD),
                        Component.text("准备 " + 20 + "s", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(200))
                ));
            }
            McGOPlugin plugin = McGOPlugin.getInstance();
            if (plugin != null && plugin.bombService() != null) {
                plugin.bombService().prepareRound(this);
                for (PlayerExt p : players()) {
                    io.mczju.mcgo.ui.BuyMenu.open(p.player(), game, "PISTOL");
                }
            }
        }, 1L);
        updateSidebar();
        roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), this::beginRound, 20L * 20L);
    }

    private void beginRound() {
        if (phase != MatchPhase.PREP) {
            return;
        }
        phase = MatchPhase.LIVE;
        McGOPlugin currentPlugin = McGOPlugin.getInstance();
        if (currentPlugin != null && currentPlugin.roomBindings() != null) {
            for (PlayerExt player : players()) {
                TeamColor team = teams.get(player.getUniqueId());
                // 爆破里 red/blue 出生点代表进攻/防守侧，不跟队伍颜色绑定；
                // 换边只换攻防，所以红队下半场用 blue 侧（防守）出生点。
                String side = isDefuse()
                        ? (team == attackTeam ? "red" : "blue")
                        : (team == TeamColor.RED ? "red" : "blue");
                Location spawn = currentPlugin.roomBindings().randomSpawn(room.getRoomName(), side, random);
                if (spawn != null) {
                    player.player().teleport(spawn);
                }
            }
        }
        for (PlayerExt player : players()) {
            int armor = armorLevel(player.getUniqueId());
            player.player().setAbsorptionAmount(armor == 2 ? 12.0 : armor == 1 ? 8.0 : 0.0);
            if (player.player().getOpenInventory().getTopInventory().getHolder() instanceof io.mczju.mcgo.ui.McGoMenuHolder menu
                    && menu.type() == io.mczju.mcgo.ui.McGoMenuHolder.Type.BUY) {
                player.player().closeInventory();
            }
            player.player().showTitle(Title.title(
                    Component.text("开始", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.empty(),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(200))
            ));
        }
        long seconds = room.roundSeconds == null ? 115L : Math.max(30L, room.roundSeconds);
        roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            if (!bombPlanted) {
                endRound(attackTeam.opposite());
            }
        }, seconds * 20L);
        updateSidebar();
    }

    public void onDefuseDeath(Player victim) {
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
            TeamColor team = teams.get(uuid);
            if (team == attackTeam) {
                attackersAlive++;
            } else if (team == attackTeam.opposite()) {
                defendersAlive++;
            }
        }
        if (attackersAlive == 0) {
            endRound(attackTeam.opposite());
        } else if (defendersAlive == 0) {
            endRound(attackTeam);
        }
    }

    public void endRound(TeamColor winner) {
        if (phase != MatchPhase.LIVE) {
            return;
        }
        phase = MatchPhase.ROUND_END;
        McGOPlugin current = McGOPlugin.getInstance();
        if (current != null && current.bombService() != null) {
            current.bombService().cleanup(this);
        }
        if (current != null && current.corpseService() != null) {
            current.corpseService().cleanup();
        }
        if (current != null && current.grenades() != null) {
            current.grenades().cleanup();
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
            player.player().showTitle(Title.title(
                    Component.text(winner.displayName() + " 获胜", winner.color(), TextDecoration.BOLD),
                    Component.text("第 " + roundNumber + " 回合结束", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(300))
            ));
        }
        updateSidebar();
        int totalRounds = totalRounds();
        if (redWins >= winRounds() || blueWins >= winRounds() || roundNumber >= totalRounds) {
            phase = MatchPhase.ENDED;
            TeamColor matchWinner = redWins >= blueWins ? TeamColor.RED : TeamColor.BLUE;
            Component title = Component.text(matchWinner.displayName() + " 获胜",
                    matchWinner.color(), TextDecoration.BOLD);
            for (PlayerExt player : players()) {
                player.player().showTitle(Title.title(title, Component.text("对局结束", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ofMillis(500))));
                player.player().sendMessage(Component.text("对局结束：" + matchWinner.displayName() + " 获胜！",
                        matchWinner.color()));
            }
            Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(),
                    () -> MCZJUGameCore.getGameManager().endGame(game), 8L * 20L);
            return;
        }
        roundTask = Bukkit.getScheduler().runTaskLater(McGOPlugin.getInstance(), () -> {
            // 半场只交换攻防，不交换队伍；红/蓝仍是同一批人。
            if (!halfSwapped && roundNumber == winRounds() - 1) {
                halfSwapped = true;
                attackTeam = attackTeam.opposite();
                resetHalfEconomy();
                for (PlayerExt player : players()) {
                    player.player().showTitle(Title.title(
                            Component.text("攻防互换", NamedTextColor.GOLD, TextDecoration.BOLD),
                            Component.text(attackTeam.displayName() + " 进攻 · "
                                    + attackTeam.opposite().displayName() + " 防守", NamedTextColor.GRAY),
                            Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(300))));
                }
                updateSidebar();
            }
            if (roundNumber == totalRounds() - 1 && redWins == blueWins) {
                attackTeam = random.nextBoolean() ? TeamColor.RED : TeamColor.BLUE;
                for (PlayerExt player : players()) {
                    player.player().showTitle(Title.title(
                            Component.text("加时", NamedTextColor.GOLD, TextDecoration.BOLD),
                            Component.text(attackTeam.displayName() + " 进攻", NamedTextColor.GRAY),
                            Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(300))));
                }
            }
            roundNumber++;
            beginPrep();
        }, 3L * 20L);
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
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (sidebarTask != null) {
            sidebarTask.cancel();
            sidebarTask = null;
        }
        if (matchEndTask != null) {
            matchEndTask.cancel();
            matchEndTask = null;
        }
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }
        for (Map.Entry<UUID, Sidebar> entry : sidebars.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                entry.getValue().detach(player);
            }
        }
        sidebars.clear();
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null) {
            for (PlayerExt player : players()) {
                if (player.player().isOnline()) {
                    plugin.weaponService().removeMcgoItems(player.player());
                    if (plugin.armorService() != null) {
                        plugin.armorService().remove(player.player());
                    }
                }
            }
            if (plugin.bombService() != null) {
                plugin.bombService().cleanup(this);
            }
            if (plugin.corpseService() != null) {
                plugin.corpseService().cleanup();
            }
            if (plugin.grenades() != null) {
                plugin.grenades().cleanup();
            }
        }
    }

    // ------------------------------------------------------------------
    // 玩家进出
    // ------------------------------------------------------------------

    public void onJoin(PlayerExt player) {
        if (owner == null) {
            owner = player.getUniqueId();
            player.player().sendMessage(Component.text("你成为了房主。", NamedTextColor.GOLD));
        }
        if (!isFfa() && phase != MatchPhase.WAITING && phase != MatchPhase.ENDED) {
            assignTeam(player.getUniqueId());
        }
        if (isDefuse()) {
            money.putIfAbsent(player.getUniqueId(), 1000);
        }
        ensureSidebar();
        Sidebar personal = sidebars.get(player.getUniqueId());
        if (personal != null) {
            personal.attach(player.player());
        }
        updateTab(player);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().removeMcgoItems(player.player());
            plugin.weaponService().items().giveDefaultLoadout(player.player(), plugin.weapons());
        }
        updateSidebar();
    }

    public void onLeave(PlayerExt player) {
        UUID uuid = player.getUniqueId();
        teams.remove(uuid);
        ready.remove(uuid);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && player.player().isOnline()) {
            plugin.weaponService().removeMcgoItems(player.player());
        }
        Sidebar personal = sidebars.remove(player.getUniqueId());
        if (personal != null) {
            personal.detach(player.player());
        }
        if (owner != null && owner.equals(uuid)) {
            owner = players().stream()
                    .map(PlayerExt::getUniqueId)
                    .filter(id -> !id.equals(uuid))
                    .findFirst()
                    .orElse(null);
        }
        if (isFfa() && game.getState() == GameState.RUNNING && players().isEmpty()) {
            McGOPlugin current = McGOPlugin.getInstance();
            if (current != null && current.isEnabled()) {
                // 延迟一拍：让 MGC 先把离开流程走完，避免在自己的 leave 回调里结束对局。
                Bukkit.getScheduler().runTask(current, () -> {
                    if (game.getState() == GameState.RUNNING && game.getPlayers().isEmpty()) {
                        MCZJUGameCore.getGameManager().endGame(game);
                    }
                });
            }
        }
        updateSidebar();
    }

    // ------------------------------------------------------------------
    // 队伍/准备/房主
    // ------------------------------------------------------------------

    public void switchTeam(UUID uuid) {
        if (isFfa() || phase == MatchPhase.LIVE || phase == MatchPhase.ENDED) {
            return;
        }
        TeamColor current = teams.get(uuid);
        TeamColor next = current == null ? TeamColor.RED : current.opposite();
        if (teamCount(next) >= teamCap()) {
            return;
        }
        teams.put(uuid, next);
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            updateTab(new PlayerExt(player));
        }
        if (player != null) {
            player.sendMessage(Component.text("已加入 " + next.displayName(), next.color()));
        }
        updateSidebar();
    }

    public void toggleReady(UUID uuid) {
        if (phase == MatchPhase.LIVE || phase == MatchPhase.ENDED) {
            return;
        }
        if (!ready.remove(uuid)) {
            ready.add(uuid);
        }
    }

    public void assignTeam(UUID uuid) {
        if (isFfa() || teams.containsKey(uuid)) {
            return;
        }
        if (teamCount(TeamColor.RED) <= teamCount(TeamColor.BLUE)) {
            teams.put(uuid, TeamColor.RED);
        } else {
            teams.put(uuid, TeamColor.BLUE);
        }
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
        if (isFfa()) {
            return;
        }
        teams.clear();
        List<PlayerExt> list = players();
        list.sort(Comparator.comparing(PlayerExt::getName));
        java.util.Collections.shuffle(list, random);
        for (int i = 0; i < list.size(); i++) {
            teams.put(list.get(i).getUniqueId(), i % 2 == 0 ? TeamColor.RED : TeamColor.BLUE);
        }
        updateSidebar();
    }

    public void balanceTeams() {
        if (isFfa()) {
            return;
        }
        int red = teamCount(TeamColor.RED);
        int blue = teamCount(TeamColor.BLUE);
        while (red - blue > 1) {
            UUID moved = firstPlayerOf(TeamColor.RED);
            if (moved == null) {
                break;
            }
            teams.put(moved, TeamColor.BLUE);
            red--;
            blue++;
        }
        while (blue - red > 1) {
            UUID moved = firstPlayerOf(TeamColor.BLUE);
            if (moved == null) {
                break;
            }
            teams.put(moved, TeamColor.RED);
            blue--;
            red++;
        }
        updateSidebar();
    }

    private UUID firstPlayerOf(TeamColor team) {
        for (Map.Entry<UUID, TeamColor> entry : teams.entrySet()) {
            if (entry.getValue() == team) {
                return entry.getKey();
            }
        }
        return null;
    }

    public void transferOwner(UUID target) {
        if (target == null || !game.getPlayers().stream().anyMatch(p -> p.getUniqueId().equals(target))) {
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
        for (PlayerExt player : players()) {
            UUID uuid = player.getUniqueId();
            if (!sidebars.containsKey(uuid)) {
                Sidebar created = new Sidebar("mcgo_" + uuid.toString().substring(0, 8),
                        "<gold><b>McGO！！！！！");
                created.attach(player.player());
                sidebars.put(uuid, created);
            }
        }
        if (sidebarTask == null) {
            sidebarTask = Bukkit.getScheduler().runTaskTimer(McGOPlugin.getInstance(), this::updateSidebar, 20L, 20L);
        }
    }

    public void addKill(UUID killer, UUID victim) {
        deaths.merge(victim, 1, Integer::sum);
        McGOPlayerData victimData = dataOf(victim);
        if (victimData != null) {
            victimData.deaths++;
            victimData.touch();
        }
        if (killer != null && !killer.equals(victim)) {
            kills.merge(killer, 1, Integer::sum);
            if (isDefuse()) {
                TeamColor killerTeam = teams.get(killer);
                int reward = killerTeam == null ? 1 : rewardRound(killerTeam);
                addMoney(killer, Math.min(300, 100 + 50 * reward));
            }
            TeamColor team = teams.get(killer);
            if (team != null) {
                teamKills.merge(team, 1, Integer::sum);
            }
            McGOPlayerData killerData = dataOf(killer);
            if (killerData != null) {
                // 每日榜以 04:00 为界：减 4 小时再取日期。
                String today = LocalDateTime.now().minusHours(4).toLocalDate().toString();
                if (!today.equals(killerData.dailyDate)) {
                    killerData.dailyDate = today;
                    killerData.dailyKills = 0;
                }
                killerData.kills++;
                killerData.dailyKills++;
                killerData.touch();
            }
        }
        updateSidebar();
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

    public Location respawnLocation(Player player) {
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.roomBindings() != null) {
            var binding = plugin.roomBindings().get(room.getRoomName());
            if (binding != null) {
                if (isDefuse()) {
                    if (binding.waiting != null) {
                        return binding.waiting;
                    }
                } else if (isFfa()) {
                    Location spawn = plugin.roomBindings().randomSpawn(room.getRoomName(), "ffa", random);
                    if (spawn != null) {
                        return spawn;
                    }
                } else {
                    TeamColor team = teams.get(player.getUniqueId());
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
        if (room.waitLocation != null && room.waitLocation.getWorld() != null) {
            return room.waitLocation;
        }
        return player.getWorld().getSpawnLocation();
    }

    public void prepareRespawn(Player player) {
        player.teleport(respawnLocation(player));
        Sidebar personal = sidebars.get(player.getUniqueId());
        if (personal != null) {
            personal.attach(player);
        }
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(20f);
        int armor = armorLevel(player.getUniqueId());
        double absorption = isDefuse()
                ? (armor == 2 ? 12.0 : armor == 1 ? 8.0 : 0.0)
                : 8.0;
        player.setAbsorptionAmount(absorption);
        McGOPlugin plugin = McGOPlugin.getInstance();
        if (plugin != null && plugin.weaponService() != null && plugin.weapons() != null) {
            plugin.weaponService().removeMcgoItems(player);
            plugin.weaponService().items().giveDefaultLoadout(player, plugin.weapons());
        }
        if (isDefuse() && plugin != null && plugin.armorService() != null) {
            TeamColor team = teams.get(player.getUniqueId());
            if (team != null) {
                plugin.armorService().apply(player, team);
            }
        }
        player.sendActionBar(Component.text("已复活", NamedTextColor.GREEN));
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
        TeamColor team = teams.get(ext.getUniqueId());
        ext.player().playerListName(Component.text(
                ext.getName(), team == null ? NamedTextColor.WHITE : team.color()));
    }

    private void updateSidebar() {
        if (sidebars.isEmpty()) {
            return;
        }
        for (PlayerExt player : players()) {
            Sidebar personal = sidebars.get(player.getUniqueId());
            if (personal == null) {
                continue;
            }
            UUID uuid = player.getUniqueId();
            List<Component> lines = new ArrayList<>();
            lines.add(Component.text(modeName(), NamedTextColor.GOLD, TextDecoration.BOLD));
            lines.add(Sidebar.divider());
            lines.add(Component.text("阶段  " + phaseName(), NamedTextColor.GRAY));
            if (isFfa()) {
                lines.add(Component.text("击杀 " + killsOf(uuid) + " · 第 1", NamedTextColor.WHITE));
                lines.add(Component.text("死亡 " + deathsOf(uuid) + "  ·  在线 " + players().size(),
                        NamedTextColor.GRAY));
            } else {
                lines.add(Component.text("击杀 " + killsOf(uuid) + "   死亡 " + deathsOf(uuid),
                        NamedTextColor.WHITE));
                if (isDefuse()) {
                    TeamColor mine = teams.get(uuid);
                    String role = mine == null ? "未分队"
                            : (mine == attackTeam ? "进攻" : "防守");
                    lines.add(Component.text("你是 " + (mine == null ? "未分队" : mine.displayName())
                            + " · " + role, mine == null ? NamedTextColor.GRAY : mine.color()));
                    lines.add(Component.text("回合 " + roundNumber + " / " + totalRounds(),
                            NamedTextColor.GRAY));
                    lines.add(Component.text("红 " + redWins + " 胜  ·  蓝 " + blueWins + " 胜",
                            NamedTextColor.GRAY));
                    lines.add(Component.text("金币 " + moneyOf(uuid), NamedTextColor.GOLD));
                } else {
                    lines.add(Component.text("红 " + teamKills(TeamColor.RED)
                            + "  ·  蓝 " + teamKills(TeamColor.BLUE), NamedTextColor.GRAY));
                }
            }
            lines.add(Component.text("房主  " + ownerName(), NamedTextColor.DARK_GRAY));
            personal.update(lines);
        }
    }

    private String modeName() {
        return switch (mode().toUpperCase()) {
            case "FFA" -> "个人死斗";
            case "DEFUSE" -> "爆破";
            default -> "团队死斗";
        };
    }

    private String phaseName() {
        return switch (phase) {
            case WAITING -> "等待";
            case COUNTDOWN -> "倒计时 " + Math.max(0, countdownSeconds + 1);
            case PREP -> "准备";
            case LIVE -> "进行中";
            case ROUND_END -> "回合结束";
            case HALF_SWAP -> "交换半场";
            case ENDED -> "结束";
        };
    }
}
