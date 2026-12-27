package com.dirges.kaleidoscope.grilling.generation;

import java.util.List;
import java.util.ArrayDeque;
import java.util.function.Consumer;

/** Server-loader entry point: native methods only refer to JDK types. */
public final class PepperDecorationBridge {
    public static volatile Consumer<Object[]> handler;
    public static volatile int step=-1;
    private static final ThreadLocal<ArrayDeque<Boolean>> CAPTURE=new ThreadLocal<>();
    private PepperDecorationBridge() { }
    public static void begin(){var stack=CAPTURE.get();if(stack==null){stack=new ArrayDeque<>();CAPTURE.set(stack);}stack.addLast(false);}
    public static void capture(Object save){var stack=CAPTURE.get();if(stack!=null&&!stack.isEmpty()){stack.removeLast();stack.addLast(save instanceof Runnable);}}
    public static void end(){var stack=CAPTURE.get();if(stack==null)return;stack.pollLast();if(stack.isEmpty())CAPTURE.remove();}
    public static void decorate(Object level,Object origin,List<?> features,Object random,Object placer,long seed,int stage) {
        var callback=handler;
        if(stage!=step||callback==null)return;
        var stack=CAPTURE.get();
        boolean captured=stack!=null&&Boolean.TRUE.equals(stack.peekLast());
        callback.accept(new Object[]{level,origin,features,random,placer,seed,stage,captured});
    }
}
