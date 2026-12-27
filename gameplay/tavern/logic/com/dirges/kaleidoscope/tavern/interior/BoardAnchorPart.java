package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import java.util.UUID;

/** Each physical half records the furniture identity; unloading never destroys its partner. */
public final class BoardAnchorPart extends BlockEntityController {
    private UUID owner;
    public BoardAnchorPart(BlockEntity entity){super(entity);}
    public UUID owner(){return owner;}
    public void attach(UUID value){owner=value;blockEntity.world.blockEntityChanged(blockEntity.pos);}
    @Override public void saveCustomData(CompoundTag data){if(owner!=null)data.putString("board_owner",owner.toString());}
    @Override public void loadCustomData(CompoundTag data){String value=data.getString("board_owner","");owner=value.isEmpty()?null:UUID.fromString(value);}
    @Override public void onLoad(){if(owner!=null)BoardAnchors.partLoaded(owner);}
    @Override public void onRemove(){if(owner!=null)BoardAnchors.removed(owner);}
}
