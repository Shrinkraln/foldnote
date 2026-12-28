package io.qyh.wxbook;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;
import java.util.regex.*;
import static io.qyh.wxbook.Ledger.*;

/** All commands are local unless explicitly matched by PublicQueries. No model can invoke a write. */
final class Desk {
    static final String HELP="输入 help 查看英文命令，cat 查看分类码。\n\n可以直接发这些话\n\n记账 午饭18，咖啡14，地铁3\n确认记账  或  取消\n本周账单 / 上月报表 / 最近流水\n这个月咖啡花了多少钱\n今天数学学了两个小时 / 本周学习\n投递 英杰 / 面试 英杰 / 求职进度\n\n联网查询：BMS进度 / 小车进度 / AI简报\n可选模型：问助手 加上问题\n\n周报从周日 22:00 划分。微信只回复配对人的私聊。";
    static final String INVALID="未入账。每项写一个正金额，最多两位小数，多个项目用逗号分开。例如「记账 午饭18，地铁3」。旧草稿已取消。";
    static final String STAGES="已投递|投递|笔试|面试|复试|录用|拒绝|未通过|结束|收到offer|offer";
    static final Pattern JOB=Pattern.compile("(?i)^(?:记录一下|帮我记录|记录|记一下)?(?:今天)?(?:我)?(?:已经)?("+STAGES+")(?:了)?[ ：:]*([^，。？！\\n]{1,45})$");
    static final Pattern LEARN=Pattern.compile("^(?:记录一下|记一下|记录)?(?:今天)?(?:我)?(?:学习|学了)?\\s*([\\p{L}0-9#+. ]{1,22}?)\\s*(?:学习了|学习|学了|复习了|学|复习|了)?\\s*(半|[一二两三四五六七八九十]|\\d{1,3}(?:\\.\\d{1,2})?)\\s*(?:个)?(小时|分钟|分|h|min)(半)?$",Pattern.CASE_INSENSITIVE);
    static final Pattern MONEY_LINE=Pattern.compile("^([^\\d\\s￥¥+\\-．.，,、;；?？!！\\n]{1,18}?)\\s*[￥¥]?\\s*(\\d{1,8}(?:\\.\\d{1,2})?)\\s*(?:元|块钱|块)?$");
    final Book book;
    final SQLiteDatabase db;
    Desk(Book b){book=b;db=b.getWritableDatabase();}
    String run(String channel,String mid,String input,long at,long now)throws Exception{
        String s=input.trim().replaceFirst("^/","").trim();
        boolean cli=Cli.accepts(s);
        if(!cli)s=s.replaceFirst("[。？！!?]$","").trim();
        if(s.length()>1000)return "消息超过 1000 字，请分开发送。";
        boolean online=!cli&&PublicQueries.matches(s);
        String answer=null;
        db.beginTransaction();
        try{
            db.delete("todo","stamp<?",new String[]{""+(now-600000)});
            db.delete("replay","stamp<?",new String[]{""+(now-8L*86400000)});
            if(!mid.isEmpty()){
                try(Cursor c=db.rawQuery("SELECT 1 FROM replay WHERE id=?",new String[]{mid})){
                    if(c.moveToFirst())return null;
                }
                db.execSQL("INSERT INTO replay VALUES(?,?)",new Object[]{mid,now});
            }
            if(cli)answer=Journal.reply(this,channel,s,at,now);
            else if(!online)answer=process(channel,s,at,now);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return online?PublicQueries.fetch(book.getContextForQuery(),s):answer;
    }
    void clear(String channel){db.delete("todo","channel=?",new String[]{channel});}
    String process(String channel,String s,long at,long now)throws Exception{
        if(s.matches("帮助|菜单|怎么用|你好|help|开始|功能"))return HELP;
        if(s.matches("取消|取消记账|取消入账")){clear(channel);return "已取消本对话的记账草稿。";}
        if(s.matches("确认|确认记账|确认入账|确认保存"))return commit(channel,now);
        if(s.equals("最近流水")||s.equals("最近记录")){
            StringBuilder r=new StringBuilder("最近 5 笔 · 北京时间");
            try(Cursor c=db.rawQuery("SELECT stamp,cents,kind,cat FROM entries ORDER BY stamp DESC,id LIMIT 5",null)){
                if(!c.moveToFirst())return "本机暂时没有流水。可导入微信个人账单。";
                do{r.append("\n").append(date(c.getLong(0),"MM/dd HH:mm")).append("  ").append(Types.label(c.getInt(2),c.getInt(3))).append("  ¥").append(fmt(c.getLong(1)));}while(c.moveToNext());
            }return r.toString();
        }
        boolean month=has(s,"月"),prev=has(s,"上周|上个星期|上星期|上个?月");
        Period p=Period.current(month,now).plus(prev?-1:0);
        boolean today=has(s,"今天|今日|当天");
        long lo=today?time(local(now).toLocalDate().atStartOfDay()):p.from, hi=Math.min(now+1,p.to);
        String label=today?"今天":(prev?"上":"本")+(month?"月":"周");
        if(s.matches("(?:看看|总结|查看|查询)?(?:我的)?(?:今天|今日|本周|这周|上周|上个月|这个月|本月|上月)?(?:的)?(?:学习|复习)(?:进度|时长|统计|记录|总结|情况|了多久|多久)?"))
            return study(lo,hi,label);
        if(s.matches("(?:我的|查看|看看)?(?:求职|面试|实习|投递)(?:进度|状态|记录|统计|列表|情况|总结|清单)"))return jobs();
        Matcher m=LEARN.matcher(s);
        if(m.matches()&&has(s,"学|复习|数学|英语|政治|408|高数|微积分|专业课|计组|操作系统|计算机网络|数据结构")){
            String subject=m.group(1).trim().replaceFirst("^(?:今天|学习|复习|学了)","").trim();
            if(subject.isEmpty()||has(subject,"不|没有|准备|计划|预计|明天|昨天|取消|以后|想|多久|能否|吗|如果|打算"))return "未记录。试试「学习 数学 90分钟」。";
            String n=m.group(2).replace("两","二");
            boolean hours=has(m.group(3),"小时|[hH]");
            if(m.group(4)!=null&&!hours)return "请检查学习时长。";
            double val=n.equals("半")?0.5:(n.matches("[一二三四五六七八九十]")?1+"一二三四五六七八九十".indexOf(n):Double.parseDouble(n));
            int minutes=(int)Math.round(val*(hours?60:1))+(m.group(4)==null?0:30);
            if(minutes<1||minutes>1440)return "未记录，学习时长应在 1 至 1440 分钟之间。";
            db.execSQL("INSERT INTO study VALUES(?,?,?)",new Object[]{at,subject,minutes});
            return "已记学习 · "+subject+" "+minutes+" 分钟。\n可发送「本周学习」查看合计。";
        }
        m=JOB.matcher(s);
        if(m.matches()&&!has(s,"没有|没投|打算|计划|别|多少|帮忙投|下周|明天|怎么办|了吗|是否|想要|问题|应该|怎么|什么|准备|吗")){
            String name=m.group(2).trim(),stage=m.group(1).replaceFirst("^投递$","已投递");
            if(name.isEmpty())return "请写上公司名。";
            db.execSQL("INSERT OR REPLACE INTO jobs VALUES(?,?,?)",new Object[]{name,stage,at});
            return "求职记录已更新 · "+name+" / "+stage+"。\n仅在本机记录，未联系公司。";
        }
        if(!s.matches("^(?:记账|记一笔|补记).*") && has(s,"周报|月报|收支|账单|花了多少|支出多少|消费多少|花销|开销|报表|消费分析|分析.*消费|消费情况|多少钱|花费多少|统计消费|花了几块|花多少|花在哪")){
            if(has(s,"去年|上年|前年|今年|昨天|昨日|前天|近[0-9一二三四五六七八九十]|上上|\\d+[月日号天]|明天|下周|下月"))return "目前支持今天、本周、上周、本月和上月。";
            Summary totals=today?new Summary():book.summary(p);
            if(today)try(Cursor c=db.rawQuery("SELECT stamp,cents,kind,cat,source FROM entries WHERE stamp>=? AND stamp<?",new String[]{""+lo,""+hi})){
                while(c.moveToNext())totals.add(new Row("",c.getLong(0),c.getLong(1),c.getInt(2),c.getInt(3),c.getString(4)));
            }
            if(totals.size()==0)return label+"没有可统计的本机流水，不能据此认为消费是 0 元。";
            int cat=-1;
            for(int i=0;i<CATS.length;i++)if(s.contains(CATS[i])){cat=i;break;}
            if(has(s,"咖啡|美式|拿铁"))cat=10;
            if(cat==-1&&has(s,"吃饭|饭钱|外卖"))cat=0;
            if(cat!=-1){
                int count=0;
                try(Cursor c=db.rawQuery("SELECT count(*) FROM entries WHERE kind=0 AND cat=? AND stamp>=? AND stamp<?",new String[]{""+cat,""+lo,""+hi})){if(c.moveToFirst())count=c.getInt(0);}
                return label+" · "+CATS[cat]+" 分类\n"+(count>0?(count+" 笔，退款前 ¥"+fmt(totals.cats[cat])):"还没有归入此分类的支出。")+
                    (cat==10?"\n只统计「咖啡」类。仅有店名或旧版本的记录可能在「饮品」，可在流水中更正。":"\n仅统计本机已分类记录。");
            }
            if(!today)return label+"微信收支\n"+totals.detail(p,now);
            return label+"微信收支 · 已记 "+totals.size()+" 笔\n净支出 ¥"+fmt(totals.net())+"\n支出 ¥"+fmt(totals.sum[OUT])+" · 退款 ¥"+fmt(totals.sum[REFUND])+"\n收入 ¥"+fmt(totals.sum[IN]);
        }
        boolean explicit=s.matches("^(?:帮我)?(?:微信)?(?:记账|记一笔|记一下|记个账|补记|记录一笔|记录一下).*");
        if(explicit || (has(s,"\\d")&&!has(s,"[?？]|怎么|怎么样|如果|要不要|能不能|是否|多少|吗$|可以|可能|大约|预[算计]|假设|没[有付]|昨天|上周|想要|计划|明天|已经记"))){
            String t=s.replaceFirst("^(?:帮我)?(?:微信)?(?:记账|记一笔|记一下|记个账|补记|记录一笔|记录一下)[\\s:：]*","").replaceFirst("^今天","");
            if(explicit||MONEY_LINE.matcher(t.split("[,，、;；\\n]",-1)[0].trim()).matches())return draft(channel,t,at,now);
        }
        return "没匹配到指令，未做修改。输入 help 查看命令，cat 查看分类，或发「帮助」查看中文示例。";
    }
    String study(long lo,long hi,String label){
        int total=0;
        StringBuilder r=new StringBuilder();
        try(Cursor c=db.rawQuery("SELECT subject,sum(minutes) FROM study WHERE stamp>=? AND stamp<? GROUP BY subject ORDER BY 2 DESC",new String[]{""+lo,""+hi})){
            while(c.moveToNext()){total+=c.getInt(1);if(r.length()<950)r.append("\n").append(c.getString(0)).append("  ").append(c.getInt(1)).append(" 分钟");}
        }
        return total==0?label+"暂无学习记录。试试「今天数学学了两个小时」。":label+"学习合计 "+total+" 分钟"+r;
    }
    String jobs(){
        StringBuilder r=new StringBuilder();
        try(Cursor c=db.rawQuery("SELECT stamp,name,stage FROM jobs ORDER BY stamp DESC LIMIT 15",null)){
            while(c.moveToNext())r.append("\n").append(date(c.getLong(0),"MM/dd")).append(" · ").append(c.getString(1)).append(" · ").append(c.getString(2));
        }
        return r.length()==0?"暂无求职记录。试试「投递 英杰」，再发「面试 英杰」更新状态。":"最近更新的求职进度"+r;
    }
    boolean near(long at,long amount,int kind){
        try(Cursor c=db.rawQuery("SELECT 1 FROM entries WHERE stamp BETWEEN ? AND ? AND cents=? AND kind=? LIMIT 1",
                new String[]{""+(at-120000),""+(at+120000),""+amount,""+kind})){return c.moveToFirst();}
    }
    String draft(String channel,String raw,long at,long now)throws Exception{
        clear(channel);
        if(Math.abs(now-at)>10*60*1000L)return "消息超过 10 分钟，未创建草稿。历史记录请在「流水」补记。";
        if(raw.matches(".*\\d[,，]\\d{3}.*")||has(raw,"退货中|退款中|未付款|待付款|失败|尚未|申请|上周|昨天|明天|上月|预计|预算|不记|取消|[+-]"))return INVALID;
        String[] parts=raw.split("[,，、;；\\n]",-1);
        if(parts.length>12)return INVALID;
        JSONArray lines=new JSONArray();
        StringBuilder r=new StringBuilder("待确认 · "+date(at,"MM/dd HH:mm"));
        int skip=0;
        for(String item:parts){
            item=item.trim().replaceFirst("(?:花了|付了|花费|用了|支付了|消费了)\\s*(?=[￥¥]?\\d)","");
            Matcher m=MONEY_LINE.matcher(item);
            if(!m.matches())return INVALID;
            String word=m.group(1);
            long val=fen(m.group(2));
            if(val<=0)return INVALID;
            int k=has(word,"退款|退回")?REFUND:has(word,"划转|还信用卡|信用卡还款|提现|零钱充值|零钱通转入|零钱通转出")?INTERNAL:has(word,"收入|工资|收到|收款|到账|生活费到账|入账|奖学金|助学金|兼职收入")?IN:OUT;
            int category=Types.infer(k,word);
            r.append("\n").append(Journal.line(k,category,val));
            if(near(at,val,k)){r.append("  同额，跳过");skip++;continue;}
            lines.put(new JSONArray().put(k).put(category).put(val));
        }
        if(lines.length()==0)return r+"\n2 分钟内有同额同方向记录。未新建草稿，若为另一笔，请到「流水」手记。";
        db.execSQL("INSERT INTO todo VALUES(?,?,?)",new Object[]{channel,at,lines.toString()});
        return r+"\n共待记 "+lines.length()+" 笔。10 分钟内发 ok 确认或 cancel 取消。"+(skip>0?"\n疑似重复项已跳过，请到流水核对。":"");
    }
    String commit(String channel,long now)throws Exception{
        long at;JSONArray items;
        try(Cursor c=db.rawQuery("SELECT stamp,payload FROM todo WHERE channel=?",new String[]{channel})){
            if(!c.moveToFirst())return "当前对话没有待确认的草稿，可能已确认、已取消或已过期。";
            at=c.getLong(0);items=new JSONArray(c.getString(1));
        }
        clear(channel);
        if(Math.abs(now-at)>600000)return "草稿已过期，请重新发送。";
        List<Row> rows=new ArrayList<>();
        for(int j=0;j<items.length();j++){
            JSONArray p=items.getJSONArray(j);
            Row candidate=Journal.draftRow(p,at);
            if(!near(candidate.at,candidate.amt,candidate.kind))rows.add(candidate);
        }
        for(Row row:rows)book.put(row);
        String receipt=rows.size()==1?("\n"+date(rows.get(0).at,"MM/dd HH:mm")+"  "+Journal.describe(rows.get(0),true)):"";
        return "已记入本机账本 "+rows.size()+" 笔。"+receipt+(rows.size()==items.length()?"":"同额同方向的疑似重复项已跳过。")+"\n可在「流水」核对或更正。";
    }
}
