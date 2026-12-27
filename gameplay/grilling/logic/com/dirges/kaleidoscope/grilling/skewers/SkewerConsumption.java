package com.dirges.kaleidoscope.grilling.skewers;

public enum SkewerConsumption {
    ONE(90),TWO(90),THREE(100),THREE_ALT(90),THREE_RANDOM(100),FOUR(90);
    public final int ticks;
    SkewerConsumption(int ticks){this.ticks=ticks;}
    public SkewerConsumption choose(boolean first){return this==THREE_RANDOM?(first?THREE:THREE_ALT):this;}
    public String sound(){return switch(this){case ONE->"one_skewer_eat";case TWO->"two_skewer_eat";case FOUR->"four_skewer_eat";default->"three_skewer_eat";};}
    public long soundNanos(){return switch(this){case ONE->4_560_000_000L;case TWO->4_536_000_000L;default->6_048_000_000L;};}
    public static java.util.List<Boolean> restoreFlags(java.util.List<Boolean> current, int before, boolean expected) {
        if (before != 0 && (before < 4 || before > 6)) return null;
        if (current.isEmpty() || current.getFirst() != expected) return null;
        if (current.size() == 1 && (before == 0 || before == 4)) return new java.util.ArrayList<>();
        var restored = new java.util.ArrayList<>(current);
        restored.set(0, before == 6);
        return restored;
    }
}
