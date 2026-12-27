package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.util.Items;
import io.papermc.paper.event.block.BlockPreDispenseEvent;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import org.bukkit.*;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class Firecrackers implements Listener {
    private static final String ID="kaleidoscope_chinesefood:firecracker";
    private static final NamespacedKey MARK=new NamespacedKey("kaleidoscope_chinesefood","firecracker");
    private static final int[] COLORS={0xff0000,0xff8000,0xffff00,0x00ff00,0x00ffff,0x0000ff,0x8000ff,0xff00ff};
    private final ModulePlugin host;
    Firecrackers(ModulePlugin host){this.host=host;}

    private static boolean matches(ItemStack item){
        return item!=null&&item.getType()==Material.PAPER&&ID.equals(Items.id(item));
    }
    private static Vector velocity(Vector direction,double speed,double spread){
        var random=ThreadLocalRandom.current();
        for(int i=0;i<3;i++){
            double delta=(random.nextDouble()-random.nextDouble())*.0172275*spread;
            if(i==0)direction.setX(direction.getX()+delta);
            if(i==1)direction.setY(direction.getY()+delta);
            if(i==2)direction.setZ(direction.getZ()+delta);
        }
        return direction.multiply(speed);
    }
    private static Snowball launch(Location at,Vector speed,ItemStack item,Player shooter){
        return at.getWorld().spawn(at,Snowball.class,ball->{
            ball.getPersistentDataContainer().set(MARK,PersistentDataType.BYTE,(byte)1);
            if(shooter!=null)ball.setShooter(shooter);
            ball.setItem(item.asOne());
            ball.setVelocity(speed);
        });
    }

    @EventHandler(priority=EventPriority.HIGH)
    public void use(PlayerInteractEvent event){
        var action=event.getAction();
        if(action!=Action.RIGHT_CLICK_AIR&&action!=Action.RIGHT_CLICK_BLOCK)return;
        var player=event.getPlayer();
        if(action==Action.RIGHT_CLICK_BLOCK&&player.isSneaking())return;
        if(event.getHand()==null||event.useItemInHand()==Event.Result.DENY||!matches(event.getItem())
                ||player.getGameMode()==GameMode.SPECTATOR||!Bukkit.isOwnedByCurrentRegion(player))return;
        event.setCancelled(true);
        var held=player.getInventory().getItem(event.getHand()).clone();
        if(!matches(held))return;
        var origin=player.getEyeLocation().subtract(0,.1,0);
        var speed=velocity(origin.getDirection(),1.5,1);
        var motion=player.getVelocity();
        if(player.isOnGround())motion.setY(0);
        speed.add(motion);
        var after=player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
        host.context().inventories().replaceHand(player,event.getHand(),held,after,List.of(),
                ()->host.isEnabled()&&player.isValid()&&Bukkit.isOwnedByCurrentRegion(player),
                ()->launch(origin,speed,held,player).isValid());
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void dispense(BlockPreDispenseEvent event){
        var block=event.getBlock();
        if(block.getType()!=Material.DISPENSER||!matches(event.getItemStack()))return;
        event.setCancelled(true);
        if(!Bukkit.isOwnedByCurrentRegion(block.getLocation())||!(block.getState(false) instanceof Dispenser tile))return;
        var inventory=tile.getInventory();
        int slot=event.getSlot();
        var current=inventory.getItem(slot);
        if(!matches(current))return;
        var before=current.clone();
        var face=((Directional)block.getBlockData()).getFacing();
        var pos=block.getLocation().add(.5,.5,.5).add(face.getDirection().multiply(.7));
        if(!Bukkit.isOwnedByCurrentRegion(pos)||!pos.isChunkLoaded())return;
        var dispense=new BlockDispenseEvent(block,before.asOne(),velocity(face.getDirection(),1.1,6));
        if(!dispense.callEvent()||!dispense.getItem().equals(before.asOne())||!host.isEnabled())return;
        var shot=launch(pos,dispense.getVelocity(),before,null);
        if(!shot.isValid())return;
        if(!(block.getState(false) instanceof Dispenser live)||!live.getInventory().equals(inventory)
                ||!before.equals(inventory.getItem(slot))){shot.remove();return;}
        inventory.setItem(slot,before.getAmount()==1?null:before.asQuantity(before.getAmount()-1));
        block.getWorld().playEffect(block.getLocation(),Effect.CLICK1,0);
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void damage(EntityDamageByEntityEvent event){
        if(event.getDamager() instanceof Snowball shot&&shot.getPersistentDataContainer().has(MARK))event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void hit(ProjectileHitEvent event){
        if(!(event.getEntity() instanceof Snowball shot)||!shot.getPersistentDataContainer().has(MARK))return;
        var at=shot.getLocation();
        event.setCancelled(true);
        shot.remove();
        burst(at);
    }
    private static Particle.DustOptions color(){
        return new Particle.DustOptions(Color.fromRGB(COLORS[ThreadLocalRandom.current().nextInt(COLORS.length)]),1);
    }
    static void burst(Location at){
        var world=at.getWorld();
        world.playSound(at,Sound.ENTITY_GENERIC_EXPLODE,SoundCategory.BLOCKS,1,1);
        int type=ThreadLocalRandom.current().nextInt(5);
        int stars=switch(type){case 0->24;case 1->30;case 2->18;case 3->24;default->14;};
        double x=switch(type){case 0->.3;case 1->.7;case 2->.2;default->.4;};
        double y=type==2?.6:type==4?.2:x;
        double speed=type==1?.18:type==2||type==4?.12:.1;
        var dust=color();
        if(type==3){
            world.spawnParticle(Particle.DUST,at,35,.35,.35,.35,.08,dust);
            world.spawnParticle(Particle.DUST,at.clone().add(0,.4,0),28,.5,.5,.5,.12,color());
        }else if(type==4){
            world.spawnParticle(Particle.DUST,at,44,.6,.2,0,.12,dust);
            world.spawnParticle(Particle.DUST,at,44,0,.2,.6,.12,dust);
        }else world.spawnParticle(Particle.DUST,at,type==0?50:type==1?70:45,x,y,x,speed,dust);
        world.spawnParticle(Particle.FIREWORK,at,stars,x,y,x,speed);
    }
}
