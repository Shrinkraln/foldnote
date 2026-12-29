package io.qyh.wxbook;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;
import java.util.regex.*;
import static io.qyh.wxbook.Ledger.*;

/** All commands are local unless explicitly matched by PublicQueries. No model can invoke a write. */
final class Desk {
    static final String HELP=Terminal.ZH;
    static final String INVALID="error: 未入账，旧草稿已取消\nusage: 记账 午饭18，地铁3\n# 金额为正数，最多两位小数";
    static final String STAGES="已投递|投递|笔试|面试|复试|录用|拒绝|未通过|结束|收到offer|offer";
    static final Pattern JOB=Pattern.compile("(?i)^(?:记录一下|帮我记录|记录|记一下)?(?:今天)?(?:我)?(?:已经)?("+STAGES+")(?:了)?[ ：:]*([^，。？！\\n]{1,45})$");
    static final Pattern LEARN=Pattern.compile("^(?:记录一下|记一下|记录)?(?:今天)?(?:我)?(?:学习|学了)?\\s*([\\p{L}0-9#+. ]{1,22}?)\\s*(?:学习了|学习|学了|复习了|学|复习|了)?\\s*(半|[一二两三四五六七八九十]|\\d{1,3}(?:\\.\\d{1,2})?)\\s*(?:个)?(小时|分钟|分|h|min)(半)?$",Pattern.CASE_INSENSITIVE);
    static final Pattern MONEY_LINE=Pattern.compile("^([^\\d\\s￥¥+\\-．.，,、;；?？!！\\n]{1,18}?)\\s*[￥¥]?\\s*(\\d{1,8}(?:\\.\\d{1,2})?)\\s*(?:元|块钱|块)?$");
    final Book book;
    final SQLiteDatabase db;
    Desk(Book b){book=b;db=b.getWritableDatabase();}
    String run(String channel,String mid,String input,long at,long now)throws Exception{
        String s=Terminal.strip(input);
        boolean cli=Cli.accepts(s);
        if(!cli)s=s.replaceFirst("[。？！!?]$","").trim();
        if(s.length()>1000)return "error: 消息超过 1000 字，请分开发送";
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
    String quiet(QuietHours update){
        android.content.SharedPreferences p=Prefs.of(book.getContextForQuery());
        if(update!=null&&!Prefs.saveQuiet(p,update))return "error: 无法保存停收时段";
        QuietHours hours=Prefs.quiet(p);
        return (update==null?"":"ok: ")+"quiet  "+hours.label()+
            (hours.enabled()?"  +08\n# "+(Prefs.mode(p)==Pace.Mode.ECO?"仅锁屏时停收，解锁恢复":"已保存，切换至 power eco 后生效")+
                "。超过 10 分钟的指令不执行。":"\n# 定时停收已关闭")+"\n"+QuietHours.USAGE;
    }
    String power(String option){return power(option,true);}
    String power(String option,boolean local){
        android.content.SharedPreferences p=Prefs.of(book.getContextForQuery());
        if(option.equals("now"))return BotService.prioritize();
        String hours=local?"\nquiet      "+Prefs.quiet(p).label():"";
        if(option.equals(".v")){
            boolean saver=book.getContextForQuery().getSystemService(android.os.PowerManager.class).isPowerSaveMode();
            return "power  "+Prefs.mode(p).id+(local?"\nsaver      "+(saver?"on":"off")+hours:"")+"\n"+BotService.statistics();
        }
        if(!option.isEmpty()&&!option.equals(Prefs.mode(p).id)&&!p.edit().putString(Pace.KEY,option).commit())return "error: 无法保存模式";
        Pace.Mode current=Prefs.mode(p);
        return (option.isEmpty()?"":"ok: ")+"power  "+current.id+
            "\n# "+current.description+(current==Pace.Mode.LIVE?"":"\n# "+Pace.IDLE)+
            (current==Pace.Mode.ECO?"\n# "+Pace.SAVER+hours:"")+
            "\n# 支付预记与定时邮件独立运行\n"+Pace.USAGE;
    }
    String status(String channel,long now){
        android.content.Context c=book.getContextForQuery();
        android.content.SharedPreferences p=Prefs.of(c);
        String wx=!p.contains(BotService.ACCOUNT)?"unbound":!p.contains(BotService.OWNER)?"unpaired":
            !BotService.running?"stopped":"等待网络恢复".equals(p.getString(BotService.STATE,""))?"offline":p.getString(BotService.STATE,"").startsWith("连接中断")?"retry":"running";
        boolean draft;
        try(Cursor r=db.rawQuery("SELECT 1 FROM todo WHERE channel=?",new String[]{channel})){draft=r.moveToFirst();}
        return "foldnote "+Terminal.VERSION+"  "+date(now,"MM/dd HH:mm")+" +08\n"+
            "session    "+channel+"\n"+
            "draft      "+(draft?"pending":"none")+"\n"+
            "wechat     "+wx+"\n"+"power      "+Prefs.mode(p).id+"\n"+
            "capture    "+(p.getBoolean("capture",false)&&Payments.allowed(c)?"enabled":"off")+"\n"+
            "reports    "+(Timer.enabled(c)?"enabled":"off")+"\n"+
            "# 仅显示本机状态";
    }
    void clear(String channel){db.delete("todo","channel=?",new String[]{channel});}
    String process(String channel,String s,long at,long now)throws Exception{
        if(s.matches("帮助|菜单|怎么用|你好|help|开始|功能"))return HELP;
        if(s.matches("取消|取消记账|取消入账")){clear(channel);return Terminal.CANCEL;}
        if(s.matches("确认|确认记账|确认入账|确认保存"))return commit(channel,now);
        if(s.equals("最近流水")||s.equals("最近记录"))return Journal.reply(this,channel,"ls",at,now);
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
            if(subject.isEmpty()||has(subject,"不|没有|准备|计划|预计|明天|昨天|取消|以后|想|多久|能否|吗|如果|打算"))return "error: 未记录\nusage: 学习 数学 90分钟";
            String n=m.group(2).replace("两","二");
            boolean hours=has(m.group(3),"小时|[hH]");
            if(m.group(4)!=null&&!hours)return "error: 请检查学习时长";
            double val=n.equals("半")?0.5:(n.matches("[一二三四五六七八九十]")?1+"一二三四五六七八九十".indexOf(n):Double.parseDouble(n));
            int minutes=(int)Math.round(val*(hours?60:1))+(m.group(4)==null?0:30);
            if(minutes<1||minutes>1440)return "error: 时长应在 1 至 1440 分钟之间";
            db.execSQL("INSERT INTO study VALUES(?,?,?)",new Object[]{at,subject,minutes});
            return "ok: study  "+Terminal.clean(subject)+" "+minutes+" 分钟\nhint: 本周学习";
        }
        m=JOB.matcher(s);
        if(m.matches()&&!has(s,"没有|没投|打算|计划|别|多少|帮忙投|下周|明天|怎么办|了吗|是否|想要|问题|应该|怎么|什么|准备|吗")){
            String name=m.group(2).trim(),stage=m.group(1).replaceFirst("^投递$","已投递");
            if(name.isEmpty())return "error: 缺少公司名";
            db.execSQL("INSERT OR REPLACE INTO jobs VALUES(?,?,?)",new Object[]{name,stage,at});
            return "ok: jobs  "+Terminal.clean(name)+" / "+stage+"\n# 仅更新本机记录";
        }
        if(!s.matches("^(?:记账|记一笔|补记).*") && has(s,"周报|月报|收支|账单|花了多少|支出多少|消费多少|花销|开销|报表|消费分析|分析.*消费|消费情况|多少钱|花费多少|统计消费|花了几块|花多少|花在哪")){
            if(has(s,"去年|上年|前年|今年|昨天|昨日|前天|近[0-9一二三四五六七八九十]|上上|\\d+[月日号天]|明天|下周|下月"))return "error: 中文查询支持今天、本周、上周、本月和上月\nhint: man sum";
            String period=today?"d":(prev?"l":"")+(month?"m":"w");
            int cat=-1;
            for(int i=0;i<CATS.length;i++)if(s.contains(CATS[i])){cat=i;break;}
            if(has(s,"咖啡|美式|拿铁"))cat=10;
            if(cat==-1&&has(s,"吃饭|饭钱|外卖"))cat=0;
            String cmd="sum "+period+(cat<0?"":" .c "+Types.ALL[cat].code+" .k out");
            String answer=Journal.reply(this,channel,cmd,at,now);
            if(cat>=0){
                // Legacy natural-language requests ask for gross expenses.
                long gross=0;
                try(Cursor c=db.rawQuery("SELECT SUM(cents) FROM entries WHERE kind=0 AND cat=? AND stamp>=? AND stamp<?",
                    new String[]{""+cat,""+lo,""+hi})){
                    if(c.moveToFirst()&&!c.isNull(0))gross=c.getLong(0);
                }
                if(gross>0)answer+="\n# 退款前 ¥"+fmt(gross);
                if(cat==10)answer+="\n# 旧版咖啡可能归在饮品";
            }
            return answer;
        }
        boolean explicit=s.matches("^(?:帮我)?(?:微信)?(?:记账|记一笔|记一下|记个账|补记|记录一笔|记录一下).*");
        if(explicit || (!s.matches("(?i)^[a-z_.-]+\\s+.*")&&has(s,"\\d")&&!has(s,"[?？]|怎么|怎么样|如果|要不要|能不能|是否|多少|吗$|可以|可能|大约|预[算计]|假设|没[有付]|昨天|上周|想要|计划|明天|已经记"))){
            String t=s.replaceFirst("^(?:帮我)?(?:微信)?(?:记账|记一笔|记一下|记个账|补记|记录一笔|记录一下)[\\s:：]*","").replaceFirst("^今天","");
            if(explicit||MONEY_LINE.matcher(t.split("[,，、;；\\n]",-1)[0].trim()).matches())return draft(channel,t,at,now);
        }
        return Terminal.commandError(s);
    }
    String study(long lo,long hi,String label){
        int total=0;
        StringBuilder r=new StringBuilder();
        try(Cursor c=db.rawQuery("SELECT subject,sum(minutes) FROM study WHERE stamp>=? AND stamp<? GROUP BY subject ORDER BY 2 DESC",new String[]{""+lo,""+hi})){
            while(c.moveToNext()){total+=c.getInt(1);if(r.length()<950)r.append("\n").append(c.getString(0)).append("  ").append(c.getInt(1)).append(" 分钟");}
        }
        return total==0?"# study  "+label+"  0 rows\nusage: 学习 数学 90分钟":"# study  "+label+"  "+total+" 分钟\nSUBJECT   TIME"+r;
    }
    String jobs(){
        StringBuilder r=new StringBuilder();
        try(Cursor c=db.rawQuery("SELECT stamp,name,stage FROM jobs ORDER BY stamp DESC LIMIT 15",null)){
            while(c.moveToNext())r.append("\n").append(date(c.getLong(0),"MM/dd")).append("  ").append(Terminal.clean(c.getString(1))).append("  ").append(c.getString(2));
        }
        return r.length()==0?"# jobs  0 rows\nusage: 投递 英杰":"DATE   COMPANY  STAGE"+r;
    }
    boolean near(long at,long amount,int kind){
        try(Cursor c=db.rawQuery("SELECT 1 FROM entries WHERE stamp BETWEEN ? AND ? AND cents=? AND kind=? LIMIT 1",
                new String[]{""+(at-120000),""+(at+120000),""+amount,""+kind})){return c.moveToFirst();}
    }
    String draft(String channel,String raw,long at,long now)throws Exception{
        clear(channel);
        if(Math.abs(now-at)>10*60*1000L)return "error: 消息超过 10 分钟，未创建草稿\nhint: man out";
        if(raw.matches(".*\\d[,，]\\d{3}.*")||has(raw,"退货中|退款中|未付款|待付款|失败|尚未|申请|上周|昨天|明天|上月|预计|预算|不记|取消|[+-]"))return INVALID;
        String[] parts=raw.split("[,，、;；\\n]",-1);
        if(parts.length>12)return INVALID;
        JSONArray lines=new JSONArray();
        StringBuilder r=new StringBuilder();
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
            if(near(at,val,k)){r.append("\nwarn: 同额跳过 ").append(Terminal.data(k,category,val));skip++;continue;}
            lines.put(new JSONArray().put(k).put(category).put(val));
        }
        if(lines.length()==0)return r.toString().trim()+"\n# 2 分钟内已有同额同方向记录\nhint: ls";
        db.execSQL("INSERT INTO todo VALUES(?,?,?)",new Object[]{channel,at,lines.toString()});
        return Journal.pending(db,channel)+(skip>0?r.toString():"");
    }
    String commit(String channel,long now)throws Exception{
        long at;JSONArray items;
        try(Cursor c=db.rawQuery("SELECT stamp,payload FROM todo WHERE channel=?",new String[]{channel})){
            if(!c.moveToFirst())return Terminal.EMPTY;
            at=c.getLong(0);items=new JSONArray(c.getString(1));
        }
        clear(channel);
        if(Math.abs(now-at)>600000)return "warn: 草稿已过期，请重新发送";
        List<Row> rows=new ArrayList<>();
        for(int j=0;j<items.length();j++){
            JSONArray p=items.getJSONArray(j);
            Row candidate=Journal.draftRow(p,at);
            if(!near(candidate.at,candidate.amt,candidate.kind))rows.add(candidate);
        }
        for(Row row:rows)book.put(row);
        return Terminal.receipt(rows,items.length())+BudgetStore.receipt(db,rows,now);
    }
}
