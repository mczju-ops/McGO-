package io.mczju.mcgo.game;

import com.github.mczjuops.mczjugamecore.game.room.JsonGameRoom;
import com.github.mczjuops.mczjugamecore.game.room.PlayerSelectable;
import org.bukkit.Location;

/**
 * McGO 房间参数。
 *
 * <p>字段必须是 {@code public} 且非 {@code final/static/transient}（MGC 用 Gson + 反射读写）；
 * 类型只支持 Boolean/String/Location/Integer/Long/Float/Double。
 * 地图与房间一一绑定，玩家侧设置界面不可选图。
 */
@PlayerSelectable
public final class McGORoom extends JsonGameRoom {

    /** 模式：FFA / TDM / DEFUSE / BIOCHEM / GHOST（入局时由 MatchSession 严格解析）。 */
    public String mode = "TDM";

    /**
     * 模式白名单（逗号分隔，如 {@code "FFA,TDM"}）。
     * 空 = 按已绑定点位自动推导，见 {@link RoomModes}。
     */
    public String modeWhitelist = "";

    /** 绑定地图 id（对应 maps/&lt;id&gt;.yml）。 */
    public String mapId = "dust";

    /** 爆破获胜局数：5~9，可为偶数。 */
    public Long winRounds = 7L;

    /** 每回合秒数。 */
    public Long roundSeconds = 115L;

    /** 每队人数上限（1~10）。 */
    public Long teamCap = 5L;

    /** 新玩家是否自动补人少队（不要求平衡才能开始）。 */
    public Boolean autoBalance = true;

    /** 友伤开关：仅爆破/幽灵生效；false = 同队互不造成伤害（默认开）。 */
    public Boolean friendlyFire = true;

    /** 等待区出生点。 */
    public Location waitLocation;

    /** 对局结束/中止的回程点。 */
    public Location returnLocation;
}
