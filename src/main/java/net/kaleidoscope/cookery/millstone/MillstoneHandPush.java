package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.EntityGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;

import java.util.HashMap;
import java.util.Map;

final class MillstoneHandPush {
    private static final double TAU = Math.PI * 2;
    private static final double STEP = TAU / MillstoneTrack.STEPS;
    private static final double CONTACT_REACH = .30 + MillstoneArm.HALF_WIDTH + .035;

    private final Map<Object, Contact> contacts = new HashMap<>();
    private final Object level, searchBounds;
    private final WorldPosition center;

    MillstoneHandPush(WorldPosition center) {
        this.center = center;
        level = center.world().minecraftWorld();
        double reach = MillstoneArm.TIP_RADIUS + CONTACT_REACH;
        double armY = center.y + MillstoneArm.JOINT_Y;
        searchBounds = AABBProxy.INSTANCE.newInstance(center.x - reach, armY - MillstoneArm.HALF_WIDTH, center.z - reach,
                center.x + reach, armY + MillstoneArm.HALF_WIDTH, center.z + reach);
    }
    private int sample;
    private double credit;

    int measure(float angle) {
        double advance = 0;
        var entities = EntityProxy.INSTANCE;
        var players = EntityGetterProxy.INSTANCE.getEntitiesOfClass(level, ServerPlayerProxy.CLASS, searchBounds,
                player -> !EntityProxy.INSTANCE.isSpectator(player));
        ++sample;
        if (players.isEmpty()) {
            if (!contacts.isEmpty()) contacts.clear();
            return 0;
        }
        double sin = Math.sin(angle), cos = Math.cos(angle);
        for (Object player : players) {
            double dx = entities.getX(player) - center.x, dz = entities.getZ(player) - center.z;
            double side = dx * sin + dz * cos;
            double along = -dx * cos + dz * sin;
            double end = along - Math.clamp(along, MillstoneArm.JOINT_RADIUS, MillstoneArm.TIP_RADIUS);
            // 身体要碰到杆身或杆端才计入切向移动
            if (side * side + end * end > CONTACT_REACH * CONTACT_REACH) continue;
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
