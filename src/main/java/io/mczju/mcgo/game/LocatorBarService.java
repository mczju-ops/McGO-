package io.mczju.mcgo.game;

import io.mczju.mcgo.McGOPlugin;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原版定位栏（Locator Bar）的开关（08 §4.3、10 §10.4）。
 *
 * <p>为什么用 transient 修饰符而不是 setBaseValue / permanent modifier：
 * 玩家的属性 base 与 permanent modifier 会写进 playerdata，漏还原会让玩家永久没有定位栏；
 * transient 修饰符不落盘，登出/崩溃/重启后自动消失。
 *
 * <p>为什么同时改 receive 与 transmit：用户 2026-12-15 裁定「游玩本游戏的玩家」统一关闭，
 * 只改 receive 只能让玩家看不到别人，大厅/其他房间仍可能在定位栏看到本房玩家。
 */
public final class LocatorBarService {

    /** MULTIPLY_SCALAR_1 的 -1：最终值乘以 (1 - 1) = 0。 */
    private static final double HIDE_FACTOR = -1.0;

    private final McGOPlugin plugin;
    private final NamespacedKey receiveKey;
    private final NamespacedKey transmitKey;
    /** 只用于关服兜底与日志；真正的状态在玩家属性上。 */
    private final Set<UUID> hidden = ConcurrentHashMap.newKeySet();

    public LocatorBarService(McGOPlugin plugin) {
        this.plugin = plugin;
        this.receiveKey = new NamespacedKey(plugin, "locator_hide_view");
        this.transmitKey = new NamespacedKey(plugin, "locator_hide_send");
    }

    /** 幂等：进房、重连、重复调用都不会叠加修饰符。 */
    public void hide(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean receive = apply(player, Attribute.WAYPOINT_RECEIVE_RANGE, receiveKey);
        boolean transmit = apply(player, Attribute.WAYPOINT_TRANSMIT_RANGE, transmitKey);
        if (receive || transmit) {
            hidden.add(player.getUniqueId());
        }
    }

    /** 幂等移除本插件自己的修饰符，不碰 base value 与其他插件的修饰符。 */
    public void restore(Player player) {
        if (player == null) {
            return;
        }
        hidden.remove(player.getUniqueId());
        if (!player.isOnline()) {
            return;
        }
        remove(player, Attribute.WAYPOINT_RECEIVE_RANGE, receiveKey);
        remove(player, Attribute.WAYPOINT_TRANSMIT_RANGE, transmitKey);
    }

    /** 关服/停用兜底：只清本服务摸过的玩家。 */
    public void shutdown() {
        int restored = 0;
        for (UUID uuid : Set.copyOf(hidden)) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                remove(player, Attribute.WAYPOINT_RECEIVE_RANGE, receiveKey);
                remove(player, Attribute.WAYPOINT_TRANSMIT_RANGE, transmitKey);
                restored++;
            }
            hidden.remove(uuid);
        }
        if (restored > 0) {
            plugin.getLogger().info("定位栏还原：" + restored + " 名玩家");
        }
    }

    private boolean apply(Player player, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            plugin.getLogger().warning("关闭定位栏失败：玩家 " + player.getName()
                    + " 缺少属性 " + attribute.getKey());
            return false;
        }
        removeModifiers(instance, key);
        instance.addTransientModifier(new AttributeModifier(key, HIDE_FACTOR,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        return true;
    }

    private void remove(Player player, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            removeModifiers(instance, key);
        }
    }

    private void removeModifiers(AttributeInstance instance, NamespacedKey key) {
        instance.getModifiers().stream()
                .filter(modifier -> modifier.getKey().equals(key))
                .toList()
                .forEach(instance::removeModifier);
    }
}
