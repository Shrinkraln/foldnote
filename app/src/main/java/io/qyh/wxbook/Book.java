package io.qyh.wxbook;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

final class Book extends SQLiteOpenHelper {
    private static Book one;
    static synchronized Book get(Context c){
        if(one==null)one=new Book(c.getApplicationContext());
        return one;
    }
    private final Context ctx;
    private Book(Context c){super(c,"private.db",null,5);ctx=c;}
    Context getContextForQuery(){return ctx;}
    public void onUpgrade(SQLiteDatabase db,int old,int version){
        if(old<2)createDesk(db);
        if(old<3)addFields(db);
        if(old<4)BudgetStore.create(db);
        if(old<5)DayBook.create(db);
    }
    private void addFields(SQLiteDatabase db){
        db.execSQL("ALTER TABLE entries ADD COLUMN memo TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE entries ADD COLUMN marked INTEGER NOT NULL DEFAULT 0");
        // 1.x did not expose a separate income / internal category picker.
        db.execSQL("UPDATE entries SET cat=9 WHERE (kind=1 AND cat<>8) OR kind=3");
    }
    private void createDesk(SQLiteDatabase db){
        db.execSQL("CREATE TABLE todo (channel TEXT PRIMARY KEY, stamp INTEGER, payload TEXT)");
        db.execSQL("CREATE TABLE replay (id TEXT PRIMARY KEY, stamp INTEGER)");
        db.execSQL("CREATE INDEX replay_age ON replay(stamp)");
        db.execSQL("CREATE TABLE study (stamp INTEGER, subject TEXT, minutes INTEGER)");
        db.execSQL("CREATE TABLE jobs (name TEXT PRIMARY KEY, stage TEXT, stamp INTEGER)");
    }
    public void onCreate(SQLiteDatabase db){
        createDesk(db);
        BudgetStore.create(db);
        DayBook.create(db);
        db.execSQL("CREATE TABLE entries (id TEXT PRIMARY KEY, stamp INTEGER NOT NULL, cents INTEGER NOT NULL, kind INTEGER, cat INTEGER, source TEXT)");
        addFields(db);
        db.execSQL("CREATE INDEX times ON entries(stamp)");
        db.execSQL("CREATE TABLE gaps (id TEXT PRIMARY KEY, stamp INTEGER)");
        db.execSQL("CREATE TABLE matches (official TEXT PRIMARY KEY, provisional TEXT UNIQUE)");
    }
    static ContentValues values(Row r){
        ContentValues v=new ContentValues();v.put("id",r.id);v.put("stamp",r.at);v.put("cents",r.amt);
        v.put("kind",r.kind);v.put("cat",r.cat);v.put("source",r.src);v.put("memo",r.memo);v.put("marked",r.marked?1:0);
        return v;
    }
    void put(Row r){
        if(getWritableDatabase().insertWithOnConflict("entries",null,values(r),SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new SQLiteException("entry write failed");
    }
    void remove(Row r){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{db.delete("entries","id=?",new String[]{r.id});db.delete("matches","official=? OR provisional=?",new String[]{r.id,r.id});db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
    private String find(String q,String...args){
        try(Cursor c=getReadableDatabase().rawQuery(q,args)){return c.moveToFirst()?c.getString(0):null;}
    }
    void receive(Parse p,long at,String key){
        SQLiteDatabase db=getWritableDatabase();
        if(!p.relevant)return;
        db.beginTransaction();
        try{
            if(p.row==null){
                db.execSQL("INSERT OR IGNORE INTO gaps VALUES (?,?)",new Object[]{hash(key+"|"+at),at});
            }else{
                Row r=p.row;
                String exists=find("SELECT id FROM entries WHERE id=? OR (source='n' AND cents=? AND kind=? AND cat=? AND stamp BETWEEN ? AND ?) LIMIT 1",
                    r.id,""+r.amt,""+r.kind,""+r.cat,""+(r.at-2000),""+(r.at+2000));
                if(exists==null && find("SELECT official FROM matches WHERE provisional=?",r.id)==null){
                    String x=find("SELECT id FROM entries WHERE source IN ('x','b') AND cents=? AND kind=? AND stamp BETWEEN ? AND ? AND id NOT IN (SELECT official FROM matches) ORDER BY abs(stamp-?) LIMIT 1",
                        ""+r.amt,""+r.kind,""+(r.at-120000),""+(r.at+120000),""+r.at);
                    if(x==null)put(r);
                    else db.execSQL("INSERT OR IGNORE INTO matches VALUES (?,?)",new String[]{x,r.id});
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    int[] importAll(List<Row> rows){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        int added=0,matched=0;
        try{
            for(Row r:rows){
                if(find("SELECT id FROM entries WHERE id=?",r.id)!=null)continue;
                String match=find("SELECT id FROM entries WHERE source IN ('n','m','b') AND stamp BETWEEN ? AND ? AND cents=? AND kind=? ORDER BY abs(stamp-?),source DESC LIMIT 1",
                    ""+(r.at-120000),""+(r.at+120000),""+r.amt,""+r.kind,""+r.at);
                if(match!=null){
                    try(Cursor c=db.rawQuery("SELECT cat,memo,marked FROM entries WHERE id=?",new String[]{match})){
                        if(c.moveToFirst()&&c.getInt(2)==1){
                            r=new Row(r.id,r.at,r.amt,r.kind,c.getInt(0),r.src,c.getString(1),true);
                        }
                    }
                    db.delete("entries","id=?",new String[]{match});
                    db.execSQL("INSERT OR IGNORE INTO matches VALUES (?,?)",new String[]{r.id,match});
                    matched++;
                }
                put(r);added++;
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return new int[]{added,matched};
    }
    List<Row> rows(Period p){return rows(p.from,p.to);}
    List<Row> rows(long from,long to){return rows(from,to,-1);}
    List<Row> rows(long from,long to,int limit){
        ArrayList<Row> list=new ArrayList<>();
        if(limit==0)return list;
        String sql="SELECT id,stamp,cents,kind,cat,source,memo,marked FROM entries "+
            "WHERE stamp>=? AND stamp<? ORDER BY stamp DESC,id"+(limit<0?"":" LIMIT "+limit);
        try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{""+from,""+to})){
            while(c.moveToNext())list.add(new Row(c.getString(0),c.getLong(1),c.getLong(2),c.getInt(3),c.getInt(4),c.getString(5),c.getString(6),c.getInt(7)!=0));
        }
        return list;
    }
    // Aggregate in SQLite. No memo, merchant, or row identifier is fetched for a report.
    static Summary totals(SQLiteDatabase db,String where,String[] args){
        Summary s=new Summary();
        String sql="SELECT kind,cat,source,SUM(cents),COUNT(*) FROM entries WHERE "+where+" GROUP BY kind,cat,source";
        try(Cursor c=db.rawQuery(sql,args)){
            while(c.moveToNext()){
                int k=c.getInt(0),cat=Types.norm(k,c.getInt(1)),n=c.getInt(4);
                long amount=c.getLong(3);
                s.sum[k]+=amount;s.breakdown[k][cat]+=amount;s.counts[k]+=n;
                if("n".equals(c.getString(2)))s.auto+=n;
                else if("x".equals(c.getString(2)))s.imported+=n;
                else s.manual+=n;
            }
        }
        return s;
    }
    Summary summary(long from,long to){
        String where="stamp>=? AND stamp<?";
        String[] args={""+from,""+to};
        Summary s=totals(getReadableDatabase(),where,args);
        s.unclear=Integer.parseInt(find("SELECT count(*) FROM gaps WHERE "+where,args));
        return s;
    }
    Summary summary(Period p){return summary(p.from,p.to);}
    void wipe(){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{for(String t:new String[]{"entries","gaps","matches","todo","budgets"})db.delete(t,null,null);db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
}
