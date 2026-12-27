package com.dirges.kaleidoscope.grilling.milestones;

import java.util.Objects;
import java.util.random.RandomGenerator;

public final class KnifeDropTable {
    private KnifeDropTable(){ }
    public record Drop(String result,int minimum,int maximum,double chance) {
        public Drop {
            Objects.requireNonNull(result);
            if(minimum<1||maximum<minimum||!Double.isFinite(chance)||chance<0||chance>1)throw new IllegalArgumentException("Invalid knife drop range/chance");
        }
        public int roll(RandomGenerator random,int looting) {
            if(chance<1&&random.nextFloat()>=chance)return 0;
            long base=minimum==maximum?minimum:minimum+random.nextLong((long)maximum-minimum+1);
            long bonus=looting<=0?0:random.nextLong((long)looting+1);
            return (int)Math.min(Integer.MAX_VALUE,base+bonus);
        }
    }
}
