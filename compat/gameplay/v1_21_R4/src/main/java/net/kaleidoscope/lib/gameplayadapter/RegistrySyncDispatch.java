package net.kaleidoscope.lib.gameplayadapter;

/** Injected into the server loader; callbacks never expose adapter types to native classes. */
public final class RegistrySyncDispatch {
    private static volatile java.util.function.BiPredicate<String,Object> callback;
    public static void bind(java.util.function.BiPredicate<String,Object> value){callback=value;}
    public static boolean call(String phase,Object listener){var current=callback;return current!=null&&current.test(phase,listener);}
}
