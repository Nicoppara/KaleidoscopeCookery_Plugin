package com.dirges.kaleidoscope.tavern.cellar;

import net.momirealms.craftengine.core.util.Direction;

final class TiltedLayout {
    static final int SLOTS = 3;

    private TiltedLayout() {}

    static int slot(Direction facing, double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > .5 || Math.abs(z) > .5) return -1;
        double across = switch (facing) {
            case NORTH -> -x;
            case SOUTH -> x;
            case EAST -> -z;
            case WEST -> z;
            default -> Double.NaN;
        };
        if (!Double.isFinite(across)) return -1;
        return across < -1d/6 ? 0 : across < 1d/6 ? 1 : 2;
    }

    static BottleStorageLayout.Layout bottle(Direction facing, int slot) {
        if (slot < 0 || slot >= SLOTS) throw new IllegalArgumentException("Invalid rack slot");
        double scale = .9, pitch = Math.PI / 8;
        double x = scale * (.925 - .375 * slot) - .5;
        double y = scale * (.3125 + .5 * (Math.cos(pitch) - Math.sin(pitch))) - .5;
        double z = scale * (.02 + (slot - 1) * .005 + .5 * (Math.sin(pitch) + Math.cos(pitch))) - .5;
        return BottleStorageLayout.rotate(facing, x, y, z, scale, 0, pitch);
    }
}
