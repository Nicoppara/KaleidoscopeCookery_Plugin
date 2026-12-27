package com.dirges.kaleidoscope.tavern.cellar;

import net.momirealms.craftengine.core.util.Direction;

/** Source storage layouts share inventory mechanics, but not slot selection or launch geometry. */
public enum BottleStorageLayout {
    CELLAR(9,"tavern_cellar_cabinet"),HOLDER(1,"tavern_holder"),TILTED(3,"tavern_tilted_rack"),CIRCULAR(6,"tavern_circular_rack");
    public final int slots;
    public final String dataKey;
    BottleStorageLayout(int slots,String dataKey){this.slots=slots;this.dataKey=dataKey;
        this.layouts = new Layout[CabinetLayout.HORIZONTAL.size()][slots];
    }

    // Enum constants must all exist before create() compares against them.
    static {
        for (BottleStorageLayout storage : values()) storage.fillLayouts();
    }
    public record Layout(float x,float y,float z,float scale,float yaw,float pitch) { }
    public record Shot(double x,double y,double z,double vx,double vy,double vz) { }
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    public int slot(Direction facing,Direction face,double x,double y,double z) {
        if(this==CELLAR)return CellarLayout.slot(facing,face,x,y,z);
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||x<0||x>1||y<0||y>1||z<0||z>1)return -1;
        if(this==HOLDER)return 0;
        double horizontal=switch(facing){case NORTH->1-x;case SOUTH->x;case EAST->1-z;case WEST->z;default->Double.NaN;};
        if(!Double.isFinite(horizontal))return -1;
        if(this==TILTED)return horizontal<1d/3?0:horizontal<2d/3?1:2;
        double depth=switch(facing){case NORTH->z;case SOUTH->1-z;case EAST->1-x;case WEST->x;default->Double.NaN;};
        double angle=(Math.atan2(depth-.5,horizontal-.5)*(float)(180/Math.PI)+360)%360;
        return angle>300?5:angle>240?0:angle>180?1:angle>120?2:angle>60?3:4;
    }
    private final Layout[][] layouts;
    private final Box[] shapes = new Box[CabinetLayout.HORIZONTAL.size()];
    private void fillLayouts() {
        for (Direction facing : CabinetLayout.HORIZONTAL) {
            int index = CabinetLayout.facingIndex(facing);
            shapes[index] = createShape(facing);
            Layout[] row = layouts[index];
            for (int slot = 0; slot < row.length; slot++) row[slot] = create(facing, slot);
        }
    }

    public Layout layout(Direction facing,int slot) {
        if(slot<0||slot>=slots)throw new IllegalArgumentException("Invalid storage cell");
        return layouts[CabinetLayout.facingIndex(facing)][slot];
    }

    private Layout create(Direction facing, int slot) {
        if(this==CELLAR){var value=CellarLayout.layout(facing,slot);return new Layout(value.x(),value.y(),value.z(),1,value.yaw(),value.pitch());}
        double x=.5,y=.125,z=.75,scale=.95,yaw=0,pitch=-Math.PI/4;
        if(this==TILTED){x=.425-.375*slot;y=.3125;z=.02+(slot-1)*.005;scale=.9;pitch=Math.PI/8;}
        if(this==CIRCULAR) {
            x=switch(slot){case 1,2->.875;case 4,5->.125;default->.5;};
            z=switch(slot){case 0->.125;case 1,5->.3125;case 2,4->.6875;default->.875;};
            yaw=Math.toRadians(switch(slot){case 1->22.5;case 2->-22.5;case 3->180;case 4->157.5;case 5->-157.5;default->0;});scale=.82;pitch=0;
        }
        double cx,cy,cz;
        if(this==TILTED) {
            // This renderer scales before translating, and omits renderStack's half-block offset.
            cx=scale*(x+.5)-.5;cy=scale*(y+.5*Math.cos(pitch)-.5*Math.sin(pitch))-.5;cz=scale*(z+.5*Math.sin(pitch)+.5*Math.cos(pitch))-.5;
        } else {
            cx=x-.5+scale*.5*Math.sin(pitch)*Math.sin(yaw);
            cy=y-.5+scale*.5*Math.cos(pitch);cz=z-.5+scale*.5*Math.sin(pitch)*Math.cos(yaw);
        }
        float base=CabinetLayout.layout(facing,0,true).yaw();
        return new Layout((float)(facing==Direction.NORTH?cx:facing==Direction.SOUTH?-cx:facing==Direction.EAST?-cz:cz),(float)cy,
                (float)(facing==Direction.NORTH?cz:facing==Direction.SOUTH?-cz:facing==Direction.EAST?cx:-cx),(float)scale,(float)(base+yaw),(float)pitch);
    }
    public Shot launch(Direction facing,double unit) {
        if(!Double.isFinite(unit)||unit<0||unit>=1)throw new IllegalArgumentException("Expected [0,1) random value");
        double factor=.5+unit*(this==HOLDER||this==TILTED?1:2);
        if(this==CIRCULAR)return new Shot(0,0,0,0,factor,0);
        var direction=(this==TILTED?facing.opposite():facing).vector();
        double up=this==HOLDER?.375:this==TILTED?.75:.1;
        return new Shot(direction.x()*.5,this==CELLAR?0:.375,direction.z()*.5,direction.x()*factor,up*factor,direction.z()*factor);
    }
    public Box shape(Direction facing) {
        if (facing == Direction.UP || facing == Direction.DOWN) return createShape(facing);
        return shapes[CabinetLayout.facingIndex(facing)];
    }

    private Box createShape(Direction facing) {
        if(this==HOLDER)return facing.axis()==Direction.Axis.X?new Box(2,0,5,14,16,11):new Box(5,0,2,11,16,14);
        if(this==TILTED)return switch(facing){case SOUTH->new Box(0,0,1,16,14,11);case EAST->new Box(1,0,0,11,14,16);case WEST->new Box(5,0,0,15,14,16);default->new Box(0,0,5,16,14,15);};
        return this==CIRCULAR?new Box(0,0,0,16,2,16):new Box(0,0,0,16,16,16);
    }
}
