package io.mczju.mcgo.player;

import com.github.mczjuops.mczjugamecore.player.data.JsonPlayerData;

import java.util.ArrayList;
import java.util.List;

/**
 * McGO 玩家持久数据。
 *
 * <p>字段必须 public、非 final/static/transient（MGC 用 Gson 反射读写）；
 * 写操作后调用 {@link #setModified(boolean)}，否则不会落盘。
 * 集合字段必须初始化为空集合，避免反序列化后为 null。
 */
public final class McGOPlayerData extends JsonPlayerData {

    public long goCoins;

    public int matches;
    public int wins;
    public int kills;
    public int deaths;
    public int headshots;
    public int plants;
    public int defuses;

    /** FFA 每日击杀榜用；dailyDate 形如 2026-12-08。 */
    public int dailyKills;
    public String dailyDate = "";

    public List<String> ownedTrails = new ArrayList<>();
    public List<String> ownedHitEffects = new ArrayList<>();
    public List<String> ownedKnives = new ArrayList<>();

    public String equippedTrail = "default";
    public String equippedHitEffect = "default";
    public String equippedKnife = "default";

    public boolean shakeEnabled = true;
    public boolean hitParticlesEnabled = true;
    public boolean trailParticlesEnabled = true;

    /** 所有写操作的统一入口：确保落盘。 */
    public void touch() {
        setModified(true);
    }
}
