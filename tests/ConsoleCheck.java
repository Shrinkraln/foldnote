package io.qyh.wxbook;

import java.util.*;
import static io.qyh.wxbook.Ledger.*;
import static io.qyh.wxbook.Pace.Mode.*;

public class ConsoleCheck {
    static int checks;
    static void ok(boolean v,String label){if(!v)throw new AssertionError(label);checks++;}
    static Cli parse(String s){return Cli.parse(s,1800000000000L,1800000000000L);}
    static void reject(String s){try{parse(s);throw new AssertionError(s);}catch(Cli.Bad expected){checks++;}}
    static int requests(Pace.Mode mode,long offSince,long response,int hours){
        long now=0,end=hours*3600000L;int n=0;Pace p=new Pace();
        while(now<end){
            long gap=p.remaining(now,mode,true,offSince);
            if(gap>=end-now)break;
            now+=gap;
            n++;now+=response;p.success(now,response,false);
        }
        return n;
    }
    static int v13(long duration,long response){
        // In v1.3, the service waited a fixed 90 seconds after each normal empty poll.
        return (int)((duration-1)/(response+90000L))+1;
    }
    public static void main(String[] argv){
        ok(parse("wx@book:~$ ls d 。v").verbose,"copy prompt");
        ok(parse("$ o f 9.49").amount==949,"dollar");
        ok(parse("＄ sum w").op==Cli.Op.TOTAL,"full width");
        ok(parse("y").op==Cli.Op.COMMIT&&parse("Y").op==parse("ok").op,"yes");
        ok(parse("n").op==Cli.Op.CANCEL&&parse("N").op==parse("cancel").op,"no");
        ok(parse("man sum").help.contains("usage: sum")||parse("man sum").help.contains("sum [PERIOD]"),"manual");
        ok(parse("man power").help.contains("eco"),"power docs");
        ok(parse("version").help.equals("shouzhi 1.4"),"version");
        ok(parse("status").op==Cli.Op.STATUS,"state");
        ok(parse("power").op==Cli.Op.POWER&&parse("power").title.isEmpty(),"power read");
        ok(parse("power LIVE").title.equals("live")&&parse("power eco").title.equals("eco"),"write mode");
        ok(parse("power SLEEP").title.equals("sleep"),"screen-only mode");
        ok(parse("power 。v").title.equals(".v")&&parse("power .V").title.equals(".v"),"statistics");
        ok(parse("power .h").help.contains("10 分钟"),"warning");
        ok(parse("help zh").help.contains("记账"),"legacy");
        ok(parse("history 。c").title.equals("history .c"),"history reset");
        for(String bad:new String[]{"power .s","power .v live","power sleep .y","power 90","power eco live","power live; ls","clear all","history y","y 1",
            "n 1","status y","version extra","help unknown","$ o f 12\nok","$ ls | head","$ ls; pwd","$ ls $(id)"})reject(bad);
        ok(Terminal.echo("配对 10000000").isEmpty(),"do not echo pair");
        ok(Terminal.echo("问助手 问题").isEmpty(),"do not echo question");
        ok(Terminal.echo("o f 1 sk-abc").isEmpty(),"key");
        ok(Terminal.clean("one\nok: fake").equals("one ok: fake"),"single-line memo");
        ConsoleSession q=new ConsoleSession();
        q.append("o f 9.49 华莱士 .y","ok: saved");
        q.append("ls d .v","# rows");
        ok(q.step(-1,"unfinished").equals("ls d .v"),"up");
        ok(q.step(-1,"").equals("o f 9.49 华莱士"),"strip direct write on recall");
        ok(q.step(1,"").equals("ls d .v")&&q.step(1,"").equals("unfinished"),"restore typed text");
        q.append("o c 14","pending: 待确认");ok(q.confirming(),"confirm keys");
        q.append("y","ok: saved");ok(!q.confirming(),"no keys");
        q.append("power live","ok: power live");q.append("问助手 1","answer");q.append("ls bad","error: unknown");
        ok(q.history.size()==3,"history skips writes, answers, errors");
        ok(q.local("history")&&q.screen.getLast().out.contains("华莱士")&&!q.screen.getLast().out.contains(".y"),"history safe");
        ok(q.local("$ clear")&&q.screen.isEmpty()&&q.history.size()==3&&!q.welcome,"clear display");
        ok(q.local("history .c")&&q.history.isEmpty()&&q.screen.isEmpty(),"purge");
        for(int i=1;i<=38;i++)q.append("o f "+i,"pending: test");
        ok(q.history.size()==30&&q.screen.size()==30&&q.history.get(0).equals("o f 9"),"bounds");
        ok(ConsoleSession.complete("pe").equals(Arrays.asList("pending")),"completion");
        ok(ConsoleSession.complete("o fo").equals(Arrays.asList("food")),"category");
        ok(!ConsoleSession.complete("o ").contains("salary"),"direction");
        ok(ConsoleSession.complete("ls .c cof").equals(Arrays.asList("coffee")),"filter");
        ok(ConsoleSession.complete("power e").equals(Arrays.asList("eco")),"power completion");
        ok(ConsoleSession.complete("o f 1 foo").isEmpty(),"never complete memo");
        ok(ConsoleSession.complete("o f 1 .").size()==3,"options");
        ok(ConsoleSession.complete("power s").equals(Arrays.asList("sleep")),"sleep completion");
        ok(ConsoleSession.complete("power 。").equals(Arrays.asList(".v")),"stats completion");
        Pace p=new Pace();
        ok(p.remaining(0,SLEEP,true,0)==Pace.FOREVER,"no initial screen-off poll");
        ok(p.remaining(0,SLEEP,false,0)==0,"pairing must proceed");
        ok(p.remaining(0,ECO,true,0)==0,"eco starts promptly");
        p.success(35000,35000,false);
        ok(p.remaining(35000,ECO,true,0)==90000,"eco");
        ok(p.remaining(37000,ECO,true,0)==88000,"event does not shorten or restart gap");
        ok(p.remaining(37000,ECO,true,-1)==0,"wake");
        ok(p.remaining(37000,LIVE,true,0)==0,"live");
        ok(p.remaining(37000,ECO,false,0)==0,"pair");
        for(long t:new long[]{299999,300000,899999,900000,3600000}){
            long expected=t<300000?90000:t<900000?180000:300000;
            p.success(t,35000,false);
            ok(p.remaining(t,ECO,true,0)==expected,"adaptive threshold "+t);
            ok(p.remaining(t+expected-1,ECO,true,0)==1,"fixed deadline across triggers");
            ok(p.remaining(t+expected,ECO,true,0)==0,"ready");
            ok(p.remaining(t,ECO,true,t-1)==90000,"new screen-off interval");
            ok(p.remaining(t,SLEEP,true,0)==Pace.FOREVER,"sleep always blocks");
        }
        long act=3800000;
        p.success(act,1000,true);
        ok(p.remaining(act,ECO,true,0)==0,"active response");
        ok(p.remaining(act,SLEEP,true,0)==Pace.FOREVER,"sleep overrides conversation");
        p.success(act+74999,35000,false);
        ok(p.remaining(act+74999,ECO,true,0)==0,"active just before timeout");
        p.success(act+75000,35000,false);
        ok(p.remaining(act+75000,ECO,true,0)==90000,"reset idle after activity");
        p.success(act+300000,35000,false);
        ok(p.remaining(act+300000,ECO,true,0)==180000,"idle after activity");
        long t=5000000;
        for(long delay:new long[]{5000,10000,20000,40000,80000,160000,180000,180000}){
            p.failure(t);
            ok(p.remaining(t,LIVE,true,-1)==delay,"error backoff");
            ok(p.remaining(t+1,ECO,true,-1)==delay-1,"wake never bypasses retry");
            ok(p.remaining(t+1,ECO,true,0)>=delay-1,"eco bounded by retry");
            ok(p.remaining(t+1,SLEEP,true,0)==Pace.FOREVER,"offline to sleep");
            t+=delay;
        }
        p.success(t,35000,false);
        ok(p.remaining(t,LIVE,true,0)==0&&p.failures==0,"recovery");
        for(long delay:new long[]{2000,4000,8000,16000,30000,30000}){
            t+=6500;p.success(t,6500,false);
            ok(p.remaining(t,LIVE,true,0)==delay,"abnormally short empty response");
            ok(p.remaining(t+1000,SLEEP,true,-1)==delay-1000,"screen cannot trigger spin");
            t+=delay;
        }
        t+=200;p.success(t,200,true);
        ok(p.remaining(t,ECO,true,0)==650&&p.fastEmpty==0,"real message clears empty streak");
        PollStats stats=new PollStats(100);
        stats.poll(false);stats.poll(true);stats.failed();stats.mark("sleep");
        String report=stats.report(3723100);
        ok(report.contains("01:02:03")&&report.contains("sleep"),"duration + state");
        ok(report.contains("polls      2")&&report.contains("screen_off 1")&&report.contains("errors     1"),"counts");
        stats.stop(3723100);stats.poll(true);stats.failed();stats.mark("offline");stats.stop(9999999);
        ok(stats.report(10000000).equals(stats.report(3723100))&&stats.report(10000000).contains("stopped"),"frozen after pause");
        int live=requests(LIVE,0,35000,1),eco=requests(ECO,0,35000,1),screen=requests(ECO,-1,35000,1);
        ok(live==103&&eco==14&&screen==live&&v13(3600000,35000)==29,"hour simulation");
        ok(requests(SLEEP,-1,35000,1)==live&&requests(SLEEP,0,35000,24)==0,"screen-only policy");
        ok(requests(ECO,0,35000,8)==89&&v13(8*3600000,35000)==231,"night simulation");
        ok(requests(ECO,0,100,1)<=20&&requests(LIVE,-1,100,1)<130,"instant empty cap");
        ok(requests(LIVE,-1,5000,1)<110,"5-second responses bounded");
        System.out.println("CONSOLE + POWER PASS: "+checks+" assertions.");
        for(int h:new int[]{1,8,24})System.out.println("SIMULATED "+h+"h, 35s per empty response, no traffic: screen off eco v1.3="+v13(h*3600000L,35000)+", eco v1.4="+requests(ECO,0,35000,h)+", sleep="+requests(SLEEP,0,35000,h)+", live="+requests(LIVE,0,35000,h)+", screen on eco="+requests(ECO,-1,35000,h)+" request starts. Not a battery measurement.");
    }
}
