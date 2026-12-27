package com.dirges.kaleidoscope.grilling.grill;

/** Food stays in the shared compact inventory; this mask preserves its three physical positions. */
public final class GrillSlots {
    private GrillSlots(){ }
    public static int restore(int mask,int count){if(mask<0||mask>7||Integer.bitCount(mask)!=count)throw new IllegalArgumentException("Invalid grill slot layout");return mask;}
    public static int insert(int mask){restore(mask,Integer.bitCount(mask));if(mask==7)throw new IllegalStateException("Grill is full");return mask|Integer.lowestOneBit(~mask&7);}
    public static int removeFirst(int mask,int count){restore(mask,Integer.bitCount(mask));if(count<0||count>Integer.bitCount(mask))throw new IllegalArgumentException("Invalid grill extraction count");for(int i=0;i<count;i++)mask&=mask-1;return mask;}
    public static int index(int mask,int slot){if(slot<0||slot>2)throw new IllegalArgumentException("Invalid grill slot");return (mask&(1<<slot))==0?-1:Integer.bitCount(mask&((1<<slot)-1));}
}
