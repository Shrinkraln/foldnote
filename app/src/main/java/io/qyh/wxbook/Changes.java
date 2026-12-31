package io.qyh.wxbook;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import static io.qyh.wxbook.Ledger.Row;

/** A one-use, in-memory inverse operation. Never overwrite a newer row, even after reimport. */
final class Changes {
    interface Undo {boolean restore();}
    private static final String SAME="id=? AND stamp=? AND cents=? AND kind=? AND cat=? AND source=? AND memo=? AND marked=?";
    private static String[] identity(Row r){
        return new String[]{r.id,""+r.at,""+r.amt,""+r.kind,""+r.cat,r.src,r.memo,r.marked?"1":"0"};
    }
    private static boolean exists(SQLiteDatabase db,String sql,String... args){
        try(Cursor c=db.rawQuery(sql,args)){return c.moveToFirst();}
    }
    static boolean edit(Book book,Row original,Row updated){
        if(!original.id.equals(updated.id)||!original.src.equals(updated.src))return false;
        return book.getWritableDatabase().update("entries",Book.values(updated),SAME,identity(original))==1;
    }
    static Undo erase(Book book,Row row){
        SQLiteDatabase db=book.getWritableDatabase();
        db.beginTransaction();
        try{
            if(db.delete("entries",SAME,identity(row))!=1)return null;
            String source=null;
            try(Cursor c=db.rawQuery("SELECT provisional FROM matches WHERE official=?",new String[]{row.id})){
                if(c.moveToFirst())source=c.getString(0);
            }
            db.delete("matches","official=?",new String[]{row.id});
            db.setTransactionSuccessful();
            String provisional=source;
            return ()->restore(book,row,provisional);
        }finally{db.endTransaction();}
    }
    private static boolean restore(Book book,Row row,String provisional){
        SQLiteDatabase db=book.getWritableDatabase();db.beginTransaction();
        try{
            if(exists(db,"SELECT 1 FROM entries WHERE id=?",row.id)||
                exists(db,"SELECT 1 FROM matches WHERE official=? OR provisional=?",row.id,row.id))return false;
            if(provisional!=null&&(exists(db,"SELECT 1 FROM entries WHERE id=?",provisional)||
                exists(db,"SELECT 1 FROM matches WHERE provisional=?",provisional)))return false;
            if(!"x".equals(row.src)&&exists(db,"SELECT 1 FROM entries WHERE source='x' AND cents=? AND kind=? AND stamp BETWEEN ? AND ?",
                    ""+row.amt,""+row.kind,""+(row.at-120000),""+(row.at+120000)))return false;
            db.insertOrThrow("entries",null,Book.values(row));
            if(provisional!=null)db.execSQL("INSERT INTO matches(official,provisional) VALUES(?,?)",new Object[]{row.id,provisional});
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    static Undo erase(Book book,DayBook.Item item){
        if(!DayBook.removeIfUnchanged(book,item))return null;
        return ()->{
            SQLiteDatabase db=book.getWritableDatabase();db.beginTransaction();
            try{
                if(exists(db,"SELECT 1 FROM deadlines WHERE id=? OR (title=? AND due=?)",
                        ""+item.id,item.title,item.due.toString()))return false;
                db.execSQL("INSERT INTO deadlines(id,title,due,done) VALUES(?,?,?,?)",
                    new Object[]{item.id,item.title,item.due.toString(),item.done?1:0});
                db.setTransactionSuccessful();return true;
            }finally{db.endTransaction();}
        };
    }
    private Changes(){}
}
