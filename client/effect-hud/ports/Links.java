import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

class Links {
    static final Map<String,ClassNode> cache=new HashMap<>();
    static ZipFile client;
    static ClassNode find(String owner){
        return cache.computeIfAbsent(owner,name->{
            var file=client.getEntry(name+".class");
            if(file==null)return null;
            try{
                var result=new ClassNode();
                new ClassReader(client.getInputStream(file)).accept(result,ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG);
                return result;
            }catch(Exception ex){throw new RuntimeException(ex);}
        });
    }
    static boolean resolves(String owner,String name,String desc){
        if(owner==null || owner.equals("java/lang/Object"))return false;
        var c=find(owner);
        if(c==null)return !owner.startsWith("net/minecraft/") && !owner.startsWith("com/mojang/blaze3d/");
        for(var m:c.methods)if(m.name.equals(name)&&m.desc.equals(desc))return true;
        for(var f:c.fields)if(f.name.equals(name)&&f.desc.equals(desc))return true;
        for(String it:c.interfaces)if(resolves(it,name,desc))return true;
        return resolves(c.superName,name,desc);
    }
    static int errors;
    static void check(String owner,String name,String desc){
        if((owner.startsWith("net/minecraft/") || owner.startsWith("com/mojang/blaze3d/")) && !resolves(owner,name,desc)){
            System.err.println(client.getName()+" "+owner+" "+name+" "+desc);
            errors++;
        }
    }
    public static void main(String[] args)throws Exception{
        for(int i=0;i<args.length;i+=2){
            cache.clear();
            try(var input=new ZipFile(args[i]);var mod=new ZipFile(args[i+1])){
                client=input;
                for(var f:Collections.list(mod.entries())){
                    if(!f.getName().endsWith(".class"))continue;
                    var c=new ClassNode();
                    new ClassReader(mod.getInputStream(f)).accept(c,ClassReader.SKIP_FRAMES);
                    for(var m:c.methods)for(var ins:m.instructions){
                        if(ins instanceof MethodInsnNode call)check(call.owner,call.name,call.desc);
                        if(ins instanceof FieldInsnNode field)check(field.owner,field.name,field.desc);
                        if(ins instanceof InvokeDynamicInsnNode indy)for(var a:indy.bsmArgs)
                            if(a instanceof Handle h)check(h.getOwner(),h.getName(),h.getDesc());
                    }
                }
            }
        }
        if(errors!=0)throw new AssertionError(errors+" missing client references");
        System.out.println("LINKS_OK "+args.length/2);
    }
}
