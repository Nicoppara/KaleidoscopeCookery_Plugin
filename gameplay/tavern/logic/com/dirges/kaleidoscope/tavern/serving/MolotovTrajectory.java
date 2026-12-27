package com.dirges.kaleidoscope.tavern.serving;

import java.util.*;
import java.util.function.DoubleSupplier;

/** The actual source loops stop at +/-3; the comment's extra two blocks do not extend those loops. */
public final class MolotovTrajectory {
    public record Column(int x, int z) { }
    private MolotovTrajectory() { }
    public static boolean canThrow(int ticks) { return ticks >= 10; }
    public static double probability(int x, int z) {
        if (x < -3 || x > 3 || z < -3 || z > 3) return 0;
        int squared = x * x + z * z;
        if (squared <= 9) return 1;
        double overshoot = Math.sqrt(squared) - 3;
        return overshoot > 2 ? 0 : (1f - (float) overshoot / 2f) * .6f;
    }
    private record Cell(Column column, double chance) {}
    private static final Cell[] FOOTPRINT = footprint();

    private static Cell[] footprint() {
        var cells = new Cell[49];
        int index = 0;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                cells[index++] = new Cell(new Column(x, z), probability(x, z));
            }
        }
        return cells;
    }

    public static List<Column> columns(DoubleSupplier random) {
        var selected = new ArrayList<Column>(FOOTPRINT.length);
        for (var cell : FOOTPRINT) {
            if (cell.chance == 1 || random.getAsDouble() < cell.chance) selected.add(cell.column);
        }
        return List.copyOf(selected);
    }
}
