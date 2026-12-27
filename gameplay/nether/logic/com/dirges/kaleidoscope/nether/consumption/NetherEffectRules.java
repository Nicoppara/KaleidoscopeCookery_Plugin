package com.dirges.kaleidoscope.nether.consumption;

public final class NetherEffectRules {
    public record PreDamage(double reduced, double absorbed) { }
    private NetherEffectRules() { }
    public static float crimsonMultiplier(int amplifier) { return 1.5f + amplifier * .5f; }
    public static float crimsonArmor(float damage, int armor, int amplifier) {
        float effective = Math.max(0, armor - (armor * .3f + 10));
        return Math.max(0, damage - effective * .04f * damage);
    }
    public static float starBlessingHeal(float maximumHealth) { return maximumHealth * .02f; }
    public static int poisonInterval(int amplifier) { return Math.max(20 - amplifier * 3, 5); }
    public static float poisonDamage(float maximumHealth, int amplifier) { return Math.max(maximumHealth * .01f + amplifier * .5f, 1); }
    public static double poisonSplashIntensity(double distanceSquared, boolean direct) {
        if (!(distanceSquared >= 0 && distanceSquared < 16)) return 0;
        return direct ? 1 : 1 - Math.sqrt(distanceSquared) / 4;
    }
    public static final int POISON_DURATION = 1500;

    public static int poisonSplashTicks(double intensity) {
        int ticks=(int)(POISON_DURATION * intensity + .5);
        return ticks>20 ? ticks : 0;
    }
    public static float striderSpeed(float friction, float efficiency) {
        float base = 1 + Math.max(1 - friction, 0) * .2f;
        return base + efficiency * (1 - base);
    }
    public static PreDamage preDamage(double reduced, double absorption, int directCrimson, boolean blessing) {
        return preDamage(reduced, absorption, directCrimson, blessing, .8, 129);
    }
    public static PreDamage preDamage(double reduced, double absorption, int directCrimson, boolean blessing,
                                      double reduction, double crimsonCap) {
        float multiplier = blessing ? (float)(1 - reduction) : 1;
        if (directCrimson >= 0) multiplier *= Math.min(crimsonCap, crimsonMultiplier(directCrimson));
        double result = reduced * multiplier;
        return new PreDamage(result, Math.min(absorption, Math.max(0, result)));
    }
}
