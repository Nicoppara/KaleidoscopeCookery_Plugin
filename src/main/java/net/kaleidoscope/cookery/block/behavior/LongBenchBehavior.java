package net.kaleidoscope.cookery.block.behavior;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorFactory;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.bukkit.World;
import org.bukkit.util.NumberConversions;

public final class LongBenchBehavior extends FurnitureBehaviorTemplate {
    public static final FurnitureBehaviorFactory<LongBenchBehavior> FACTORY = LongBenchBehavior::new;

    private record Position(UUID world, int x, int y, int z) {
        Position offset(int dx, int dz) {
            return new Position(world, x + dx, y, z + dz);
        }
    }

    private static final ConcurrentHashMap<Position, Bench> LOADED = new ConcurrentHashMap<>();

    private LongBenchBehavior(FurnitureDefinition furniture, ConfigSection section) {
        super(furniture);
    }

    @Override
    public FurnitureController createController(Furniture furniture) {
        return new Bench(furniture);
    }

    private static final class Bench extends FurnitureController {
        private Position pos;
        private int dx;
        private int dz;
        private final int tickOffset;

        Bench(Furniture furniture) {
            super(furniture);
            tickOffset = Math.floorMod(furniture.metaDataEntityId, 20);
        }

        @Override
        public void onLoad() {
            var location = furniture().position();
            var world = (World) location.world().platformWorld();
            pos = new Position(world.getUID(), NumberConversions.floor(location.x),
                    NumberConversions.floor(location.y), NumberConversions.floor(location.z));
            double yaw = Math.toRadians(location.yRot());
            dx = (int) Math.round(Math.cos(yaw));
            dz = (int) Math.round(Math.sin(yaw));
            LOADED.put(pos, this);
        }

        @Override
        public void onPlace(Player player) {
            onLoad();
            updateEnds();
        }

        @Override
        public void onUnload() {
            if (pos != null) LOADED.remove(pos, this);
        }

        @Override
        public void postRemove(Player player) {
            onUnload();
        }

        @Override
        public <T extends FurnitureController> FurnitureTicker<T> createFurnitureTicker() {
            return createTickerHelper((furniture, controller) -> {
                World world = (World) furniture.position().world().platformWorld();
                if ((world.getFullTime() + tickOffset) % 20 == 0) updateEnds();
            });
        }

        private boolean connects(Position neighbor) {
            Bench other = LOADED.get(neighbor);
            return other != null && Math.abs(dx) == Math.abs(other.dx);
        }

        private void updateEnds() {
            if (pos == null) return;
            boolean left = connects(pos.offset(-dx, -dz));
            boolean right = connects(pos.offset(dx, dz));
            String variant = left ? (right ? "middle" : "left") : (right ? "right" : "ground");
            if (!furniture().currentVariant().name().equals(variant)) furniture().setVariant(variant);
        }
    }
}
