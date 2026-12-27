package com.dirges.kaleidoscope.grilling.pantry;

import java.util.*;

public final class OilPressProcess {
    public static final int CAPACITY = 4, REQUIRED = 16, COOLDOWN = 10, IMPACT = 6;
    private record Impact(UUID player, int amount, long due) { }
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final List<Impact> impacts = new ArrayList<>();
    private long ticks;
    public int progress, delay;
    public boolean waiting;
    public boolean press(UUID player, long now, int power, int cakes) {
        if (cakes != CAPACITY || waiting || progress >= REQUIRED || power <= 0 || now < cooldowns.getOrDefault(player, Long.MIN_VALUE)) return false;
        cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
        cooldowns.put(player, now + COOLDOWN); impacts.add(new Impact(player, power, ticks + IMPACT)); return true;
    }
    public boolean addProgress(int power, int cakes) {
        if (cakes != CAPACITY || power <= 0 || waiting) return false;
        progress = (int) Math.min(REQUIRED, (long) progress + power);
        if (progress == REQUIRED && delay == 0) delay = COOLDOWN;
        return true;
    }
    public boolean advance() { ticks++; if(delay>0)delay--;return !waiting&&delay==0&&progress>=REQUIRED; }
    public boolean needsTick(){return !impacts.isEmpty()||delay>0||!waiting&&progress>=REQUIRED;}
    public List<UUID> impacts(int cakes) {
        // Impacts are appended in tick order, all with the same delay.
        if (impacts.isEmpty() || impacts.getFirst().due > ticks) return List.of();
        List<UUID> hits = new ArrayList<>();
        for (var iterator = impacts.iterator(); iterator.hasNext();) {
            Impact impact = iterator.next(); if (impact.due > ticks) break;
            iterator.remove(); if (addProgress(impact.amount, cakes)) hits.add(impact.player);
        }
        return List.copyOf(hits);
    }
    public void noContainer() { progress = REQUIRED - 1; waiting = true; delay = 0; }
    public void completed() { progress = 0; delay = 0; waiting = false; }
    public void unload() { impacts.clear(); cooldowns.clear(); }
    public int visualStage() { return progress <= 0 ? 0 : Math.min(4, (progress + 3) / 4); }
}
