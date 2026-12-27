package com.dirges.kaleidoscope.tavern.rewards;

import java.util.function.BiFunction;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Defined in the server loader; frames and callbacks cross the loader boundary using JDK types only. */
public final class LootGenerationBridge {
    public static final AtomicReference<BiFunction<String, Object[], Object>> handler = new AtomicReference<>();
    private static final ThreadLocal<Integer> DEPTH=new ThreadLocal<>();
    private LootGenerationBridge() { }
    public static Object[] begin(Object table,Object context,Consumer<?> output) {
        Integer previous=DEPTH.get(); DEPTH.set(previous==null?1:previous+1);
        var callback= handler.get();
        try {
            if (previous!=null) return null;
            Object[] frame=callback==null?null:(Object[])callback.apply("begin",new Object[]{table,context,output});
            return frame==null?null:new Object[]{callback,frame[0],frame[1]};
        } catch(Throwable error) { leave(); throw error; }
    }
    @SuppressWarnings("unchecked")
    public static void end(Object[] token,Throwable failure) {
        try {
            if (token!=null) ((BiFunction<String,Object[],Object>)token[0]).apply("end",new Object[]{token[1],failure});
        } finally { leave(); }
    }
    private static void leave() {
        Integer depth=DEPTH.get();
        if (depth==null || depth<=1) DEPTH.remove(); else DEPTH.set(depth-1);
    }
}
