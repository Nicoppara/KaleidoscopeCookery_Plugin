import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Transformation;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import org.joml.Vector3f;
import java.nio.file.*;

/** Runs against the real 26.2 client, including its transformation codec/order. */
public class VerifyDeviceRendering {
 public static void main(String[] args)throws Exception {
  var fixtures=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();int checked=0;
  for(var value:fixtures){
   var row=value.getAsJsonObject();var pose=new PoseStack();
   pose.translate(.5,.5,.5);
   pose.mulPose(new org.joml.Quaternionf().rotateY((float)Math.toRadians(-row.get("yaw").getAsInt())));
   pose.mulPose(new org.joml.Quaternionf().rotateY((float)Math.PI));
   ItemTransform.NO_TRANSFORM.apply(false,pose.last());
   var transform=Transformation.EXTENDED_CODEC.parse(JsonOps.INSTANCE,row.get("matrix")).getOrThrow();
   pose.last().mulPose(transform.getMatrix());
   var local=row.getAsJsonArray("vertex");var expected=row.getAsJsonArray("expected");
   var actual=pose.last().pose().transformPosition(new Vector3f(local.get(0).getAsFloat(),local.get(1).getAsFloat(),local.get(2).getAsFloat()));
   var target=new Vector3f(expected.get(0).getAsFloat(),expected.get(1).getAsFloat(),expected.get(2).getAsFloat());
   if(actual.distance(target)>1e-5)throw new AssertionError(row.get("name")+" actual="+actual+" expected="+target);
   checked++;
  }
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  for(var carrier:new Block[]{Blocks.BARRIER,Blocks.LIGHT}){
   var state=carrier.defaultBlockState();
   if(state.canOcclude()||!state.getOcclusionShape().isEmpty())throw new AssertionError("Opaque carrier: "+carrier);
   for(var face:Direction.values())if(!Block.shouldRenderFace(Blocks.GRASS_BLOCK.defaultBlockState(),state,face))throw new AssertionError("Grass face hidden: "+face);
  }
  System.out.println("PASS actual client: "+checked+" model vertices; carrier occlusion empty; all 12 adjacent grass faces visible.");
 }
}
