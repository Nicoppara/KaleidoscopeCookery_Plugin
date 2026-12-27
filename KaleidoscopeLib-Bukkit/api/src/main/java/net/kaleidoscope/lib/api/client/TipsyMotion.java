package net.kaleidoscope.lib.api.client;

public final class TipsyMotion {
    public static final String EFFECT = "kaleidoscope_tavern:slightly_tipsy";
    public static final float DEFAULT_STRENGTH = 1.0f;
    public static final float MAX_STRENGTH = 5.0f;

    private TipsyMotion() {}

    public static boolean validStrength(double strength) {
        return strength >= 0 && strength <= MAX_STRENGTH;
    }

    public static float degrees(double tick) {
        return (float) (Math.sin(tick / 19.0) * 0.6
                + Math.cos(tick / 13.0) * 0.3
                + Math.sin(tick / 9.0) * 0.1);
    }
}
