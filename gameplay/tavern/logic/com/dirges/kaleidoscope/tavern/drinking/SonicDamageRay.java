package com.dirges.kaleidoscope.tavern.drinking;

import org.bukkit.util.Vector;

/** Source arithmetic retains native look vectors and float damage before widening to Bukkit types. */
record SonicDamageRay(double x,double y,double z,double dx,double dy,double dz,float damage) {
    static float damage(float health){return health*1.2f;}
    boolean hits(double tx,double ty,double tz,float height,float width){
        double ox = tx - x, oy = ty + height / 2.0 - y, oz = tz - z;
        double along = ox * dx + oy * dy + oz * dz;
        if (along < 0 || along > 32) return false;
        double rx = dx * along - ox, ry = dy * along - oy, rz = dz * along - oz;
        double radius = 1 + width / 2.0;
        return radius >= 0 && rx * rx + ry * ry + rz * rz <= radius * radius;
    }
    Vector impulse(){double lengthSquared=dx*dx+dz*dz;if(lengthSquared<.001)return new Vector(0,.28,0);double length=Math.sqrt(lengthSquared);return new Vector(dx/length*.63,.28,dz/length*.63);}
}
