import com.google.gson.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.core.Direction;
import java.nio.file.*;
import java.util.*;

/** Compare every exported face vertex against Minecraft's actual entity-cube UVs. */
public final class VerifyBarrelUv {
  static final Object[][] SPECS={
    {"body_0",28,136,4,8,4},{"body_1",28,136,4,8,4},
    {"body_2",174,118,28,4,2},{"body_3",174,118,28,4,2},
    {"body_4",28,136,4,8,4},{"body_5",28,136,4,8,4},
    {"body_6",0,0,40,40,48},{"body_7",0,160,16,21,0},
    {"body_8",0,144,0,24,16},{"body_9",0,144,0,21,16},
    {"body_10",32,160,16,0,16},{"body_11",0,160,16,21,0},
    {"close_0",102,113,16,2,16},{"open_r1_0",106,114,0,2,20},
    {"open_r2_0",102,113,16,2,16}
  };
  static final Object[][] STOOL={
    {"bone_0",0,18,12,3,11},{"bone_1",0,0,12,6,3},
    {"cube_r1_0",46,11,2,4,7},{"cube_r1_1",46,0,2,4,7}
  };
  public static void main(String[] args)throws Exception{
    verify(Path.of(args[0]),SPECS,256,256);
    if(args.length>1)verify(Path.of(args[1]),STOOL,64,32);
  }
  private static void verify(Path base,Object[][] specs,int width,int height)throws Exception{
    int faces=0,vertices=0;
    for(var spec:specs){
      String name=(String)spec[0];int u=(int)spec[1],v=(int)spec[2];
      float dx=(int)spec[3],dy=(int)spec[4],dz=(int)spec[5];
      var cube=new ModelPart.Cube(u,v,0,0,0,dx,dy,dz,0,0,0,name.equals("open_r1_0"),width,height,EnumSet.allOf(Direction.class));
      var json=JsonParser.parseString(Files.readString(base.resolve(name+".json"))).getAsJsonObject();
      var exported=json.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces");
      for(var polygon:cube.polygons){
        var normal=polygon.normal();var direction=Direction.getApproximateNearest(normal.x(),normal.y(),normal.z());
        // A plane's edge has no area; its two nondegenerate sides remain checked.
        if(direction.getAxis()==Direction.Axis.X&&(dy==0||dz==0)
          ||direction.getAxis()==Direction.Axis.Y&&(dx==0||dz==0)
          ||direction.getAxis()==Direction.Axis.Z&&(dx==0||dy==0))continue;
        var uv=exported.getAsJsonObject(direction.getName()).getAsJsonArray("uv");
        var blockUvs=new CuboidFace.UVs(uv.get(0).getAsFloat(),uv.get(1).getAsFloat(),uv.get(2).getAsFloat(),uv.get(3).getAsFloat());
        for(int i=0;i<4;i++){
          var corner=FaceInfo.fromFacing(direction).getVertexInfo(i).select(new org.joml.Vector3f(0),new org.joml.Vector3f(dx,dy,dz));
          var vertex=Arrays.stream(polygon.vertices()).filter(p->Math.abs(p.x()-corner.x)<1e-5&&Math.abs(p.y()-corner.y)<1e-5&&Math.abs(p.z()-corner.z)<1e-5).findFirst().orElseThrow();
          if(Math.abs(blockUvs.getVertexU(i)/16-vertex.u())>1e-6||Math.abs(blockUvs.getVertexV(i)/16-vertex.v())>1e-6)
            throw new AssertionError(name+" "+direction+" vertex "+i+" UV mismatch");
          vertices++;
        }
        faces++;
      }
    }
    System.out.println("PASS: "+base.getFileName()+": "+specs.length+" models, "+faces+" visible faces, "+vertices+" UV vertices match native ModelPart.Cube");
  }
}
