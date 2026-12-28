package io.qyh.wxbook;

/** Elapsed times in ms. This policy never sets a timer that wakes a sleeping phone. */
final class Pace {
    static final long ECO_GAP=90000, ACTIVE=75000;
    static final String KEY="wxEconomy";
    int fastEmpty=0, failures=0;
    long hotUntil;
    long regularDelay(long now,long elapsed,boolean messages){
        failures=0;
        if(messages){
            hotUntil=now+ACTIVE;
            fastEmpty=0;
            return Math.max(0,850-elapsed);
        }
        if(elapsed>=5000){fastEmpty=0;return 0;}
        int step=Math.min(fastEmpty++,4);
        return Math.min(30000L,2000L<<step);
    }
    long failureDelay(){
        int step=Math.min(failures++,6);
        return Math.min(180000L,5000L<<step);
    }
    long delay(long now,long base,boolean eco,boolean paired,boolean interactive){
        return eco&&paired&&!interactive&&now>=hotUntil?Math.max(ECO_GAP,base):base;
    }
}
