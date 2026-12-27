package com.dirges.kaleidoscope.tavern.cellar;

/** Encodes only reachable barrel cells instead of multiplying independent flags and coordinates. */
public final class BarrelStateLayout {
    private BarrelStateLayout() { }
    public static String part(int layer, int index) {
        if (layer < 0 || layer > 2 || index < 0 || index > 8) throw new IllegalArgumentException("Invalid barrel cell");
        return layer == 0 && index == 4 ? "root_open" : "part_" + layer + "_" + index;
    }
    public static int layer(String part) { return part.startsWith("part_") ? Integer.parseInt(part.substring(5, 6)) : 0; }
    public static int index(String part) { return part.startsWith("part_") ? Integer.parseInt(part.substring(7)) : 4; }
    public static boolean formed(String part) { return root(part) || part.startsWith("part_"); }
    public static boolean root(String part) { return part.equals("root_open") || part.equals("root_closed"); }
}
