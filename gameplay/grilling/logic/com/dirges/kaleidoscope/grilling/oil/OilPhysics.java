package com.dirges.kaleidoscope.grilling.oil;

import java.util.Collection;

interface OilPhysics extends AutoCloseable {
    void bindPathStates(Collection<?> values);
    void enabled(boolean enabled);
    boolean ready();
    @Override void close();
}
