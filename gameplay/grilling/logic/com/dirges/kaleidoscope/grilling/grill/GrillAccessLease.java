package com.dirges.kaleidoscope.grilling.grill;

import java.util.UUID;

/** Source advisory ownership: 200 ticks without a heartbeat; forced release blocks that owner for 600 ticks. */
public final class GrillAccessLease {
    public UUID owner,blockedOwner;
    public long heartbeat,blockedUntil;
    public boolean expire(long now){if(owner==null||now-heartbeat<=200)return false;owner=null;heartbeat=0;return true;}
    public boolean acquire(UUID next,long now){
        if(next==null)return false;
        if(blockedOwner!=null&&now>=blockedUntil){blockedOwner=null;blockedUntil=0;}
        if(next.equals(blockedOwner))return false;
        expire(now);if(owner!=null&&!owner.equals(next))return false;owner=next;heartbeat=now;return true;
    }
    public boolean heartbeat(UUID current, long now) {
        if (expire(now) || current == null || !current.equals(owner)) return false;
        heartbeat = now;
        return true;
    }
    public boolean release(UUID current){if(current==null||!current.equals(owner))return false;owner=null;heartbeat=0;return true;}
    public boolean force(long now){if(owner==null)return false;blockedOwner=owner;blockedUntil=now+600;owner=null;heartbeat=0;return true;}
}
