package io.qyh.wxbook;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import static io.qyh.wxbook.Ledger.local;

/** Day and deadline commands do not use or invalidate the accounting draft. */
final class Agenda {
    static final String DAY="usage: day [d|yd|tm|YYYYMMDD]\n# 北京时间自然日，收支和学习汇总，不列备注或标题";
    static final String USAGE="usage: ddl [d|yd|tm|YYYYMMDD|late|closed] [.p N]\n"+
        "       ddl add 事项 [.d 日期]\n       ddl done ID | ddl undo ID | ddl mv ID 日期";
    static final String MAN=USAGE+"\n# 默认列全部待办，按日期查含已完成。每页 8 项。"+
        "\n# d 今天，yd 昨天，tm 明天，或 YYYYMMDD。late 逾期，closed 已完成。"+
        "\n# 直接保存到本机。微信需在「助手」中开启事项访问。删除仅限工作台。"+
        "\n$ ddl add 提交实验报告 .d tm\n$ ddl\n$ ddl done 3";
    enum Action { DAY, LIST, ADD, DONE, UNDO, MOVE }
    enum Scope { OPEN, LATE, CLOSED, DATE, HOME }
    final Action action;
    Scope scope=Scope.OPEN;
    LocalDate day;
    long id;
    String title="";
    int page=1;
    private Agenda(Action action){this.action=action;}
    static LocalDate monday(LocalDate day){return day.minusDays(day.getDayOfWeek().getValue()-1);}
    static LocalDate date(String text,LocalDate today){
        String s=Cli.calendar(text.toLowerCase(Locale.ROOT));
        switch(s){
            case "d":return today;
            case "yd":return today.minusDays(1);
            case "tm":return today.plusDays(1);
            default:
                if(s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")&&!s.startsWith("0000-")){
                    try{return LocalDate.parse(s);}catch(DateTimeException ignored){}
                }
                throw new Cli.Bad("日期无效，请用 d、yd、tm 或 YYYYMMDD。");
        }
    }
    static String title(String raw){
        String text=raw.replaceAll("^[\\s\\p{Zs}]+|[\\s\\p{Zs}]+$","");
        if(text.isEmpty()||text.length()>80||text.matches("(?s).*[\\p{Cc}\\p{Zl}\\p{Zp}\\u202a-\\u202e\\u2066-\\u2069].*")||
                text.replaceAll("[\\s\\p{Zs}\\p{Cf}]","").isEmpty())
            throw new Cli.Bad("请填写 1 至 80 个字符的单行事项名称。");
        return text;
    }
    private static long id(String s){
        if(s.matches("#?[1-9][0-9]{0,18}")){
            try{return Long.parseLong(s.replace("#",""));}catch(NumberFormatException ignored){}
        }
        throw new Cli.Bad("请用 ddl 列出的正整数编号。");
    }
    static Agenda parse(String command,List<String> words,long at,long now){
        LocalDate today=local(now).toLocalDate();
        if(command.equals("day")){
            if(words.size()>1)throw new Cli.Bad(DAY);
            Agenda a=new Agenda(Action.DAY);
            a.day=words.isEmpty()?today:date(words.get(0),today);
            return a;
        }
        String op=words.isEmpty()?"":words.get(0).toLowerCase(Locale.ROOT);
        if(!op.matches("add|done|undo|mv")){
            Agenda a=new Agenda(Action.LIST);
            if(!words.isEmpty()&&!op.equals(".p")){
                words.remove(0);
                if(op.equals("late"))a.scope=Scope.LATE;
                else if(op.equals("closed"))a.scope=Scope.CLOSED;
                else if(!op.equals("all")){a.day=date(op,today);a.scope=Scope.DATE;}
            }
            if(!words.isEmpty()){
                if(words.size()!=2||!words.get(0).equals(".p")||!words.get(1).matches("[1-9][0-9]{0,7}"))
                    throw new Cli.Bad(USAGE);
                a.page=Integer.parseInt(words.get(1));
            }
            return a;
        }
        if(at<now-600000||at>now+60000||!local(at).toLocalDate().equals(today))
            throw new Cli.Bad("指令过期或已跨日，事项未更改。请核对日期后重发。");
        if(op.equals("add")){
            Agenda a=new Agenda(Action.ADD);a.day=today;
            boolean dated=false;
            StringBuilder name=new StringBuilder();
            for(int i=1;i<words.size();i++){
                String token=words.get(i);
                if(token.equals(".d")){
                    if(dated||++i>=words.size())throw new Cli.Bad(USAGE);
                    a.day=date(words.get(i),today);dated=true;
                }else{
                    if(Cli.option(token))throw new Cli.Bad(USAGE);
                    if(name.length()>0)name.append(' ');
                    name.append(token);
                }
            }
            a.title=title(name.toString());
            return a;
        }
        boolean move=op.equals("mv");
        if(words.size()!=(move?3:2))throw new Cli.Bad(USAGE);
        Agenda a=new Agenda(move?Action.MOVE:op.equals("done")?Action.DONE:Action.UNDO);
        a.id=id(words.get(1));
        if(move)a.day=date(words.get(2),today);
        return a;
    }
}
