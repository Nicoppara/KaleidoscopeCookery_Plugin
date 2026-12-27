package com.dirges.kaleidoscope.end.consumption;

public final class EndEffectRules {
    private EndEffectRules() { }
    public static double dreamLookVelocity(double velocityY, double lookY) { return velocityY + (lookY - velocityY) * .06; }
    public static double assistedVelocity(double lastY, double lookY, boolean sprint, boolean jump, boolean sneak) {
        double y = lastY * .8 + (jump ? .04 : 0) - (sneak ? .04 : 0);
        if (sprint) y += (lookY - y) * (lookY < -.2 ? .085 : .06);
        return Math.max(-.45, Math.min(.45, y));
    }
    public record PreDamage(double reduced, double absorbed) { }
    public static PreDamage mint(double reduced, double absorption, double multiplier) {
        // NeoForge's pre-damage container stores both its input and the multiplication as float.
        // Round before allocating absorption; rounding only the final health damage can leak damage.
        float result = (float) reduced * (float) multiplier;
        return new PreDamage(result, Math.min(absorption, Math.max(0, result)));
    }
}
