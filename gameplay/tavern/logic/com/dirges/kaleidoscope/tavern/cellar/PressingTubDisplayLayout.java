package com.dirges.kaleidoscope.tavern.cellar;

/** Authored four piles and one copy per ingredient from PressingTubBlockEntityRender. */
public final class PressingTubDisplayLayout {
    public record Pose(float x, float y, float z, float yRotation, float zRotation) { }
    private PressingTubDisplayLayout() { }
    public static Pose ingredient(long seed, int index, int count) {
        if (index < 0 || index >= count || count > 64) throw new IllegalArgumentException("Invalid pressing tub display index");
        float x = index % 2 == 0 ? -.15f : .15f + BarrelContentsLayout.random(seed, index, 1) * .0625f;
        float z = index % 4 / 2 == 0 ? -.15f : .15f + BarrelContentsLayout.random(seed, index, 2) * .0625f;
        float y = .2f + (index / 4) * .03125f + BarrelContentsLayout.random(seed, index, 3) * .05f;
        return new Pose(.5f + x, y, .5f + z, (float) Math.toRadians(-BarrelContentsLayout.random(seed, index, 4) * count / 10f),
                (float) Math.toRadians(-BarrelContentsLayout.random(seed, index, 5) * 360));
    }
    public static float fluidHeight(int amount) { return .125f + Math.clamp(amount, 0, 1000) / 1000f * .25f; }
}
