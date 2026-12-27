package com.dirges.kaleidoscope.cookery.stations;

import org.bukkit.block.BlockFace;

enum ShelfPart {
    SINGLE("show:kitchen_shelf"), LEFT("show:kitchen_shelf_left"),
    MIDDLE("show:kitchen_shelf_middle"), RIGHT("show:kitchen_shelf_right");

    final String model;
    ShelfPart(String model) { this.model = model; }

    static BlockFace right(BlockFace facing) {
        return switch (facing) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            case WEST -> BlockFace.NORTH;
            default -> throw new IllegalArgumentException("Expected horizontal shelf facing");
        };
    }

    static ShelfPart select(boolean left, boolean right) {
        if (left) return right ? MIDDLE : RIGHT;
        return right ? LEFT : SINGLE;
    }
}
