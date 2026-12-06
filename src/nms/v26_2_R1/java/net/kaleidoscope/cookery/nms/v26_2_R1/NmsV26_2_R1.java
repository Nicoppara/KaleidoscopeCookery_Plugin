package net.kaleidoscope.cookery.nms.v26_2_R1;

import net.kaleidoscope.cookery.nms.NmsBridge;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSpectatorActionPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.Entity;

public final class NmsV26_2_R1 implements NmsBridge {
    @Override
    public Object litBlockStateProperty() {
        return BlockStateProperties.LIT;
    }

    @Override
    public Object bukkitEntity(Object nmsEntity) {
        if (nmsEntity instanceof net.minecraft.world.entity.Entity entity) {
            return entity.getBukkitEntity();
        }
        return null;
    }

    @Override
    public Object nmsHandle(Entity entity) {
        if (entity instanceof CraftEntity craftEntity) {
            return craftEntity.getHandle();
        }
        return null;
    }

    @Override
    public java.nio.file.Path dataPacksDirectory() {
        return net.minecraft.server.MinecraftServer.getServer()
                .getWorldPath(net.minecraft.world.level.storage.LevelResource.DATAPACK_DIR);
    }

    @Override
    public java.io.InputStream villagePool(String path) throws java.io.IOException {
        var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", path);
        return NmsBridge.villagePoolSource(net.minecraft.server.MinecraftServer.getServer(), id);
    }

    @Override
    public boolean rainingAt(Object level, int x, int y, int z) {
        return ((net.minecraft.world.level.Level) level).isRainingAt(new net.minecraft.core.BlockPos(x, y, z));
    }

    @Override
    public void notifyComparators(Object world, int x, int y, int z) {
        var level = (net.minecraft.world.level.Level) world;
        var pos = new net.minecraft.core.BlockPos(x, y, z);
        level.updateNeighbourForOutputSignal(pos, level.getBlockState(pos).getBlock());
    }

    @Override
    public Object finishFood(Object singleItem, org.bukkit.entity.Player player) {
        var living = (net.minecraft.world.entity.LivingEntity) nmsHandle(player);
        return ((net.minecraft.world.item.ItemStack) singleItem).finishUsingItem(living.level(), living);
    }

    @Override
    public boolean isSpectatePacket(Object packet) {
        return packet instanceof ServerboundTeleportToEntityPacket
                || packet instanceof ServerboundSpectatorActionPacket;
    }

    @Override
    public boolean isPerformRespawnPacket(Object packet) {
        return packet instanceof ServerboundClientCommandPacket command
                && command.getAction() == ServerboundClientCommandPacket.Action.PERFORM_RESPAWN;
    }
}
