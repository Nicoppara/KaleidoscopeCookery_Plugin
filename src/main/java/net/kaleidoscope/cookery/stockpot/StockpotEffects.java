package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.render.CookeryEffect;

final class StockpotEffects {
    static final CookeryEffect LID_OPEN = new CookeryEffect("minecraft:block.iron_trapdoor.open", .42f, 1.2f, null, 0, 0, .46);
    static final CookeryEffect LID_CLOSE = new CookeryEffect("minecraft:block.iron_trapdoor.close", .48f, 1.12f, null, 0, 0, .46);
    static final CookeryEffect WATER_IN = new CookeryEffect("minecraft:item.bucket.empty", .60f, 1.08f, CookeryEffect.Particles.INSTANCE.splash(), 7, .13f, .42);
    static final CookeryEffect LAVA_IN = new CookeryEffect("minecraft:item.bucket.empty_lava", .62f, 1.10f, CookeryEffect.Particles.INSTANCE.lava(), 3, .08f, .43);
    static final CookeryEffect WATER_OUT = new CookeryEffect("minecraft:item.bucket.fill", .56f, 1.02f, null, 0, 0, .42);
    static final CookeryEffect LAVA_OUT = new CookeryEffect("minecraft:item.bucket.fill_lava", .56f, 1.02f, null, 0, 0, .42);
    static final CookeryEffect FOOD_WATER = new CookeryEffect("minecraft:entity.fish.swim", .67f, 1.32f, CookeryEffect.Particles.INSTANCE.splash(), 5, .08f, .44);
    static final CookeryEffect FOOD_LAVA = new CookeryEffect("minecraft:block.lava.pop", .44f, 1.24f, CookeryEffect.Particles.INSTANCE.lava(), 2, .07f, .44);
    static final CookeryEffect SIMMER = new CookeryEffect("kaleidoscopecookery:block.stockpot", .61f, 1.0f, CookeryEffect.Particles.INSTANCE.whiteSmoke(), 3, .12f, .60);
    static final CookeryEffect READY = new CookeryEffect("minecraft:block.brewing_stand.brew", .56f, 1.18f, CookeryEffect.Particles.INSTANCE.whiteSmoke(), 5, .12f, .58);
    static final CookeryEffect SERVE = new CookeryEffect("minecraft:item.bottle.fill", .62f, 1.02f, null, 0, 0, .43);

    private StockpotEffects() {}
}
