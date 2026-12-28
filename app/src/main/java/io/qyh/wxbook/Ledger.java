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
    static final String[] CATS={"餐饮","饮品","购物","交通","生活","学习","娱乐","医疗","转账红包","其他","咖啡"};
    static final String[] WORDS={"食堂|外卖|饭|餐|美团|小吃|面馆|汉堡|火锅|肯德基|麦当劳|烧烤|麻辣烫|食府|饿了么",
        "茶百道|瑞幸|奶茶|蜜雪|咖啡|星巴克|霸王茶姬|库迪|COFFEE|Coffee|喜茶|饮品|茶饮",
        "商城|超市|便利店|拼多多|京东|淘宝|零食|百货|买菜|果蔬|商贸|商店",
        "地铁|公交|打车|滴滴|单车|出行|铁路|12306|停车|加油|客运|出租车",
        "水费|电费|话费|电信|中国移动|中国联通|房租|宽带|宿舍|洗衣|理发|快递",
        "教材|书店|考试|学费|打印|复印|文具|网课|教育|课程",
        "视频|游戏|电影|音乐|网吧|腾讯充值|哔哩哔哩|演出",
        "医院|药房|药店|门诊|医疗|诊所|挂号","转账|红包|群收款"};
    static int cat(String s) {
        if (has(s,"(?i)咖啡|美式|拿铁|澳白|卡布奇诺|espresso|coffee|latte")) return 10;
        if (has(s,WORDS[1])) return 1;
        for(int i=0;i<WORDS.length;i++) if(i!=1&&has(s,WORDS[i])) return i;
        return 9;
    }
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
        String id,src; long at,amt; int kind,cat;
        Row(String id,long t,long f,int k,int c,String s){this.id=id;at=t;amt=f;kind=k;cat=c;src=s;}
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
        final long[] sum=new long[4], cats=new long[CATS.length];
        final int[] counts=new int[4]; int auto,imported,manual,unclear;
        void add(Row r){
            sum[r.kind]+=r.amt;counts[r.kind]++;
            if(r.kind==OUT)cats[r.cat]+=r.amt;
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
        String note(){
            if(size()==0)return "缺少可统计的微信收支记录，不能据此判断本期没有消费。";
            return "账单 "+imported+" 笔 · 通知预记 "+auto+" 笔 · 手记 "+manual+" 笔";
        }
        String detail(Period p,long now){
            StringBuilder s=new StringBuilder(p.span()).append("\n北京时间");
            if(now<p.to)s.append("，截至 ").append(date(now,"MM-dd HH:mm"));
            s.append("\n\n").append(note()).append("\n");
            if(size()>0){
                s.append("\n净支出     ¥ ").append(fmt(net())).append("\n");
                for(int i=0;i<4;i++)s.append(KINDS[i]).append("   ").append(counts[i]).append(" 笔     ¥ ").append(fmt(sum[i])).append('\n');
                s.append("收支差额     ¥ ").append(fmt(balance())).append("\n");
                if(sum[OUT]>0){
                    s.append("\n支出分类（退款前）\n");
                    for(int i:ranking())s.append(CATS[i]).append("     ¥ ").append(fmt(cats[i])).append("    ").append(Math.round(100.0*cats[i]/sum[OUT])).append("%\n");
                }
            }
            if(unclear>0)s.append("\n另有 ").append(unclear).append(" 条支付提醒信息不全，未直接计入。导入账单可能已补齐。");
            s.append("\n\n仅统计本机记录的微信流水。通知可能漏记，建议每月用微信个人对账表核对。");
            if(size()>0)s.append("\n净支出＝支出－本期退款，内部划转不计收支。转账红包按实际收付方向统计。");
            if(!p.month)s.append("\n周日 22:00 起的记录归入下一周。");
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
            p.row=new Row("n"+hash(key+"|"+at+"|"+kind+"|"+f),at,f,kind,cat(s),"n");
        }catch(Exception ignored){}
        return p;
    }
}
