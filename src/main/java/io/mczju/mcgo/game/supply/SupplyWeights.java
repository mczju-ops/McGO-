package io.mczju.mcgo.game.supply;

/** 补给权重抽样（纯函数，方便单测）。 */
public final class SupplyWeights {

    private SupplyWeights() {
    }

    /** 权重总和。 */
    public static int total(int[] weights) {
        int sum = 0;
        for (int weight : weights) {
            sum += Math.max(0, weight);
        }
        return sum;
    }

    /**
     * 按权重落点取下标。
     *
     * @param roll 已在 [0, total) 内的随机数
     */
    public static int pick(int[] weights, int roll) {
        int total = total(weights);
        if (total <= 0) {
            return 0;
        }
        int value = Math.floorMod(roll, total);
        int acc = 0;
        for (int i = 0; i < weights.length; i++) {
            int weight = Math.max(0, weights[i]);
            if (value < acc + weight) {
                return i;
            }
            acc += weight;
        }
        return weights.length - 1;
    }
}
