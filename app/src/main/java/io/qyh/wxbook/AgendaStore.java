package io.qyh.wxbook;

import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import static io.qyh.wxbook.Ledger.*;

/** Shared deadline views. Bot requests run entirely inside Desk's replay transaction. */
final class AgendaStore {
    static final String ACCESS="deadlineOwner";
    static final int PAGE=8;
    static boolean enabled(SharedPreferences p){
        String owner=p.getString(BotService.OWNER,"");
        return p.contains(BotService.ACCOUNT)&&!owner.isEmpty()&&owner.equals(p.getString(ACCESS,""));
    }
    static boolean allow(SharedPreferences p,String expected,boolean on){
        synchronized(BotService.class){
            if(!on)return p.edit().remove(ACCESS).commit();
            return p.contains(BotService.ACCOUNT)&&!expected.isEmpty()&&expected.equals(p.getString(BotService.OWNER,""))&&
                p.edit().putString(ACCESS,expected).commit();
        }
    }

    static final class Page {
        final List<DayBook.Item> tasks=new ArrayList<>();
        int count,completed,late;
        Page(SQLiteDatabase db,Agenda.Scope scope,LocalDate day,LocalDate today,int limit,int offset){
            String where;
            List<String> bind=new ArrayList<>();
            String now=today.toString();
            switch(scope){
                case HOME:where="due=? OR (due<? AND done=0)";bind.add(now);bind.add(now);break;
                case DATE:where="due=?";bind.add(day.toString());break;
                case LATE:where="done=0 AND due<?";bind.add(now);break;
                case CLOSED:where="done=1";break;
                default:where="done=0";
            }
            String[] args=bind.toArray(new String[0]);
            bind.add(0,now);
            String countSql="SELECT COUNT(*),SUM(done),SUM(CASE WHEN done=0 AND due<? THEN 1 ELSE 0 END) "+
                "FROM deadlines WHERE "+where;
            try(Cursor c=db.rawQuery(countSql,bind.toArray(new String[0]))){
                if(c.moveToFirst()){count=c.getInt(0);completed=c.getInt(1);late=c.getInt(2);}
            }
            if(limit==0||count<=offset)return;
            String order=scope==Agenda.Scope.CLOSED?"due DESC,id DESC":"done,due,id";
            String sql="SELECT id,title,due,done FROM deadlines WHERE "+where+
                " ORDER BY "+order+" LIMIT "+limit+" OFFSET "+offset;
            try(Cursor c=db.rawQuery(sql,args)){
                while(c.moveToNext())tasks.add(new DayBook.Item(c));
            }
        }
    }

    static String reply(Desk desk,String channel,Agenda a,long now){
        LocalDate today=local(now).toLocalDate();
        boolean access="local".equals(channel)||("wechat".equals(channel)&&enabled(Prefs.of(desk.book.getContextForQuery())));
        if(a.action==Agenda.Action.DAY)return day(desk,a.day,today,access);
        if(!access)return "error: 微信事项访问已关闭\n# 请在手机「助手」页开启";
        if(a.action==Agenda.Action.LIST)return list(desk.db,a,today);
        if(a.action==Agenda.Action.ADD){
            try(Cursor c=desk.db.rawQuery("SELECT id FROM deadlines WHERE due=? AND title=? AND done=0 ORDER BY id LIMIT 1",
                    new String[]{a.day.toString(),a.title})){
                if(c.moveToFirst())return "warn: 同日已有同名待办 #"+c.getLong(0)+"，未重复新增";
            }
            long id=DayBook.save(desk.book,0,a.title,a.day);
            return "ok: ddl #"+id+"  "+a.day+"  "+a.title+"\nhint: ddl done "+id;
        }
        DayBook.Item item;
        try(Cursor c=desk.db.rawQuery("SELECT id,title,due,done FROM deadlines WHERE id=?",new String[]{""+a.id})){
            if(!c.moveToFirst())return "error: 找不到事项 #"+a.id+"\nhint: ddl | ddl closed";
            item=new DayBook.Item(c);
        }
        String prefix="ok: ddl #"+a.id+"  ";
        if(a.action==Agenda.Action.MOVE){
            if(item.done)return "error: 请先用 ddl undo "+a.id+" 撤销完成";
            if(!item.due.equals(a.day))DayBook.save(desk.book,item.id,item.title,a.day);
            return prefix+item.due+" → "+a.day+"  "+Terminal.clean(item.title);
        }
        boolean done=a.action==Agenda.Action.DONE;
        if(item.done!=done)DayBook.complete(desk.book,item.id,done);
        return prefix+(done?"已完成":"待办")+"  "+item.due+"  "+Terminal.clean(item.title)+
            (done?"\nhint: ddl undo "+item.id:"");
    }

    private static String list(SQLiteDatabase db,Agenda a,LocalDate today){
        Page view=new Page(db,a.scope,a.day,today,PAGE,(a.page-1)*PAGE);
        String filter;
        switch(a.scope){
            case LATE:filter=" late";break;
            case CLOSED:filter=" closed";break;
            case DATE:filter=" "+a.day;break;
            default:filter="";
        }
        int last=Math.max(1,(view.count+PAGE-1)/PAGE);
        if(a.page>last)return "error: 页码超出范围\nhint: ddl"+filter+" .p "+last;
        StringBuilder s=new StringBuilder("# ddl").append(filter.isEmpty()?"  全部待办":filter)
            .append("  ").append(view.count).append(" 项");
        if(view.count==0)return s+"\nhint: ddl add 提交报告 .d tm";
        if(last>1)s.append("  ").append(a.page).append('/').append(last);
        s.append("\nID    DATE        STATE  TITLE");
        for(DayBook.Item item:view.tasks){
            String state=item.done?"完成":item.due.isBefore(today)?"逾期":item.due.equals(today)?"今天":"待办";
            s.append('\n').append(Terminal.padded("#"+item.id,6)).append(item.due).append("  ")
                .append(state).append("   ").append(Terminal.clean(item.title));
        }
        if(a.page<last)s.append("\nhint: ddl").append(filter).append(" .p ").append(a.page+1);
        return s.toString();
    }

    private static String day(Desk desk,LocalDate day,LocalDate today,boolean access){
        long from=time(day.atStartOfDay()),to=time(day.plusDays(1).atStartOfDay());
        Summary s=desk.book.summary(from,to);
        StringBuilder r=new StringBuilder("# day  ").append(day).append("  +08\n");
        if(s.size()==0)r.append("# 暂无流水");
        else{
            r.append("net      净支出 ¥").append(fmt(s.net())).append("  ·  ").append(s.size()).append(" 笔")
                .append("\nout      支出 ¥").append(fmt(s.sum[OUT])).append("\nref      退款 ¥").append(fmt(s.sum[REFUND]))
                .append("\nin       收入 ¥").append(fmt(s.sum[IN]));
            if(s.sum[INTERNAL]!=0)r.append("\nmv       划转 ¥").append(fmt(s.sum[INTERNAL])).append("（不计收支）");
            if(s.auto>0)r.append("\nwarn: ").append(s.auto).append(" 笔通知预记，待核对");
        }
        if(s.unclear>0)r.append("\nwarn: ").append(s.unclear).append(" 条提醒信息不全");
        try(Cursor c=desk.db.rawQuery("SELECT SUM(minutes) FROM study WHERE stamp>=? AND stamp<?",new String[]{""+from,""+to})){
            c.moveToFirst();r.append("\nstudy    学习 ").append(c.getLong(0)).append(" 分钟");
        }
        if(access){
            Page p=new Page(desk.db,day.equals(today)?Agenda.Scope.HOME:Agenda.Scope.DATE,day,today,0,0);
            r.append("\nddl      待办 ").append(p.count-p.completed).append("  ·  完成 ").append(p.completed);
            if(p.late>0)r.append("  ·  含逾期 ").append(p.late);
        }
        return r.toString();
    }
    private AgendaStore(){}
}
