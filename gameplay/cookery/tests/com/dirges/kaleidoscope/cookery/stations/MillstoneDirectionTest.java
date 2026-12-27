package com.dirges.kaleidoscope.cookery.stations;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MillstoneDirectionTest {
    @Test void bindingAndRejoiningFaceTheNextOrbitStep() {
        for (int degrees = -360; degrees < 720; degrees += 3) {
            var position = new Vector3f(-2.5f, 0, -.5f).rotateY((float)Math.toRadians(degrees));
            var travel = new Vector3f(position).rotateY((float)Math.toRadians(1.8)).sub(position).normalize();
            double yaw = Math.toRadians(MillstoneAnimation.tangentYaw(position.x,position.z));
            assertTrue(-Math.sin(yaw)*travel.x + Math.cos(yaw)*travel.z > .999);
        }
    }

    @Test void rollerTurnsForwardForAllPlacementsAndAcrossNorth() {
        for (float yaw : new float[]{0,90,180,270,-90,45}) {
            float base = MillstoneAnimation.baseYawRad(yaw);
            for (float angle : new float[]{0,45,90,180,270,359.5f}) {
                float next = (angle + 1) % 360;
                var center = MillstoneAnimation.stoneTranslation(base,angle);
                var velocity = MillstoneAnimation.stoneTranslation(base,next).sub(center).normalize();
                var now = MillstoneAnimation.stoneRotation(base,angle);
                var after = MillstoneAnimation.stoneRotation(base,next);
                var contact = now.transformInverse(new Vector3f(0,-1,0));
                var spin = after.transform(contact);
                assertTrue(spin.dot(velocity) < -.001,
                        "At ground contact the roller must counteract its travel, facing=" + yaw + ", angle=" + angle);
            }
        }
    }
}
