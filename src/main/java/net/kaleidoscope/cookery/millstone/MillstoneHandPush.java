package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.WorldPosition;

import java.util.HashMap;
import java.util.Map;

final class MillstoneHandPush {
    private static final double TAU = Math.PI * 2;
    private static final double STEP = TAU / MillstoneTrack.STEPS;
    private static final double ARM_SIDE = Math.atan2(.50, MillstoneTrack.RADIUS);

    private final Map<Player, Contact> contacts = new HashMap<>();
    private int sample;
    private double credit;

    int measure(Furniture furniture, WorldPosition center, float angle) {
        double advance = 0;
        ++sample;
        for (Player player : furniture.getTrackedBy()) {
            double dx = player.x() - center.x, dz = player.z() - center.z;
            double r2 = dx * dx + dz * dz;
            if (r2 < 1.15 * 1.15 || r2 > 3.3 * 3.3 || Math.abs(player.y() - center.y) > 1.2
                    || player.isSpectatorMode()) {
                continue;
            }
            double bearing = Math.atan2(dz, -dx) + ARM_SIDE;
            if (Math.abs(wrap(bearing - angle)) > .85) {
                continue;
            }
            var contact = contacts.computeIfAbsent(player, inactive -> new Contact());
            double step = wrap(bearing - contact.bearing);
            if (contact.sample == sample - 1 && step > 0 && step <= .28) {
                advance = Math.max(advance, Math.min(step, STEP * 2));
            }
            contact.bearing = bearing;
            contact.sample = sample;
        }
        if (sample % 20 == 0) {
            contacts.values().removeIf(contact -> contact.sample != sample);
        }
        credit += advance;
        int steps = (int) (credit / STEP);
        credit -= steps * STEP;
        return steps;
    }

    void reset() {
        contacts.clear();
        credit = 0;
    }

    private static double wrap(double angle) {
        return Math.IEEEremainder(angle, TAU);
    }

    private static final class Contact {
        double bearing;
        int sample = Integer.MIN_VALUE;
    }
}
