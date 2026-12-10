package io.mczju.mcgo.game.supply;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 从 N 个补给点里挑 K 个（不重复）——纯函数，方便单测。
 *
 * <p>为什么单独抽出来：测试时不能让 World/Location 参与，否则只能靠实机碰运气。
 */
public final class SupplyPicker {

    private SupplyPicker() {
    }

    public static List<Integer> pickIndices(int available, int requested) {
        return pickIndices(available, requested, ThreadLocalRandom.current());
    }

    /**
     * @param available 可选点位数量
     * @param requested 想要几个
     * @return 升序的、不重复的下标；数量 = min(available, requested)
     */
    public static List<Integer> pickIndices(int available, int requested, Random random) {
        List<Integer> result = new ArrayList<>();
        if (available <= 0 || requested <= 0) {
            return result;
        }
        List<Integer> all = new ArrayList<>(available);
        for (int i = 0; i < available; i++) {
            all.add(i);
        }
        int amount = Math.min(available, requested);
        for (int i = 0; i < amount; i++) {
            int picked = random.nextInt(all.size());
            result.add(all.remove(picked));
        }
        result.sort(Integer::compareTo);
        return result;
    }
}
