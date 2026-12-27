package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.util.Direction;

/** Original PaintingBlock coordinates, in sixteenths of the occupied block. */
final class PaintingBounds {
    private PaintingBounds() {}

    record Placement(String face, Direction facing) {}

    static Placement placement(Direction clicked, Direction horizontal) {
        return switch (clicked) {
            case UP -> new Placement("floor", horizontal.opposite());
            case DOWN -> new Placement("ceiling", horizontal);
            default -> new Placement("wall", clicked);
        };
    }

    static double[] box(String face, Direction facing) {
        return switch (face) {
            case "floor" -> new double[]{1, 0, 1, 15, 1, 15};
            case "ceiling" -> new double[]{1, 15, 1, 15, 16, 15};
            case "wall" -> switch (facing) {
                case NORTH -> new double[]{1, 1, 15, 15, 15, 16};
                case SOUTH -> new double[]{1, 1, 0, 15, 15, 1};
                case WEST -> new double[]{15, 1, 1, 16, 15, 15};
                case EAST -> new double[]{0, 1, 1, 1, 15, 15};
                default -> throw new IllegalArgumentException("Painting facing must be horizontal");
            };
            default -> throw new IllegalArgumentException("Unknown painting face: " + face);
        };
    }
}
