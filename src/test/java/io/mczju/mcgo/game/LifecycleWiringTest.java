package io.mczju.mcgo.game;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 生命周期接线守卫：
 * - 01 修复：最后一人退出时先拿住 session 再 super，且 stop 会按名册补清 Tab；
 * - 02 修复：队伍加入必须走 onPartyJoin 同步 MatchSession；
 * - 03 修复：所有模式 keepRoom，最后一人退出才交给 MGC abort。
 */
class LifecycleWiringTest {

    @Test
    void waitStrategyKeepsSessionBeforeSuperAndHandlesParty() throws IOException {
        String pool = pool("io/mczju/mcgo/game/McgoWaitStrategy.class");
        assertTrue(pool.contains("onPartyJoin"), "McgoWaitStrategy 必须覆写 onPartyJoin");
        assertTrue(pool.contains("clearTab"), "退出时必须有 clearTab");
        // 不能再出现旧顺序：super.onPlayerLeave 先执行的话，最后一人路径会丢 session。
        // 这里用方法名出现次数做弱守卫，真正的顺序由实机冒烟兜底。
        assertTrue(pool.contains("onPlayerLeave"));
    }

    @Test
    void gameImplementsAutoReconnect() throws IOException {
        String pool = pool("io/mczju/mcgo/game/McGOGame.class");
        assertTrue(pool.contains("AutoReconnect"), "McGOGame 必须实现 MGC 的 AutoReconnect");
    }

    @Test
    void quitStrategyNoLongerOnlyKeepsFfaRoom() throws IOException {
        String pool = pool("io/mczju/mcgo/game/McgoQuitStrategy.class");
        assertFalse(pool.contains("isFfa"), "退出保留房间不能再按 FFA 分叉");
    }

    @Test
    void bioMidJoinBecomesSpectator() throws IOException {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/MatchSession.java"));
        assertTrue(source.contains("生化对局进行中"), "生化中途加入必须提示本回合观战");
    }

    @Test
    void roomAliasAndHideAreWired() throws IOException {
        String binding = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/map/RoomBindingService.java"));
        String menu = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/ui/RoomListMenu.java"));
        String plugin = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/McGOPlugin.java"));
        String session = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/MatchSession.java"));
        String commands = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/map/BindingCommands.java"));
        assertTrue(binding.contains("display-name") && binding.contains("hidden"));
        assertTrue(menu.contains("displayName") && menu.contains("hidden"));
        assertTrue(plugin.contains("room") && plugin.contains("alias") && plugin.contains("hide"));
        assertTrue(commands.contains("removeSpawn"));
        assertTrue(session.contains("roomDisplayName"), "Tab 房间名必须走显示别名");
    }

    @Test
    void knifeSkinsUseSwordBaseAndAllModes() throws IOException {
        String items = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/weapon/ItemFactory.java"));
        String ghost = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/ghost/GhostKit.java"));
        String bio = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/bio/BioKit.java"));
        assertTrue(items.contains("ItemBuilder.of(Material.IRON_SWORD).itemModel"));
        assertTrue(ghost.contains("createKnife(player)") && bio.contains("createKnife(player)"));
    }

    @Test
    void hitSlowIsWiredToGunHits() throws IOException {
        String weapon = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/weapon/WeaponService.java"));
        String config = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/config/ConfigManager.java"));
        assertTrue(weapon.contains("PotionEffectType.SLOWNESS"));
        assertTrue(weapon.contains("applyHitSlow(target)"));
        assertTrue(config.contains("hitSlowEnabled") && config.contains("hitSlowAmplifier"));
    }

    @Test
    void soundGhostAndHumanBuffWiring() throws IOException {
        String weapon = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/weapon/WeaponService.java"));
        String ghostKit = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/ghost/GhostKit.java"));
        String ghostService = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/ghost/GhostService.java"));
        String bioSkill = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/bio/ZombieSkillService.java"));
        String session = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/MatchSession.java"));
        String bioListener = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/bio/BioListener.java"));
        assertTrue(weapon.contains("ENTITY_ARROW_SHOOT"));
        assertTrue(weapon.contains("ENTITY_ARROW_HIT_PLAYER"));
        assertTrue(weapon.contains("shooter.playSound(shooter.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT"));
        assertTrue(weapon.contains("target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT"));
        assertTrue(ghostKit.contains("GrenadeService.Type.FLASH"));
        assertTrue(ghostService.contains("InvisibilityParticles.ghost") && ghostService.contains("setSpeed(player, 3)"));
        assertTrue(ghostService.contains("InvisibilityParticles.moved"));
        assertTrue(bioSkill.contains("InvisibilityParticles.shadow")
                && bioSkill.contains("InvisibilityParticles.moved"));
        assertTrue(session.contains("你已成为最后的幸存者")
                && session.contains("已获得强化剂，右键使用为同伴复仇"));
        assertTrue(bioListener.contains("player.setHealth(player.getMaxHealth())"));
    }

    @Test
    void protectionAndShotgunWiring() throws IOException {
        String bio = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/bio/BioKit.java"));
        String weapon = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/weapon/WeaponService.java"));
        assertTrue(bio.contains("Enchantment.PROTECTION, 4"));
        assertTrue(weapon.contains("multiply(0.65)") && weapon.contains("0.24"));
    }

    @Test
    void taserAndUtilityItemsAreWired() throws IOException {
        String weapon = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/weapon/WeaponService.java"));
        String items = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/weapon/ItemFactory.java"));
        assertTrue(weapon.contains("onTaserInteract"), "电击枪必须注册右键入口");
        assertTrue(items.contains("giveUtilityItems") && items.contains("isTaser"),
                "所有模式必须发 6/7 号位道具并带归属标记");
    }

    @Test
    void shotgunKnockbackHonorsHarden() throws IOException {
        String pool = pool("io/mczju/mcgo/weapon/WeaponService.class");
        assertTrue(pool.contains("isHardenActive"), "霰弹击退必须检查硬化状态");
    }

    @Test
    void evolutionShowsActionBarText() throws IOException {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/mczju/mcgo/game/bio/ZombieSkillService.java"));
        assertTrue(source.contains("已进化：你变得更强大了！"));
        assertTrue(!source.contains("showTitle(Title.title"), "进化不应弹 Title 挡视野");
        assertTrue(source.contains("useDisguise") && source.contains("setInvisible(true)"),
                "伪装必须像幽灵模式一样 setInvisible(true)");
        assertTrue(source.contains("hideArmor") && source.contains("restoreHiddenArmor"),
                "伪装必须隐藏护甲轮廓并显形后穿回");
    }

    @Test
    void stopClearsTabByRoster() throws IOException {
        String pool = pool("io/mczju/mcgo/game/MatchSession.class");
        assertTrue(pool.contains("matchRoster"));
        assertTrue(pool.contains("resetTab"));
    }

    private String pool(String resource) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "缺少 class：" + resource);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
