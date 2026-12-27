package com.dirges.kaleidoscope.tavern.cellar;

/** Authored offsets from BarrelBlockEntityRender/RenderUtils, in blocks and radians. */
public final class BarrelContentsLayout {
    private BarrelContentsLayout() { }
    public record Pose(float x, float y, float z, float yRotation, float zRotation) { }
    public static int copies(int amount) { return amount <= 0 ? 0 : amount / 2 + 1; }
    public static float random(long posSeed, int index, int channel) {
        long h = posSeed ^ ((long) index * 0x9e3779b97f4a7c15L) ^ ((long) channel * 0x6c62272e07bb0142L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        h ^= h >>> 31;
        return (float) (int) h / (float) Integer.MAX_VALUE;
    }
    public static Pose pose(long seed, int index, int ingredientSlot, float time) {
        float x = random(seed, index, ingredientSlot + 1) * 0.4f;
        float z = random(seed, index, ingredientSlot + 2) * 0.4f;
        float y = (index / 4) * 0.025f + random(seed, index, ingredientSlot + 3) * 0.05f;
        y += (float) Math.sin(time / 10f + index) * 0.02f;
        return new Pose(x, 2.2f + y, z, (float) Math.toRadians(-random(seed, index, ingredientSlot + 4) * 5),
                (float) Math.toRadians(-random(seed, index, ingredientSlot + 5) * 360));
    }
    public static float fluidHeight(int amount) { return 1.5f + amount / 4000f * 0.65f; }
}
