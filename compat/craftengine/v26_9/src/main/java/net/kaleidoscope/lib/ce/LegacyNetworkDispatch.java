package net.kaleidoscope.lib.ce;

/** Injected into the CE loader; only JDK signatures cross the class-loader boundary. */
public final class LegacyNetworkDispatch {
    public static volatile java.util.function.BiFunction<String,Object[],Object> callback;
    public static Object[] enter(Object item,Object player,Object source){
        var action=callback;if(action==null)return null;
        var data=(Object[])action.apply("enter",new Object[]{item,player,source});
        return new Object[]{data[0],new Object[]{action,data[1]}};
    }
    public static Object exit(Object frame,Object result){
        if(frame==null)return result;var data=(Object[])frame;
        @SuppressWarnings("unchecked") var action=(java.util.function.BiFunction<String,Object[],Object>)data[0];
        return action.apply("exit",new Object[]{data[1],result});
    }
}
