package com.dirges.kaleidoscope.cookery.stations;

import java.util.*;
import org.joml.Vector3f;

record LanternCurve(List<Vector3f> points,List<Vector3f> lamps) {
    static LanternCurve of(Vector3f start,Vector3f end) {
        var d=new Vector3f(end).sub(start);
        double horizontal=Math.hypot(d.x,d.z);
        double sag=horizontal<.05?0:Math.min(2.4,horizontal*.12+.15);
        int n=Math.clamp((int)Math.ceil(d.length()*3),8,48);
        var points=new ArrayList<Vector3f>();
        float length=0;
        for(int i=0;i<=n;i++){
            float t=i/(float)n;
            var p=new Vector3f(start).lerp(end,t).add(0,(float)(-4*sag*t*(1-t)),0);
            if(i>0)length+=p.distance(points.get(i-1));
            points.add(p);
        }
        var lamps=new ArrayList<Vector3f>();
        if(length<.4f)return new LanternCurve(points,lamps);
        int count=Math.max(1,(int)(length/1.25f));
        float next=(length-(count-1)*1.25f)/2;
        for(int i=1;i<=n;i++){
            var a=points.get(i-1);
            var b=points.get(i);
            float dist=a.distance(b);
            while(next<=dist && lamps.size()<count){
                lamps.add(new Vector3f(a).lerp(b,dist==0?0:next/dist));
                next+=1.25f;
            }
            next-=dist;
        }
        return new LanternCurve(points,lamps);
    }
}