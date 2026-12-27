package net.kaleidoscope.lib.api.nativebridge;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Small typed native operations, implemented once per Minecraft revision. */
public interface GameplayNativeBridge {
    record StructureBounds(org.bukkit.World world,int minX,int minY,int minZ,int maxX,int maxY,int maxZ) { }
    default StructureBounds fortressBounds(Object region,int chunkX,int chunkZ,org.bukkit.generator.structure.Structure structure){throw new UnsupportedOperationException("Native structure bounds unavailable");}
    default Object configuredFeatureRegistry(){throw new UnsupportedOperationException("Configured feature registry unavailable");}
    String revision();
    default boolean usesFeaturePlacer() {
        return switch (revision()) {
            case "v26_3", "v26_4" -> true;
            default -> false;
        };
    }
    default boolean unifiedFluids() { return revision().equals("v26_4"); }
    default NativeBridge registries(org.bukkit.plugin.Plugin host){throw new UnsupportedOperationException("Native registry bridge unavailable");}
    Object entity(Entity entity);
    Entity bukkitEntity(Object entity);
    /** One ray trace on the viewer's region. The filter excludes spectators and the viewer's vehicle. */
    record Targeting(double blockRange, double entityRange, java.util.function.Predicate<Entity> pickable) {}
    Targeting targeting(Player viewer);
    /** True for destructive removals only. Unloading or changing dimensions preserves anchors. */
    boolean wasDestroyed(Entity entity);
    /** Inspect the same native entity captured before CE removed its furniture. */
    boolean wasDiscarded(Object nativeEntity);
    /** Runs vanilla item completion on a copy. The caller owns debiting the original and returning the remainder. */
    ItemStack finishUsingItem(org.bukkit.entity.LivingEntity actor, ItemStack item);
    void handleExtraItemsCreatedOnUse(org.bukkit.entity.LivingEntity actor, ItemStack remainder);
    /** Native references are required for detecting a hand replacement during callbacks. */
    Object heldItem(org.bukkit.entity.LivingEntity actor, org.bukkit.inventory.EquipmentSlot hand);
    boolean isUsingItem(Object actor, Object stack);
    /** Release the current use as if the player let go, including the server's release event. */
    void releaseUsingItem(org.bukkit.entity.LivingEntity actor);
    Object useItemOn(Object stack, Object useContext);
    /** A real furnace result slot. Retain the stack identity across the inventory transaction. */
    interface FurnaceOutput {
        org.bukkit.Location location();
        Object item();
        void item(Object stack);
    }
    FurnaceOutput furnaceOutput(Object menu);
    java.util.List<Class<?>> inventoryMenuTypes();
    Object litBlockStateProperty();
    ItemStack copyItem(Object stack);
    ItemStack mirrorItem(Object stack);
    Object nativeItem(ItemStack stack);
    Object encodeItem(ItemStack item);
    ItemStack decodeItem(Object encoded);
    Object component(ItemStack item,String key);
    void component(ItemStack item,String key,Object value);
    java.util.Map<String,Object> createOilFluids();
    void bindOilFluids(Object source,Object flowing,Object bucket,Object[] states);
    byte[] legacyOilRuntimeBytecode();
    Object treeDefinition(Object configuredFeature);
    Object treeFrame(Object feature,Object[] arguments);
    boolean placeFeature(Object context,Object placed,Object random,Object origin);
    /** The generator was replaced by FeaturePlacer in 26.3. */
    default boolean placeFeature(Object level, Object generatorOrPlacer, Object placed, Object random, Object origin) {
        Object context = usesFeaturePlacer() ? generatorOrPlacer : new Object[]{level, generatorOrPlacer};
        return placeFeature(context, placed, random, origin);
    }
    String chunkGeneratorClass(org.bukkit.World world);
    Object waterOperation(String operation,Object... args);
    Object packetOperation(String operation,Object... args);
    record WornPose(float scale,int flightTicks,int deathTicks,int bedDirection,float eyeHeight,float swing,boolean offHand,boolean cape) { }
    WornPose wornPose(org.bukkit.entity.LivingEntity entity);
    org.bukkit.util.Vector knownMovement(Player player);
    boolean receivedMovement(Player player);
    float jumpPower(Player player);
    void entityMotion(Player viewer,int entityId,org.bukkit.util.Vector motion);
    /** 1.21.2–1.21.8 require absolute rotation, newer clients support relative angles. */
    void sendViewRotation(Player player, float absoluteYaw, float absolutePitch, float deltaYaw, float deltaPitch);
    default void sendViewYaw(Player player, float absoluteYaw, float deltaYaw) {
        sendViewRotation(player, absoluteYaw, player.getPitch(), deltaYaw, 0f);
    }
    boolean sonicDamage(org.bukkit.entity.LivingEntity target,org.bukkit.entity.LivingEntity source,float amount);
    boolean berryDamage(Object entity);
    boolean projectileMayInteract(Object projectile, Object level, Object pos);
    void scheduleBlockTick(Object level,Object position,Object block,int delay);
    void slowInBlock(Object entity,Object state);
    int itemId(ItemStack stack);
    Object commandSource(org.bukkit.command.CommandSender sender);
    boolean jumping(Player player);
    int entityTicks(Entity entity);
    double randomDouble(Entity entity);
    ItemStack damageItem(ItemStack stack,org.bukkit.entity.LivingEntity actor,org.bukkit.inventory.EquipmentSlot slot,int amount);
    void spellParticles(org.bukkit.Location location,int count,double spread,double speed);
    Entity mountWetSeat(Player player,double x,int y,double z,float yaw,double seatedFeetY);
    void beforeRemoveSeat(Entity entity);
}
