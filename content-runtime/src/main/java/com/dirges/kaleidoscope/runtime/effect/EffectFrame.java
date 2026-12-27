package com.dirges.kaleidoscope.runtime.effect;

import java.util.ArrayDeque;
import java.util.function.*;

/** Native-style updates made during effect callbacks are applied after the current decay. */
public final class EffectFrame {
    private ArrayDeque<Runnable> pending;
    private boolean active;
    public boolean active(){return active;}
    public void defer(Runnable update){if(!active)throw new IllegalStateException("Effect update outside a tick");if(pending==null)pending=new ArrayDeque<>();pending.addLast(update);}
    public void run(Runnable tick,Runnable decay,BooleanSupplier valid,Consumer<RuntimeException> errors){
        if(active)throw new IllegalStateException("Recursive effect tick");active=true;
        try{attempt(tick,errors);attempt(decay,errors);}finally{active=false;}
        while(pending!=null&&!pending.isEmpty()){if(!valid.getAsBoolean()){pending.clear();return;}attempt(pending.removeFirst(),errors);}
    }
    private static void attempt(Runnable action,Consumer<RuntimeException> errors){try{action.run();}catch(RuntimeException error){errors.accept(error);}}
}
