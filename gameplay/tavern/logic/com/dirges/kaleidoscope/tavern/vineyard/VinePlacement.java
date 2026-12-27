package com.dirges.kaleidoscope.tavern.vineyard;

public record VinePlacement(float probability, int maxVines, int maxLength) {
    public VinePlacement {
        if (!Float.isFinite(probability) || probability < 0 || probability > 1 || maxVines < 1 || maxVines > 16 || maxLength < 1 || maxLength > 16)
            throw new IllegalArgumentException("Invalid wild grape tree decoration profile");
    }
    public interface Space<P> {
        Iterable<P> leaves();
        P below(P pos, int count);
        boolean air(P pos);
        void set(P pos, boolean head);
        int nextInt(int bound);
        float nextFloat();
    }
    public <P> void place(Space<P> space) {
        int limit = space.nextInt(maxVines) + 1, placed = 0;
        for (P leaf : space.leaves()) {
            if (placed >= limit) break;
            if (space.nextFloat() >= probability) continue;
            P start = space.below(leaf, 1);
            if (!space.air(start)) continue;
            P next = space.below(leaf, 2);
            if (!space.air(next)) continue;
            int length = space.nextInt(maxLength) + 1;
            P pos = start;
            for (int remaining = length; remaining > 0; remaining--) {
                boolean head = remaining == 1;
                if (!head && remaining != length) {
                    next = space.below(pos, 1);
                    head = !space.air(next);
                }
                space.set(pos, head);
                if (head) break;
                pos = next;
            }
            placed++;
        }
    }
}
