package com.dirges.kaleidoscope.worldliquor.freezer;

import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;

/** Pixel bounds and seeded input layout ported from the source block/renderer. */
public final class FreezerDisplayLayout {
    private FreezerDisplayLayout() { }
    public record Input(float x,float y,float z,float frameYaw,float itemYaw,float scale) { }
    public static double[] bounds(Direction facing) {
        return switch(facing) { case EAST->new double[]{2,0,0,15,12,16}; case SOUTH->new double[]{0,0,2,16,12,15}; case WEST->new double[]{1,0,0,14,12,16}; default->new double[]{0,0,1,16,12,14}; };
    }
    record Scatter(float x, float z, float yaw) {
        Input place(boolean block, int amount, Direction facing) {
            float angle = switch (facing) {
                case EAST -> (float)(Math.PI * 1.5);
                case SOUTH -> (float)Math.PI;
                case WEST -> (float)(Math.PI / 2);
                default -> 0;
            };
            float height = amount > 0 ? Math.max(block ? .55f : .65f, fluidHeight(amount) + .05f) : .28f;
            return new Input(x, height - .5f,
                    z, angle, yaw, block ? .4f : .25f);
        }
    }

    static Scatter scatter(BlockPos pos, int slot) {
        if (slot < 0 || slot >= 4) throw new IllegalArgumentException("Invalid freezer display slot");
        int seed = (pos.y() + pos.z() * 31) * 31 + pos.x();
        var random = new java.util.Random((long)seed + slot * 999L);
        float x = .15625f + (slot%2)*.34375f + .075f + random.nextFloat()*(.34375f-.15f);
        float z = .1875f + (slot/2)*.28125f + .075f + random.nextFloat()*(.28125f-.15f);
        return new Scatter(x - .5f, z - .5f, random.nextFloat() * (float)(Math.PI * 2));
    }

    public static Input input(BlockPos pos, int slot, boolean block, boolean fluid, Direction facing) {
        return scatter(pos, slot).place(block, fluid ? 1000 : 0, facing);
    }
    public static float fluidHeight(int amount) { return .25f+.375f*amount/1000f; }
    public static float outputHeight(int count,int maximum) { return .3125f+.3125f*(maximum>0?(float)count/maximum:1); }
}
