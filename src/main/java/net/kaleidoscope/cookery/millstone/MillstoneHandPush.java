package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;

import java.util.HashMap;
import java.util.Map;

final class MillstoneHandPush {
    private static final double TAU = Math.PI * 2;
    private static final double STEP = TAU / MillstoneTrack.STEPS;
    private static final double CONTACT_REACH = .30 + MillstoneArm.HALF_WIDTH + .035;

    private final Map<Player, Contact> contacts = new HashMap<>();
    private int sample;
    private double credit;

    int measure(Furniture furniture, WorldPosition center, float angle) {
        double advance = 0;
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double armY = center.y + MillstoneArm.JOINT_Y;
        ++sample;
        for (Player player : furniture.getTrackedBy()) {
            double dx = player.x() - center.x, dz = player.z() - center.z;
            double side = dx * sin + dz * cos;
            double along = -dx * cos + dz * sin;
            double end = along - Math.clamp(along, MillstoneArm.JOINT_RADIUS, MillstoneArm.TIP_RADIUS);
            // 身体要碰到杆身或杆端才计入切向移动
            if (side * side + end * end > CONTACT_REACH * CONTACT_REACH || player.isSpectatorMode()) {
                continue;
            }
            Object body = EntityProxy.INSTANCE.getBoundingBox(player.minecraftPlayer());
            var bounds = AABBProxy.INSTANCE;
            if (bounds.getMinY(body) >= armY + MillstoneArm.HALF_WIDTH
                    || bounds.getMaxY(body) <= armY - MillstoneArm.HALF_WIDTH) {
                continue;
            }
            double bearing = Math.atan2(dz, -dx);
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
