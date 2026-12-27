package com.dirges.kaleidoscope.tavern.vineyard;

import java.util.Locale;

/** Port of upstream ITrellis connection rules; base shapes retain their own axis. */
public enum TrellisType {
    SINGLE(2), NORTH_SOUTH(4), EAST_WEST(1), SIX_DIRECTION(7),
    CROSS_NORTH_SOUTH(6), CROSS_EAST_WEST(3), CROSS_UP_DOWN(5);
    public final int axes;
    private final String id;
    private static final TrellisType[] BY_AXES = new TrellisType[8];
    private static final java.util.Map<String, TrellisType> BY_ID = new java.util.HashMap<>();
    static {
        BY_AXES[0] = SINGLE;
        for (var type : values()) {
            BY_AXES[type.axes] = type;
            BY_ID.put(type.id, type);
        }
    }

    TrellisType(int axes) {
        this.axes = axes;
        this.id = name().toLowerCase(Locale.ROOT);
    }

    public String id() { return id; }
    public static TrellisType parse(String value) {
        var known = BY_ID.get(value);
        return known != null ? known : valueOf(value.toUpperCase(Locale.ROOT));
    }

    private static TrellisType fromAxes(int axes) {
        return axes >= 0 && axes < BY_AXES.length ? BY_AXES[axes] : SINGLE;
    }

    public static TrellisType placement(boolean x, boolean y, boolean z, int clickedAxis) {
        int neighbors = (x ? 1 : 0) | (y ? 2 : 0) | (z ? 4 : 0);
        return fromAxes(Integer.bitCount(neighbors) >= 2 ? neighbors : neighbors | clickedAxis);
    }
    public TrellisType update(boolean x, boolean y, boolean z) {
        return switch (this) {
            case SINGLE -> fromAxes(2 | (x ? 1 : 0) | (z ? 4 : 0));
            case NORTH_SOUTH -> fromAxes(4 | (x ? 1 : 0) | (y ? 2 : 0));
            case EAST_WEST -> fromAxes(1 | (y ? 2 : 0) | (z ? 4 : 0));
            case CROSS_NORTH_SOUTH -> x ? SIX_DIRECTION : z ? (y ? CROSS_NORTH_SOUTH : NORTH_SOUTH) : SINGLE;
            case CROSS_EAST_WEST -> z ? SIX_DIRECTION : x ? (y ? CROSS_EAST_WEST : EAST_WEST) : SINGLE;
            case CROSS_UP_DOWN -> y ? SIX_DIRECTION : x ? (z ? CROSS_UP_DOWN : EAST_WEST) : NORTH_SOUTH;
            case SIX_DIRECTION -> fromAxes((x ? 1 : 0) | (y ? 2 : 0) | (z ? 4 : 0));
        };
    }
    public int nextAge(int age) { return this == SINGLE ? Math.min(3, age + 1) : 3; }
    /** Shared by the client carrier and native collision; adds no custom state properties. */
    public String collisionCarrier(boolean waterlogged) {
        String wet = Boolean.toString(waterlogged);
        return switch (this) {
            case EAST_WEST -> "minecraft:lightning_rod[facing=east,powered=true,waterlogged=" + wet + "]";
            case NORTH_SOUTH -> "minecraft:lightning_rod[facing=north,powered=true,waterlogged=" + wet + "]";
            default -> {
                boolean x = (axes & 1) != 0, z = (axes & 4) != 0;
                yield "minecraft:nether_brick_fence[east=" + x + ",north=" + z + ",south=" + z
                        + ",waterlogged=" + wet + ",west=" + x + "]";
            }
        };
    }
    public java.util.List<double[]> boxes(boolean outline) {
        double low = outline ? 4 : 6, high = outline ? 12 : 10;
        var boxes = new java.util.ArrayList<double[]>();
        if ((axes & 1) != 0) boxes.add(new double[]{0,low,low,16,high,high});
        if ((axes & 2) != 0) boxes.add(new double[]{low,0,low,high,16,high});
        if ((axes & 4) != 0) boxes.add(new double[]{low,low,0,high,high,16});
        return java.util.List.copyOf(boxes);
    }
}
