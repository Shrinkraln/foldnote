package io.qyh.wxbook;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.*;

/** Monetary values are integer fen. Intervals are closed on the left and open on the right. */
final class Ledger {
    static final ZoneId Z=ZoneId.of("Asia/Shanghai");
    static final int OUT=0, IN=1, REFUND=2, INTERNAL=3;
    static final String[] KINDS={"支出","收入","退款","内部划转"};
    static final String[] CATS=Types.expenseNames();
    static int cat(String s){return Types.infer(OUT,s);}
    static boolean has(String s,String pat){return Pattern.compile(pat).matcher(s).find();}
    static String hash(String s){
        try {
            byte[] b=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb=new StringBuilder();
            for(byte x:b) sb.append(Integer.toHexString(256+(x&255)).substring(1));
            return sb.toString();
        }catch(Exception e){throw new IllegalStateException();}
    }
    static long fen(String s) {
        BigDecimal a=new BigDecimal(s.replaceAll("[,，￥¥元\\s]",""));
        if(a.signum()<0 || a.compareTo(new BigDecimal("99999999.99"))>0)throw new IllegalArgumentException();
        return a.movePointRight(2).longValueExact();
    }
    static String fmt(long n){return String.format(Locale.US,"%,.2f",BigDecimal.valueOf(n,2));}
    static long time(LocalDateTime t){return t.atZone(Z).toInstant().toEpochMilli();}
    static LocalDateTime local(long t){return LocalDateTime.ofInstant(Instant.ofEpochMilli(t),Z);}
    static String date(long t,String pattern){return local(t).format(DateTimeFormatter.ofPattern(pattern,Locale.CHINA));}
    static final class Row {
        String id,src,memo; long at,amt; int kind,cat; boolean marked;
        Row(String id,long t,long f,int k,int c,String s){this(id,t,f,k,c,s,"",false);}
        Row(String id,long t,long f,int k,int c,String s,String memo,boolean marked){
            this.id=id;at=t;amt=f;kind=k;cat=Types.norm(k,c);src=s;
            this.memo=memo==null?"":memo;this.marked=marked;
        }
        String source(){return "x".equals(src)?"账单":"n".equals(src)?"通知预记":"b".equals(src)?"助手手记":"手记";}
    }
    static final class Period {
        final boolean month; final long from,to,due;
        Period(boolean m,LocalDateTime end) {
            month=m; from=time(m?end.minusMonths(1):end.minusWeeks(1));
            to=time(end); due=m?time(end.plusHours(8)):to;
        }
        Period plus(int count){LocalDateTime end=local(to);return new Period(month,month?end.plusMonths(count):end.plusWeeks(count));}
        String title(){return month?"月报":"周报";}
        String label(){return month?date(from,"yyyy 年 M 月"):date(from,"MM/dd HH:mm")+" — "+date(to,"MM/dd HH:mm");}
        String key(){return (month?"m":"w")+to;}
        String span(){return month?date(from,"yyyy-MM-dd")+" 至 "+date(to-1,"yyyy-MM-dd"):date(from,"yyyy-MM-dd HH:mm")+" 至 "+date(to,"yyyy-MM-dd HH:mm");}
        static Period current(boolean m,long now) {
            LocalDateTime t=local(now);
            LocalDateTime end=m?t.toLocalDate().withDayOfMonth(1).plusMonths(1).atStartOfDay()
                :t.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(22,0);
            if(!m&&!end.isAfter(t))end=end.plusWeeks(1);
            return new Period(m,end);
        }
        static Period next(boolean m,long now){
            Period p=current(m,now);Period prev=p.plus(-1);return prev.due>now?prev:p;
        }
        static Period after(boolean m,long oldDue){return next(m,oldDue);}
    }
    static final class Summary {
        final long[][] breakdown=new long[4][Types.ALL.length];
        final long[] sum=new long[4],cats=breakdown[OUT];
        final int[] counts=new int[4]; int auto,imported,manual,unclear;
        void add(Row r){
            sum[r.kind]+=r.amt;counts[r.kind]++;
            breakdown[r.kind][r.cat]+=r.amt;
            if("n".equals(r.src))auto++;else if("x".equals(r.src))imported++;else manual++;
        }
        int size(){return auto+manual+imported;}
        long net(){return sum[OUT]-sum[REFUND];}
        long balance(){return sum[IN]-net();}
        List<Integer> ranking(){
            List<Integer> l=new ArrayList<>();
            for(int i=0;i<cats.length;i++)if(cats[i]>0)l.add(i);
            Collections.sort(l,(a,b)->Long.compare(cats[b],cats[a]));return l;
        }
        String group(int kind){
            List<Integer> group=new ArrayList<>();
            for(int i:Types.ids(kind))if(breakdown[kind][i]>0)group.add(i);
            Collections.sort(group,(a,b)->Long.compare(breakdown[kind][b],breakdown[kind][a]));
            StringBuilder line=new StringBuilder();
            for(int i:group){
                if(line.length()>0)line.append('\n');
                line.append(Terminal.padded(Types.ALL[i].code,9)).append(Terminal.right(fmt(breakdown[kind][i]),10))
                    .append("  ").append(Types.ALL[i].zh);
                if(kind==OUT&&sum[OUT]>0)line.append("  ").append(Math.round(100.0*cats[i]/sum[OUT])).append('%');
            }
            return line.toString();
        }
        String note(){
            if(size()==0)return "缺少可统计的微信收支记录，不能据此判断本期没有消费。";
            return "账单 "+imported+" 笔 · 通知预记 "+auto+" 笔 · 手记 "+manual+" 笔";
        }
        String detail(Period p,long now){
            StringBuilder s=new StringBuilder("# foldnote  /  ").append(p.month?"month":"week").append("  /  CNY\n")
                .append(p.span()).append("\n# 北京时间");
            if(now<p.to)s.append("，截至 ").append(date(now,"MM-dd HH:mm"));
            s.append("\n# ").append(note()).append('\n');
            if(size()>0){
                s.append("\nnet      净支出 ¥").append(fmt(net()));
                s.append("\nbalance  收支差额 ¥").append(fmt(balance())).append('\n');
                s.append("\nDIR   COUNT        CNY\n");
                for(int i=0;i<4;i++)s.append(Terminal.padded(Types.ACTION[i],5)).append(Terminal.right(""+counts[i],6))
                    .append("  ").append(Terminal.right(fmt(sum[i]),9)).append("  ").append(KINDS[i]).append('\n');
                for(int k=0;k<4;k++)if(sum[k]>0)s.append("\n# ").append(KINDS[k])
                    .append(k==OUT?"分类（退款前）\n":"分类\n").append(group(k)).append('\n');
            }
            if(unclear>0)s.append("\nwarn: ").append(unclear).append(" 条支付提醒信息不全，未直接计入。导入账单可能已补齐。");
            s.append("\n# 仅统计本机微信流水。通知可能漏记，请按月核对官方账单。");
            if(size()>0)s.append("\n# 净支出＝支出－本期退款。内部划转不计收支，红包按实际方向统计。");
            if(!p.month)s.append("\n# 周日 22:00 起归入下一周。");
            return s.toString();
        }
    }
    static final Pattern MONEY=Pattern.compile("(?:[¥￥]\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)(?![.\\d])|(?<![.\\d])([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*元)");
    static final Pattern NOTICE=Pattern.compile("^(?:微信支付|微信收款助手|收款助手|微信收款商业版|微信支付凭证|微信支付服务)(?:[：:\\s]|$)");
    static final class Parse {
        boolean relevant; Row row;
    }
    static Parse notice(String title,String body,long at,String key) {
        Parse p=new Parse();
        String h=title.trim(),b=body.trim();
        // Do not retain chat text. Require a payment-specific sender or a WeChat banner with a payment prefix.
        if(!NOTICE.matcher(h).find() && !(h.equals("微信") && NOTICE.matcher(b).find()))return p;
        String s=(h+" "+b).replace('\n',' ');
        if(s.length()>1200 || has(s,"失败|待支付|未支付|待收款|收款请求|请付款|请求付款|待确认|待入账|退款申请|退款中|受理中|发起退款|安全提醒|验证码|月报|汇总|日报|总计|营销|优惠券|余额不足|已取消|已关闭|收款码已开启"))return p;
        int kind;
        if(has(s,"退款成功|退款到账|退款已到账|已退还|已退款|成功退款|退款通知|已原路退回"))kind=REFUND;
        else if(has(s,"提现|零钱充值|零钱通转入|零钱通转出|信用卡还款"))kind=INTERNAL;
        else if(has(s,"微信支付收款|成功收款|已收款|收款到账|收款成功|到账通知|向你付款|向您付款|入账成功|已到账|收到转账|二维码收款|微信收款助手.*收款[￥¥\\d]|微信收款助手.*到账[￥¥\\d]"))kind=IN;
        else if(has(s,"支付凭证|支付成功|成功支付|付款成功|已付款|已支付|已向.{0,48}付款|向.{1,48}支付了|自动扣费成功|扣款成功|消费成功|扣费凭证|转账成功|支付金额|付款金额"))kind=OUT;
        else {p.relevant=has(s,"收款|付款|交易提醒|支付通知|转账|退款|扣款|消费提醒");return p;}
        p.relevant=true;
        Matcher m=MONEY.matcher(s);if(!m.find())return p;
        try{
            long f=fen(m.group(1)!=null?m.group(1):m.group(2));
            if(f==0||m.find())return p; // do not guess when a discount/balance is also visible
            p.row=new Row("n"+hash(key+"|"+at+"|"+kind+"|"+f),at,f,kind,Types.infer(kind,s),"n");
        }catch(Exception ignored){}
        return p;
    }
}
