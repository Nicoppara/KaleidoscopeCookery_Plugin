package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

enum MillstoneAnimal {
    DONKEY("donkey", 6, true),
    MULE("mule", 5, true),
    HORSE("horse", 12, false);

    final Key egg;
    final int ticksPerTurn;
    final boolean canCarryChest;

    MillstoneAnimal(String name, int seconds, boolean canCarryChest) {
        egg = Key.of("minecraft:" + name + "_spawn_egg");
        ticksPerTurn = seconds * 20;
        this.canCarryChest = canCarryChest;
    }

    static MillstoneAnimal forEgg(Key key) {
        if (DONKEY.egg.equals(key)) return DONKEY;
        if (MULE.egg.equals(key)) return MULE;
        return HORSE.egg.equals(key) ? HORSE : null;
    }

    Object entityType() {
        return switch (this) {
            case DONKEY -> Types.INSTANCE.donkey();
            case MULE -> Types.INSTANCE.mule();
            case HORSE -> Types.INSTANCE.horse();
        };
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.EntityTypes")
    public interface Types {
        Types INSTANCE = ASMProxyFactory.create(Types.class);

        @FieldGetter(name = "DONKEY", isStatic = true)
        Object donkey();

        @FieldGetter(name = "MULE", isStatic = true)
        Object mule();

        @FieldGetter(name = "HORSE", isStatic = true)
        Object horse();
    }
}
