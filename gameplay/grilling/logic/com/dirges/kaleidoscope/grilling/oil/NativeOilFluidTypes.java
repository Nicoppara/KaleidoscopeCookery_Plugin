package com.dirges.kaleidoscope.grilling.oil;
/** Typed version-specific fluid classes are supplied by Lib. */
public final class NativeOilFluidTypes {
    private NativeOilFluidTypes() { }
    public static void bind(Object source,Object flowing,Object bucket,Object[] blocks){com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().bindOilFluids(source,flowing,bucket,blocks);}
}
