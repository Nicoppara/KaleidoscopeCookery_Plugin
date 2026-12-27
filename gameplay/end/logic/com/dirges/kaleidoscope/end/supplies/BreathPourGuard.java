package com.dirges.kaleidoscope.end.supplies;

import org.bukkit.inventory.EquipmentSlot;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Suppresses the companion air-use packet in the actor tick that already settled a pour. */
public final class BreathPourGuard {

    private record Pour(UUID world, int selectedSlot, int actorTick) { }
    private final java.util.EnumMap<EquipmentSlot, ConcurrentMap<UUID, Pour>> hands =
            new java.util.EnumMap<>(EquipmentSlot.class);

    public BreathPourGuard() {
        for (EquipmentSlot slot : EquipmentSlot.values()) hands.put(slot, new ConcurrentHashMap<>());
    }

    public void settled(UUID actor, UUID world, EquipmentSlot hand, int selectedSlot, int actorTick) {
        hands.get(hand).put(actor, new Pour(world, selectedSlot, actorTick));
    }

    public boolean suppress(UUID actor, UUID world, EquipmentSlot hand, int selectedSlot, int actorTick) {
        var recent = hands.get(hand);
        var previous = recent.get(actor);
        if (previous == null) return false;
        if (!previous.world.equals(world) || previous.actorTick != actorTick) {
            recent.remove(actor, previous);
            return false;
        }
        return previous.selectedSlot == selectedSlot;
    }

    public void departed(UUID actor) {
        hands.get(EquipmentSlot.HAND).remove(actor);
        hands.get(EquipmentSlot.OFF_HAND).remove(actor);
    }

    public void unloaded(UUID world) {
        hands.values().forEach(entries -> entries.values().removeIf(pour -> pour.world.equals(world)));
    }

    public void clear() {
        hands.values().forEach(ConcurrentMap::clear);
    }
}
