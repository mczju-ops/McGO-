package io.mczju.mcgo.map;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import io.mczju.mcgo.McGOPlugin;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import io.mczju.mcgo.game.RoomModes;
import io.mczju.mcgo.game.mode.Mode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/** /mcgoop bind 的实现；所有写操作立即落盘到 room-bindings/<room>.yml。 */
public final class BindingCommands {

    private BindingCommands() {
    }

    public static void wand(Player player) {
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        var meta = wand.getItemMeta();
        meta.displayName(Component.text("McGO 场地绑定棒", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("左键方块 = pos1", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("右键方块 = pos2", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("然后 /mcgoop bind site <room> <A|B>", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(key(player), PersistentDataType.BYTE, (byte) 1);
        wand.setItemMeta(meta);
        player.getInventory().addItem(wand);
    }

    public static void pos(Player player, int index) {
        Location location = player.getTargetBlockExact(8) == null
                ? player.getLocation() : player.getTargetBlockExact(8).getLocation();
        if (location == null) {
            player.sendMessage(Component.text("没有目标方块。", NamedTextColor.RED));
            return;
        }
        McGOPlugin.getInstance().roomBindings().setSelection(player, index, location);
        player.sendMessage(Component.text("pos" + (index + 1) + " = "
                + coords(location), NamedTextColor.GREEN));
    }

    public static void setMap(Player player, String roomName, String mapId) {
        McGORoom room = room(player, roomName);
        if (room == null) {
            return;
        }
        room.mapId = mapId;
        room.save();
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().getOrCreate(roomName);
        binding.mapId = mapId;
        McGOPlugin.getInstance().roomBindings().save(roomName);
        player.sendMessage(Component.text("房间 " + roomName + " 绑定地图 " + mapId, NamedTextColor.GREEN));
    }

    /** /mcgoop room alias <room> <显示名|clear>：只改 /mcgo 菜单显示，不改 MGC 房间名。 */
    public static void setAlias(Player player, String roomName, String displayName) {
        if (room(player, roomName) == null) {
            return;
        }
        String alias = displayName == null ? "" : displayName.trim();
        if (alias.length() > 64) {
            player.sendMessage(Component.text("显示名最长 64 个字符。", NamedTextColor.RED));
            return;
        }
        if (alias.equalsIgnoreCase("clear") || alias.isEmpty()) {
            McGOPlugin.getInstance().roomBindings().setDisplayName(roomName, "");
            player.sendMessage(Component.text("已清除 " + roomName + " 的显示名。", NamedTextColor.GREEN));
            return;
        }
        McGOPlugin.getInstance().roomBindings().setDisplayName(roomName, alias);
        player.sendMessage(Component.text("已将 " + roomName + " 的 /mcgo 显示名设为 " + alias,
                NamedTextColor.GREEN));
    }

    /** /mcgoop room hide|show <room>：隐藏后仍可用 /mcgo join 或 /mgc joinroom 加入。 */
    public static void setHidden(Player player, String roomName, boolean hidden) {
        if (room(player, roomName) == null) {
            return;
        }
        McGOPlugin.getInstance().roomBindings().setHidden(roomName, hidden);
        player.sendMessage(Component.text(hidden
                        ? "已隐藏房间 " + roomName + "：/mcgo 列表不可见，仍可用指令加入。"
                        : "已恢复显示房间 " + roomName + "。",
                hidden ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
    }

    public static void setSpawn(Player player, String roomName, String type, int index) {
        McGORoom room = room(player, roomName);
        if (room == null || !validType(type)) {
            player.sendMessage(Component.text(
                    "类型只能是 waiting/spectator/return/red/blue/ffa/bio/supply。", NamedTextColor.RED));
            return;
        }
        Location location = center(player.getLocation());
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().getOrCreate(roomName);
        String key = type.toLowerCase(Locale.ROOT);
        if (key.equals("waiting")) {
            binding.waiting = location;
            room.waitLocation = location;
            room.save();
        } else if (key.equals("spectator")) {
            binding.spectator = location;
        } else if (key.equals("return")) {
            binding.returnPoint = location;
        } else {
            List<Location> list = binding.spawns(key);
            int max = switch (key) {
                case "ffa", "bio", "supply" -> 20;
                default -> 10;
            };
            int actual = index > 0 ? index - 1 : -1;
            if (actual >= 0 && actual < max) {
                while (list.size() <= actual) {
                    list.add(location);
                }
                list.set(actual, location);
            } else {
                if (list.size() >= max) {
                    player.sendMessage(Component.text(key + " 最多 " + max + " 个点。", NamedTextColor.RED));
                    return;
                }
                list.add(location);
            }
        }
        McGOPlugin.getInstance().roomBindings().save(roomName);
        player.sendMessage(Component.text("已记录 " + roomName + " / " + key
                + (index >= 0 ? "[" + index + "]" : "") + " = " + coords(location), NamedTextColor.GREEN));
    }

    /**
     * 移除已绑定的出生点。
     * 列表点（red/blue/ffa/bio/supply）必须带 1 基 index；waiting/spectator/return 用 remove 即可。
     */
    public static void removeSpawn(Player player, String roomName, String type, int index) {
        McGORoom room = room(player, roomName);
        if (room == null || !validType(type)) {
            player.sendMessage(Component.text(
                    "类型只能是 waiting/spectator/return/red/blue/ffa/bio/supply。", NamedTextColor.RED));
            return;
        }
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().getOrCreate(roomName);
        String key = type.toLowerCase(Locale.ROOT);
        if (key.equals("waiting")) {
            binding.waiting = null;
            room.waitLocation = null;
            room.save();
        } else if (key.equals("spectator")) {
            binding.spectator = null;
        } else if (key.equals("return")) {
            binding.returnPoint = null;
        } else {
            List<Location> list = binding.spawns.get(key);
            int actual = index - 1;
            if (list == null || actual < 0 || actual >= list.size()) {
                player.sendMessage(Component.text(
                        "没有 " + key + "[" + Math.max(1, index) + "] 这个点。", NamedTextColor.RED));
                return;
            }
            list.remove(actual);
        }
        McGOPlugin.getInstance().roomBindings().save(roomName);
        player.sendMessage(Component.text("已移除 " + roomName + " / " + key
                + (index > 0 ? "[" + index + "]" : ""), NamedTextColor.GREEN));
    }

    public static void setSite(Player player, String roomName, String siteName) {
        McGORoom room = room(player, roomName);
        if (room == null) {
            return;
        }
        Location[] selection = McGOPlugin.getInstance().roomBindings().selection(player);
        if (selection == null || selection[0] == null || selection[1] == null) {
            player.sendMessage(Component.text("先用绑定棒选 pos1/pos2。", NamedTextColor.RED));
            return;
        }
        Location a = selection[0];
        Location b = selection[1];
        double minX = Math.min(a.getX(), b.getX());
        double minY = Math.min(a.getY(), b.getY());
        double minZ = Math.min(a.getZ(), b.getZ());
        double maxX = Math.max(a.getX(), b.getX()) + 1;
        double maxY = Math.max(a.getY(), b.getY()) + 1;
        double maxZ = Math.max(a.getZ(), b.getZ()) + 1;
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().getOrCreate(roomName);
        binding.sites.put(siteName.toUpperCase(Locale.ROOT),
                new RoomBindingService.Cuboid(minX, minY, minZ, maxX, maxY, maxZ));
        McGOPlugin.getInstance().roomBindings().save(roomName);
        player.sendMessage(Component.text("已记录包点 " + siteName.toUpperCase(Locale.ROOT)
                + "：(" + (int) minX + "," + (int) minY + "," + (int) minZ + ") → ("
                + (int) maxX + "," + (int) maxY + "," + (int) maxZ + ")", NamedTextColor.GREEN));
    }

    public static void list(Player player, String roomName) {
        McGORoom room = room(player, roomName);
        if (room == null) {
            return;
        }
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().get(roomName);
        if (binding == null) {
            player.sendMessage(Component.text("该房间还没有绑定。", NamedTextColor.YELLOW));
            return;
        }
        player.sendMessage(Component.text("房间 " + roomName + " · 地图 " + binding.mapId, NamedTextColor.GOLD));
        player.sendMessage(Component.text("等待 " + point(binding.waiting)
                + " · 观战 " + point(binding.spectator), NamedTextColor.GRAY));
        player.sendMessage(Component.text("红 " + binding.spawns("red").size()
                + " · 蓝 " + binding.spawns("blue").size()
                + " · FFA " + binding.spawns("ffa").size(), NamedTextColor.GRAY));
        player.sendMessage(Component.text("生化 " + binding.spawns("bio").size()
                + " · 补给 " + binding.spawns("supply").size(), NamedTextColor.GRAY));
        player.sendMessage(Component.text("可用模式 " + RoomModes.describe(room), NamedTextColor.GRAY));
        player.sendMessage(Component.text("包点 " + binding.sites.keySet(), NamedTextColor.GRAY));
    }

    public static void check(Player player, String roomName) {
        McGORoom room = room(player, roomName);
        if (room == null) {
            return;
        }
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().get(roomName);
        if (binding == null) {
            player.sendMessage(Component.text("没有绑定文件。", NamedTextColor.RED));
            return;
        }
        int errors = 0;
        if (binding.waiting == null) {
            player.sendMessage(Component.text("缺 waiting-spawn", NamedTextColor.RED));
            errors++;
        }
        if (binding.spawns("red").isEmpty() || binding.spawns("blue").isEmpty()) {
            player.sendMessage(Component.text("红/蓝出生点为空", NamedTextColor.RED));
            errors++;
        }
        Mode mode = Mode.fromRoomValueOrDefault(room.mode, Mode.TDM);
        if (mode == Mode.DEFUSE || mode == Mode.GHOST) {
            if (binding.sites.isEmpty()) {
                player.sendMessage(Component.text(mode.displayName() + "地图没有包点", NamedTextColor.RED));
                errors++;
            }
        }
        if ((mode == Mode.BIOCHEM || mode == Mode.GHOST) && binding.spawns("supply").size() < 5) {
            player.sendMessage(Component.text(mode.displayName() + "需要至少 5 个 supply 点（当前 "
                    + binding.spawns("supply").size() + "）", NamedTextColor.RED));
            errors++;
        }
        if (mode == Mode.BIOCHEM && binding.spawns("bio").isEmpty()) {
            player.sendMessage(Component.text("生化需要 bio 重生点（当前 0）", NamedTextColor.RED));
            errors++;
        }
        if (errors == 0) {
            player.sendMessage(Component.text("校验通过。", NamedTextColor.GREEN));
        }
    }

    public static void clear(Player player, String roomName) {
        if (room(player, roomName) == null) {
            return;
        }
        McGOPlugin.getInstance().roomBindings().clear(roomName);
        player.sendMessage(Component.text("已清除 " + roomName + " 的场地绑定。", NamedTextColor.GREEN));
    }

    public static void teleport(Player player, String roomName, String type) {
        RoomBindingService.Binding binding = McGOPlugin.getInstance().roomBindings().get(roomName);
        Location target = null;
        if (binding != null) {
            target = switch (type.toLowerCase(Locale.ROOT)) {
                case "waiting" -> binding.waiting;
                case "spectator" -> binding.spectator;
                default -> binding.spawns(type.toLowerCase(Locale.ROOT)).stream().findFirst().orElse(null);
            };
        }
        if (target == null) {
            player.sendMessage(Component.text("该点未绑定。", NamedTextColor.RED));
            return;
        }
        player.teleport(target);
        player.sendMessage(Component.text("已传送到 " + roomName + "/" + type, NamedTextColor.GREEN));
    }

    private static McGORoom room(Player player, String roomName) {
        var raw = MCZJUGameCore.getGameRoomManager().getGameRoom(McGOGame.ID, roomName);
        if (!(raw instanceof McGORoom room)) {
            player.sendMessage(Component.text("房间不存在：" + roomName, NamedTextColor.RED));
            return null;
        }
        return room;
    }

    private static boolean validType(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "waiting", "spectator", "return", "red", "blue", "ffa", "bio", "supply" -> true;
            default -> false;
        };
    }

    private static Location center(Location location) {
        return new Location(location.getWorld(), location.getBlockX() + 0.5, location.getY(),
                location.getBlockZ() + 0.5, location.getYaw(), location.getPitch());
    }

    private static String point(Location location) {
        return location == null ? "未绑" : coords(location);
    }

    private static String coords(Location location) {
        return location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }

    private static NamespacedKey key(Player player) {
        return new NamespacedKey(McGOPlugin.getInstance(), "bind_wand");
    }
}
