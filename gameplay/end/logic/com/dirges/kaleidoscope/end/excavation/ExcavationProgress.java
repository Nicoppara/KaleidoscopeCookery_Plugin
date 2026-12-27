package com.dirges.kaleidoscope.end.excavation;


/** Immutable snapshot. A cancelled block event consumes the interval but never a stroke. */
record ExcavationProgress(int count, long decayAt, long readyAt) {
    static final ExcavationProgress EMPTY = new ExcavationProgress(0, 0, 0);
    static final int REQUIRED = 10;

    ExcavationProgress resume(long now) {
        return new ExcavationProgress(count, Math.min(decayAt, now + 40), Math.min(readyAt, now + 10));
    }

    ExcavationProgress touch(long now) {
        return new ExcavationProgress(count, now + 40, now < readyAt ? readyAt : now + 10);
    }

    ExcavationProgress advance() {
        return new ExcavationProgress(count + 1, decayAt, readyAt);
    }

    ExcavationProgress decay(long now) {
        if (count == 0 || now < decayAt) return this;
        return count <= 2 ? EMPTY : new ExcavationProgress(count - 2, now + 4, readyAt);
    }

    int delay(long now) {
        return (int) Math.max(1, Math.min(40, decayAt - now));
    }
}
