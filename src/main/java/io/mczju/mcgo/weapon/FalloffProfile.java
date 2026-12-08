package io.mczju.mcgo.weapon;

import java.util.ArrayList;
import java.util.List;

/** 射程衰减：阶梯制，不做线性插值；数值来自 {@code data/falloff.yml}。 */
public final class FalloffProfile {

    public record Step(double upTo, double multiplier) {
    }

    private final List<Step> steps;

    public FalloffProfile(List<Step> steps) {
        this.steps = List.copyOf(steps);
    }

    public List<Step> steps() {
        return steps;
    }

    /** 距离 <= upTo 的第一段生效；超出所有段返回 0。 */
    public double multiplier(double distance) {
        for (Step step : steps) {
            if (distance <= step.upTo()) {
                return step.multiplier();
            }
        }
        return 0.0;
    }

    public static FalloffProfile of(List<?> raw) {
        List<Step> steps = new ArrayList<>();
        for (Object item : raw) {
            if (item instanceof java.util.Map<?, ?> map) {
                double upTo = ((Number) map.get("up-to")).doubleValue();
                double multiplier = ((Number) map.get("multiplier")).doubleValue();
                steps.add(new Step(upTo, multiplier));
            }
        }
        return new FalloffProfile(steps);
    }
}
