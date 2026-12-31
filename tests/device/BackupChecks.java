package io.qyh.wxbook;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.*;
import android.view.View;
import java.io.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import static io.qyh.wxbook.BackupStore.*;
import static io.qyh.wxbook.Ledger.*;

/** Only on an isolated emulator. Synthetic fixtures use private in-memory databases. */
public final class BackupChecks extends Instrumentation {
    private int checked;
    private boolean crypto,capture;
    private Home ui;
    public void onCreate(Bundle args){
        super.onCreate(args);
        crypto="yes".equals(args.getString("crypto"));capture="yes".equals(args.getString("capture"));start();
    }
    private void check(boolean condition,String name){
        if(!condition)throw new AssertionError(name);
        checked++;
    }
    private long one(SQLiteDatabase db,String sql){
        try(Cursor c=db.rawQuery(sql,null)){if(!c.moveToFirst())throw new AssertionError("no rows");return c.getLong(0);}
    }
    private SQLiteDatabase blank(Book book){
        SQLiteDatabase db=SQLiteDatabase.create(null);book.onCreate(db);return db;
    }
    private void archive(Book book)throws Exception{
        long now=1800000000000L;
        try(SQLiteDatabase src=blank(book);SQLiteDatabase dst=blank(book)){
            boolean empty=false;
            try{snapshot(src,now);}catch(Empty expected){empty=true;}
            check(empty,"no empty backup");
            src.execSQL("INSERT INTO entries VALUES('x0',1799999930000,949,0,0,'x','午餐',1)");
            src.execSQL("INSERT INTO entries VALUES('b1',1799999980000,199,2,0,'b','差价',1)");
            src.execSQL("INSERT INTO matches VALUES('x0','b0')");
            src.execSQL("INSERT INTO gaps VALUES('gap0',1799999990000)");
            src.execSQL("INSERT INTO budgets VALUES(-1,1609430400000,200000)");
            src.execSQL("INSERT INTO budgets VALUES(0,1609430400000,0)");
            src.execSQL("INSERT INTO deadlines VALUES(3,'实验报告','2027-01-02',0)");
            src.execSQL("INSERT INTO deadlines VALUES(7,'已完成','2027-01-01',1)");
            src.execSQL("INSERT INTO study VALUES(1799999990000,'408',45)");
            src.execSQL("INSERT INTO study VALUES(1799999990000,'408',45)");
            src.execSQL("INSERT INTO jobs VALUES('示例公司','笔试',1799999990000)");
            src.execSQL("INSERT INTO todo VALUES('wechat',1799999990000,'do-not-copy-draft')");
            src.execSQL("INSERT INTO replay VALUES('do-not-copy-event',1799999990000)");
            byte[] bytes=snapshot(src,now);
            Preview meta=inspect(bytes);
            check(meta.present==ALL&&meta.created==now,"groups");
            check(Arrays.equals(meta.counts,new int[]{2,2,2,2,1})&&meta.gaps==1&&meta.matches==1,"preview");
            check(!new String(bytes,"ISO-8859-1").contains("do-not-copy"),"omit session data");
            check(meta.eligible(occupied(dst))==ALL,"empty device");
            for(int n:new int[]{1,11,bytes.length-1,bytes.length+1}){
                boolean invalid=false;
                try{restore(dst,Arrays.copyOf(bytes,n),ALL);}catch(IOException expected){invalid=true;}
                check(invalid&&occupied(dst)==0,"rollback "+n);
            }
            byte[] bad=bytes.clone();
            Arrays.fill(bad,8,12,(byte)127);
            try{inspect(bad);throw new AssertionError("oversized count");}catch(Vault.Invalid expected){checked++;}
            dst.execSQL("INSERT INTO jobs VALUES('保留','面试',1799999990000)");
            boolean changed=false;
            try{restore(dst,bytes,ALL);}catch(Changed expected){changed=true;}
            check(changed&&occupied(dst)==JOB,"preview race cancels every selected group");
            check(one(dst,"SELECT COUNT(*) FROM jobs WHERE name='保留'")==1,"original job");
            restore(dst,bytes,meta.eligible(occupied(dst)));
            check(occupied(dst)==ALL,"restore only empty groups");
            check(one(dst,"SELECT COUNT(*) FROM entries WHERE id='x0' AND cents=949 AND marked=1 AND memo='午餐'")==1,"marked entry");
            check(one(dst,"SELECT COUNT(*) FROM matches WHERE official='x0' AND provisional='b0'")==1,"matches");
            check(one(dst,"SELECT COUNT(*) FROM gaps")==1,"gaps");
            check(one(dst,"SELECT COUNT(*) FROM budgets WHERE cents=0")==1,"disabled budget");
            check(one(dst,"SELECT SUM(minutes) FROM study")==90,"legitimate same-time records");
            check(one(dst,"SELECT COUNT(*) FROM deadlines WHERE id=7 AND done=1")==1,"completed deadline");
            check(one(dst,"SELECT COUNT(*) FROM todo")==0&&one(dst,"SELECT COUNT(*) FROM replay")==0,"no drafts");
            check(meta.eligible(occupied(dst))==0,"no replay");
            dst.delete("jobs",null,null);
            restore(dst,bytes,JOB);
            check(Arrays.equals(snapshot(dst,now),bytes),"byte-identical snapshot after restore");
            dst.execSQL("INSERT INTO deadlines(title,due) VALUES('new','2027-01-01')");
            check(one(dst,"SELECT MAX(id) FROM deadlines")==8,"autoincrement preserved");
            if(crypto){
                Bundle progress=new Bundle();progress.putString("vault","device-encrypt");sendStatus(1,progress);
                char[] key="synthetic-only-测试".toCharArray();
                byte[] file=Vault.seal(bytes,key);
                progress.putString("vault","device-decrypt");sendStatus(2,progress);
                check(Arrays.equals(bytes,Vault.open(file,key)),"device encrypted round trip");
            }
        }
    }
    private void changes(Book book){
        SQLiteDatabase db=book.getWritableDatabase();db.beginTransaction();
        try{
            Row item=new Row("u1",1700000000000L,949,OUT,0,"x","午餐",true);
            Row later=new Row("u1",item.at,1050,OUT,0,"x","更新",true);
            book.put(item);db.execSQL("INSERT INTO matches VALUES('u1','prior')");
            check(Changes.edit(book,item,later),"edit");
            check(!Changes.edit(book,item,later)&&Changes.erase(book,item)==null,"stale snapshot");
            Changes.Undo undo=Changes.erase(book,later);
            check(undo!=null&&one(db,"SELECT COUNT(*) FROM matches WHERE official='u1'")==0,"delete removes match");
            check(undo.restore(),"restore entry");
            check(one(db,"SELECT COUNT(*) FROM matches WHERE official='u1' AND provisional='prior'")==1,"restore match");
            check(!undo.restore(),"undo twice");
            Changes.Undo old=Changes.erase(book,later);book.put(item);
            check(!old.restore()&&one(db,"SELECT cents FROM entries WHERE id='u1'")==949,"no overwrite");
            LocalDate day=LocalDate.of(2027,1,5);
            DayBook.save(book,0,"fixture",day);
            DayBook.Item task=new DayBook(book,day,day).tasks.get(0);
            Changes.Undo deadline=Changes.erase(book,task);
            check(deadline!=null&&deadline.restore(),"restore deadline");
            check(new DayBook(book,day,day).tasks.get(0).id==task.id,"preserve id");
            Changes.Undo repeated=Changes.erase(book,task);DayBook.save(book,0,"fixture",day);
            check(!repeated.restore(),"do not duplicate recreated item");
        }finally{db.endTransaction();}
    }
    private void page(Context ctx)throws Exception{
        ui=(Home)startActivitySync(new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        try{
            waitForIdleSync();
            runOnMainSync(()->ui.panel.terminal.request("backup",true));waitForIdleSync();
            check(ui.tab==Home.BACKUP,"local backup command");
            check(ui.panel.terminal.log.history.isEmpty(),"private command history");
            final Bitmap[] image=new Bitmap[1];
            runOnMainSync(()->{
                ArrayList<View> actions=new ArrayList<>();
                ui.body.findViewsWithText(actions,"创建加密备份",View.FIND_VIEWS_WITH_TEXT);
                ui.body.findViewsWithText(actions,"选择文件恢复",View.FIND_VIEWS_WITH_TEXT);
                check(actions.size()==2,"backup and recovery buttons");
                if(capture){
                    View root=ui.findViewById(android.R.id.content);
                    image[0]=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
                    root.draw(new Canvas(image[0]));
                }
            });
            if(capture){
                try(FileOutputStream out=new FileOutputStream(new File(ui.getExternalFilesDir(null),"backup.png"))){
                    check(image[0].compress(Bitmap.CompressFormat.PNG,100,out),"view capture");
                }finally{image[0].recycle();}
            }
            runOnMainSync(()->{
                ui.onBackPressed();
                check(ui.tab==2,"back to automation");
                boolean[] used={false};
                ui.undo.offer("测试",()->{used[0]=true;return true;});
                ArrayList<View> views=new ArrayList<>();
                ui.getWindow().getDecorView().findViewsWithText(views,"撤销刚才的删除",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                check(views.size()==1&&views.get(0).performClick()&&used[0],"undo action");
                check(!views.get(0).isShown(),"hide after undo");
            });
        }finally{runOnMainSync(()->ui.finish());}
    }
    public void onStart(){
        Bundle result=new Bundle();
        try{
            Context ctx=getTargetContext();SharedPreferences prefs=Prefs.of(ctx);
            check(Build.FINGERPRINT.contains("generic")&&!prefs.contains("refresh")&&!prefs.contains(BotService.ACCOUNT)
                &&!prefs.contains(PublicQueries.MODEL),"isolated emulator");
            Book book=Book.get(ctx);
            check(one(book.getReadableDatabase(),"SELECT COUNT(*) FROM entries WHERE id<>'simulator_only_100'")==0
                &&one(book.getReadableDatabase(),"SELECT COUNT(*) FROM deadlines")==0,"requires synthetic database");
            changes(book);archive(book);page(ctx);
            result.putString("backup","PASS "+checked);
            if(crypto)result.putString("crypto","PASS encrypted device round trip");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable t){
            result.putString("problem",android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,result);
        }
    }
}
