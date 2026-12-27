package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import java.util.List;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BottleStoragePowerTest {
    @Test @SuppressWarnings("unchecked")
    void worldLiquorPlacementKeepsFacingAndConnectionWithoutWritingANullProperty() {
        var definition = mock(BlockDefinition.class);
        var config = mock(ConfigSection.class);
        when(config.getNonNullIdentifier("item_profile")).thenReturn(Key.of("kaleidoscope_world_liquor:cellar_cabinet"));
        Property<Direction> facing = mock(Property.class);
        Property<String> position = mock(Property.class);
        when(facing.valueClass()).thenReturn(Direction.class);
        when(position.valueClass()).thenReturn(String.class);
        when(position.possibleValues()).thenReturn(List.of("single", "left", "middle", "right"));
        doReturn(facing).when(definition).getProperty("facing");
        doReturn(position).when(definition).getProperty("position");
        var behavior = new CellarCabinetBehavior(definition, mock(KaleidoscopeTavernPlugin.class), config);
        var context = mock(BlockPlaceContext.class);
        var world = mock(World.class);
        when(world.platformWorld()).thenReturn(mock(org.bukkit.World.class));
        when(context.getLevel()).thenReturn(world);
        when(context.getClickedPos()).thenReturn(new BlockPos(0, 70, 0));
        when(context.getHorizontalDirection()).thenReturn(Direction.SOUTH);
        var start = mock(ImmutableBlockState.class);
        var oriented = mock(ImmutableBlockState.class);
        var connected = mock(ImmutableBlockState.class);
        when(start.with(facing, Direction.NORTH)).thenReturn(oriented);
        when(oriented.with(position, "single")).thenReturn(connected);
        assertSame(connected, behavior.updateStateForPlacement(context, start));
        verify(connected).getProperty("powered");
        verifyNoMoreInteractions(connected);
    }

    @Test void woodenCabinetRemembersPowerWithoutAddingBlockStates() {
        var cabinet = mock(ImmutableBlockState.class);
        assertSame(cabinet, BottleStoragePower.place(cabinet, () -> fail("No powered property")));
        var power = new BottleStoragePower();
        power.load(new CompoundTag());
        assertTrue(power.current(cabinet, () -> true));
        assertFalse(CellarLayout.rising(power.current(cabinet, () -> fail()), true));

        var data = new CompoundTag();
        power.save(data);
        assertTrue(data.getBoolean("powered", false));
        var restored = new BottleStoragePower();
        restored.load(data);
        assertTrue(restored.current(cabinet, () -> fail("Must preserve a stored signal")));
        assertTrue(restored.set(cabinet, false, state -> fail("A compact cabinet cannot write a powered state")));
        assertTrue(CellarLayout.rising(restored.current(cabinet, () -> fail()), true));
        assertTrue(restored.set(cabinet, true, state -> fail()));
        assertFalse(CellarLayout.rising(restored.current(cabinet, () -> fail()), true));
        verify(cabinet, atLeastOnce()).getProperty("powered");
        verifyNoMoreInteractions(cabinet);
    }

    @Test @SuppressWarnings("unchecked")
    void tavernCabinetAndRacksStillUseTheirPoweredBlockState() {
        Property<Boolean> key = mock(Property.class);
        var off = mock(ImmutableBlockState.class);
        var on = mock(ImmutableBlockState.class);
        when(off.<Boolean>getProperty("powered")).thenReturn(key);
        when(on.<Boolean>getProperty("powered")).thenReturn(key);
        when(off.with(key, true)).thenReturn(on);
        when(on.get(key)).thenReturn(true);
        when(off.get(key)).thenReturn(false);
        var power = new BottleStoragePower();
        assertSame(on, BottleStoragePower.place(off, () -> true));
        assertTrue(power.current(on, () -> fail()));
        assertFalse(power.set(off, true, next -> false));
        assertFalse(power.current(off, () -> fail()));
        assertTrue(power.set(off, true, next -> next == on));
        var data = new CompoundTag();
        power.save(data);
        assertFalse(data.containsKey("powered"));
    }
}
