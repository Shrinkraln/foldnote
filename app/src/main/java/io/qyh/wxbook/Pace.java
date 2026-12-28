package io.qyh.wxbook;

/** Scheduling for a single receiver, exclusively in elapsed milliseconds. */
final class Pace {
    static final long ACTIVE=75000, FOREVER=Long.MAX_VALUE;
    static final String KEY="wxPollMode", LEGACY="wxEconomy";
    enum Mode {
        ECO("eco","省电","息屏空闲时多等 90 秒，满 5 分钟后等 180 秒，满 15 分钟后等 300 秒。亮屏结束额外等待。"),
        SLEEP("sleep","息屏停收","配对后息屏不再发起收信，进行中的请求可结束。亮屏恢复，超过 10 分钟的指令不会执行。"),
        LIVE("live","实时","持续长轮询。息屏时仍尽快收信，可能增加耗电。");
        final String id,label,description;
        Mode(String id,String label,String desc){this.id=id;this.label=label;description=desc;}
        static Mode from(String id){
            for(Mode m:values())if(m.id.equals(id))return m;
            return ECO;
        }
    }
    static final String USAGE="usage: power [eco|sleep|live|.v]";
    static final String MAN=USAGE+"\n  eco    息屏空闲等待 90 / 180 / 300 秒"+
        "\n  sleep  息屏停收，亮屏恢复\n  live   持续长轮询\n  .v     查看收信计数和当前状态"+
        "\n# sleep 下超过 10 分钟的指令不执行\n# 支付通知预记和邮件独立运行";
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
    // Reevaluate the same deadline on every signal. Neither screen nor network
    // changes may restart an interval or defeat the independent retry floor.
    long remaining(long now,Mode mode,boolean paired,long offSince){
        if(paired&&offSince>=0&&mode==Mode.SLEEP)return FOREVER;
        if(finished<0)return 0;
        long due=notBefore;
        if(paired&&offSince>=0&&mode==Mode.ECO&&(lastActivity<0||finished-lastActivity>=ACTIVE)){
            long idle=finished-Math.max(offSince,lastActivity);
            long gap=idle>=900000?300000:idle>=300000?180000:90000;
            due=Math.max(due,finished+gap);
        }
        return Math.max(0,due-now);
    }
}
