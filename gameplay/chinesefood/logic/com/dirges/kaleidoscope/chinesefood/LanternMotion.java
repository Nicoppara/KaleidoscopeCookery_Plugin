package com.dirges.kaleidoscope.chinesefood;

import java.util.Random;
import java.util.UUID;

/** One mutable flight per lit lantern. Motion is integrated before air resistance. */
final class LanternMotion {
    static final int LIFETIME = 400;
    final double riseSpeed;
    private final Random random;
    private final Random spin;
    double x, y, z;
    private double vx, vy, vz;
    int age;
    float yaw;
    private float speed, target;
    private int phase;
    private boolean turning;

    LanternMotion(UUID id, double x, double y, double z, double vx, double vy, double vz) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        spin = new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits());
        random = new Random(id.getLeastSignificantBits());
        riseSpeed = .1 + spin.nextDouble() * .07;
        startPhase(spin.nextBoolean());
    }

    private void startPhase(boolean active) {
        turning = active;
        phase = active ? 60 + spin.nextInt(181) : 30 + spin.nextInt(151);
        target = active ? (.25f + spin.nextFloat() * 1.05f) * (spin.nextBoolean() ? 1 : -1) : 0;
    }

    boolean advance(int maxY) {
        if (vy < riseSpeed) vy += .008;
        x += vx;
        y += vy;
        z += vz;
        if (--phase <= 0) startPhase(!turning);
        speed += (target - speed) * .05f;
        yaw += speed;
        if (random.nextFloat() < .05f) {
            vx += (random.nextFloat() - .5f) * .02;
            vz += (random.nextFloat() - .5f) * .02;
        }
        vx *= .95;
        vy *= .98;
        vz *= .95;
        return ++age < LIFETIME && y <= maxY + 20;
    }
}
