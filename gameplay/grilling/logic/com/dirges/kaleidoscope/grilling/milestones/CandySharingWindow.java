package com.dirges.kaleidoscope.grilling.milestones;

import java.time.*;
import java.util.*;

/** Source daily online counter. */
public final class CandySharingWindow {
    public record Progress(String tracking,int seconds,String claimed){
        public Progress{Objects.requireNonNull(tracking);Objects.requireNonNull(claimed);if(seconds<0)throw new IllegalArgumentException("Negative online seconds");}
    }
    public record Window(LocalDate start,LocalDate end,ZoneId zone){
        public Window{Objects.requireNonNull(start);Objects.requireNonNull(end);Objects.requireNonNull(zone);if(end.isBefore(start))throw new IllegalArgumentException("Reversed candy event dates");}
        public boolean active(LocalDate day){return !day.isBefore(start)&&!day.isAfter(end);}
        public Progress second(LocalDate day,Progress before){
            if (!active(day)) return before;
            String today = day.toString();
            if (today.equals(before.claimed)) return before;
            int seconds=today.equals(before.tracking)?before.seconds:0;
            int limit = day.getDayOfMonth() * 60;
            if (seconds == limit) return before;
            return new Progress(today, seconds > limit ? limit : seconds + 1, before.claimed);
        }
        public boolean due(LocalDate day,Progress state){
            if (state.seconds < day.getDayOfMonth() * 60 || !active(day)) return false;
            String today = day.toString();
            return today.equals(state.tracking) && !today.equals(state.claimed);
        }
    }
    private CandySharingWindow(){ }
}
