package net.kaleidoscope.cookery.basin;

import net.kaleidoscope.cookery.render.CookeryEffect;

final class BasinEffects {
    static final CookeryEffect TAP = new CookeryEffect("minecraft:block.lantern.break", .65f, .9f, null, 0, 0, .32);
    static final CookeryEffect REST = new CookeryEffect("minecraft:block.decorated_pot.step", .60f, .78f, null, 0, 0, .20);
    static final CookeryEffect OIL_IN = new CookeryEffect("minecraft:block.honey_block.break", .68f, .82f, null, 0, 0, .18);
    static final CookeryEffect OIL_OUT = new CookeryEffect("minecraft:block.honey_block.break", .60f, 1.2f, null, 0, 0, .18);

    private BasinEffects() {}
}
