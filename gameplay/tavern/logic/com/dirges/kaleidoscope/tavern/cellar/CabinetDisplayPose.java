package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.core.item.Item;
import org.joml.Quaternionf;
import org.joml.Vector3f;

record CabinetDisplayPose(Vector3f offset,Vector3f scale,Quaternionf rotation,byte context,int brightness) {
    CabinetDisplayPose {
        offset=new Vector3f(offset);scale=new Vector3f(scale);rotation=new Quaternionf(rotation);
        if(!offset.isFinite()||!scale.isFinite()||!rotation.isFinite())throw new IllegalArgumentException("Non-finite cabinet display transform");
    }
    static CabinetDisplayPose identity(){return new CabinetDisplayPose(new Vector3f(),new Vector3f(1),new Quaternionf(),(byte)0,-1);}
    static CabinetDisplayPose placed(Vector3f position,Vector3f center,Vector3f translation,Vector3f scale,
                                     float pitch,float yaw,Quaternionf rotation,byte context,int blockLight,int skyLight) {
        var orientation=new Quaternionf().rotateY((float)Math.toRadians(-yaw)).rotateX((float)Math.toRadians(pitch));
        var offset=new Vector3f(position).sub(center).add(orientation.transform(new Vector3f(translation)));
        int light=blockLight>=0&&skyLight>=0?blockLight<<4|skyLight<<20:-1;
        return new CabinetDisplayPose(offset,scale,orientation.mul(rotation),context,light);
    }
    /** Local to one rebuild. Appearance and Draw take defensive copies of the scratch values. */
    static final class Frame {
        private final Quaternionf facing = new Quaternionf();
        private final Quaternionf orientation = new Quaternionf();
        private final Vector3f translation = new Vector3f();
        private final Vector3f dimensions = new Vector3f();
        private CabinetLayout.Layout layout;

        void select(CabinetLayout.Layout next) {
            if (layout == null || layout.yaw() != next.yaw()) facing.rotationY(next.yaw());
            layout = next;
        }

        ItemDisplaySlots.Draw draw(Item item, CabinetDisplayPose pose, int defaultLight) {
            float size = layout.scale();
            dimensions.set(pose.scale).mul(size);
            translation.set(pose.offset).mul(size).rotate(facing).add(layout.x(), layout.y(), layout.z());
            facing.mul(pose.rotation, orientation);
            if (!translation.isFinite() || !dimensions.isFinite() || !orientation.isFinite())
                throw new IllegalArgumentException("Non-finite cabinet display transform");
            int light = pose.brightness < 0 ? defaultLight : pose.brightness;
            var appearance = new ItemDisplaySlots.Appearance(item, dimensions, orientation, pose.context, light);
            return new ItemDisplaySlots.Draw(appearance, translation);
        }
    }
}
