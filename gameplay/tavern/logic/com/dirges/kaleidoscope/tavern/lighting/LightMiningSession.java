package com.dirges.kaleidoscope.tavern.lighting;

/** The clock only bounds an unacknowledged handoff; all actual progress belongs to CE's mining input. */
public final class LightMiningSession {
    public enum Phase { WAITING, MINING, CLOSED }
    private final long started;
    private final int waitTicks;
    private Phase phase=Phase.WAITING;
    private boolean acknowledged;
    public LightMiningSession(long tick,int pingMillis){started=tick;waitTicks=(int)Math.max(20,Math.min(200,20L+Math.max(0L,pingMillis)*2/50));}
    public synchronized Phase phase(){return phase;}
    public synchronized void acknowledge(){if(phase!=Phase.CLOSED)acknowledged=true;}
    public synchronized boolean observe(long tick, boolean valid, boolean mining, boolean sameTarget) {
        if (phase == Phase.CLOSED) return false;
        if (!valid || (mining && !sameTarget)) {
            phase = Phase.CLOSED;
        } else if (mining && acknowledged) {
            phase = Phase.MINING;
        } else if (phase == Phase.MINING || tick - started >= waitTicks) {
            phase = Phase.CLOSED;
        }
        return phase != Phase.CLOSED;
    }

    public synchronized void close() { phase = Phase.CLOSED; }
}
