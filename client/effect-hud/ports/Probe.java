import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.api.EnvType;
import java.util.Arrays;
class Probe {
 public static void main(String[] args) {
  try {
   var cl=new Knot(EnvType.CLIENT).init(new String[]{"--gameDir",System.getProperty("user.dir"),"--version",args[0]});
   for(int i=1;i<args.length;i++){
    var c=Class.forName(args[i],false,cl);
    if(Arrays.stream(c.getDeclaredMethods()).noneMatch(m->m.getName().contains("kaleidoscope")))
     throw new AssertionError("No injection on "+args[i]);
   }
   var hud=Class.forName("net.kaleidoscope.client.EffectHudClient",true,cl);
   var original=java.util.List.of();
   if(hud.getMethod("withServerEffects",java.util.Collection.class).invoke(null,original)!=original)throw new AssertionError();
   System.out.println("INJECTION_OK "+args[0]+" "+(args.length-1));
   System.exit(0);
  }catch(Throwable t){t.printStackTrace();System.exit(1);}
 }
}
