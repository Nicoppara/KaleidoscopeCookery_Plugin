package com.dirges.kaleidoscope.tavern.interior;

import java.util.Locale;

enum IncenseSprite {
    SAKURA(0, 0, 1), PINE(1, 8, 3), GINKGO(2, 11, 1), SPORE(3, 3, 1),
    CATNIP(4, 12, 1), SNOW(5, 13, 2), BUTTERFLY(6, 15, 3), FIREFLY(7, 18, 1);

    final int small, large, frames;
    IncenseSprite(int small, int large, int frames) {
        this.small = small;
        this.large = large;
        this.frames = frames;
    }

    static IncenseSprite from(String name) {
        String style = name.replace("_incense", "").toUpperCase(Locale.ROOT);
        for (var sprite : values()) if (sprite.name().equals(style)) return sprite;
        return SAKURA;
    }

    int frame(int seed, int age) {
        return large + (this == BUTTERFLY ? age / 5 : seed) % frames;
    }

    int opacity(int age, int life, boolean ambient) {
        double fade = Math.min(1, (life - age) / 10.0);
        if (ambient && this == FIREFLY) fade *= .6 + .4 * Math.cos(age * .3);
        return (int) (255 * fade);
    }
}
