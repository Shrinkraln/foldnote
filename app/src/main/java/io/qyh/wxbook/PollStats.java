package io.qyh.wxbook;

import java.util.Locale;

/** Session counters only. No message content, periodic jobs or persistent storage. */
final class PollStats {
    private final long started;
    private long stopped=-1,polls,screenOff,locked,errors,next=-1,empty;
    private String phase="starting";
    PollStats(long now){started=now;}
    synchronized void mark(String state,long now,long delay){
        if(stopped>=0)return;
        phase=state;
        next=delay>0&&delay!=Pace.FOREVER?now+delay:-1;
    }
    synchronized void poll(Pace.Screen.State state){
        if(stopped>=0)return;
        polls++;
        if(state==Pace.Screen.State.OFF)screenOff++;
        if(state==Pace.Screen.State.LOCKED)locked++;
        phase="polling";next=-1;
    }
    synchronized void empty(){if(stopped<0)empty++;}
    synchronized void failed(){if(stopped<0)errors++;}
    synchronized void stop(long now){
        if(stopped<0){stopped=now;phase="stopped";next=-1;}
    }
    synchronized String report(long now){
        long seconds=Math.max(0,(stopped<0?now:stopped)-started)/1000;
        String wait=next>=0?((Math.max(0,next-now)+999)/1000)+"s":
            "offline".equals(phase)?"network":"sleep".equals(phase)?"unlock":"-";
        return String.format(Locale.ROOT,
            "state      %s\nwait       %s\nruntime    %02d:%02d:%02d\npolls      %d\n"+
            "unlocked   %d\nlocked_on  %d\nscreen_off %d\nempty      %d\nerrors     %d",
            phase,wait,seconds/3600,seconds/60%60,seconds%60,polls,polls-screenOff-locked,
            locked,screenOff,empty,errors)+
            "\n# "+(stopped<0?"本次":"上次")+"运行 · 解锁 / 亮屏锁定 / 息屏"+
            "\n# empty 仅计空收信，wait 为查询时的计划等待";
    }
}
