package com.dirges.kaleidoscope.tavern.mixology;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;

/** A single CE furniture display, centred at Y + 0.5. Frame zero is the full-height item. */
public final class ShakerElement {
    private static final Key IDLE=Key.of("show:kaleidoscope_tavern/shaker/idle");
    private static final Key SHAKER=Key.of("kaleidoscope_tavern:shaker");
    private static final Key[] PUT = new Key[(int)Math.ceil(ShakerTransform.DURATION)];
    static {
        for (int tick = 1; tick < PUT.length; tick++) PUT[tick] = Key.of("show:kaleidoscope_tavern/shaker/put_" + tick);
    }
    public static Item emptyShaker() { return Item.byId(SHAKER); }
    private ShakerElement() {}

    public static Item frame(long age) {
        if(age>0 && age<ShakerTransform.DURATION){
            Item frame=Item.byId(PUT[(int)age]);
            if(frame!=null)return frame;
        }
        Item idle = Item.byId(IDLE);
        return idle != null ? idle : emptyShaker();
    }
}
