package com.dirges.kaleidoscope.grilling.grill;

public final class GrillProcess {
    public int phase;
    public int flips;
    public int age;
    public int cooldown;

    public boolean oil() {
        if (phase != 0) return false;
        phase = 1;
        age = 0;
        return true;
    }

    public boolean flip() {
        if (phase != 1 || cooldown > 0) return false;
        flips++;
        age = 0;
        cooldown = 20;
        if (flips == 4) phase = 2;
        return true;
    }

    public void tick() {
        tick(true);
    }

    public void tick(boolean cooking) {
        if (cooldown > 0) cooldown--;
        if (!cooking) return;
        age++;
        if (phase < 3 && age >= 800) {
            phase = 3;
            age = 0;
        }
    }

    public boolean ashes() { return phase == 3 && age >= 400; }

    public void reset() { phase = flips = age = cooldown = 0; }
}
