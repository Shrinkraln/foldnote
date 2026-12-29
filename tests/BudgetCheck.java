package io.qyh.wxbook;

import java.time.LocalDateTime;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

public class BudgetCheck {
    static int n;
    static long at(String value){return time(LocalDateTime.parse(value));}
    static final long NOW=at("2026-12-29T12:00");
    static void check(boolean ok,String test){if(!ok)throw new AssertionError(test);n++;}
    static Cli parse(String s){return Cli.parse(s,NOW,NOW);}
    static void reject(String s,long sent,long now){
        try{Cli.parse(s,sent,now);throw new AssertionError(s);}catch(Cli.Bad e){n++;}
    }
    public static void main(String[] args){
        check(Cli.accepts("bud 1800")&&Cli.accepts("BUDGET LM")&&!Cli.write("bud"),"not an accounting draft");
        check(parse("bud").op==Cli.Op.BUDGET&&parse("bud").amount==Budget.READ,"query");
        check(parse("bud 1800").amount==180000&&parse("bud 1800").cat==Budget.TOTAL,"monthly total");
        check(parse("bud 0.01").amount==1&&parse("bud 99999999.99").amount==9999999999L,"fen limits");
        check(parse("bud .c c 200").cat==10&&parse("bud 200 .c coffee").amount==20000,"either order");
        check(parse("$ BUDGET ．C F 20。05").cat==0&&parse("bud 。c f 20．05").amount==2005,"keyboard dots");
        check(parse("bud off .c c").amount==Budget.OFF&&parse("bud off").cat==Budget.TOTAL,"disable scopes");
        check(parse("bud .c c").amount==Budget.READ&&parse("bud m").from==at("2026-12-01T00:00"),"current month");
        check(parse("bud lm .c c").from==at("2026-11-01T00:00"),"last month");
        check(parse("bud .h").help.equals(Budget.MAN)&&parse("man budget").help.equals(Budget.MAN),"manual");
        check(ConsoleSession.recallable("bud off").isEmpty()&&ConsoleSession.recallable("BUDGET 45").isEmpty(),"no write recall");
        check(ConsoleSession.complete("bu").contains("bud")&&ConsoleSession.complete("bud .c c").equals(Collections.singletonList("coffee")),"tab");
        check(!ConsoleSession.complete("bud .c ").contains("salary")&&!ConsoleSession.complete("budget .c ").contains("cash"),"only expenses");
        for(int cat:Types.ids(OUT)){
            String code=Types.ALL[cat].code;
            check(parse("bud .c "+code+" 5").cat==cat,"expense "+code);
        }
        for(String bad:new String[]{"bud .c","bud .c xxx","bud .c pay","bud .c save","bud .c f .c c",
            "bud .y","bud .c f .v","bud .k i","bud 9.901","bud 0","bud -1","bud 18 15","bud +2",
            "bud 1,000","bud .1","bud 1.","bud 100000000","bud 0。00","bud 1e3","bud 20元",
            "bud 20 off","bud 20 lm","bud lm off","bud m 100","bud 100\nok","bud all off","bud .c 14","bud 999.99; delete"})
            reject(bad,NOW,NOW);
        long jan=at("2027-01-01T00:00");
        reject("bud 1600",jan-1,jan);reject("bud off",NOW-600001,NOW);reject("bud off",NOW+60001,NOW);
        check(Cli.parse("bud lm",jan,jan).from==at("2026-12-01T00:00"),"year boundary");
        Budget b=new Budget(Period.current(true,NOW),NOW);
        check(b.days==3&&b.describe(-1).contains("未设预算"),"include today");
        Budget.Line total=new Budget.Line(-1,10000),coffee=new Budget.Line(10,1500);
        b.lines.put(-1,total);b.lines.put(10,coffee);
        b.add(OUT,10,1400);b.add(OUT,0,1850);b.add(IN,13,100000);b.add(INTERNAL,18,9500);
        check(total.used==3250&&coffee.used==1400,"income, transfers excluded");
        check(coffee.level()==1&&coffee.daily(3)==33&&coffee.balance().equals("剩余 ¥1.00"),"daily rounded down");
        b.add(REFUND,0,250);check(total.left()==7000&&coffee.left()==100,"category refund");
        b.add(OUT,10,100);check(coffee.level()==2&&coffee.balance().equals("已用完"),"exact");
        b.add(OUT,10,1);check(coffee.progress()==1&&coffee.balance().equals("超出 ¥0.01")&&coffee.daily(3)==0,"over");
        check(b.describe(10).contains("咖啡")&&!b.describe(10).contains("总预算"),"single budget");
        check(b.receipt(Collections.singleton(0)).contains("总预算")&&!b.receipt(Collections.singleton(0)).contains("咖啡"),"only touched scopes");
        check(b.receipt(Collections.singleton(10)).contains("warn: 本月咖啡"),"overspend warning");
        b.add(REFUND,10,2000);check(coffee.used==-499&&coffee.left()==1999&&coffee.progress()==0,"net credit");
        for(int v:new int[]{0,7999,8000,9999,10000,10001}){
            total.used=v;check(total.level()==(v<8000?0:v<10000?1:2),"color "+v);
        }
        long leap=at("2028-02-01T00:00");Period feb=Period.current(true,leap);
        check(new Budget(feb,leap).days==29&&new Budget(feb,feb.to-1).days==1,"leap day");
        Budget old=new Budget(feb,feb.to);old.lines.put(-1,total);
        check(old.days==0&&!old.describe(-1).contains("日均"),"no daily limit for past months");
        System.out.println("BUDGET PASS: "+n+" assertions.");
    }
}
