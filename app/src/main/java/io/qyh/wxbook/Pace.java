package io.qyh.wxbook;

/** Scheduling for a single receiver, exclusively in elapsed milliseconds. */
final class Pace {
    static final long ACTIVE=75000, QUICK=120000, FOREVER=Long.MAX_VALUE;
    static final String KEY="wxPollMode", LEGACY="wxEconomy";
    enum Mode {
        ECO("eco","省电","锁屏或息屏空闲时，按 90、180、300 秒逐步延长等待。解锁即恢复。"),
        SLEEP("sleep","息屏停收","配对后息屏或停在锁屏页时暂停新收信，解锁恢复。超过 10 分钟的指令不会执行。"),
        LIVE("live","实时","持续长轮询。息屏时仍尽快收信，可能增加耗电。");
        final String id,label,description;
        Mode(String id,String label,String desc){this.id=id;this.label=label;description=desc;}
        static Mode from(String id){
            for(Mode m:values())if(m.id.equals(id))return m;
            return ECO;
        }
    }
    static final String USAGE="usage: power [eco|sleep|live|now|quiet|.v]";
    static final String IDLE="解锁空闲满 2 分钟多等 8 秒，满 10 分钟多等 15 秒。";
    static final String SAVER="系统省电时，eco 锁屏空闲等待改为 300 / 420 秒。";
    static final String MAN=USAGE+"\n  eco    锁屏空闲等待 90 / 180 / 300 秒"+
        "\n  sleep  锁屏停收，解锁恢复\n  live   持续长轮询\n  now    本机临时加速 2 分钟"+
        "\n  quiet  仅本机，eco 锁屏定时停收，北京时间"+
        "\n  power quiet 2300 0700   支持跨日\n  power quiet off         取消时段"+
        "\n# "+SAVER+"\n  .v     查看收信次数与剩余等待\n# eco / sleep  "+IDLE+
        "\n# 收到新文字后恢复快速对话。网络重试仍生效。"+
        "\n# 超过 10 分钟的指令不执行。支付预记、邮件独立。";
    /** Only the lock screen and interactive state are observed, never the foreground app. */
    static final class Screen {
        enum State { OFF, LOCKED, OPEN }
        State state;
        long since;
        boolean open(){return state==State.OPEN;}
        void observe(long now,boolean interactive,boolean keyguard){
            State next=!interactive?State.OFF:keyguard?State.LOCKED:State.OPEN;
            // A notification lighting up the lock screen must not reset the idle period.
            if(state==null||open()!=(next==State.OPEN))since=now;
            state=next;
        }
        boolean prioritize(long now){
            if(!open())return false;
            since=now;
            return true;
        }
    }
    int fastEmpty,failures;
    private long finished=-1,notBefore,lastActivity=-1;

    void success(long now,long elapsed,boolean activity){
        finished=now;
        failures=0;
        if(activity){
            lastActivity=now;
            fastEmpty=0;
            notBefore=now+Math.max(0,850-elapsed);
        }else if(elapsed>=15000){
            fastEmpty=0;notBefore=now;
        }else{
            int step=fastEmpty;fastEmpty=Math.min(fastEmpty+1,4);
            notBefore=now+Math.min(30000L,2000L<<step);
        }
    }
    void failure(long now){
        finished=now;
        int step=failures;failures=Math.min(failures+1,6);
        notBefore=now+Math.min(180000L,5000L<<step);
    }
    // Deadlines stay anchored to completion. Neither unlock nor a manual request
    // may bypass retry/short-response backoff, pairing or the offline gate.
    long remaining(long now,Mode mode,boolean paired,Screen screen){
        return remaining(now,mode,paired,screen,false);
    }
    long remaining(long now,Mode mode,boolean paired,Screen screen,boolean saver){
        if(paired&&mode==Mode.SLEEP&&!screen.open())return FOREVER;
        if(finished<0)return 0;
        long due=notBefore;
        if(paired&&mode!=Mode.LIVE){
            long idle=finished-Math.max(screen.since,lastActivity);
            long gap=0;
            if(screen.open()){
                if(failures==0)gap=idle>=600000?15000:idle>=QUICK?8000:0;
            }else if(lastActivity<0||finished-lastActivity>=ACTIVE){
                // Keep the 75s conversation grace and never suspend by battery level alone.
                if(saver)gap=idle>=900000?420000:300000;
                else gap=idle>=900000?300000:idle>=300000?180000:90000;
            }
            due=Math.max(due,finished+gap);
        }
        return Math.max(0,due-now);
    }
}
