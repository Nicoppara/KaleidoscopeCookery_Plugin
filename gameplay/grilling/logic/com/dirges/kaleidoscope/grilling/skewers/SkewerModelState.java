package com.dirges.kaleidoscope.grilling.skewers;

public final class SkewerModelState {
    private SkewerModelState(){ }
    public static int stage(int phase,int flips){if(phase<0||phase>3||flips<0||flips>4)throw new IllegalArgumentException("Invalid grill phase");return phase==0?0:phase==1?Math.min(4,1+flips):phase==2?4:5;}
    public static int variant(int value){return value>=4&&value<10?(value-4)%3+1:value>=1&&value<=3?value:0;}
    public static <T> java.util.List<T> prefix(java.util.List<T> previous, java.util.List<T> owned) {
        if (owned.size() >= previous.size()) return new java.util.ArrayList<>(owned);
        var result = new java.util.ArrayList<>(previous);
        java.util.Collections.copy(result, owned);
        return result;
    }

    public static int state(String id,int ingredients,int[] variants) {
        if(ingredients<0||ingredients>3||variants.length>3)throw new IllegalArgumentException("Invalid skewer visual size");
        String canonical=id.equals("kaleidoscope_grilling:raw_secret_skewer")?"kaleidoscope_grilling:secret_skewer":id;
        int colon=canonical.indexOf(':');if(colon<1)throw new IllegalArgumentException("Invalid item identifier");
        if (variants.length != 0) {
            int bits = 0;
            for (int value : variants) bits = (bits << 2) | variant(value);
            return bits << (2 * (3 - variants.length));
        }
        if (ingredients == 0) return 0;
        int hash = 31 * hashRange(canonical, 0, colon) + hashRange(canonical, colon + 1, canonical.length());
        int bits = 0;
        for (int slot = 0; slot < ingredients; slot++) {
            bits = (bits << 2) | (1 + Math.floorMod(hash + slot * 31, 3));
        }
        return bits << (2 * (3 - ingredients));
    }

    private static int hashRange(String text, int start, int end) {
        int hash = 0;
        for (int i = start; i < end; i++) hash = 31 * hash + text.charAt(i);
        return hash;
    }
}
