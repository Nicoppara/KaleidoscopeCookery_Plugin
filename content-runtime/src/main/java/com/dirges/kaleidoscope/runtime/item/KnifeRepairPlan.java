package com.dirges.kaleidoscope.runtime.item;

/**
 * Vanilla anvil material repair math using floor(maxDamage/4).
 */
public final class KnifeRepairPlan {
    public record Repair(int damage, int materials, int levels, int priorWork) { }

    private static int saturatedCost(long amount) {
        return (int) Math.min(Integer.MAX_VALUE, amount);
    }

    private KnifeRepairPlan() { }

    public static Repair repair(int maximum, int damage, int materials, int leftPrior, int rightPrior, boolean rename) {
        if (maximum < 1 || damage < 0 || damage >= maximum || materials < 0 || leftPrior < 0 || rightPrior < 0) {
            throw new IllegalArgumentException("Invalid anvil inputs");
        }
        int unit = maximum / 4;
        if (unit == 0 || damage == 0 || materials == 0) {
            return null;
        }
        int used = Math.min(materials, Math.ceilDiv(damage, unit));
        int remaining = (int) Math.max(0L, (long) damage - (long) unit * used);
        int levels = saturatedCost((long) leftPrior + rightPrior + used + (rename ? 1 : 0));
        int priorWork = saturatedCost(2L * Math.max(leftPrior, rightPrior) + 1);
        return new Repair(remaining, used, levels, priorWork);
    }
}
