package com.dirges.kaleidoscope.tavern.lighting;

import java.lang.invoke.*;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.proxy.minecraft.world.phys.*;
import org.bukkit.*;
import org.bukkit.entity.Player;

/** Use the real lamp/board block through native/Paper/CE rules, without a temporary replacement block. */
public final class LightBlockInteraction {
    record Binding(MethodHandle mode,MethodHandle held,MethodHandle empty,MethodHandle on,MethodHandle air,MethodHandle consumes,Field[] frame,Object fail,Object[] hands){ }
    private static final class Native {static final Binding API=resolve();}
    private LightBlockInteraction(){ }
    private static Binding resolve(){
        try{
            var actor=Class.forName("net.minecraft.server.level.ServerPlayer");var mode=Class.forName("net.minecraft.server.level.ServerPlayerGameMode");var hand=Class.forName("net.minecraft.world.InteractionHand");var stack=Class.forName("net.minecraft.world.item.ItemStack");var level=Class.forName("net.minecraft.world.level.Level");var hit=Class.forName("net.minecraft.world.phys.BlockHitResult");var result=Class.forName("net.minecraft.world.InteractionResult");var lookup=MethodHandles.publicLookup();
            var frame=new Field[5];int index=0;for(String name:new String[]{"interactResult","firedInteract","interactPosition","interactHand","interactItemStack"})frame[index++]=mode.getField(name);
            return new Binding(lookup.unreflectGetter(actor.getField("gameMode")).asType(MethodType.methodType(Object.class,Object.class)),
                lookup.unreflect(actor.getMethod("getItemInHand",hand)).asType(MethodType.methodType(Object.class,Object.class,Object.class)),lookup.unreflect(stack.getMethod("isEmpty")).asType(MethodType.methodType(boolean.class,Object.class)),
                lookup.unreflect(mode.getMethod("useItemOn",actor,level,stack,hand,hit)).asType(MethodType.methodType(Object.class,Object.class,Object.class,Object.class,Object.class,Object.class,Object.class)),
                lookup.unreflect(mode.getMethod("useItem",actor,level,stack,hand)).asType(MethodType.methodType(Object.class,Object.class,Object.class,Object.class,Object.class,Object.class)),
                lookup.unreflect(result.getMethod("consumesAction")).asType(MethodType.methodType(boolean.class,Object.class)),
                frame,result.getField("FAIL").get(null),new Object[]{hand.getField("MAIN_HAND").get(null),hand.getField("OFF_HAND").get(null)});
        }catch(ReflectiveOperationException error){throw new IllegalStateException("Native lamp item interaction API changed",error);}
    }
    private static final class Frame implements AutoCloseable {
        final Object mode;final Field[] fields;final Object[] before;
        Frame(Object mode,Field[] fields)throws IllegalAccessException{this.mode=mode;this.fields=fields;before=new Object[fields.length];for(int i=0;i<fields.length;i++)before[i]=fields[i].get(mode);}
        @Override public void close(){RuntimeException failure=null;for(int i=0;i<fields.length;i++)try{fields[i].set(mode,before[i]);}catch(IllegalAccessException error){if(failure==null)failure=new IllegalStateException("Cannot restore Paper interaction context",error);else failure.addSuppressed(error);}if(failure!=null)throw failure;}
    }
    static InteractionResult forward(Binding api,Object actor,Object level,Object hit,int handIndex,BooleanSupplier valid,BooleanSupplier handled)throws Throwable{
        if(!valid.getAsBoolean()||handled.getAsBoolean())return InteractionResult.FAIL;
        Object mode=api.mode.invokeExact(actor),hand=api.hands[handIndex];
        try(var scope=new Frame(mode,api.frame)){
            api.frame[0].setBoolean(mode,false);api.frame[1].setBoolean(mode,false);
            Object held=api.held.invokeExact(actor,hand),result=api.on.invokeExact(mode,actor,level,held,hand,hit);
            if(api.frame[0].getBoolean(mode)||api.fail.equals(result))return InteractionResult.FAIL;
            if((boolean)api.consumes.invokeExact(result)||handled.getAsBoolean())return InteractionResult.SUCCESS_AND_CANCEL;
            if(!valid.getAsBoolean())return InteractionResult.FAIL;
            held=api.held.invokeExact(actor,hand);
            if(!(boolean)api.empty.invokeExact(held)){
                result=api.air.invokeExact(mode,actor,level,held,hand);
                if(api.fail.equals(result))return InteractionResult.FAIL;
                if((boolean)api.consumes.invokeExact(result)||handled.getAsBoolean())return InteractionResult.SUCCESS_AND_CANCEL;
            }
            return InteractionResult.PASS;
        }
    }
    public static InteractionResult interact(InteractEntityContext context,Location anchor,BooleanSupplier valid){
        if(context.getPlayer()==null)return InteractionResult.FAIL;var viewer=context.getPlayer();var player=(Player)viewer.platformPlayer();var face=context.getClickedFace();
        if(player.isHandRaised()||BukkitItemUtils.isDebugStick(context.getItem()))return InteractionResult.FAIL;
        var adjacent=anchor.clone().add(face.stepX(),face.stepY(),face.stepZ());var world=anchor.getWorld();
        var center=new net.momirealms.craftengine.core.world.Vec3d(anchor.getBlockX()+.5,anchor.getBlockY()+.5,anchor.getBlockZ()+.5);
        if(player.getWorld()!=world||!LightWaterInteraction.permitted(player,anchor)||adjacent.getBlockY()<world.getMinHeight()||adjacent.getBlockY()>=world.getMaxHeight()
            ||!viewer.canInteractPoint(center,1)||!world.isChunkLoaded(adjacent.getBlockX()>>4,adjacent.getBlockZ()>>4)||!Bukkit.isOwnedByCurrentRegion(adjacent)||!valid.getAsBoolean())return InteractionResult.FAIL;
        var at=context.getClickLocation();Object position=LocationUtils.toBlockPos(anchor.getBlockX(),anchor.getBlockY(),anchor.getBlockZ());
        Object hit=BlockHitResultProxy.INSTANCE.newInstance(Vec3Proxy.INSTANCE.newInstance(at.x,at.y,at.z),DirectionUtils.toNMSDirection(face),position,false);
        try{return forward(Native.API,BukkitAdaptor.adapt(player).minecraftEntity(),BukkitAdaptor.adapt(world).minecraftWorld(),hit,
            context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?0:1,
            ()->player.getWorld()==world&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.isOwnedByCurrentRegion(anchor)&&viewer.canInteractPoint(center,1)&&!player.isHandRaised()&&valid.getAsBoolean(),viewer::hasInteractionInThisTick);}
        catch(RuntimeException|Error error){throw error;}catch(Throwable error){throw new IllegalStateException("Native lamp item interaction failed",error);}
    }
}
