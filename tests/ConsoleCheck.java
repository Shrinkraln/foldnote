package io.qyh.wxbook;

import java.util.*;
import static io.qyh.wxbook.Ledger.*;

public class ConsoleCheck {
    static int checks;
    static void ok(boolean v,String label){if(!v)throw new AssertionError(label);checks++;}
    static Cli parse(String s){return Cli.parse(s,1800000000000L,1800000000000L);}
    static void reject(String s){try{parse(s);throw new AssertionError(s);}catch(Cli.Bad expected){checks++;}}
    static int requests(boolean eco,boolean interactive,long response){
        long now=0;int n=0;Pace p=new Pace();
        while(now<3600000){
            n++;now+=response;long regular=p.regularDelay(now,response,false);
            now+=p.delay(now,regular,eco,true,interactive);
        }
        return n;
    }
    public static void main(String[] argv){
        ok(parse("wx@book:~$ ls d 。v").verbose,"copy prompt");
        ok(parse("$ o f 9.49").amount==949,"dollar");
        ok(parse("＄ sum w").op==Cli.Op.TOTAL,"full width");
        ok(parse("y").op==Cli.Op.COMMIT&&parse("Y").op==parse("ok").op,"yes");
        ok(parse("n").op==Cli.Op.CANCEL&&parse("N").op==parse("cancel").op,"no");
        ok(parse("man sum").help.contains("usage: sum")||parse("man sum").help.contains("sum [PERIOD]"),"manual");
        ok(parse("man power").help.contains("eco"),"power docs");
        ok(parse("version").help.equals("shouzhi 1.3"),"version");
        ok(parse("status").op==Cli.Op.STATUS,"state");
        ok(parse("power").op==Cli.Op.POWER&&parse("power").title.isEmpty(),"power read");
        ok(parse("power LIVE").title.equals("live")&&parse("power eco").title.equals("eco"),"write mode");
        ok(parse("help zh").help.contains("记账"),"legacy");
        ok(parse("history 。c").title.equals("history .c"),"history reset");
        for(String bad:new String[]{"power 90","power eco live","power live; ls","clear all","history y","y 1",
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
        Pace p=new Pace();
        ok(p.delay(1000,0,true,true,false)==90000,"eco");
        ok(p.delay(1000,0,false,true,false)==0,"live");
        ok(p.delay(1000,0,true,true,true)==0,"screen on");
        ok(p.delay(1000,0,true,false,false)==0,"pairing");
        ok(p.regularDelay(2000,1000,true)==0,"reply");
        ok(p.delay(76999,0,true,true,false)==0&&p.delay(77000,0,true,true,false)==90000,"hot window");
        long[] retry={5000,10000,20000,40000,80000,160000,180000,180000};
        for(long delay:retry)ok(p.failureDelay()==delay,"error backoff");
        ok(p.regularDelay(80000,35000,false)==0&&p.failures==0,"recovery");
        for(long delay:new long[]{2000,4000,8000,16000,30000,30000})ok(p.regularDelay(80000,0,false)==delay,"empty spin");
        ok(p.delay(100000,180000,true,true,false)==180000,"preserve longer backoff");
        int live=requests(false,false,35000),eco=requests(true,false,35000),screen=requests(true,true,35000);
        ok(live==103&&eco==29&&screen==live,"hour simulation");
        ok(requests(true,false,100)<=40&&requests(false,true,100)<130,"instant empty cap");
        System.out.println("CONSOLE + POWER PASS: "+checks+" assertions.");
        System.out.println("SIMULATED, 1 hour, 35s per empty response, no traffic: live="+live+", screen off eco="+eco+", screen on eco="+screen+" request starts. Not a battery measurement.");
    }
}
