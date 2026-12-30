package io.qyh.wxbook;

import java.time.*;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

public final class AgendaCheck {
    private static final LocalDate DEC=LocalDate.of(2026,12,31);
    private static final long NOW=time(DEC.atTime(23,59,59));
    private static int checks;
    private static void ok(boolean condition,String name){
        if(!condition)throw new AssertionError(name);
        checks++;
    }
    private static Agenda parse(String raw){
        if(!Cli.accepts(raw)||Cli.write(raw))throw new AssertionError(raw);
        Cli c=Cli.parse(raw,NOW,NOW);
        if(c.op!=Cli.Op.AGENDA)throw new AssertionError(raw);
        return c.agenda;
    }
    private static void reject(String raw,long at,long now){
        try{Cli.parse(raw,at,now);throw new AssertionError(raw);}
        catch(Cli.Bad expected){checks++;}
    }
    public static void main(String[] ignored){
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
        LocalDate jan=DEC.plusDays(1);
        ok(parse("day").day.equals(DEC),"Beijing today");
        ok(parse("DAY yd").day.equals(DEC.minusDays(1)),"yesterday");
        ok(parse("$ day tm").day.equals(jan),"tomorrow");
        ok(parse("day 20280229").day.equals(LocalDate.of(2028,2,29)),"leap date");
        ok(parse("day 2026。12。31").day.equals(DEC),"phone dot");
        ok(parse("ddl").scope==Agenda.Scope.OPEN,"open");
        ok(parse("ddl all").scope==Agenda.Scope.OPEN,"explicit open");
        ok(parse("ddl late").scope==Agenda.Scope.LATE,"late");
        ok(parse("ddl CLOSED .p 6").scope==Agenda.Scope.CLOSED,"closed");
        ok(parse("ddl 20270101 。p 2").page==2,"page");
        ok(parse("ddl .p 7").page==7,"all page");
        ok(parse("ddl tm").day.equals(jan),"tomorrow filter");
        ok(parse("ddl add Math 1").title.equals("Math 1"),"bare spaces");
        ok(parse("ddl add 报告").day.equals(DEC),"default date");
        ok(parse("ddl add 。d TM “阅读 C++”").title.equals("阅读 C++"),"quotes");
        ok(parse("ddl add 作业 ．D 2027.01.01").day.equals(jan),"full width option");
        ok(parse("ddl add 任务 .d yd").day.equals(DEC.minusDays(1)),"overdue");
        ok(parse("ddl DONE #7").id==7,"copy id");
        ok(parse("ddl undo 3").action==Agenda.Action.UNDO,"undo");
        ok(parse("ddl mv 1 20270101").day.equals(jan),"move");
        ok(Agenda.monday(DEC).equals(LocalDate.of(2026,12,28)),"Monday");
        ok(Agenda.monday(LocalDate.of(2027,1,3)).equals(Agenda.monday(DEC)),"Sunday on same calendar week");
        ok(Cli.parse("man ddl",NOW,NOW).help.contains("ddl mv"),"man ddl");
        ok(Cli.parse("day .h",NOW,NOW).help.contains("YYYYMMDD"),"man day");
        for(String cmd:new String[]{"ddl add 任务","ddl add 任务 .d tm","ddl done 1","ddl undo #42","ddl mv 2 tm"}){
            reject(cmd,NOW-600001,NOW);
            reject(cmd,NOW+60001,NOW);
            reject(cmd,NOW,NOW+1000);
            ok(ConsoleSession.recallable(cmd).isEmpty(),"no accidental second write");
            ok(Terminal.shown(cmd,"ok:").equals("ddl"),"redact original title");
        }
        ok(Cli.parse("ddl",NOW,NOW+1000).agenda.scope==Agenda.Scope.OPEN,"reads use current date");
        ok(ConsoleSession.complete("dd").equals(Collections.singletonList("ddl")),"command completion");
        ok(ConsoleSession.complete("ddl do").equals(Collections.singletonList("done")),"subcommands");
        ok(ConsoleSession.complete("ddl add 任务 。d t").equals(Collections.singletonList("tm")),"time shortcuts");
        ok(ConsoleSession.complete("ddl add 原").isEmpty(),"never complete titles");
        ConsoleSession session=new ConsoleSession();
        session.append("ddl add 待办事项","ok: 已新增");
        ok(session.history.isEmpty()&&session.screen.getLast().cmd.equals("ddl"),"no title in history");
        for(String invalid:new String[]{"ddl add","ddl add .d tm","ddl add .d x 任务","ddl add A .d tm .d tm",
                "ddl add A .y","ddl add \u200b","ddl add “　 ”","ddl add \u202eX","ddl add \"a\nb\"",
                "ddl add "+String.join("",Collections.nCopies(81,"a")),"day w","day 00000101","day 20270229","day 20261331",
                "day 20260101 x","day .p 1","ddl d .p 0","ddl .p","ddl late .p +2","ddl .p 100000000",
                "ddl done","ddl done #0","ddl done -1","ddl done 9223372036854775808","ddl undo x",
                "ddl done 2 3","ddl mv 2","ddl mv tm 2","ddl mv 2 20260229","ddl rm 1","ddl wx on",
                "ddl add 事项 .d","ddl tm d","ddl add a\nok","ddl closed .p 2 .p 1"})
            reject(invalid,NOW,NOW);
        System.out.println("AGENDA PASS: "+checks+" assertions.");
    }
}
