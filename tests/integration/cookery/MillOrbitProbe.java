import java.util.*;
import java.lang.reflect.Method;
import java.util.logging.Level;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.entity.furniture.FurniturePersistentData;
import net.momirealms.craftengine.bukkit.api.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Donkey;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;

public final class MillOrbitProbe extends JavaPlugin implements CommandExecutor {
    int completed,failed;
    @Override public void onEnable(){getCommand("millorbitprobe").setExecutor(this);}
    Class<?> type() throws Exception {
        var plugin=Bukkit.getPluginManager().getPlugin("KaleidoscopeLib");
        for(var listener:HandlerList.getRegisteredListeners(plugin)) {
            var impl=listener.getListener().getClass();
            if(impl.getName().contains("cookery"))return Class.forName("com.dirges.kaleidoscope.cookery.stations.MillstoneController",false,impl.getClassLoader());
        }
        throw new ClassNotFoundException("MillstoneController");
    }
    @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] args) {
        var world=Bukkit.getWorlds().getFirst();
        world.getChunkAtAsync(0,0).thenAccept(chunk->Bukkit.getRegionScheduler().execute(this,world,0,0,()->{
            world.addPluginChunkTicket(0,0,this);
            Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{try{for(int i=0;i<4;i++)run(world,i);}catch(Throwable e){fail(e);}},6);
        }));
        return true;
    }
    void fail(Throwable e) {getLogger().log(Level.SEVERE,"MILL_ORBIT_FAIL",e);}
    @SuppressWarnings({"unchecked","rawtypes"})
    void run(World world,int side) throws Exception {
        if(side==0)for(int x=0;x<16;x++)for(int z=0;z<16;z++)world.getBlockAt(x,219,z).setType(Material.STONE,false);
        Location origin=new Location(world,(side%2==0?4:11)+.5,220,(side<2?4:11)+.5,90*side,0);
        String id="kaleidoscopecookery:new_millstone";
        var data=FurniturePersistentData.ofVariant("ground");
        data.setItem(Item.byId(Key.of(id)));
        var furniture=CraftEngineFurniture.place(origin,CraftEngineFurniture.byId(Key.of(id)),data,false);
        if(furniture==null)throw new IllegalStateException("missing stone");
        Class clazz=type();
        Object control=furniture.controller.get(clazz,0);
        Donkey animal=world.spawn(origin.clone().add(3,0,0),Donkey.class, d->{d.setAdult();d.setPersistent(true);});
        Method angle=clazz.getMethod("currentAngle");
        Method add=clazz.getMethod("tryAddGrind",Item.class);
        if(!Boolean.TRUE.equals(add.invoke(control,Item.byId(Key.of("minecraft:wheat")))))throw new IllegalStateException("no grain");
        if(!Boolean.TRUE.equals(clazz.getMethod("spinWithAnimal",org.bukkit.entity.LivingEntity.class,org.bukkit.entity.Player.class,boolean.class).invoke(control,animal,null,true)))throw new IllegalStateException("did not bind");
        var handle=((CraftLivingEntity)animal).getHandle();
        class Sample {
            int ticks,steps,wrongBody,wrongHead,wrongYaw,wrongTurn;
            double x,z,turn,sum,min=1;
            boolean bound;
            double dot(double dx,double dz,float yaw){double a=Math.toRadians(yaw);return (-dx*Math.sin(a)+dz*Math.cos(a))/Math.hypot(dx,dz);}
            boolean observe() throws Exception {
                ticks++;
                var loc=animal.getLocation();double xx=loc.getX()-origin.getX(),zz=loc.getZ()-origin.getZ();
                double dx=xx-x,dz=zz-z;
                double deg=(float)angle.invoke(control);
                if(ticks>2&&dx*dx+dz*dz>.00004){
                    double delta=Math.toDegrees(Math.atan2(z*dx-x*dz,x*xx+z*zz));
                    double f=dot(dx,dz,loc.getYaw()),head=dot(dx,dz,handle.getYHeadRot()),body=dot(dx,dz,handle.yBodyRot);
                    min=Math.min(min,Math.min(head,body));sum+=body;
                    if(f<0)wrongYaw++;if(head<0)wrongHead++;if(body<0)wrongBody++;if(delta<0)wrongTurn++;
                    steps++;turn+=delta;
                    if(side==1 && (steps<=4||steps%40==0))getLogger().info(String.format(Locale.ROOT,"MILL_SAMPLE n=%d angle=%.2f pos=%.2f/%.2f delta=%.2f yaw/head/body=%.2f/%.2f/%.2f dots=%.3f/%.3f/%.3f",steps,deg,xx,zz,delta,loc.getYaw(),handle.getYHeadRot(),handle.yBodyRot,f,head,body));
                }
                x=xx;z=zz;
                if(ticks<228)return false;
                getLogger().info("MILL_DIRECTION side="+side+" steps="+steps+" turn="+turn+" wrongYaw="+wrongYaw+" wrongHead="+wrongHead+" wrongBody="+wrongBody+" reverse="+wrongTurn+" min="+min+" avgBody="+sum/steps);
                if(steps<186||wrongBody>0||wrongYaw>0||wrongHead>0||wrongTurn>0||min<.98||turn<345||turn>365)failed++;
                if(++completed==4)getLogger().info("MILL_ORBIT_"+(failed==0?"PASS":"FAIL")+" placements=4 failed="+failed);
                return true;
            }
        }
        var samples=new Sample();
        Bukkit.getRegionScheduler().runAtFixedRate(this,world,0,0,t->{try{
            if(samples.observe()){t.cancel();clazz.getMethod("stopSpinning").invoke(control);animal.remove();CraftEngineFurniture.remove(furniture,(org.bukkit.entity.Player)null,false,false);}
        }catch(Throwable e){fail(e);t.cancel();}},1,1);
    }
}
