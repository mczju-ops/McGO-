package io.mczju.mcgo.game.supply;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 补给箱展示实体的归属账本：UUID → 「房间|批次」。
 *
 * <p>只做记账与对账，**不做删除**：删除必须按 UUID 逐个来（见 {@link SupplyService}），
 * 禁止「按世界/类型批量清」。
 */
public final class SupplyLedger {

    private final Map<UUID, String> owned = new ConcurrentHashMap<>();

    public void register(UUID entityId, String tag) {
        if (entityId != null && tag != null) {
            owned.put(entityId, tag);
        }
    }

    public void unregister(UUID entityId) {
        if (entityId != null) {
            owned.remove(entityId);
        }
    }

    public boolean owns(UUID entityId) {
        return entityId != null && owned.containsKey(entityId);
    }

    public String tagOf(UUID entityId) {
        return entityId == null ? null : owned.get(entityId);
    }

    public int size() {
        return owned.size();
    }

    public Set<UUID> ids() {
        return Set.copyOf(owned.keySet());
    }

    public void clear() {
        owned.clear();
    }
}
