package net.kaleidoscope.lib.gameplayadapter;

import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_21_R6.entity.CraftEntity;
import org.bukkit.craftbukkit.v1_21_R6.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_21_R6.inventory.CraftItemStack;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;

/** Compiled directly against the exact CodeMC Mojang named server revision. */
public final class Adapter implements GameplayNativeBridge {
    public StructureBounds fortressBounds(Object value,int chunkX,int chunkZ,org.bukkit.generator.structure.Structure structure){
        if(!(value instanceof net.minecraft.server.level.WorldGenRegion region))return null;
        var nativeStructure=org.bukkit.craftbukkit.v1_21_R6.generator.structure.CraftStructure.bukkitToMinecraft(structure);
        var starts=region.getLevel().structureManager().forWorldGenRegion(region).startsForStructure(new net.minecraft.world.level.ChunkPos(chunkX,chunkZ),candidate->candidate==nativeStructure);
        int minX=Integer.MAX_VALUE,minY=Integer.MAX_VALUE,minZ=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,maxY=Integer.MIN_VALUE,maxZ=Integer.MIN_VALUE;
        for(var start:starts){var box=start.getBoundingBox();if(box.maxX()<(chunkX<<4)||box.minX()>(chunkX<<4)+15||box.maxZ()<(chunkZ<<4)||box.minZ()>(chunkZ<<4)+15)continue;
            minX=Math.min(minX,box.minX());minY=Math.min(minY,box.minY());minZ=Math.min(minZ,box.minZ());maxX=Math.max(maxX,box.maxX());maxY=Math.max(maxY,box.maxY());maxZ=Math.max(maxZ,box.maxZ());}
        return minX==Integer.MAX_VALUE?null:new StructureBounds(region.getLevel().getWorld(),minX,minY,minZ,maxX,maxY,maxZ);
    }
    public Object configuredFeatureRegistry(){return org.bukkit.craftbukkit.v1_21_R6.CraftRegistry.getMinecraftRegistry(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE);}
    public String revision(){return "v1_21_R6";}
    public net.kaleidoscope.lib.api.nativebridge.NativeBridge registries(org.bukkit.plugin.Plugin host){return new LegacyRegistryBridge(host);}
    public java.util.Map<String,Object> createOilFluids(){return OilFluid.create();}
    public void bindOilFluids(Object source,Object flowing,Object bucket,Object[] states){OilFluid.bind(source,flowing,bucket,states);}
    public byte[] legacyOilRuntimeBytecode(){try(var stream=getClass().getResourceAsStream("LegacyOilRuntime.class")){if(stream==null)throw new UnsupportedOperationException("This version uses native fluid trackers");return stream.readAllBytes();}catch(java.io.IOException error){throw new IllegalStateException(error);}}
    public Object treeDefinition(Object value){return value instanceof net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?,?> config&&config.feature() instanceof net.minecraft.world.level.levelgen.feature.TreeFeature?config.config():null;}
    public Object treeFrame(Object feature,Object[] args){return ((net.minecraft.world.level.levelgen.feature.FeaturePlaceContext<?>)args[0]).config();}
    public boolean placeFeature(Object context,Object placed,Object random,Object origin){var pair=(Object[])context;return ((net.minecraft.world.level.levelgen.placement.PlacedFeature)placed).placeWithBiomeCheck((net.minecraft.world.level.WorldGenLevel)pair[0],(net.minecraft.world.level.chunk.ChunkGenerator)pair[1],(net.minecraft.util.RandomSource)random,(net.minecraft.core.BlockPos)origin);}
    public String chunkGeneratorClass(org.bukkit.World world){return ((org.bukkit.craftbukkit.v1_21_R6.CraftWorld)world).getHandle().getChunkSource().getGenerator().getClass().getName();}
    public Object waterOperation(String operation,Object... args){return WaterOperations.call(operation,args);}
    public Object packetOperation(String operation,Object... args){return GameplayPackets.call(operation,args);}
    public WornPose wornPose(org.bukkit.entity.LivingEntity entity){
        var living=(LivingEntity)entity(entity);var direction=living.getBedOrientation();
        int bed=direction==null?-1:switch(direction){case SOUTH->0;case WEST->1;case NORTH->2;case EAST->3;default->-1;};
        return new WornPose(living.getScale(),living.getFallFlyingTicks(),living.deathTime,bed,living.getEyeHeight(Pose.STANDING),living.getAttackAnim(1),living.swingingArm==net.minecraft.world.InteractionHand.OFF_HAND,!(living instanceof net.minecraft.world.entity.player.Player player)||player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.CAPE));
    }
    public org.bukkit.util.Vector knownMovement(Player player){var motion=((net.minecraft.server.level.ServerPlayer)entity(player)).getKnownMovement();return new org.bukkit.util.Vector(motion.x,motion.y,motion.z);}
    public boolean receivedMovement(Player player){try{var connection=((CraftPlayer)player).getHandle().connection;return RECEIVED.getBoolean(connection);}catch(IllegalAccessException failure){throw new IllegalStateException(failure);}}
    public float jumpPower(Player player){try{return (float)JUMP_POWER.invoke(entity(player));}catch(ReflectiveOperationException failure){throw new IllegalStateException(failure);}}
    public void entityMotion(Player player,int entityId,org.bukkit.util.Vector motion){((CraftPlayer)player).getHandle().connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(entityId,new Vec3(motion.getX(),motion.getY(),motion.getZ())));}
    public void sendViewRotation(Player player, float absoluteYaw, float absolutePitch, float deltaYaw, float deltaPitch) {
        var handle = ((CraftPlayer) player).getHandle();
        handle.connection.send(new net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket(deltaYaw, true, deltaPitch, true));
    }
    public boolean sonicDamage(org.bukkit.entity.LivingEntity target,org.bukkit.entity.LivingEntity source,float amount){var actor=(LivingEntity)entity(target);var cause=actor.level().damageSources().sonicBoom((LivingEntity)entity(source));return actor.hurtServer((ServerLevel)actor.level(),cause,amount);}
    public boolean projectileMayInteract(Object projectile, Object level, Object pos) {
        return ((net.minecraft.world.entity.projectile.Projectile) projectile).mayInteract((ServerLevel) level, (BlockPos) pos);
    }
    public boolean berryDamage(Object value){var actor=(net.minecraft.world.entity.Entity)value;var cause=actor.damageSources().sweetBerryBush();return actor.hurtServer((ServerLevel)actor.level(),cause,1f);}
    public void scheduleBlockTick(Object level,Object position,Object block,int delay){((net.minecraft.world.level.LevelAccessor)level).scheduleTick((BlockPos)position,(net.minecraft.world.level.block.Block)block,delay);}
    public void slowInBlock(Object entity,Object state){((net.minecraft.world.entity.Entity)entity).makeStuckInBlock((net.minecraft.world.level.block.state.BlockState)state,new Vec3(.8,.75,.8));}
    public Object entity(Entity entity){return ((CraftEntity)entity).getHandle();}
    public Entity bukkitEntity(Object entity){return ((net.minecraft.world.entity.Entity)entity).getBukkitEntity();}
    public Targeting targeting(Player viewer) {
        var player = ((CraftPlayer) viewer).getHandle();
        var vehicle = player.getRootVehicle();
        return new Targeting(player.blockInteractionRange(), player.entityInteractionRange(), candidate -> {
            if (!Bukkit.isOwnedByCurrentRegion(candidate)) return false;
            var entity = ((CraftEntity) candidate).getHandle();
            return entity.getRootVehicle() != vehicle && entity.isPickable() && !entity.isSpectator();
        });
    }
    public boolean wasDestroyed(Entity entity) {
        var reason = ((CraftEntity) entity).getHandle().getRemovalReason();
        return reason != null && reason.shouldDestroy();
    }
    public boolean wasDiscarded(Object nativeEntity) {
        return ((net.minecraft.world.entity.Entity) nativeEntity).getRemovalReason()
                == net.minecraft.world.entity.Entity.RemovalReason.DISCARDED;
    }
    public ItemStack finishUsingItem(org.bukkit.entity.LivingEntity actor, ItemStack item) {
        LivingEntity living = (LivingEntity) entity(actor);
        var single = CraftItemStack.asNMSCopy(item);
        return CraftItemStack.asCraftMirror(single.finishUsingItem(living.level(), living));
    }
    public void handleExtraItemsCreatedOnUse(org.bukkit.entity.LivingEntity actor, ItemStack remainder) {
        ((LivingEntity) entity(actor)).handleExtraItemsCreatedOnUse(CraftItemStack.asNMSCopy(remainder));
    }
    public java.util.List<Class<?>> inventoryMenuTypes() {
        return java.util.List.of(net.minecraft.world.inventory.AbstractContainerMenu.class,
                net.minecraft.world.inventory.AbstractFurnaceMenu.class,
                org.bukkit.craftbukkit.v1_21_R6.inventory.CraftContainer.class);
    }
    public FurnaceOutput furnaceOutput(Object menu) {
        if (!(menu instanceof net.minecraft.world.inventory.AbstractFurnaceMenu furnace)) return null;
        var output = furnace.getSlot(2);
        if (!(output.container instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)) return null;
        return new FurnaceOutput() {
            public org.bukkit.Location location() { return furnace.getBukkitView().getTopInventory().getLocation(); }
            public Object item() { return output.getItem(); }
            public void item(Object stack) { output.set((net.minecraft.world.item.ItemStack) stack); }
        };
    }
    public Object litBlockStateProperty(){return net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;}
    public Object heldItem(org.bukkit.entity.LivingEntity actor, org.bukkit.inventory.EquipmentSlot hand) {
        var side = switch (hand) {
            case HAND -> net.minecraft.world.InteractionHand.MAIN_HAND;
            case OFF_HAND -> net.minecraft.world.InteractionHand.OFF_HAND;
            default -> throw new IllegalArgumentException("Expected a hand, got " + hand);
        };
        return ((LivingEntity) entity(actor)).getItemInHand(side);
    }
    public boolean isUsingItem(Object actor, Object stack) {
        return ((LivingEntity) actor).getUseItem() == stack;
    }
    public void releaseUsingItem(org.bukkit.entity.LivingEntity actor) {
        ((LivingEntity) entity(actor)).releaseUsingItem();
    }
    public Object useItemOn(Object stack, Object useContext) {
        return ((net.minecraft.world.item.ItemStack) stack).useOn((net.minecraft.world.item.context.UseOnContext) useContext);
    }
    public ItemStack copyItem(Object stack){return CraftItemStack.asBukkitCopy((net.minecraft.world.item.ItemStack)stack);}
    public ItemStack mirrorItem(Object stack){return CraftItemStack.asCraftMirror((net.minecraft.world.item.ItemStack)stack);}
    public Object nativeItem(ItemStack stack){return CraftItemStack.asNMSCopy(stack);}
    private com.mojang.serialization.DynamicOps<Object> itemOps(){return net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JavaOps.INSTANCE,((org.bukkit.craftbukkit.v1_21_R6.CraftServer)Bukkit.getServer()).getServer().registryAccess());}
    public Object encodeItem(ItemStack item){return net.minecraft.world.item.ItemStack.CODEC.encodeStart(itemOps(),CraftItemStack.asNMSCopy(item)).getOrThrow();}
    public ItemStack decodeItem(Object encoded){return CraftItemStack.asBukkitCopy(net.minecraft.world.item.ItemStack.CODEC.parse(itemOps(),encoded).getOrThrow());}
    @SuppressWarnings("unchecked") private net.minecraft.core.component.DataComponentType<Object> componentType(String key){return (net.minecraft.core.component.DataComponentType<Object>)(Object)net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(net.minecraft.resources.ResourceLocation.parse(key));}
    public Object component(ItemStack item,String key){
        if(LegacyComponents.handles(key))return LegacyComponents.get(this,item,key);
        var nativeItem=CraftItemStack.asNMSCopy(item);var type=componentType(key);if(type==null)return LegacyComponents.get(this,item,key);
        Object value=nativeItem.get(type);return value==null?null:type.codec().encodeStart(itemOps(),value).getOrThrow();
    }
    public void component(ItemStack item,String key,Object value){
        if(key.equals("minecraft:consumable")&&value instanceof java.util.Map<?,?> data&&"trident".equals(data.get("animation"))){var copy=new java.util.LinkedHashMap<>((java.util.Map<String,Object>)data);copy.put("animation","spear");value=copy;}
        if(LegacyComponents.handles(key)){LegacyComponents.set(this,item,key,value);return;}
        var nativeItem=CraftItemStack.asNMSCopy(item);var type=componentType(key);if(type==null){LegacyComponents.set(this,item,key,value);return;}
        if(value==null)nativeItem.remove(type);else nativeItem.set(type,type.codec().parse(itemOps(),value).getOrThrow());
        item.setItemMeta(CraftItemStack.asBukkitCopy(nativeItem).getItemMeta());
    }
    public int itemId(ItemStack stack){var nativeStack=CraftItemStack.asNMSCopy(stack);return nativeStack.isEmpty()?-1:net.minecraft.world.item.Item.getId(nativeStack.getItem());}
    public Object commandSource(org.bukkit.command.CommandSender sender){return org.bukkit.craftbukkit.v1_21_R6.command.VanillaCommandWrapper.getListener(sender);}
    private static final java.lang.reflect.Field JUMPING,RECEIVED;
    private static final java.lang.reflect.Method JUMP_POWER;
    static{try{JUMPING=LivingEntity.class.getDeclaredField("jumping");JUMPING.setAccessible(true);JUMP_POWER=LivingEntity.class.getDeclaredMethod("getJumpPower");JUMP_POWER.setAccessible(true);RECEIVED=net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredField("receivedMovementThisTick");RECEIVED.setAccessible(true);}catch(ReflectiveOperationException failure){throw new ExceptionInInitializerError(failure);}}
    public boolean jumping(Player player){try{return JUMPING.getBoolean(entity(player));}catch(IllegalAccessException failure){throw new IllegalStateException(failure);}}
    public int entityTicks(Entity entity){return ((net.minecraft.world.entity.Entity)entity(entity)).tickCount;}
    public double randomDouble(Entity entity){return entity(entity) instanceof net.minecraft.world.entity.LivingEntity living ? living.getRandom().nextDouble() : java.util.concurrent.ThreadLocalRandom.current().nextDouble();}
    public ItemStack damageItem(ItemStack stack,org.bukkit.entity.LivingEntity actor,org.bukkit.inventory.EquipmentSlot slot,int amount){
        var copy=CraftItemStack.asNMSCopy(stack);copy.hurtAndBreak(amount,(LivingEntity)entity(actor),org.bukkit.craftbukkit.v1_21_R6.CraftEquipmentSlot.getNMS(slot));return CraftItemStack.asBukkitCopy(copy);
    }
    public void spellParticles(org.bukkit.Location location,int count,double spread,double speed){
        var world=((org.bukkit.craftbukkit.v1_21_R6.CraftWorld)location.getWorld()).getHandle();
        world.sendParticles(net.minecraft.core.particles.SpellParticleOption.create(net.minecraft.core.particles.ParticleTypes.EFFECT,0xFFFFFFFF,1f),location.getX(),location.getY(),location.getZ(),count,spread,spread,spread,speed);
    }
    public Entity mountWetSeat(Player player,double x,int y,double z,float yaw,double seatedFeetY){
        var rider=((CraftPlayer)player).getHandle();
        if(!(rider.level() instanceof ServerLevel level)||rider.isPassenger())return null;
        var seat=new WetSeat(level,y);seat.snapTo(x,y+seatedFeetY+.6,z,yaw,0);
        var entity=seat.getBukkitEntity();entity.setPersistent(false);
        if(!level.addFreshEntity(seat,CreatureSpawnEvent.SpawnReason.CUSTOM))return null;
        if(entity.addPassenger(player))return entity;
        seat.discard();return null;
    }
    public void beforeRemoveSeat(Entity entity){if(entity instanceof CraftEntity craft&&craft.getHandle() instanceof WetSeat)entity.eject();}
    private static final class WetSeat extends Display.ItemDisplay {
        private static final int[][] OFFSETS={{0,0},{1,0},{-1,0},{0,1},{0,-1}};
        private final double floorY;
        WetSeat(ServerLevel level,double floorY){super(EntityType.ITEM_DISPLAY,level);this.floorY=floorY;}
        @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider){
            var preferred=new Vec3(getX(),floorY+.6125,getZ());
            for(double rise:new double[]{0,.5,1})for(int[] offset:OFFSETS){
                var target=preferred.add(offset[0],rise,offset[1]);var box=rider.getDimensions(Pose.STANDING).makeBoundingBox(target);
                if(!ownedAndLoaded(box.minX,box.minZ,target.y)||!ownedAndLoaded(box.minX,box.maxZ,target.y)||!ownedAndLoaded(box.maxX,box.minZ,target.y)||!ownedAndLoaded(box.maxX,box.maxZ,target.y))continue;
                if(level().noCollision(rider,box))return target;
            }
            return preferred;
        }
        private boolean ownedAndLoaded(double x,double z,double y){var at=BlockPos.containing(x,y,z);return Bukkit.isOwnedByCurrentRegion(getBukkitEntity().getWorld(),at.getX()>>4,at.getZ()>>4)&&level().hasChunkAt(at);}
        @Override public void tick(){super.tick();if(tickCount>1&&getPassengers().isEmpty())discard();}
    }
}
