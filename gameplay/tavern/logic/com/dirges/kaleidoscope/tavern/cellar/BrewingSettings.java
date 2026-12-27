package com.dirges.kaleidoscope.tavern.cellar;

import java.util.function.Function;

/** Immutable per-plugin settings. A filled barrel and an in-flight shake keep their own snapshot. */
public record BrewingSettings(Barrel barrel, Shaker shaker) {
    public static final BrewingSettings DEFAULT = new BrewingSettings(new Barrel(4000, 6, 97),
            new Shaker(4, 3, 19, 69, 89, 99, 111, 1.2));

    public record Barrel(int capacityMb, int maxQuality, int checkInterval) {
        public Barrel {
            if (capacityMb < 1000 || capacityMb > 64000 || capacityMb % 1000 != 0)
                throw new IllegalArgumentException("brewing.capacity-mb: expected whole buckets (1000..64000)");
            range("brewing.max-quality", maxQuality, 1, 6);
            range("brewing.check-interval-ticks", checkInterval, 1, 1200);
        }
    }

    public record Shaker(int minimumQuality, int minimumIngredients, int minimumTicks, int signatureStart,
                         int recipeStart, int recipeEnd, int autoRelease, double durationMultiplier) {
        public Shaker {
            range("shaker.minimum-quality", minimumQuality, 0, 6);
            range("shaker.minimum-ingredients", minimumIngredients, 1, 3);
            if (!(1 <= minimumTicks && minimumTicks < signatureStart && signatureStart < recipeStart
                    && recipeStart < recipeEnd && recipeEnd < autoRelease && autoRelease <= 1200))
                throw new IllegalArgumentException("shaker: expected 1 <= minimum < signature-start < recipe-start < recipe-end < auto-release <= 1200 ticks");
            if (!Double.isFinite(durationMultiplier) || durationMultiplier < 0.1 || durationMultiplier > 10)
                throw new IllegalArgumentException("shaker.signature-duration-multiplier: expected 0.1..10");
        }

        // Only replace the standard base-wine threshold. Potions and custom tiers keep their own rules.
        public int requiredQuality(int configured) {
            return configured == DEFAULT.shaker.minimumQuality ? minimumQuality : configured;
        }

        /** The font and enhanced overlay have fixed artwork. Map each timing window separately. */
        public int hudTick(int ticks) {
            if (ticks <= 0) return 0;
            Shaker art = DEFAULT.shaker;
            if (this == art) return Math.min(ticks, autoRelease);
            if (ticks < minimumTicks) return ticks * art.minimumTicks / minimumTicks;
            if (ticks < signatureStart) return map(ticks, minimumTicks, signatureStart, art.minimumTicks, art.signatureStart);
            if (ticks < recipeStart) return map(ticks, signatureStart, recipeStart, art.signatureStart, art.recipeStart);
            if (ticks < recipeEnd) return map(ticks, recipeStart, recipeEnd, art.recipeStart, art.recipeEnd);
            if (ticks < autoRelease) return map(ticks, recipeEnd, autoRelease, art.recipeEnd, art.autoRelease);
            return art.autoRelease;
        }

        private static int map(int tick, int start, int end, int left, int right) {
            return left + (tick - start) * (right - left) / (end - start);
        }
    }

    public static BrewingSettings read(Function<String, Object> get) {
        var barrel = new Section(get, "brewing.").barrel(DEFAULT.barrel);
        var shaker = new Section(get, "shaker.").shaker(DEFAULT.shaker);
        if (barrel == DEFAULT.barrel && shaker == DEFAULT.shaker) return DEFAULT;
        return new BrewingSettings(barrel, shaker);
    }

    private record Section(Function<String, Object> source, String prefix) {
        Barrel barrel(Barrel base) {
            var result = new Barrel(integer("capacity-mb", base.capacityMb),
                    integer("max-quality", base.maxQuality), integer("check-interval-ticks", base.checkInterval));
            return result.equals(base) ? base : result;
        }

        Shaker shaker(Shaker base) {
            var result = new Shaker(integer("minimum-quality", base.minimumQuality),
                    integer("minimum-ingredients", base.minimumIngredients),
                    integer("minimum-ticks", base.minimumTicks),
                    integer("signature-start-ticks", base.signatureStart),
                    integer("recipe-start-ticks", base.recipeStart),
                    integer("recipe-end-ticks", base.recipeEnd),
                    integer("auto-release-ticks", base.autoRelease),
                    number("signature-duration-multiplier", base.durationMultiplier));
            return result.equals(base) ? base : result;
        }

        double number(String key, double fallback) {
            String path = prefix + key;
            Object value = source.apply(path);
            if (value == null) return fallback;
            if (value instanceof Number n && Double.isFinite(n.doubleValue())) return n.doubleValue();
            throw new IllegalArgumentException(path + ": expected a finite number");
        }

        int integer(String key, int fallback) {
            double value = number(key, fallback);
            if (value != (int) value) throw new IllegalArgumentException(prefix + key + ": expected an integer");
            return (int) value;
        }
    }

    private static void range(String path, int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException(path + ": expected " + min + ".." + max);
    }
}
