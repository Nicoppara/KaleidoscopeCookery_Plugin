package com.dirges.kaleidoscope.tavern.interior;

import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Direction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class PendantLampOrientationTest {
    @Test void worldLiquorUsesOnlyAxis() {
        Property<String> axis = mock(Property.class);
        var orientation = new PendantLampBehavior.Orientation(null, axis);
        var state = mock(ImmutableBlockState.class);
        for (var direction : new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}) {
            String key = direction == Direction.EAST || direction == Direction.WEST ? "x" : "z";
            when(state.with(axis,key)).thenReturn(state);
            when(state.get(axis)).thenReturn(key);
            assertSame(state, orientation.write(state,direction));
            assertEquals(direction.axis(), orientation.read(state).axis());
            reset(state);
        }
    }

    @Test void tavernPreservesExactFacing() {
        Property<Direction> facing = mock(Property.class);
        var orientation = new PendantLampBehavior.Orientation(facing,null);
        var state = mock(ImmutableBlockState.class);
        when(state.with(facing,Direction.WEST)).thenReturn(state);
        when(state.get(facing)).thenReturn(Direction.WEST);
        assertSame(state, orientation.write(state,Direction.WEST));
        assertEquals(Direction.WEST, orientation.read(state));
    }
}
