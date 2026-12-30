package io.qyh.wxbook;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

/** Effective-month limits. A zero stops inheritance without rewriting history. */
final class BudgetStore {
    static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE budgets (category INTEGER NOT NULL, month INTEGER NOT NULL, "+
            "cents INTEGER NOT NULL CHECK(cents>=0), PRIMARY KEY(category,month))");
    }
    static Budget limits(SQLiteDatabase db,Period period,long now){
        Budget b=new Budget(period,now);
        // Select the last change BEFORE excluding off rows, so disabled limits stay off.
        String sql="SELECT b.category,b.cents FROM budgets b JOIN "+
            "(SELECT category,MAX(month) AS latest FROM budgets WHERE month<=? GROUP BY category) t "+
            "ON b.category=t.category AND b.month=t.latest WHERE b.cents>0";
        try(Cursor c=db.rawQuery(sql,new String[]{""+period.from})){
            while(c.moveToNext()){
                int cat=c.getInt(0);
                b.lines.put(cat,new Budget.Line(cat,c.getLong(1)));
            }
        }
        return b;
    }
    // Reuse the complete monthly breakdown, independent of the recent row preview.
    static Budget overview(SQLiteDatabase db,Period period,long now,Summary summary){
        Budget b=limits(db,period,now);
        if(!b.lines.isEmpty())for(int cat=0;cat<Types.ALL.length;cat++){
            b.add(OUT,cat,summary.breakdown[OUT][cat]);
            b.add(REFUND,cat,summary.breakdown[REFUND][cat]);
        }
        return b;
    }
    private static Budget load(SQLiteDatabase db,Period period,long now){
        Budget b=limits(db,period,now);
        if(b.lines.isEmpty())return b;
        String sql="SELECT kind,cat,SUM(cents) FROM entries WHERE stamp>=? AND stamp<? "+
            "AND kind IN (?,?) GROUP BY kind,cat";
        try(Cursor c=db.rawQuery(sql,new String[]{""+period.from,""+period.to,""+OUT,""+REFUND})){
            while(c.moveToNext())b.add(c.getInt(0),c.getInt(1),c.getLong(2));
        }
        return b;
    }
    // Within the Desk transaction, including message replay protection.
    static String reply(SQLiteDatabase db,Cli req,long now){
        Period period=Period.current(true,req.from);
        String status="";
        if(req.amount!=Budget.READ){
            db.execSQL("INSERT OR REPLACE INTO budgets(category,month,cents) VALUES(?,?,?)",
                new Object[]{req.cat,period.from,req.amount});
            status="ok: "+Budget.label(req.cat)+(req.cat==Budget.TOTAL?"":"预算");
            if(req.amount==Budget.OFF)return status+"已关闭，其他预算保留";
            status+=" ¥"+fmt(req.amount)+"，从本月起沿用\n";
        }
        return status+load(db,period,now).describe(req.cat);
    }
    static String receipt(SQLiteDatabase db,List<Row> rows,long now){
        Period p=Period.current(true,now);
        Set<Integer> cats=new HashSet<>();
        for(Row r:rows)if(r.at>=p.from&&r.at<p.to&&(r.kind==OUT||r.kind==REFUND))cats.add(r.cat);
        if(cats.isEmpty())return "";
        return load(db,p,now).receipt(cats);
    }
}
