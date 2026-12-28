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
            if(Cli.write(text)){
                desk.clear(channel);
                return "未入账，本对话的旧草稿已取消。\n"+ex.getMessage();
            }
            return ex.getMessage();
        }
        switch(req.op){
            case HELP:return req.help;
            case ADD:return add(desk,channel,req,at,now);
            case COMMIT:return desk.commit(channel,now);
            case CANCEL:desk.clear(channel);return "已取消本对话的记账草稿。";
            case PENDING:return pending(desk.db,channel);
            case LIST:
            case TOTAL:return query(desk.db,req);
            default:throw new IllegalStateException();
        }
    }
    static String add(Desk desk,String channel,Cli req,long sent,long now)throws Exception{
        desk.clear(channel);
        if(desk.near(req.at,req.amount,req.kind))
            return "未重复入账。前后 2 分钟有同额同方向的记录。\n"+Types.label(req.kind,req.cat)+" ¥"+fmt(req.amount)
                +"\n发 ls 核对，确有另一笔请在「流水」手记。";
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
    static String describe(Row r,boolean note){
        return Types.label(r.kind,r.cat)+" ¥"+fmt(r.amt)+(note&&!r.memo.isEmpty()?"  "+r.memo:"");
    }
    static String pending(SQLiteDatabase db,String channel)throws Exception{
        try(Cursor c=db.rawQuery("SELECT stamp,payload FROM todo WHERE channel=?",new String[]{channel})){
            if(!c.moveToFirst())return "当前对话没有待确认的草稿。";
            long created=c.getLong(0);JSONArray items=new JSONArray(c.getString(1));
            StringBuilder msg=new StringBuilder("待确认 · "+date(items.getJSONArray(0).optLong(3,created),"yyyy-MM-dd HH:mm"));
            for(int i=0;i<items.length();i++)msg.append("\n").append(describe(draftRow(items.getJSONArray(i),created),true));
            return msg+"\n共待记 "+items.length()+" 笔。10 分钟内发 ok 确认或 cancel 取消。";
        }
    }
    static String line(int k,int category,long amount){
        return Types.label(k,category)+" ¥"+fmt(amount);
    }
    static String query(SQLiteDatabase db,Cli req){
        StringBuilder where=new StringBuilder("stamp>=? AND stamp<?");
        ArrayList<String> args=new ArrayList<>();
        args.add(""+req.from);args.add(""+req.to);
        if(req.kind!=-1){where.append(" AND kind=?");args.add(""+req.kind);}
        if(req.cat!=-1){where.append(" AND cat=?");args.add(""+req.cat);}
        String[] values=args.toArray(new String[0]);
        String empty=req.title+" · 暂无匹配的本机流水，无法判断实际金额。";
        if(req.op==Cli.Op.LIST){
            StringBuilder list=new StringBuilder();
            String sql="SELECT stamp,kind,cat,cents,memo,source FROM entries WHERE "+where+" ORDER BY stamp DESC,rowid DESC LIMIT "+req.limit;
            int count=0;
            try(Cursor c=db.rawQuery(sql,values)){
                while(c.moveToNext()){
                    count++;
                    list.append("\n").append(date(c.getLong(0),"MM/dd HH:mm")).append("  ")
                        .append(line(c.getInt(1),c.getInt(2),c.getLong(3)));
                    if("n".equals(c.getString(5)))list.append(" *");
                    if(req.verbose&&!c.getString(4).isEmpty())list.append("  ").append(c.getString(4));
                }
            }
            return count==0?empty:req.title+" · 最近 "+count+" 笔"+list+(list.indexOf(" *")>=0?"\n* 通知预记，待核对":"");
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
        StringBuilder out=new StringBuilder(req.title).append(" · ").append(count).append(" 笔");
        if(req.kind==-1&&(req.cat==-1||Types.ALL[req.cat].allows(OUT)))
            out.append("\n净支出 ¥").append(fmt(s.net()));
        if(req.kind==-1&&req.cat==-1)out.append("  收支差额 ¥").append(fmt(s.balance()));
        for(int k=0;k<4;k++){
            if(s.counts[k]==0)continue;
            out.append("\n").append(KINDS[k]).append(" ").append(s.counts[k]).append(" 笔  ¥").append(fmt(s.sum[k]));
            if(req.cat==-1)out.append("\n").append(s.group(k));
        }
        if(s.auto>0)out.append("\n含 ").append(s.auto).append(" 笔通知预记，请核对。");
        if(req.kind==INTERNAL||s.sum[INTERNAL]>0)out.append("\n内部划转不计收支。");
        if(req.kind==OUT)out.append("\n仅支出，未减退款。");
        if(req.cat!=-1&&Types.ALL[req.cat].allows(OUT)&&req.kind==-1)out.append("\n只抵扣同分类本期退款。");
        return out.toString();
    }
}
