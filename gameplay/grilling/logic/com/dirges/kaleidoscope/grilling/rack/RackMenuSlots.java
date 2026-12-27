package com.dirges.kaleidoscope.grilling.rack;

import java.util.List;

/** Vanilla chest slots have fixed client coordinates; storage remains nine physical compartments. */
public final class RackMenuSlots {
    public static final int SIZE=54,DEPOSIT=22;
    public static final List<Integer> STORAGE=List.of(0,2,4,6,8,36,38,41,43);
    public static final List<Integer> FILTERS=List.of(9,11,13,15,17,45,47,50,52);
    private static final byte[] CELLS = index(STORAGE);
    private static final byte[] PREVIEWS = index(FILTERS);

    private RackMenuSlots() {}

    private static byte[] index(List<Integer> slots) {
        byte[] result = new byte[SIZE];
        java.util.Arrays.fill(result, (byte) -1);
        for (int i = 0; i < slots.size(); i++) result[slots.get(i)] = (byte) i;
        return result;
    }

    public static int storage(int raw) { return raw >= 0 && raw < SIZE ? CELLS[raw] : -1; }
    public static int filter(int raw) { return raw >= 0 && raw < SIZE ? PREVIEWS[raw] : -1; }
    public static boolean readonly(int raw) { return raw >= 0 && raw < SIZE && CELLS[raw] < 0; }
}
