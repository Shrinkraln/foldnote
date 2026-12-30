package io.qyh.wxbook;

import java.time.*;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

/** Small, strict vocabulary. No shell, interpolation, process execution or network. */
final class Cli {
    static final String HELP=Terminal.HELP, QUERY=Terminal.QUERY, RECORD=Terminal.RECORD;
    static final String[] SAMPLES={"o f 9.49 华莱士","i pay 3000","r shop 59","m cash 200"};
    static final String USAGE="usage: help [CMD] | cat [DIR]";
    enum Op { HELP, ADD, COMMIT, CANCEL, PENDING, LIST, TOTAL, AGENDA, BUDGET, STATUS, POWER, SESSION }
    Op op;
    int kind=-1,cat=-1,limit=5;
    long at,amount,from=0,to=Long.MAX_VALUE;
    boolean direct,verbose;
    Agenda agenda;
    QuietHours quiet; // null reads the current schedule, OFF explicitly disables it
    String memo="",title="",help="";
    private Cli(Op op){this.op=op;}
    static class Bad extends IllegalArgumentException{Bad(String why){super(why);}}
    static String first(String s){
        return normalize(Terminal.strip(s).split("[\\s\\p{Zs}]+",2)[0]).toLowerCase(Locale.ROOT);
    }
    // An option prefix only appears at the start of a standalone token.
    static String normalize(String v){
        if(v.matches("(?:--?|[.。．])[a-zA-Z]+")){
            return "."+v.replaceFirst("^(?:--?|[.。．])","").toLowerCase(Locale.ROOT);
        }
        return v;
    }
    static boolean option(String token){
        return token.startsWith(".")||token.startsWith("-")||token.startsWith("。")||token.startsWith("．");
    }
    static String calendar(String value){
        String v=value.replace('。','.').replace('．','.').replace('.','-');
        if(v.matches("[0-9]{6}"))return v.substring(0,4)+"-"+v.substring(4);
        if(v.matches("[0-9]{8}"))return v.substring(0,4)+"-"+v.substring(4,6)+"-"+v.substring(6);
        return v;
    }
    static boolean accepts(String s){
        String x=first(s);
        return Types.kind(x)>=0||x.matches("help|man|[.]h|[.]help|cat|cats|ls|sum|day|ddl|bud|budget|ok|y|cancel|n|pending|clear|history|status|power|version|[.]version");
    }
    static boolean write(String s){return Types.kind(first(s))>=0;}
    // Quoted strings stay one argument. No substitutions or escape sequences.
    static List<String> split(String raw){
        if(raw.length()>512||raw.matches("(?s).*[\\r\\n\\x00\\u2028\\u2029].*"))throw new Bad("一次只接受一条命令。");
        List<String> parts=new ArrayList<>();int p=0;
        while(p<raw.length()){
            char c=raw.charAt(p);
            if(space(c)){p++;continue;}
            if(c=='"'||c=='\''||c=='“'){
                char end=c=='“'?'”':c;
                int left=++p;
                while(p<raw.length()&&raw.charAt(p)!=end)p++;
                if(p==raw.length()||p==left||p+1<raw.length()&&!space(raw.charAt(p+1)))throw new Bad("请检查备注的引号。");
                String note=raw.substring(left,p++).trim();
                if(option(note)||note.isEmpty())throw new Bad("请检查备注。");
                parts.add(note);
            }else{
                int left=p;
                while(p<raw.length()&&!space(raw.charAt(p)))p++;
                String token=raw.substring(left,p);
                if(token.indexOf('"')!=-1||token.indexOf('”')!=-1)throw new Bad("请检查备注的引号。");
                parts.add(normalize(token));
            }
        }
        return parts;
    }
    static boolean space(char c){return Character.isWhitespace(c)||Character.isSpaceChar(c);}
    private static Cli info(String s){Cli a=new Cli(Op.HELP);a.help=s;return a;}
    static Cli explain(String topic){
        int k=Types.kind(topic);
        if(k>=0)return info(RECORD+"\n\n"+Types.names(k)+"\n$ "+SAMPLES[k]);
        if(topic.matches("ls|sum"))return info(QUERY);
        if(topic.matches("cat|cats"))return info(Types.catalog());
        if(topic.matches("y|n|ok|cancel|pending"))return info(Terminal.DRAFT);
        if(topic.equals("zh"))return info(Terminal.ZH);
        if(topic.matches("history|clear"))return info("usage: history | history .c | clear\n# 仅限本机终端\n# clear 清屏，history .c 同时清除输入历史\n# 不删除账目或草稿");
        if(topic.equals("ddl"))return info(Agenda.MAN);
        if(topic.equals("day"))return info(Agenda.DAY);
        if(topic.matches("bud|budget"))return info(Budget.MAN);
        if(topic.equals("power"))return info(Pace.MAN);
        if(topic.equals("status"))return info("usage: status\n# 查看本机服务状态，不连接外部服务");
        if(topic.matches("version|[.]version"))return info("foldnote "+Terminal.VERSION);
        if(!topic.matches("help|man|[.]h|[.]help|"))throw new Bad("no manual entry\nhint: help");
        return info(HELP);
    }
    static Cli parse(String raw,long at,long now){
        List<String> t=split(Terminal.strip(raw));
        if(t.isEmpty())throw new Bad(USAGE);
        String head=t.remove(0).toLowerCase(Locale.ROOT);
        if(head.matches("help|man|[.]help|[.]h")){
            if(t.size()>1)throw new Bad("usage: man [CMD]");
            return explain(t.isEmpty()?"":t.get(0).toLowerCase(Locale.ROOT));
        }
        if(t.contains(".h")||t.contains(".help"))return explain(head);
        if(head.equals("cat")||head.equals("cats")){
            if(t.isEmpty())return info(Types.catalog());
            if(t.size()!=1||Types.kind(t.get(0))<0)throw new Bad("usage: cat [out|in|ref|mv]");
            return info(Types.names(Types.kind(t.get(0))));
        }
        if(head.matches("clear|history")){
            if(!t.isEmpty()&&!(head.equals("history")&&t.size()==1&&t.get(0).equals(".c")))
                throw new Bad("usage: clear | history [.c]");
            Cli r=new Cli(Op.SESSION);r.title=head+(t.isEmpty()?"":" .c");return r;
        }
        if(head.matches("day|ddl")){
            Cli r=new Cli(Op.AGENDA);r.agenda=Agenda.parse(head,t,at,now);return r;
        }
        if(head.matches("bud|budget")){
            Cli r=new Cli(Op.BUDGET);Budget.parse(r,t,at,now);return r;
        }
        if(head.equals("power")){
            if(!t.isEmpty()&&"quiet".equalsIgnoreCase(t.get(0))){
                Cli r=new Cli(Op.POWER);r.title="quiet";
                if(t.size()==1)return r;
                if(t.size()==2&&"off".equalsIgnoreCase(t.get(1))){r.quiet=QuietHours.OFF;return r;}
                if(t.size()!=3)throw new Bad(QuietHours.USAGE);
                r.quiet=QuietHours.of(QuietHours.minute(t.get(1)),QuietHours.minute(t.get(2)));
                if(!r.quiet.enabled())throw new Bad(QuietHours.USAGE+"\n# 请输入两个不同的 24 小时时刻，例如 2300 0700");
                return r;
            }
            if(t.size()>1||(!t.isEmpty()&&!t.get(0).toLowerCase(Locale.ROOT).matches("eco|live|sleep|now|[.]v")))
                throw new Bad(Pace.USAGE);
            Cli r=new Cli(Op.POWER);r.title=t.isEmpty()?"":t.get(0).toLowerCase(Locale.ROOT);return r;
        }
        if(head.matches("version|[.]version|status")){
            if(!t.isEmpty())throw new Bad("usage: "+head);
            return head.equals("status")?new Cli(Op.STATUS):explain("version");
        }
        if(head.matches("ok|y|cancel|n|pending")){
            if(!t.isEmpty())throw new Bad(head+" 不接受额外参数。");
            return new Cli(head.matches("ok|y")?Op.COMMIT:head.matches("cancel|n")?Op.CANCEL:Op.PENDING);
        }
        int k=Types.kind(head);
        if(k>=0)return add(k,t,at,now);
        if(head.matches("ls|sum"))return query(head.equals("ls"),t,now);
        throw new Bad(USAGE);
    }
    private static String value(List<String> t,int pos){
        if(pos>=t.size()||option(t.get(pos)))throw new Bad("选项缺少参数\nhint: man ls | man out");
        return t.get(pos);
    }
    private static Cli add(int k,List<String> t,long stamp,long now){
        Cli r=new Cli(Op.ADD);r.kind=k;
        List<String> args=new ArrayList<>();
        String day=null,time=null;
        for(int i=0;i<t.size();i++){
            String v=t.get(i);
            if(v.equals(".y")||v.equals(".yes")){
                if(r.direct)throw new Bad("不要重复 .y。");r.direct=true;
            }else if(v.equals(".d")||v.equals(".date")){
                if(day!=null)throw new Bad("只能指定一个日期。");day=calendar(value(t,++i));
            }else if(v.equals(".t")||v.equals(".time")){
                if(time!=null)throw new Bad("只能指定一个时间。");time=value(t,++i).replace('：',':');
                if(time.matches("[0-9]{4}"))time=time.substring(0,2)+":"+time.substring(2);
            }else if(option(v))throw new Bad("无效参数或金额\nusage: o f 9.49 .y");
            else args.add(v);
        }
        if(args.size()<2||args.size()>3)throw new Bad("usage: DIR CAT AMT [NOTE] [OPTS]\n$ "+SAMPLES[k]+"\n带空格的备注请用双引号括起。");
        r.cat=Types.lookup(args.get(0));
        if(r.cat<0||!Types.ALL[r.cat].allows(k))throw new Bad("该方向不支持这个分类\n"+Types.names(k));
        String amount=args.get(1).replace('。','.').replace('．','.');
        if(!amount.matches("[0-9]{1,8}(?:\\.[0-9]{1,2})?"))throw new Bad("金额必须是正数，以元为单位，最多两位小数。例如 9.49。");
        r.amount=fen(amount);
        if(r.amount==0)throw new Bad("金额必须大于 0。");
        if(args.size()==3){
            r.memo=args.get(2);
            if(r.memo.length()>40||r.memo.matches(".*[\\p{Cc}\\p{Cf};&|<>$\\x60；].*")||r.memo.matches("[\\d\\s.,，+\\-]+"))
                throw new Bad("备注限 40 个字符，请勿只填数字或拼接多条命令。");
        }
        if(stamp<now-600000||stamp>now+60000)throw new Bad("消息时间异常，请重新发出指令。");
        r.at=stamp;
        if(day!=null||time!=null){
            try{
                LocalDateTime sent=local(stamp);
                if(day!=null&&!day.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new DateTimeException("date");
                if(time!=null&&!time.matches("[0-9]{2}:[0-9]{2}"))throw new DateTimeException("time");
                LocalDate date=day==null?sent.toLocalDate():LocalDate.parse(day);
                LocalTime hm=time==null?sent.toLocalTime().withSecond(0).withNano(0):LocalTime.parse(time);
                r.at=Ledger.time(date.atTime(hm));
            }catch(DateTimeException ex){throw new Bad("请核对日期和时间，例如 .d 20261228 .t 1126。");}
        }
        if(r.at>now||r.at<Ledger.time(LocalDate.of(2010,1,1).atStartOfDay()))throw new Bad("只接受 2010 年以来且不晚于当前的北京时间。");
        return r;
    }
    private static Cli query(boolean list,List<String> t,long now){
        Cli r=new Cli(list?Op.LIST:Op.TOTAL);
        boolean n=false;String span=null;
        for(int i=0;i<t.size();i++){
            String v=t.get(i);
            if(v.equals(".k")||v.equals(".kind")){
                if(r.kind!=-1)throw new Bad("只能指定一个方向。");
                r.kind=Types.kind(value(t,++i));
                if(r.kind<0)throw new Bad("方向可选 out、in、ref、mv。");
            }else if(v.equals(".c")||v.equals(".category")){
                if(r.cat!=-1)throw new Bad("只能指定一个分类。");
                r.cat=Types.lookup(value(t,++i));
                if(r.cat<0)throw new Bad("未知分类\nhint: cat");
            }else if(list&&(v.equals(".n")||v.equals(".limit"))){
                String count=value(t,++i);
                if(n||!count.matches("(?:[1-9]|1[0-9]|20)"))throw new Bad("ls .n 需要 1 至 20 之间的整数。");
                n=true;r.limit=Integer.parseInt(count);
            }else if(list&&(v.equals(".v")||v.equals(".verbose"))){
                if(r.verbose)throw new Bad("不要重复 .v。");r.verbose=true;
            }else if(!option(v)&&span==null)span=v;
            else throw new Bad("参数无效\nusage: "+(list?"ls [PERIOD] [.k DIR] [.c CAT] [.n N] [.v]":"sum [PERIOD] [.k DIR] [.c CAT]"));
        }
        if(r.kind>=0&&r.cat>=0&&!Types.ALL[r.cat].allows(r.kind))
            throw new Bad("方向和分类不匹配。\n"+Types.names(r.kind));
        r.period(span==null?(list?"all":"w"):calendar(span.toLowerCase(Locale.ROOT)),now);
        if(r.kind>=0)r.title+=" · "+KINDS[r.kind];
        if(r.cat>=0)r.title+=" · "+Types.ALL[r.cat].zh;
        return r;
    }
    private void period(String span,long now){
        LocalDate today=local(now).toLocalDate();
        if(span.equals("all")){
            title="全部";from=0;to=now+1;
        }else if(span.equals("d")||span.equals("yd")){
            boolean yesterday=span.equals("yd");LocalDate when=yesterday?today.minusDays(1):today;
            title=yesterday?"昨天":"今天";from=time(when.atStartOfDay());to=time(when.plusDays(1).atStartOfDay());
        }else if(span.matches("w|lw|m|lm")){
            boolean month=span.endsWith("m"),previous=span.startsWith("l");
            Ledger.Period p=Ledger.Period.current(month,now).plus(previous?-1:0);
            title=(previous?"上":"本")+(month?"月":"周");from=p.from;to=p.to;
        }else{
            try{
                if(span.matches("[0-9]{4}-[0-9]{2}")){
                    YearMonth m=YearMonth.parse(span);
                    from=time(m.atDay(1).atStartOfDay());to=time(m.plusMonths(1).atDay(1).atStartOfDay());
                }else if(span.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")){
                    LocalDate day=LocalDate.parse(span);
                    from=time(day.atStartOfDay());to=time(day.plusDays(1).atStartOfDay());
                }else throw new DateTimeException("span");
                title=span;
            }catch(DateTimeException ex){throw new Bad("周期无效，可用 d、yd、w、lw、m、lm、all 或 YYYYMM、YYYYMMDD。");}
        }
        to=Math.min(to,now+1);
    }
}
