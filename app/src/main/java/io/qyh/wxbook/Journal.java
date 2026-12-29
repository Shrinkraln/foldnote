package io.qyh.wxbook;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

/** Called in Desk's transaction, shared by the app and the paired conversation. */
final class Journal {
    static String reply(Desk desk,String channel,String text,long at,long now)throws Exception{
        Cli req;
        try{req=Cli.parse(text,at,now);}
        catch(Cli.Bad ex){
            boolean write=Cli.write(text);
            if(write)desk.clear(channel);
            return "error: "+ex.getMessage()+(write?"\n# 未入账，旧草稿已取消":"");
        }
        switch(req.op){
            case HELP:return req.help+(channel.equals("local")&&req.help.equals(Cli.HELP)?Terminal.LOCAL_HELP:"");
            case BUDGET:return BudgetStore.reply(desk.db,req,now);
            case POWER:
                if(req.title.equals("now")&&!channel.equals("local"))
                    return "error: power now 仅在本机使用。微信新指令会自动恢复快速收信。";
                if(req.title.equals("quiet"))return channel.equals("local")?desk.quiet(req.quiet):
                    "error: power quiet 仅在本机使用。";
                return desk.power(req.title,channel.equals("local"));
            case STATUS:return desk.status(channel,now);
            case SESSION:return "error: "+Cli.first(text)+": 仅限本机终端\n# 微信无法访问本机输入历史或清除聊天记录";
            case ADD:return add(desk,channel,req,at,now);
            case COMMIT:return desk.commit(channel,now);
            case CANCEL:desk.clear(channel);return Terminal.CANCEL;
            case PENDING:return pending(desk.db,channel);
            case LIST:
            case TOTAL:return query(desk.db,req);
            default:throw new IllegalStateException();
        }
    }
    static String add(Desk desk,String channel,Cli req,long sent,long now)throws Exception{
        desk.clear(channel);
        if(desk.near(req.at,req.amount,req.kind))
            return "warn: 未重复入账，前后 2 分钟有同额同方向记录\n"+Types.label(req.kind,req.cat)+" ¥"+fmt(req.amount)
                +"\nhint: ls 核对，另一笔可在「流水」手记";
        // Keep the original three slots for drafts created by version 1.1.
        JSONArray item=new JSONArray().put(req.kind).put(req.cat).put(req.amount).put(req.at).put(req.memo).put(true);
        String pack=new JSONArray().put(item).toString();
        desk.db.execSQL("INSERT INTO todo VALUES(?,?,?)",new Object[]{channel,sent,pack});
        return req.direct?desk.commit(channel,now):pending(desk.db,channel);
    }
    static Row draftRow(JSONArray row,long sent)throws Exception{
        return new Row("b"+UUID.randomUUID(),row.optLong(3,sent),row.getLong(2),row.getInt(0),row.getInt(1),"b",
            row.optString(4,""),row.optBoolean(5,false));
    }
    static String pending(SQLiteDatabase db,String channel)throws Exception{
        try(Cursor c=db.rawQuery("SELECT stamp,payload FROM todo WHERE channel=?",new String[]{channel})){
            if(!c.moveToFirst())return Terminal.EMPTY;
            long created=c.getLong(0);JSONArray items=new JSONArray(c.getString(1));
            StringBuilder msg=new StringBuilder(Terminal.draft(items.length(),items.getJSONArray(0).optLong(3,created)));
            for(int i=0;i<items.length();i++)msg.append("\n").append(Terminal.entry(draftRow(items.getJSONArray(i),created),true));
            return msg+"\n"+Terminal.CONFIRM;
        }
    }
    static String query(SQLiteDatabase db,Cli req){
        StringBuilder where=new StringBuilder("stamp>=? AND stamp<?");
        ArrayList<String> args=new ArrayList<>();
        args.add(""+req.from);args.add(""+req.to);
        if(req.kind!=-1){where.append(" AND kind=?");args.add(""+req.kind);}
        if(req.cat!=-1){where.append(" AND cat=?");args.add(""+req.cat);}
        String[] values=args.toArray(new String[0]);
        String empty="# "+req.title+"  0 rows\n# 暂无匹配，本机没有可统计的流水";
        if(req.op==Cli.Op.LIST){
            StringBuilder list=new StringBuilder();
            String sql="SELECT stamp,kind,cat,cents,memo,source FROM entries WHERE "+where+" ORDER BY stamp DESC,rowid DESC LIMIT "+req.limit;
            int count=0;
            boolean provisional=false;
            boolean day=req.title.startsWith("今天")||req.title.startsWith("昨天")||req.title.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}.*");
            try(Cursor c=db.rawQuery(sql,values)){
                while(c.moveToNext()){
                    count++;
                    int k=c.getInt(1),category=Types.norm(k,c.getInt(2));
                    list.append("\n").append(date(c.getLong(0),day?"HH:mm":"MM/dd HH:mm")).append("  ")
                        .append(Terminal.data(k,category,c.getLong(3)));
                    if("n".equals(c.getString(5))){list.append(" *");provisional=true;}
                    if(req.verbose){
                        list.append("\n  # ").append(Types.ALL[category].zh);
                        if(!c.getString(4).isEmpty())list.append("  ").append(Terminal.clean(c.getString(4)));
                    }
                }
            }
            return count==0?empty:"# "+req.title+"  "+count+" 笔\n"+(day?"":"DATE  ")+"TIME   DIR  CAT         CNY"+list+(provisional?"\n# * 通知预记，待核对":"");
        }
        Summary s=new Summary();
        String sql="SELECT kind,cat,sum(cents),count(*),sum(CASE WHEN source='n' THEN 1 ELSE 0 END) FROM entries WHERE "+where+" GROUP BY kind,cat";
        int count=0;
        try(Cursor c=db.rawQuery(sql,values)){
            while(c.moveToNext()){
                int k=c.getInt(0),cat=Types.norm(k,c.getInt(1));
                long total=c.getLong(2);s.sum[k]+=total;s.breakdown[k][cat]+=total;
                count+=c.getInt(3);s.counts[k]+=c.getInt(3);s.auto+=c.getInt(4);
            }
        }
        if(count==0)return empty;
        return Terminal.totals(req,s,count);
    }
}
