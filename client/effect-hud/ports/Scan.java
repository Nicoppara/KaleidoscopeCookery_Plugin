import java.util.zip.*;
import java.util.*;
import java.io.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

class Scan {
 public static void main(String[] args)throws Exception{
  for(String name:args)try(var jar=new ZipFile(name);var out=new PrintStream(name+".scan")){
   for(var file:Collections.list(jar.entries())){
    String path=file.getName();
    if(!path.endsWith(".class")||!path.matches(".*/(Minecraft|Gui|Hud|GuiGraphicsExtractor|GuiGraphics|LocalPlayer|LivingEntity|Entity|Player|Camera|EffectsInInventory|MobEffectTextureManager|ItemInHandRenderer|FirstPersonHandsAndItemsRenderer|ItemInHandLayer|PlayerModel|GameProtocols|PacketDecoder|LivingEntityRenderer|BlockBehaviour\\$BlockStateBase|Screen|ClientPacketListener|MobEffectInstance|RenderPipelines|RenderType)\\.class"))continue;
    var c=new ClassNode();new ClassReader(jar.getInputStream(file)).accept(c,ClassReader.SKIP_FRAMES);
    for(var m:c.methods){
     out.print(c.name+" "+m.name+" "+m.desc);
     for(var i:m.instructions) {
      if(i instanceof MethodInsnNode call) out.print(" L"+call.owner+";"+call.name+call.desc);
      if(i instanceof FieldInsnNode f && f.desc.endsWith("/PacketType;")) out.print(" #"+f.name);
     }
     out.println();
    }
   }
  }
 }
}
