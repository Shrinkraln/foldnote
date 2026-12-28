package io.qyh.wxbook;
import static io.qyh.wxbook.Ledger.*;
import java.time.LocalDateTime;
import java.util.*;

public class CliCheck {
    static int n;
    static long at(String when){return time(LocalDateTime.parse(when));}
    static final long NOW=at("2026-12-28T14:00");
    static void check(boolean ok,String test){
        if(!ok)throw new AssertionError(test);n++;
    }
    static Cli parse(String text){return Cli.parse(text,NOW,NOW);}
    static void invalid(String text){
        try{parse(text);throw new AssertionError("Should reject "+text);}catch(Cli.Bad ex){n++;}
    }
    public static void main(String[] argv){
        Cli a=parse("o f 9.49 华莱士 .t 1126");
        check(a.op==Cli.Op.ADD&&a.kind==OUT&&a.cat==0&&a.amount==949&&!a.direct&&a.memo.equals("华莱士"),"receipt");
        check(a.at==at("2026-12-28T11:26"),"time");
        check(parse("out food 9。49 华莱士 。y").direct,"Chinese keyboard");
        check(parse("o c 14.5 .y").amount==1450,"decimal");
        check(parse("O C 14．00 ．Y").direct,"uppercase");
        check(parse("o c 14.00 \"iced coffee\"").memo.equals("iced coffee"),"quote");
        check(parse("i pay 3000").cat==13,"salary");
        check(parse("i allow 1500").kind==IN,"allowance");
        check(parse("ref food 9.49").kind==REFUND,"refund");
        check(parse("m cash 500").kind==INTERNAL,"transfer");
        check(parse("o f 1 .d 20260228 .t 0000").at==at("2026-02-28T00:00"),"date start");
        check(parse("o f 1 .d 2026.12.27 .t 23:59").at==at("2026-12-27T23:59"),"date with dots");
        check(parse("ls .v").verbose&&parse("ls 。v").verbose,"verbose");
        check(!parse("ls").verbose&&parse("ls").limit==5,"quiet default");
        check(parse("ls m .c c .n 8 .k o .v").limit==8,"filters");
        check(parse("sum 202612 .c f").from==at("2026-12-01T00:00"),"month");
        check(parse("sum 20261227").to==at("2026-12-28T00:00"),"day");
        check(parse("sum lw").to==at("2026-12-27T22:00"),"weekend");
        check(parse("sum w").from==parse("sum lw").to,"no gap");
        check(parse("sum lm").to==parse("sum m").from,"month rollover");
        check(parse("sum yd").to==parse("sum d").from,"today");
        check(parse("cat in").help.contains("salary")&&!parse("cat in").help.contains("food"),"income only");
        check(parse("cat").help.contains("coffee/c"),"catalog");
        check(parse("o .h").help.contains(".y")&&parse("help sum").help.contains(".v"),"help");
        check(Types.infer(OUT,"华莱士")==0&&Types.infer(IN,"实习工资")==13,"infer");
        check(Types.infer(OUT,"茶百道 冰美式")==10,"coffee classification");
        check(Types.infer(OUT,"视频会员")==12,"subscription");
        check(Types.infer(INTERNAL,"零钱提现")==18,"cash");
        check(Types.infer(REFUND,"华莱士·退款")==0,"refund");
        Set<String> codes=new HashSet<>();
        for(int id=0;id<Types.ALL.length;id++){
            Types.Cat c=Types.ALL[id];
            check(codes.add(c.code)&&Types.lookup(c.code)==id,"unique code "+id);
            if(!c.alias.isEmpty())check(codes.add(c.alias)&&Types.lookup(c.alias)==id,"alias");
            for(int k=0;k<4;k++){
                String line=Types.SHORT[k]+" "+c.code+" 1.01";
                if(c.allows(k))check(parse(line).cat==id,"valid "+line);else invalid(line);
            }
        }
        for(String s:new String[]{"o f 0","o f 9.499","o f 9.49.y","o f -2","o f 3.0.3","o f 1e3","o f 3 .v",
            "o f 12 .t 2560","o f 1 .t 1600","o f 2 .d 20260229","o f 1 .d 20270101","o f 1 .y .y",
            "o f 1 \"unfinished","o f 1 .z","o foo 15","o f 1 2","o f 2 .y;echo","o f 2\nok","ok .y",
            "sum w .c salary .k o","sum 2026-02-29","sum .y","ls .n 21","ls .n 0","ls .n","ls .c",
            "ls .v .v","ls .c ?","cat all","sum wid","ls d m","ls .k fake"})invalid(s);
        System.out.println("CLI PASS: "+n+" assertions.");
    }
}
