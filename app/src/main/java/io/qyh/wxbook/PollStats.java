package io.qyh.wxbook;

import java.util.Locale;

/** In-memory counters. No message contents, account identifiers, periodic jobs or disk writes. */
final class PollStats {
    private final long started;
    private long stopped=-1,polls,screenOff,errors;
    private String phase="starting";
    PollStats(long now){started=now;}
    synchronized void mark(String state){if(stopped<0)phase=state;}
    synchronized void poll(boolean off){
        if(stopped>=0)return;
        polls++;if(off)screenOff++;
        phase="polling";
    }
    synchronized void failed(){if(stopped<0)errors++;}
    synchronized void stop(long now){
        if(stopped<0){stopped=now;phase="stopped";}
    }
    synchronized String report(long now){
        long seconds=Math.max(0,(stopped<0?now:stopped)-started)/1000;
        return String.format(Locale.ROOT,
            "state      %s\nruntime    %02d:%02d:%02d\npolls      %d\nscreen_off %d\nerrors     %d",
            phase,seconds/3600,seconds/60%60,seconds%60,polls,screenOff,errors)+
            "\n# "+(stopped<0?"本次":"上次")+"运行 · 总收信请求 / 其中息屏 / 异常"+
            "\n# 仅计次数，未测量电量";
    }
}
