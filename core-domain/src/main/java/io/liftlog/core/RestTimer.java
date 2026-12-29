package io.liftlog.core;
/** Clock-independent immutable countdown logic. Deadline uses epoch milliseconds for restore. */
public record RestTimer(long durationMs,long remainingMs,Long deadlineMs) {
    public RestTimer {if(durationMs<0||remainingMs<0)throw new IllegalArgumentException("Negative timer");}
    public static RestTimer ready(long seconds){if(seconds<1||seconds>3600)throw new IllegalArgumentException("Timer seconds 1–3600");return new RestTimer(seconds*1000,seconds*1000,null);}
    public long left(long now){return deadlineMs==null?remainingMs:Math.max(0,deadlineMs-now);}
    public boolean running(long now){return deadlineMs!=null&&left(now)>0;}
    public RestTimer start(long now){long l=left(now); if(l==0)l=durationMs;return new RestTimer(durationMs,l,now+l);}
    public RestTimer pause(long now){return new RestTimer(durationMs,left(now),null);}
    public RestTimer extend(long seconds,long now){long add=seconds*1000;if(add<1||left(now)+add>3600000)throw new IllegalArgumentException("Timer limit 60 minutes");long r=left(now)+add;return new RestTimer(Math.max(durationMs,r),r,running(now)?now+r:null);}
    public RestTimer reset(){return new RestTimer(durationMs,durationMs,null);}
}
