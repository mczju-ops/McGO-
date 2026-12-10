package io.mczju.mcgo.ui;

import io.mczju.mcgo.game.McGOGame;
import io.mczju.mcgo.game.McGORoom;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 所有 McGO 容器 GUI 共用的 holder；监听器只认它，避免误伤别的插件菜单。 */
public final class McGoMenuHolder implements InventoryHolder {

    public enum Type {
        ROOM_LIST,
        TEAM,
        SETTINGS,
        BUY,
        SHOP,
        SHOP_CONFIRM,
        PLAYER_SETTINGS,
        LOADOUT,
        CODEX,
        GAME_MENU,
        BIO_RESULT,
        GHOST_RESULT
    }

    private final Type type;
    private final McGOGame game;
    private final McGORoom room;
    private final Map<Integer, String> roomSlots = new HashMap<>();
    private final Map<Integer, String> offers = new HashMap<>();

    private Inventory inventory;
    private UUID selectedPlayer;
    private String category;
    private String offerId;

    public McGoMenuHolder(Type type, McGOGame game, McGORoom room) {
        this.type = type;
        this.game = game;
        this.room = room;
    }

    public Type type() {
        return type;
    }

    public McGOGame game() {
        return game;
    }

    public McGORoom room() {
        return room;
    }

    public Map<Integer, String> roomSlots() {
        return roomSlots;
    }

    public Map<Integer, String> offers() {
        return offers;
    }

    public String category() {
        return category;
    }

    public void category(String category) {
        this.category = category;
    }

    public String offerId() {
        return offerId;
    }

    public void offerId(String offerId) {
        this.offerId = offerId;
    }

    public UUID selectedPlayer() {
        return selectedPlayer;
    }

    public void selectedPlayer(UUID selectedPlayer) {
        this.selectedPlayer = selectedPlayer;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
