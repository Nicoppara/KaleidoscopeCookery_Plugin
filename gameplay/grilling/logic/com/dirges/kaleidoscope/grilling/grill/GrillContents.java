package com.dirges.kaleidoscope.grilling.grill;

import com.dirges.kaleidoscope.grilling.skewers.SkewerModelState;
import com.dirges.kaleidoscope.grilling.skewers.SkewerData;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.joml.Vector3f;
import java.util.*;

/** Only animated poses change each tick; ingredient decoding and model metadata are cached separately. */
public final class GrillContents {
    public final ItemDisplaySlots display;
    private final KaleidoscopeGrillingPlugin plugin;
    private final long position;
    private final ItemStack[] snapshots=new ItemStack[3];
    private final Item[] models=new Item[3];
    private final boolean[] skewerGeometry=new boolean[3];
    private int observed=-1,modelPhase=-1,modelStage=-1;
    private final float[] heights = new float[3];
    private long started=GrillDisplayLayout.NO_ANIMATION,generation=-1,cookingGeneration=-1;
    private boolean dirty=true,wasMoving,reported;
    public GrillContents(KaleidoscopeGrillingPlugin plugin,BlockPos pos){this.plugin=plugin;position=pos.asLong();display=new ItemDisplaySlots(plugin,pos,3,1);}
    public void invalidate(){dirty=true;}
    public void load(){observed=-1;started=GrillDisplayLayout.NO_ANIMATION;generation=-1;dirty=true;display.activate();}
    public void unload(){display.deactivate();Arrays.fill(snapshots,null);Arrays.fill(models,null);dirty=true;}
    public void render(List<ItemStack> inputs, int occupied, int phase, int flips, Direction facing) {
        if (!dirty && !wasMoving && observed == flips && generation == plugin.contentGeneration()
                && cookingGeneration == com.dirges.kaleidoscope.grilling.skewers.SkewerCompatApi.cookingGeneration()) return;
        render(inputs, occupied, phase, flips, facing, System.nanoTime());
    }

    public void render(List<ItemStack> inputs,int occupied,int phase,int flips,Direction facing,long now) {
        if(observed<0)observed=flips;else if(observed!=flips){observed=flips;started=now;GrillDisplayLayout.sampleHeights(position, flips, heights);}
        long cookingVersion=com.dirges.kaleidoscope.grilling.skewers.SkewerCompatApi.cookingGeneration();
        float progress=GrillDisplayLayout.progress(started,now);boolean moving=flips>0&&progress<1;boolean changed=generation!=plugin.contentGeneration()||cookingGeneration!=cookingVersion;
        if(!dirty&&!changed&&!moving&&!wasMoving)return;
        if(!dirty&&!changed&&moving&&!display.hasViewers())return;
        int stage=SkewerModelState.stage(phase,flips);
        if(dirty||changed||modelPhase!=phase||modelStage!=stage) {
            for(int slot=0;slot<3;slot++) {
                int index=GrillSlots.index(occupied,slot);ItemStack input=index<0?null:inputs.get(index);
                if(input==null||input.isEmpty()){snapshots[slot]=null;models[slot]=null;continue;}
                if(changed||modelPhase!=phase||modelStage!=stage||snapshots[slot]==null||!snapshots[slot].equals(input)) {
                    snapshots[slot]=input.clone();skewerGeometry[slot]=SkewerData.secret(input)||plugin.skewers().skewer(input);
                    try{models[slot]=plugin.skewerVisuals().display(input,phase,flips);}catch(RuntimeException invalid){models[slot]=null;if(!reported){reported=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid grill visual retained at "+position,invalid);}}
                }
            }
        }
        var frame=new ArrayList<ItemDisplaySlots.Draw>(3);
        for(int slot=0;slot<3;slot++) {
            if(models[slot]==null||models[slot].isEmpty()){frame.add(null);continue;}
            var pose=GrillDisplayLayout.pose(facing,slot,flips,progress,heights[slot],skewerGeometry[slot]);
            frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(models[slot],new Vector3f(1),pose.rotation(),pose.context(),-1),pose.translation()));
        }
        display.publish(frame);dirty=false;wasMoving=moving;generation=plugin.contentGeneration();cookingGeneration=cookingVersion;modelPhase=phase;modelStage=stage;
    }
}
