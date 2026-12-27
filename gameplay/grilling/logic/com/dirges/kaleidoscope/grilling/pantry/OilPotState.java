package com.dirges.kaleidoscope.grilling.pantry;

/** Source fat/liquid capacities and all-or-nothing bucket filling and brushing. */
public final class OilPotState {
    public enum Type {
        FAT(""), CANOLA("canola"), SECRET_CHILI("secret_chili"), PREMIUM_CHILI("premium_chili");
        public final String id;
        Type(String id) { this.id = id; }
        public int capacity() { return this == FAT ? 256 : 64; }
        private static final Type[] TYPES = values();
        public static Type of(String id) { for (Type type : TYPES) if (type.id.equals(id)) return type; throw new IllegalArgumentException("Unknown oil type: " + id); }
    }
    private Type type;
    private int points;
    public OilPotState(Type type, int points) {
        if (points < 0 || points > type.capacity()) throw new IllegalArgumentException("Invalid oil pot contents");
        this.type = points == 0 ? Type.FAT : type; this.points = points;
    }
    public Type type() { return type; }
    public int points() { return points; }
    public boolean fill(Type type, int amount) {
        if (type == Type.FAT || amount < 1 || amount > type.capacity()) throw new IllegalArgumentException("Invalid liquid oil portion");
        if (points > 0 && this.type != type || amount > type.capacity() - points) return false;
        this.type = type; points += amount; return true;
    }
    public int addFat(int amount) {
        if (amount <= 0 || type != Type.FAT) return 0;
        int accepted = Math.min(amount, 256 - points); points += accepted; return accepted;
    }
    public int takeFat(int amount) { if (type != Type.FAT || amount <= 0) return 0; int taken = Math.min(points, amount); points -= taken; return taken; }
    public boolean consume(int amount) {
        if (amount <= 0 || amount > points) return false;
        points -= amount; if (points == 0) type = Type.FAT; return true;
    }
    public int visual() { return points == 0 ? 0 : type.ordinal() + 1; }
}
