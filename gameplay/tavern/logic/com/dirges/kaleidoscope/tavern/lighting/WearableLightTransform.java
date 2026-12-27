package com.dirges.kaleidoscope.tavern.lighting;

import org.joml.Matrix4f;

/** Source layer: humanoid body, source translation/rotation/scale, then the item's HEAD transform. */
public final class WearableLightTransform {
    private record BedPose(int dx, int dz, float yaw) {}
    private static final BedPose[] BEDS = {
        new BedPose(0, 1, (float) Math.PI / 2), new BedPose(-1, 0, 0),
        new BedPose(0, -1, (float) Math.toRadians(270)), new BedPose(1, 0, (float) Math.PI)
    };

    private WearableLightTransform(){ }
    static boolean upsideDownName(String name){return "Grumm".equals(name)||"Dinnerbone".equals(name);}
    static float attackBodyY(float progress,boolean leftMainHand,boolean offHand){
        if(!Float.isFinite(progress)||progress<=0||progress>1)return 0;
        float angle=(float)Math.sqrt(progress)*(float)(Math.PI*2);
        float turn=net.momirealms.craftengine.core.util.MiscUtils.sin(angle)*.2f;
        return leftMainHand!=offHand?-turn:turn;
    }
    public record Input(float yaw,float scale,float bodyX,float bodyY,float bodyZ,boolean crouching,float rootPitch,float extraYaw,float deathRoll,int bed,float eyeHeight,boolean swimming,float upsideHeight) { }
    public static Matrix4f matrix(Input input){
        var pose=new Matrix4f();
        if(input.crouching)pose.translate(0,-.125f,0);
        if(input.bed>=0){
            BedPose bed = BEDS[input.bed];
            float offset = input.eyeHeight - .1f;
            pose.translate(-bed.dx * offset, 0, -bed.dz * offset)
                    .rotateY(bed.yaw).rotateZ((float) Math.PI / 2).rotateY((float) Math.PI * 1.5f);
        }else{
            pose.rotateY((float)Math.toRadians(180-input.yaw));
            if(input.deathRoll>0)pose.rotateZ(input.deathRoll);
            else if(input.upsideHeight>0)pose.translate(0,input.upsideHeight+.1f,0).rotateZ((float)Math.PI);
            else{pose.rotateX(input.rootPitch).rotateY(input.extraYaw);if(input.swimming)pose.translate(0,-1,.3f);}
        }
        pose.scale(input.scale).scale(-1,-1,1).translate(0,-1.501f,0);
        if(input.crouching)pose.translate(0,.2f,0);
        // Vanilla ItemDisplayRenderer adds Y=180 before HEAD; the source hand-item renderer does not.
        return pose.rotateZYX(input.bodyZ,input.bodyY,input.bodyX).translate(0,-.1875f,-.4375f).rotateY((float)Math.PI).scale(-.625f,-.625f,.625f).rotateY((float)Math.PI);
    }
}
