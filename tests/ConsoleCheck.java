package io.qyh.wxbook;

import java.util.*;
import static io.qyh.wxbook.Ledger.*;
import static io.qyh.wxbook.Pace.Mode.*;

public class ConsoleCheck {
    static int checks;
    static void ok(boolean v,String label){if(!v)throw new AssertionError(label);checks++;}
    static Cli parse(String s){return Cli.parse(s,1800000000000L,1800000000000L);}
    static void reject(String s){try{parse(s);throw new AssertionError(s);}catch(Cli.Bad expected){checks++;}}
    static Pace.Screen display(long offSince){
        Pace.Screen screen=new Pace.Screen();
        screen.observe(Math.max(0,offSince),offSince<0,false);
        return screen;
    }
    static int requests(Pace.Mode mode,long offSince,long response,int hours){
        return requests(mode,offSince,response,hours,false,QuietHours.OFF);
    }
    static int requests(Pace.Mode mode,long offSince,long response,int hours,boolean saver,QuietHours quiet){
        long base=time(java.time.LocalDateTime.parse("2026-12-28T23:00"));
        long now=0,end=hours*3600000L;int n=0;Pace p=new Pace();
        Pace.Screen screen=display(offSince);
        while(now<end){
            long gap=quiet.remaining(base+now,mode,true,screen);
            if(gap>0){
                if(gap>=end-now)break;
                now+=gap;continue;
            }
            gap=p.remaining(now,mode,true,screen,saver);
            if(gap>0&&gap<end-now){now+=gap;continue;}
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
    static void quietAndSaver(){
        ok(parse("power quiet").quiet==null&&parse("power quiet").title.equals("quiet"),"read interval");
        ok(parse("power QUIET OFF").quiet==QuietHours.OFF,"disable");
        QuietHours night=parse("power quiet 2300 07：00").quiet;
        ok(night.label().equals("23:00–07:00")&&night.start==1380&&night.end==420,"compact and full-width");
        ok(QuietHours.read(night.value()).label().equals(night.label()),"persist pair");
        ok(QuietHours.read(-1)==QuietHours.OFF&&QuietHours.read(0)==QuietHours.OFF&&
            QuietHours.read(Integer.MAX_VALUE)==QuietHours.OFF,"ignore invalid interval");
        ok(ConsoleSession.complete("power qu").equals(Arrays.asList("quiet")),"quiet completion");
        ok(ConsoleSession.complete("power quiet o").equals(Arrays.asList("off")),"off completion");
        ok(ConsoleSession.recallable("power quiet 2300 0700").isEmpty(),"private time excluded from history");
        for(String bad:new String[]{"off 0700","2300","2300 23:00","23:60 0700","2400 0100","2300 7:00",
            "12:00 09:3","0000 0000","1000 -100","2300 0700 .v","off off","on","2300 0700;","23::00 0700"})
            reject("power quiet "+bad);
        long base=time(java.time.LocalDateTime.parse("2026-12-31T23:00"));
        Pace.Screen dark=display(0),open=display(-1),locked=display(0);
        locked.observe(100,true,true);
        long length=8*3600000L;
        ok(night.remaining(base-1,ECO,true,dark)==0,"before start");
        ok(night.remaining(base,ECO,true,dark)==length,"inclusive start");
        ok(night.remaining(base+3600000L,ECO,true,locked)==length-3600000L,"across midnight");
        ok(night.remaining(base+length-1,ECO,true,dark)==1,"last millisecond");
        ok(night.remaining(base+length,ECO,true,dark)==0,"exclusive end");
        ok(night.remaining(base+86400000L,ECO,true,dark)==length,"daily repeat");
        ok(night.remaining(base,ECO,true,open)==0&&night.remaining(base,ECO,false,dark)==0,"unlock and pairing exempt");
        ok(night.remaining(base,LIVE,true,locked)==0&&night.remaining(base,SLEEP,true,locked)==0,"other modes unchanged");
        QuietHours day=parse("power quiet 00:00 00:01").quiet;
        ok(day.remaining(base+3600000L,ECO,true,dark)==60000&&day.remaining(base+3659999L,ECO,true,dark)==1,"one minute");
        ok(day.remaining(base+3660000L,ECO,true,dark)==0,"one minute end");
        QuietHours noon=parse("power quiet 1159 13:00").quiet;
        ok(noon.remaining(base+13*3600000L,ECO,true,dark)==3600000,"same day");
        Pace p=new Pace();
        p.success(35000,35000,false);
        ok(p.remaining(35000,ECO,true,dark,true)==300000,"battery saver first gap");
        ok(p.remaining(135000,ECO,true,dark,false)==0,"saver off keeps old completion time");
        ok(p.remaining(135000,ECO,true,dark,true)==200000,"saver on uses elapsed time");
        ok(p.remaining(35000,ECO,false,dark,true)==0,"pairing exempt");
        ok(p.remaining(35000,ECO,true,open,true)==0,"unlock restores normal pace");
        ok(p.remaining(35000,LIVE,true,locked,true)==0&&p.remaining(35000,SLEEP,true,dark,true)==Pace.FOREVER,"other modes preserved");
        p.success(899999,35000,false);
        ok(p.remaining(899999,ECO,true,dark,true)==300000,"under 15 minutes");
        p.success(900000,35000,false);
        ok(p.remaining(900000,ECO,true,locked,true)==420000,"15 minutes");
        p.success(940000,35000,true);p.success(1014999,35000,false);
        ok(p.remaining(1014999,ECO,true,dark,true)==0,"new conversation exempt");
        p.success(1015000,35000,false);
        ok(p.remaining(1015000,ECO,true,dark,true)==300000,"end of conversation grace");
        p.failure(1020000);
        ok(p.remaining(1020000,ECO,true,open,true)==5000,"retry respected");
        int normal=requests(ECO,0,35000,8),saving=requests(ECO,0,35000,8,true,QuietHours.OFF);
        int suspended=requests(ECO,0,35000,8,false,night);
        ok(normal==89&&saving==65&&suspended==0,"8h 35-second empty response simulation");
        ok(requests(ECO,0,35000,9,true,night)>0,"resume at end");
        ok(requests(ECO,-1,35000,8,true,night)==requests(ECO,-1,35000,8),"no added unlocked delay");
        ok(requests(ECO,0,35000,8,true,night)==0,"quiet wins over saver");
        System.out.println("SIMULATED 8h screen off 23:00-07:00 +08, 35s empty: eco="+normal+", eco with battery saver="+saving+", eco with quiet window="+suspended+" request starts. Not a battery measurement.");
    }
    public static void main(String[] argv){
        quietAndSaver();
        ok(parse("wx@book:~$ ls d 。v").verbose,"copy prompt");
        ok(parse("$ o f 9.49").amount==949,"dollar");
        ok(parse("＄ sum w").op==Cli.Op.TOTAL,"full width");
        ok(parse("y").op==Cli.Op.COMMIT&&parse("Y").op==parse("ok").op,"yes");
        ok(parse("n").op==Cli.Op.CANCEL&&parse("N").op==parse("cancel").op,"no");
        ok(parse("man sum").help.contains("usage: sum")||parse("man sum").help.contains("sum [PERIOD]"),"manual");
        ok(parse("man power").help.contains("eco"),"power docs");
        ok(parse("version").help.equals("foldnote 1.10"),"version");
        ok(parse("status").op==Cli.Op.STATUS,"state");
        ok(parse("power").op==Cli.Op.POWER&&parse("power").title.isEmpty(),"power read");
        ok(parse("power LIVE").title.equals("live")&&parse("power eco").title.equals("eco"),"write mode");
        ok(parse("power NOW").title.equals("now"),"priority request");
        ok(ConsoleSession.complete("power n").equals(Arrays.asList("now")),"priority completion");
        reject("power now live");reject("power now .v");reject("power now 30");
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
        ok(p.remaining(0,SLEEP,true,display(0))==Pace.FOREVER,"no initial screen-off poll");
        ok(p.remaining(0,SLEEP,false,display(0))==0,"pairing must proceed");
        ok(p.remaining(0,ECO,true,display(0))==0,"eco starts promptly");
        p.success(35000,35000,false);
        ok(p.remaining(35000,ECO,true,display(0))==90000,"eco");
        ok(p.remaining(37000,ECO,true,display(0))==88000,"event does not shorten or restart gap");
        ok(p.remaining(37000,ECO,true,display(-1))==0,"wake");
        ok(p.remaining(37000,LIVE,true,display(0))==0,"live");
        ok(p.remaining(37000,ECO,false,display(0))==0,"pair");
        for(long t:new long[]{299999,300000,899999,900000,3600000}){
            long expected=t<300000?90000:t<900000?180000:300000;
            p.success(t,35000,false);
            ok(p.remaining(t,ECO,true,display(0))==expected,"adaptive threshold "+t);
            ok(p.remaining(t+expected-1,ECO,true,display(0))==1,"fixed deadline across triggers");
            ok(p.remaining(t+expected,ECO,true,display(0))==0,"ready");
            ok(p.remaining(t,ECO,true,display(t-1))==90000,"new screen-off interval");
            ok(p.remaining(t,SLEEP,true,display(0))==Pace.FOREVER,"sleep always blocks");
        }
        long act=3800000;
        p.success(act,1000,true);
        ok(p.remaining(act,ECO,true,display(0))==0,"active response");
        ok(p.remaining(act,SLEEP,true,display(0))==Pace.FOREVER,"sleep overrides conversation");
        p.success(act+74999,35000,false);
        ok(p.remaining(act+74999,ECO,true,display(0))==0,"active just before timeout");
        p.success(act+75000,35000,false);
        ok(p.remaining(act+75000,ECO,true,display(0))==90000,"reset idle after activity");
        p.success(act+300000,35000,false);
        ok(p.remaining(act+300000,ECO,true,display(0))==180000,"idle after activity");
        long t=5000000;
        for(long delay:new long[]{5000,10000,20000,40000,80000,160000,180000,180000}){
            p.failure(t);
            ok(p.remaining(t,LIVE,true,display(-1))==delay,"error backoff");
            ok(p.remaining(t+1,ECO,true,display(-1))==delay-1,"wake never bypasses retry");
            ok(p.remaining(t+1,ECO,true,display(0))>=delay-1,"eco bounded by retry");
            ok(p.remaining(t+1,SLEEP,true,display(0))==Pace.FOREVER,"offline to sleep");
            t+=delay;
        }
        p.success(t,35000,false);
        ok(p.remaining(t,LIVE,true,display(0))==0&&p.failures==0,"recovery");
        for(long delay:new long[]{2000,4000,8000,16000,30000,30000}){
            t+=6500;p.success(t,6500,false);
            ok(p.remaining(t,LIVE,true,display(0))==delay,"abnormally short empty response");
            ok(p.remaining(t+1000,SLEEP,true,display(-1))==Math.max(15000,delay)-1000,"long idle and fast-empty use later deadline");
            Pace.Screen unlocked=display(0);unlocked.observe(t+1000,true,false);
            ok(p.remaining(t+1000,SLEEP,true,unlocked)==delay-1000,"fresh unlock preserves fast-empty floor");
            t+=delay;
        }
        t+=200;p.success(t,200,true);
        ok(p.remaining(t,ECO,true,display(0))==650&&p.fastEmpty==0,"real message clears empty streak");
        Pace.Screen on=display(-1);
        Pace pace=new Pace();
        for(long end:new long[]{35000,119999,120000,599999,600000,3600000}){
            pace.success(end,35000,false);
            long expected=end<120000?0:end<600000?8000:15000;
            ok(pace.remaining(end,ECO,true,on)==expected,"unlocked eco "+end);
            ok(pace.remaining(end,SLEEP,true,on)==expected,"unlocked sleep "+end);
            ok(pace.remaining(end,LIVE,true,on)==0,"unlocked live "+end);
            ok(pace.remaining(end,ECO,false,on)==0,"unpaired "+end);
            ok(pace.remaining(end+expected,ECO,true,on)==0,"no deadline drift "+end);
        }
        ok(on.prioritize(3600100)&&pace.remaining(3600100,ECO,true,on)==0,"manual resume");
        pace.success(3720099,35000,false);
        ok(pace.remaining(3720099,ECO,true,on)==0,"manual window");
        pace.success(3720100,35000,false);
        ok(pace.remaining(3720100,ECO,true,on)==8000,"manual window ends");
        pace.success(3730000,2500,true);
        pace.success(3765000,35000,false);
        ok(pace.remaining(3765000,ECO,true,on)==0,"owner response resumes");
        pace.success(3849999,35000,false);
        ok(pace.remaining(3849999,ECO,true,on)==0,"owner window");
        pace.success(3850000,35000,false);
        ok(pace.remaining(3850000,ECO,true,on)==8000,"owner grace ends");
        on.observe(4000000,false,false);
        pace.success(4900000,35000,false);
        for(int i=0;i<8;i++){
            long tick=4901000+i*12000;
            on.observe(tick,true,true);
            ok(on.since==4000000&&!on.open(),"lit keyguard still idle");
            ok(pace.remaining(tick,ECO,true,on)==5200000-tick,"keyguard preserves gap");
            ok(pace.remaining(tick,SLEEP,true,on)==Pace.FOREVER,"keyguard cannot start polling");
            ok(pace.remaining(tick,LIVE,true,on)==0,"locked live unaffected");
            ok(!on.prioritize(tick),"locked quick rejected");
            on.observe(tick+5000,false,true);
            ok(on.since==4000000,"screen going dark again does not restart timer");
        }
        on.observe(5000000,true,false);
        ok(pace.remaining(5000000,ECO,true,on)==0&&on.open(),"actual unlock ends idle");
        pace.failure(5001000);on.prioritize(5001300);
        ok(pace.remaining(5001300,SLEEP,true,on)==4700,"quick never bypasses error floor");
        pace.success(5010000,500,false);on.prioritize(5010500);
        ok(pace.remaining(5010500,ECO,true,on)==1500,"quick never bypasses fast-empty floor");
        PollStats stats=new PollStats(100);
        stats.poll(Pace.Screen.State.OPEN);stats.poll(Pace.Screen.State.LOCKED);
        stats.poll(Pace.Screen.State.OFF);stats.failed();stats.empty();
        stats.mark("sleep",3723100,Pace.FOREVER);
        String report=stats.report(3723100);
        ok(report.contains("01:02:03")&&report.contains("wait       unlock"),"duration + unlock");
        ok(report.contains("polls      3")&&report.contains("screen_off 1")&&report.contains("errors     1"),"counts");
        ok(report.contains("unlocked   1")&&report.contains("locked_on  1")&&report.contains("empty      1"),"buckets");
        stats.mark("waiting",3723100,15000);
        ok(stats.report(3723101).contains("wait       15s"),"wait rounded up");
        ok(stats.report(3728100).contains("wait       10s"),"remaining");
        ok(stats.report(3900000).contains("wait       0s"),"no negative wait");
        stats.mark("offline",3723100,Pace.FOREVER);
        ok(stats.report(3723100).contains("wait       network"),"waiting for network");
        stats.stop(3723100);stats.poll(Pace.Screen.State.OFF);stats.failed();stats.mark("offline",3723100,0);stats.stop(9999999);
        ok(stats.report(10000000).equals(stats.report(3723100))&&stats.report(10000000).contains("stopped"),"frozen after pause");
        int live=requests(LIVE,0,35000,1),eco=requests(ECO,0,35000,1),screen=requests(ECO,-1,35000,1);
        ok(live==103&&eco==14&&screen==75&&v13(3600000,35000)==29,"hour simulation");
        ok(requests(SLEEP,-1,35000,1)==screen&&requests(SLEEP,0,35000,24)==0,"screen-only policy");
        ok(requests(ECO,0,35000,8)==89&&v13(8*3600000,35000)==231,"night simulation");
        ok(requests(ECO,-1,35000,8)==579&&requests(LIVE,-1,35000,8)==823,"idle unlocked");
        ok(requests(ECO,0,100,1)<=20&&requests(LIVE,-1,100,1)<130,"instant empty cap");
        ok(requests(LIVE,-1,5000,1)<110,"5-second responses bounded");
        System.out.println("CONSOLE + POWER PASS: "+checks+" assertions.");
        for(int h:new int[]{1,8,24})System.out.println("SIMULATED "+h+"h, 35s per empty response, no messages: screen off eco="+requests(ECO,0,35000,h)+", screen off sleep="+requests(SLEEP,0,35000,h)+", unlocked live="+requests(LIVE,-1,35000,h)+", unlocked eco/sleep="+requests(ECO,-1,35000,h)+" request starts. Not a battery measurement.");
    }
}
