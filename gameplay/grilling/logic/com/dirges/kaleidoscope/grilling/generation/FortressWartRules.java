package com.dirges.kaleidoscope.grilling.generation;

import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;

final class FortressWartRules {
    record Position(int x,int y,int z) { }
    record Box(int minX,int minY,int minZ,int maxX,int maxY,int maxZ) {
        Box {if(minX>maxX||minY>maxY||minZ>maxZ)throw new IllegalArgumentException("Empty fortress bounds");}
        long volume(){try{return Math.multiplyExact(Math.multiplyExact((long)maxX-minX+1,(long)maxY-minY+1),(long)maxZ-minZ+1);}catch(ArithmeticException invalid){throw new IllegalArgumentException("Fortress bounds overflow",invalid);}}
        Box union(Box other){return new Box(Math.min(minX,other.minX),Math.min(minY,other.minY),Math.min(minZ,other.minZ),Math.max(maxX,other.maxX),Math.max(maxY,other.maxY),Math.max(maxZ,other.maxZ));}
        Box clip(int chunkX,int chunkZ,int lowY,int highY) {
            int x=Math.max(minX,chunkX<<4),y=Math.max(minY,lowY),z=Math.max(minZ,chunkZ<<4);
            int endX=Math.min(maxX,(chunkX<<4)+15),endY=Math.min(maxY,highY-1),endZ=Math.min(maxZ,(chunkZ<<4)+15);
            return x>endX||y>endY||z>endZ?null:new Box(x,y,z,endX,endY,endZ);
        }
        Position position(int index) {
            int height=maxY-minY+1,depth=maxZ-minZ+1;
            return new Position(minX+index/(height*depth),minY+index%height,minZ+(index/height)%depth);
        }
    }
    record Plan(String crop,List<Integer> ages,List<Position> positions,Box bounds,int percentage) {
        Plan(String crop,List<Integer> ages,List<Position> positions){this(crop,ages,positions,null,100);}
        Plan {
            if(crop==null||crop.isBlank()||crop.length()>4096||ages.size()!=4||ages.stream().anyMatch(age->age<0||age>7)||percentage<0||percentage>100
                    ||bounds!=null&&(!positions.isEmpty()||bounds.volume()<1||bounds.volume()>Integer.MAX_VALUE))throw new IllegalArgumentException("Invalid fortress replacement policy");
            ages=List.copyOf(ages);positions=List.copyOf(positions);
        }
        int size(){return bounds==null?positions.size():(int)bounds.volume();}
        Position position(int index){if(index<0||index>=size())throw new IndexOutOfBoundsException(index);return bounds==null?positions.get(index):bounds.position(index);}
        boolean selected(Position pos){return bounds==null||FortressWartRules.selected(pos,percentage);}
    }
    private FortressWartRules(){ }
    static long hash(int x,int y,int z) {
        long value=x*341873128712L^z*132897987541L^y*42317861L;
        value^=value>>>33;value*=0xff51afd7ed558ccdl;return value^value>>>33;
    }
    static boolean selected(Position pos,int percentage){return Math.floorMod(hash(pos.x,pos.y,pos.z),100)<percentage;}
    static byte[] encode(Plan plan)throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var output=new DataOutputStream(bytes)) {
            output.writeInt(2);output.writeUTF(plan.crop);
            for(int age:plan.ages)output.writeInt(age);
            output.writeBoolean(plan.bounds!=null);output.writeInt(plan.percentage);
            if(plan.bounds!=null) {
                var box=plan.bounds;for(int value:new int[]{box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ})output.writeInt(value);
            }else {
                output.writeInt(plan.positions.size());
                for(var pos:plan.positions){output.writeInt(pos.x);output.writeInt(pos.y);output.writeInt(pos.z);}
            }
        }
        return bytes.toByteArray();
    }
    static Plan decode(byte[] bytes,int chunkX,int chunkZ,int minY,int maxY)throws IOException {
        try(var input=new DataInputStream(new ByteArrayInputStream(bytes))) {
            int version=input.readInt();if(version!=1&&version!=2)throw new IOException("Unknown fortress batch version");
            String crop=input.readUTF();var ages = List.of(input.readInt(), input.readInt(), input.readInt(), input.readInt());
            boolean bounded=version==2&&input.readBoolean();int percentage=version==2?input.readInt():100;
            if(bounded) {
                var box=new Box(input.readInt(),input.readInt(),input.readInt(),input.readInt(),input.readInt(),input.readInt());
                if(box.minX>>4!=chunkX||box.maxX>>4!=chunkX||box.minZ>>4!=chunkZ||box.maxZ>>4!=chunkZ||box.minY<minY||box.maxY>=maxY)throw new IOException("Foreign fortress bounds");
                if(input.available()!=0)throw new IOException("Trailing fortress batch data");
                return new Plan(crop,ages,List.of(),box,percentage);
            }
            int count=input.readInt();
            if(count<0||count>((long)maxY-minY)*256||count>input.available()/12)throw new IOException("Invalid fortress batch size");
            if (input.available() != count * 12) throw new IOException("Trailing fortress batch data");
            var positions = new ArrayList<Position>(count);
            var seen = HashSet.<Position>newHashSet(count);
            for(int i=0;i<count;i++) {
                var pos=new Position(input.readInt(),input.readInt(),input.readInt());
                if(pos.x>>4!=chunkX||pos.z>>4!=chunkZ||pos.y<minY||pos.y>=maxY||!seen.add(pos))throw new IOException("Invalid/duplicate fortress position");
                positions.add(pos);
            }
            return new Plan(crop,ages,positions,null,percentage);
        }catch(IllegalArgumentException invalid){throw new IOException("Invalid fortress batch policy",invalid);}
    }
    static final class Budget {
        private final AtomicLong window=new AtomicLong();
        int take(int limit,int wanted,IntSupplier clock) {
            if(limit<=0||wanted<0)throw new IllegalArgumentException("Invalid fortress work budget");
            while(true) {
                int tick=clock.getAsInt();long before=window.get();int used=(int)(before>>>32)==tick?(int)before:0;
                int count=Math.min(wanted,Math.max(0,limit-used));if(count==0)return 0;
                long after=((long)tick<<32)|((used+count)&0xffffffffL);
                if(window.compareAndSet(before,after))return count;
            }
        }
    }
}
