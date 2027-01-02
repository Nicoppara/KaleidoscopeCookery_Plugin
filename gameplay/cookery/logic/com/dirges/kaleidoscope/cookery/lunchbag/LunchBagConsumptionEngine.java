package com.dirges.kaleidoscope.cookery.lunchbag;

/** One invocation per use. The owner commits each serving before running item callbacks. */
public abstract class LunchBagConsumptionEngine<T> {
    public enum Serving { SKIP, FOOD, SINGLE, POTION }
    public enum Bag { COOKERY, VOID }

    protected abstract boolean full();
    protected abstract Serving select(T stack, boolean full);
    protected abstract boolean remaining(T stack);
    protected abstract boolean consumeOne(T stack);

    public final void consume(Iterable<T> contents, Bag bag) {
        boolean startedFull = full();
        for (T stack : contents) {
            Serving serving = select(stack, startedFull);
            if (serving == Serving.SKIP) continue;
            // Void food can be retained. Bound the loop even when hunger gains are cancelled.
            int limit = bag == Bag.VOID ? 64 : Integer.MAX_VALUE;
            do {
                if (!consumeOne(stack)) return;
                if (startedFull || full() || serving == Serving.SINGLE) return;
                if (serving == Serving.POTION) {
                    if (bag == Bag.VOID) return;
                    break;
                }
                if (--limit == 0) return;
            } while (remaining(stack));
        }
    }
}
