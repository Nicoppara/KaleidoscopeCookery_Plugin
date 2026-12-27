package net.kaleidoscope.lib.gameplayadapter;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;

abstract class OilFluid extends WaterFluid {
    OilFluid source,flowing;Item bucket;
    Map<FluidState,BlockState> blocks=Map.of();
    public Fluid getSource(){return source;}
    public Fluid getFlowing(){return flowing;}
    public Item getBucket(){return bucket;}
    public boolean isSame(Fluid other){return other==source||other==flowing;}
    public boolean canBeReplacedWith(FluidState state,BlockGetter world,BlockPos pos,Fluid other,Direction direction){return direction==Direction.DOWN&&!isSame(other);}
    public BlockState createLegacyBlock(FluidState state){var block=blocks.get(state);if(block==null)throw new IllegalStateException("Oil states are not bound");return block;}
    @Override protected boolean canConvertToSource(net.minecraft.server.level.ServerLevel world){return false;}
    public void animateTick(Level level,BlockPos pos,FluidState state,net.minecraft.util.RandomSource random) { }
    protected void entityInside(Level world,BlockPos pos,net.minecraft.world.entity.Entity entity,net.minecraft.world.entity.InsideBlockEffectApplier effects) { }
    public net.minecraft.core.particles.ParticleOptions getDripParticle(){return null;}
    protected float getExplosionResistance(){return 1;}
    public Optional<SoundEvent> getPickupSound(){return Optional.empty();}
    public int getTickDelay(LevelReader level){return 5;}
    public int getDropOff(LevelReader level){return 1;}
    public int getSlopeFindDistance(LevelReader level){return 4;}
    static Map<String,Object> create(){
        var source=new Source();var flowing=new Flowing();source.source=source;source.flowing=flowing;flowing.source=source;flowing.flowing=flowing;return Map.of("source",source,"flowing",flowing);
    }
    static void bind(Object rawSource,Object rawFlowing,Object rawBucket,Object[] states){
        var source=(OilFluid)rawSource;var flowing=(OilFluid)rawFlowing;
        if(states.length!=16||Arrays.stream(states).anyMatch(value->!(value instanceof BlockState)))throw new IllegalArgumentException("Expected 16 oil block states");
        var blocks=new IdentityHashMap<FluidState,BlockState>();
        for(var fluid:List.of(source,flowing))for(var state:fluid.getStateDefinition().getPossibleStates())blocks.put(state,(BlockState)states[getLegacyLevel(state)]);
        source.blocks=flowing.blocks=Map.copyOf(blocks);source.bucket=flowing.bucket=(Item)rawBucket;
    }
    private static final class Source extends OilFluid {
        public boolean isSource(FluidState state){return true;}
        public int getAmount(FluidState state){return 8;}
    }
    private static final class Flowing extends OilFluid {
        protected void createFluidStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Fluid,FluidState> builder){super.createFluidStateDefinition(builder);builder.add(LEVEL);}
        public boolean isSource(FluidState state){return false;}
        public int getAmount(FluidState state){return state.getValue(LEVEL);}
    }
}
