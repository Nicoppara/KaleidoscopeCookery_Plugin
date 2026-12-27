package com.dirges.kaleidoscope.tavern.mixology;

public final class TapActivation {
    public enum Kind { WATER, LAVA, HONEY, DRAGON_BREATH, WATERMELON }
    public enum Target { EMPTY_BOTTLE, EMPTY_CAULDRON, WATER_CAULDRON, OTHER }
    private TapActivation() { }
    public static boolean matches(Kind kind, int honey, Target target, int waterLevel, boolean infiniteLava) {
        if (kind == Kind.HONEY && honey <= 0) return false;
        if (target == Target.EMPTY_BOTTLE) return true;
        if (kind == Kind.WATER) return target == Target.EMPTY_CAULDRON || target == Target.WATER_CAULDRON && waterLevel < 3;
        return kind == Kind.LAVA && infiniteLava && target == Target.EMPTY_CAULDRON;
    }
    public static boolean risingEdge(boolean powered, boolean triggered) { return powered && !triggered; }
}
