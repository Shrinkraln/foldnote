package io.qyh.wxbook;

import java.util.*;
import static io.qyh.wxbook.Ledger.*;

/** Plain text shared with WeChat. The prompt is a display convention, never a shell. */
final class Terminal {
    static final String VERSION="1.11", PROMPT="wx@book:~$ ";
    static final String EMPTY="warn: 没有待确认的草稿，可能已过期";
    static final String CANCEL="ok: 已取消本对话的草稿";
    static final String CONFIRM="save? [y/n]  10 分钟内确认";
    static final String FAILURE="error: 操作未完成，请用 ls 核对后再试";
    static final String HELP=
        "usage: DIR CAT AMT [NOTE] [OPTS]\n"+
        "  o  out    支出    i  in    收入\n"+
        "  r  ref    退款    m  mv    划转\n"+
        "  .y  直接记入   .d 日期   .t 时间\n\n"+
        "commands\n"+
        "  y / n      确认 / 取消草稿\n"+
        "  pending    检查当前草稿\n"+
        "  cat [DIR]  分类码\n"+
        "  ls d .v    今日流水含备注\n"+
        "  sum m      本月收支\n"+
        "  day        今日概况\n"+
        "  ddl        截止事项 · man ddl\n"+
        "  bud        月预算与余额\n"+
        "  man ls     用法与选项\n"+
        "  status     本机服务状态\n  power      收信耗电模式\n  power .v   收信统计与等待\n"+
        "  help zh    中文指令\n\n"+
        "examples\n"+
        "$ o f 9.49 华莱士\n$ i pay 3000\n$ sum m .c f";
    static final String LOCAL_HELP="\n\nlocal\n  backup     加密备份\n  restore    预览恢复\n  power now  快速收信 2 分钟\n  power quiet  定时停收\n  history    输入历史\n  clear      清屏，不删账\n  Tab  补全    ↑ ↓  回看";
    static final String ZH=
        "usage: 每次发送一条指令\n"+
        "  记账 午饭18，咖啡14，地铁3\n  确认记账 / 取消\n"+
        "  本周账单 / 上月报表 / 最近流水\n  这个月咖啡花了多少钱\n  bud 1800 / bud .c c 200 / bud\n"+
        "  今天数学学了两个小时 / 本周学习\n  投递 英杰 / 面试 英杰 / 求职进度\n\n"+
        "# 联网查询\n  BMS进度 / 小车进度 / AI简报\n  问助手 问题  # 可选模型\n\n$ help";
    static final String QUERY=
        "usage: ls [PERIOD] [.n N] [.v]\n"+
        "       sum [PERIOD]\n"+
        "options\n  .c CAT   分类    .k DIR   方向\n"+
        "  .n 1..20 笔数    .v       备注\n"+
        "  # .n / .v 仅适用于 ls\n"+
        "period\n  d / yd    今天 / 昨天\n  w / lw    本周 / 上周\n"+
        "  m / lm    本月 / 上月\n  all       全部\n  YYYYMM 或 YYYYMMDD\n"+
        "# ls 默认最近 5 笔\n# sum 默认本周，周日 22:00 换周\n\n"+
        "$ ls m .c coffee .n 8\n$ sum w .k out";
    static final String RECORD=
        "usage: DIR CAT AMT [NOTE] [OPTS]\n"+
        "  out/o  支出     in/i  收入\n  ref/r  退款     mv/m  内部划转\n"+
        "  AMT    正数，单位元，最多两位小数\n  NOTE   有空格时加双引号\n"+
        "options\n  .y  直接入账，仍查重\n  .d  20261228 或 2026.12.28\n  .t  1126 或 11:26（北京时间）\n"+
        "# 默认生成草稿，发 y 确认或 n 取消\n$ cat";
    static final String DRAFT="usage: y | n | pending\n  y / ok      确认草稿\n  n / cancel  取消草稿\n  pending     查看草稿\n# 本机与微信的草稿独立";
    static String strip(String raw){
        return raw.trim().replaceFirst("^(?:wx@book:~)?[$＄][\\t \\u3000]+","")
            .replaceFirst("^/","").trim();
    }
    static String clean(String s){
        return s.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"," ").trim();
    }
    // Only echo recognized accounting commands. Never echo a question, key or pairing code.
    static String echo(String raw){
        String s=strip(raw);
        if(s.isEmpty()||s.length()>140||s.matches("(?s).*[\\r\\n\\p{Cf}\\p{Zl}\\p{Zp}].*")||
            has(s,"(?i)sk-[a-z0-9_-]+|密码|授权码|验证码|配对|bearer |token|secret|问助手"))return "";
        if(!Cli.accepts(s)||Cli.first(s).equals("ddl"))return "";
        return clean(s);
    }
    static String shown(String raw,String out){
        String cmd=echo(raw);
        if(!cmd.isEmpty()&&!out.startsWith("error:"))return cmd;
        String head=Cli.first(strip(raw));
        // Invalid parameters may contain arbitrary private text.
        if(Cli.accepts(strip(raw)))return head;
        String msg=strip(raw);
        if(msg.startsWith("问助手"))return "ask";
        if(msg.matches("帮助|菜单|怎么用|你好|开始|功能"))return "help zh";
        if(msg.matches("确认|确认记账|确认入账|确认保存"))return "ok";
        if(msg.matches("取消|取消记账|取消入账"))return "cancel";
        if(msg.matches("最近流水|最近记录"))return "ls";
        if(out.startsWith("pending:"))return "记账";
        if(out.contains("study "))return "学习";
        if(out.contains("COMPANY")||out.startsWith("ok: jobs"))return "求职进度";
        if(out.startsWith("# git log")||out.startsWith("# AI 简报"))return "query";
        if(out.startsWith("# ")&&out.contains("笔  CNY"))return "sum";
        if(head.matches("[a-z0-9_.-]{1,24}")&&!head.startsWith("sk-"))return head;
        return "input";
    }
    static String commandError(String s){
        String head=Cli.first(s);
        return "error: "+(head.matches("[a-z0-9_.-]{1,24}")&&!head.startsWith("sk-")?head+": ":"")+"command not found\nhint: help | help zh";
    }
    static String padded(String s,int width){
        StringBuilder buf=new StringBuilder(s);
        while(buf.length()<width)buf.append(' ');
        return buf.toString();
    }
    static String right(String s,int width){
        StringBuilder buf=new StringBuilder();
        while(buf.length()+s.length()<width)buf.append(' ');
        return buf.append(s).toString();
    }
    static String data(int k,int category,long cents){
        return padded(Types.ACTION[k],4)+" "+padded(Types.ALL[Types.norm(k,category)].code,7)+" "+right(fmt(cents),7);
    }
    static String entry(Row r,boolean showNote){
        return date(r.at,"MM/dd HH:mm")+"  "+data(r.kind,r.cat,r.amt)
            +"\n  "+KINDS[r.kind]+" / "+Types.ALL[r.cat].zh
            +(showNote&&!r.memo.isEmpty()?"  "+clean(r.memo):"");
    }
    static String draft(int count,long when){
        return "pending: 待确认  "+date(when,"yyyy-MM-dd")+"\n# 待记 "+count+" 笔  CNY";
    }
    static String receipt(List<Row> rows,int expected){
        int skipped=expected-rows.size();
        if(rows.isEmpty())return "warn: 同额同方向，已跳过 "+skipped+" 笔\nhint: ls";
        StringBuilder s=new StringBuilder("ok: 已记入 "+rows.size()+" 笔");
        for(Row r:rows)s.append("\n").append(entry(r,true));
        if(skipped>0)s.append("\nwarn: 同额同方向，跳过 ").append(skipped).append(" 笔");
        return s.toString();
    }
    static String totals(Cli q,Summary s,int count){
        StringBuilder b=new StringBuilder("# ").append(q.title).append("  ").append(count).append(" 笔  CNY");
        if(q.kind==-1&&(q.cat==-1||Types.ALL[q.cat].allows(OUT)))
            b.append("\nnet      净支出 ¥").append(fmt(s.net()));
        if(q.kind==-1&&q.cat==-1)b.append("\nbalance  收支差额 ¥").append(fmt(s.balance()));
        b.append("\n\nDIR   COUNT        CNY");
        for(int k=0;k<4;k++){
            if(s.counts[k]==0)continue;
            b.append('\n').append(padded(Types.ACTION[k],5)).append(right(""+s.counts[k],6))
                .append("  ").append(right(fmt(s.sum[k]),9)).append("  ").append(KINDS[k]);
            if(q.cat!=-1)continue;
            List<Integer> ids=new ArrayList<>();
            for(int id:Types.ids(k))if(s.breakdown[k][id]>0)ids.add(id);
            final int kind=k; Collections.sort(ids,(a,z)->Long.compare(s.breakdown[kind][z],s.breakdown[kind][a]));
            for(int id:ids)b.append("\n  ").append(padded(Types.ALL[id].code,10)).append(" ")
                .append(right(fmt(s.breakdown[k][id]),9)).append("  ").append(Types.ALL[id].zh);
        }
        if(s.auto>0)b.append("\nwarn: ").append(s.auto).append(" 笔通知预记，待核对");
        if(s.sum[INTERNAL]>0)b.append("\n# 内部划转不计收支");
        if(q.kind==OUT)b.append("\n# 支出未减退款");
        if(q.cat!=-1&&Types.ALL[q.cat].allows(OUT)&&q.kind==-1)b.append("\n# 只抵扣同分类本期退款");
        return b.toString();
    }
    private Terminal(){}
}
