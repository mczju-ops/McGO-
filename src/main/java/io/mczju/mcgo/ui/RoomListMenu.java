package io.mczju.mcgo.ui;

import com.github.mczjuops.mczjugamecore.MCZJUGameCore;
import com.github.mczjuops.mczjugamecore.game.AbstractGame;
import com.github.mczjuops.mczjugamecore.game.room.AbstractGameRoom;
import com.github.mczjuops.mczjugamecore.game.room.GameRoomState;
import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 房间列表：54 格，0/8 列只放返回/离开。 */
public final class RoomListMenu {

    private RoomListMenu() {
    }

    public static void open(Player player) {
        McGoMenuHolder holder = new McGoMenuHolder(McGoMenuHolder.Type.ROOM_LIST, null, null);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("McGO · 房间列表", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.setInventory(inventory);

        for (int slot = 0; slot < 54; slot++) {
            inventory.setItem(slot, GuiItems.filler(Material.GRAY_STAINED_GLASS_PANE));
        }
        // 0/8 列：只放返回/离开
        inventory.setItem(0, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(8, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到 MGC 主菜单"));
        inventory.setItem(45, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到 MGC 主菜单"));
        inventory.setItem(53, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(9, null);
        inventory.setItem(17, null);
        inventory.setItem(18, GuiItems.button(Material.BARRIER, "离开房间", NamedTextColor.RED, "执行 /mgc leave"));
        inventory.setItem(26, GuiItems.button(Material.ARROW, "返回", NamedTextColor.WHITE, "回到 MGC 主菜单"));
        inventory.setItem(27, null);
        inventory.setItem(35, null);
        inventory.setItem(36, null);
        inventory.setItem(44, null);

        List<AbstractGameRoom> rooms = new ArrayList<>(
                MCZJUGameCore.getGameRoomManager().getGameRooms(McGOGame.ID));
        rooms.sort(Comparator.comparing(AbstractGameRoom::getRoomName));

        int[] cardSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43
        };
        for (int i = 0; i < rooms.size() && i < cardSlots.length; i++) {
            AbstractGameRoom room = rooms.get(i);
            int slot = cardSlots[i];
            holder.roomSlots().put(slot, room.getRoomName());
            inventory.setItem(slot, card(room));
        }
        player.openInventory(inventory);
    }

    private static org.bukkit.inventory.ItemStack card(AbstractGameRoom room) {
        String mode = room instanceof McGORoom mcgoRoom ? modeName(mcgoRoom.mode) : "未知";
        String map = room instanceof McGORoom mcgoRoom ? mcgoRoom.mapId : "?";
        AbstractGame game = MCZJUGameCore.getGameManager().getGame(McGOGame.ID, room.getRoomName());
        int online = game == null ? 0 : game.getPlayers().size();
        String owner = "无";
        if (game instanceof McGOGame mcgoGame && mcgoGame.session() != null) {
            owner = mcgoGame.session().ownerName();
        }
        String state = room.getState() == GameRoomState.READY ? "等待中" : "进行中";
        return GuiItems.item(Material.GRASS_BLOCK, room.getRoomName(), NamedTextColor.GOLD,
                "模式  " + mode,
                "地图  " + map,
                "状态  " + state,
                "在线  " + online,
                "房主  " + owner,
                "",
                "点击加入（/mgc joinroom mcgo " + room.getRoomName() + "）");
    }

    private static String modeName(String mode) {
        if (mode == null) {
            return "团队死斗";
        }
        return switch (mode.toUpperCase()) {
            case "FFA" -> "个人死斗";
            case "DEFUSE" -> "爆破";
            default -> "团队死斗";
        };
    }

    public static void handleClick(Player player, McGoMenuHolder holder, int slot) {
        if (slot == 0 || slot == 53) {
            player.closeInventory();
            player.performCommand("mgc leave");
            return;
        }
        if (slot == 8 || slot == 45) {
            player.closeInventory();
            player.performCommand("mgc");
            return;
        }
        String roomName = holder.roomSlots().get(slot);
        if (roomName == null) {
            return;
        }
        player.closeInventory();
        player.performCommand("mgc joinroom mcgo " + roomName);
    }
}
