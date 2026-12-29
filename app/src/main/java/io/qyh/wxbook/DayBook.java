package io.qyh.wxbook;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import static io.qyh.wxbook.Ledger.*;

/** A calendar day in the same time zone as the ledger. Deadlines are civil dates. */
final class DayBook {
    static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE deadlines (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, due TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX deadline_date ON deadlines(due,done)");
    }
    static final class Item {
        final long id;
        final String title;
        final LocalDate due;
        final boolean done;
        Item(Cursor c){
            id=c.getLong(0);title=c.getString(1);due=LocalDate.parse(c.getString(2));done=c.getInt(3)!=0;
        }
    }
    static long save(Book book,long id,String title,LocalDate due){
        String clean=title.trim();
        if(clean.isEmpty()||clean.length()>80)throw new IllegalArgumentException("title");
        ContentValues values=new ContentValues();
        values.put("title",clean);values.put("due",due.toString());
        SQLiteDatabase db=book.getWritableDatabase();
        if(id==0)return db.insertOrThrow("deadlines",null,values);
        if(db.update("deadlines",values,"id=?",new String[]{""+id})!=1)throw new IllegalStateException();
        return id;
    }
    static void complete(Book book,long id,boolean done){
        ContentValues values=new ContentValues();values.put("done",done?1:0);
        book.getWritableDatabase().update("deadlines",values,"id=?",new String[]{""+id});
    }
    static void remove(Book book,long id){
        book.getWritableDatabase().delete("deadlines","id=?",new String[]{""+id});
    }

    final List<Row> entries;
    final Summary totals=new Summary();
    final List<Item> tasks=new ArrayList<>();
    final List<String> activity=new ArrayList<>();
    int minutes,completed,late;

    DayBook(Book book,LocalDate day,LocalDate today){
        long from=time(day.atStartOfDay()),to=time(day.plusDays(1).atStartOfDay());
        entries=book.rows(from,to);
        for(Row row:entries)totals.add(row);
        SQLiteDatabase db=book.getReadableDatabase();
        String[] span={""+from,""+to};
        try(Cursor c=db.rawQuery("SELECT subject,sum(minutes) FROM study WHERE stamp>=? AND stamp<? GROUP BY subject ORDER BY 2 DESC,subject",span)){
            while(c.moveToNext()){
                minutes+=c.getInt(1);
                activity.add(c.getString(0)+"  ·  "+c.getInt(1)+" 分钟");
            }
        }
        // The original jobs table only retains the last stage per employer.
        try(Cursor c=db.rawQuery("SELECT name,stage FROM jobs WHERE stamp>=? AND stamp<? ORDER BY stamp DESC,name",span)){
            while(c.moveToNext())activity.add(c.getString(0)+"  ·  "+c.getString(1));
        }
        boolean home=day.equals(today);
        String extra=home?" OR (due<? AND done=0)":"";
        String[] args=home?new String[]{day.toString(),day.toString()}:new String[]{day.toString()};
        try(Cursor c=db.rawQuery("SELECT id,title,due,done FROM deadlines WHERE due=?"+extra+" ORDER BY done,due,id",args)){
            while(c.moveToNext()){
                Item item=new Item(c);tasks.add(item);
                if(item.done)completed++;
                else if(item.due.isBefore(today))late++;
            }
        }
    }
    static List<Item> upcoming(Book book,LocalDate start){
        List<Item> list=new ArrayList<>();
        try(Cursor c=book.getReadableDatabase().rawQuery(
            "SELECT id,title,due,done FROM deadlines WHERE done=0 AND due>? ORDER BY due,id LIMIT 4",
            new String[]{start.toString()})){
            while(c.moveToNext())list.add(new Item(c));
        }
        return list;
    }
}
