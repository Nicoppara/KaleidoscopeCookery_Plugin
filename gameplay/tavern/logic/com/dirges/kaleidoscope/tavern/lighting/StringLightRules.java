package com.dirges.kaleidoscope.tavern.lighting;

import net.momirealms.craftengine.core.util.Direction;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class StringLightRules {
    public static final String PREFIX = "kaleidoscope_tavern:string_lights_";
    public static final Set<String> COLORS = Set.of("white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink");
    private static final Map<String, String> BY_DYE;
    private static final Set<String> LIGHTS;
    static {
        var targets = new HashMap<String, String>();
        for (String color : COLORS) targets.put("minecraft:" + color + "_dye", PREFIX + color);
        BY_DYE = Map.copyOf(targets);
        LIGHTS = Set.copyOf(targets.values());
    }

    private StringLightRules() {}

    public static String target(String dye) {
        return BY_DYE.get(dye);
    }

    public static boolean light(String id) {
        return (PREFIX + "colorless").equals(id) || LIGHTS.contains(id);
    }

    public static String facing(float yaw) { return switch (Math.floorMod(Math.round(yaw / 90), 4)) { case 0 -> "south"; case 1 -> "west"; case 2 -> "north"; default -> "east"; }; }
    public static double[] outline(Direction facing){return switch(facing){
        case NORTH->new double[]{0,4,10,16,16,16};case SOUTH->new double[]{0,4,0,16,16,6};
        case EAST->new double[]{0,4,0,6,16,16};case WEST->new double[]{10,4,0,16,16,16};
        default->throw new IllegalArgumentException("String lights require horizontal facing");
    };}
}
