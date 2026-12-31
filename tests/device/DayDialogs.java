package io.qyh.wxbook;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.View;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.widget.TextView;
import java.time.LocalDate;
import java.util.ArrayList;

/** End-to-end form checks on a disposable Android emulator with an empty ledger. */
public final class DayDialogs extends Instrumentation {
    private UiAutomation screen;
    private Home ui;
    private int checked;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean result,String name){
        if(!result)throw new AssertionError(name);
        checked++;
    }
    private AccessibilityNodeInfo find(AccessibilityNodeInfo n,String text,boolean edit){
        if(n==null)return null;
        if((!edit||n.isEditable())&&(text.equals(String.valueOf(n.getText()))||text.equals(String.valueOf(n.getContentDescription()))
                ||text.equals(String.valueOf(n.getHintText()))))return n;
        for(int i=0;i<n.getChildCount();i++){
            AccessibilityNodeInfo match=find(n.getChild(i),text,edit);
            if(match!=null)return match;
        }
        return null;
    }
    private AccessibilityNodeInfo node(String label){return node(label,false);}
    private AccessibilityNodeInfo node(String label,boolean edit){
        long until=SystemClock.uptimeMillis()+40000;
        do{
            AccessibilityNodeInfo match=find(screen.getRootInActiveWindow(),label,edit);
            if(match!=null)return match;
            SystemClock.sleep(250);
        }while(SystemClock.uptimeMillis()<until);
        throw new AssertionError("missing "+label);
    }
    // Use the freshly rendered activity hierarchy after a modal dialog closes.
    // Android 9 can return the dismissed window from getRootInActiveWindow().
    private void onPage(String key,boolean click){
        long until=SystemClock.uptimeMillis()+30000;
        boolean[] found={false};
        do{
            runOnMainSync(()->{
                ArrayList<View> views=new ArrayList<>();
                ui.getWindow().getDecorView().findViewsWithText(views,key,
                    View.FIND_VIEWS_WITH_TEXT|View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                for(View v:views){
                    boolean match=key.contentEquals(v.getContentDescription()==null?"":v.getContentDescription())
                        ||(v instanceof TextView&&key.contentEquals(((TextView)v).getText()));
                    if(v.isShown()&&match&&(!click||(v.isClickable()&&v.performClick()))){
                        found[0]=true;return;
                    }
                }
            });
            if(found[0])break;
            SystemClock.sleep(200);
        }while(SystemClock.uptimeMillis()<until);
        check(found[0],"activity missing "+key+" on "+ui.days.selected());
        waitForIdleSync();
    }
    // A synchronous accessibility ACTION_CLICK on a dialog that rebuilds the
    // whole page can time out before the handler returns on a software emulator.
    // Tap the actual visible button once. Each caller verifies the resulting UI
    // or stored value rather than retrying a potentially successful write.
    private void click(String key){
        AccessibilityNodeInfo n=node(key);
        while(n!=null&&!n.isClickable())n=n.getParent();
        check(n!=null&&n.isEnabled()&&n.isVisibleToUser(),"button "+key);
        Rect box=new Rect();
        n.getBoundsInScreen(box);
        if(box.isEmpty())throw new AssertionError("no bounds for "+key);
        long down=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,box.centerX(),box.centerY(),0);
            try{sendPointerSync(event);}finally{event.recycle();}
        }
        waitForIdleSync();SystemClock.sleep(400);
    }
    private void type(String key,String value){
        Bundle args=new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
        check(node(key,true).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args),"type "+key);
        waitForIdleSync();node(value,true);
    }
    private int count(SQLiteDatabase db,String statement){
        try(Cursor c=db.rawQuery(statement,null)){c.moveToFirst();return c.getInt(0);}
    }
    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            Context ctx=getTargetContext();
            SharedPreferences prefs=Prefs.of(ctx);
            check(Build.FINGERPRINT.contains("generic")&&!prefs.contains("refresh")
                &&!prefs.contains(BotService.ACCOUNT)&&!prefs.contains(PublicQueries.MODEL),"emulator only");
            Book book=Book.get(ctx);
            SQLiteDatabase db=book.getWritableDatabase();
            check(count(db,"SELECT count(*) FROM entries WHERE id<>'simulator_only_100'")==0
                &&count(db,"SELECT count(*) FROM deadlines")==0,"requires blank test database");
            LocalDate today=DayPanel.today(),day=today.minusDays(1);
            screen=getUiAutomation();
            ui=(Home)startActivitySync(new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            waitForIdleSync();
            try{
                onPage("打开今日工作台",true);
                onPage("前一天",true);
                check(day.equals(ui.days.selected()),"yesterday");
                onPage("+ DDL",true);
                node("截止日  "+day);
                type("事项名称","测试任务");
                click("保存");
                onPage("完成 测试任务",false);
                check(new DayBook(book,day,today).late==1,"task saved on selected date");
                onPage("今天",true);
                onPage("完成 测试任务",false);
                onPage("编辑 测试任务",true);
                node("编辑截止事项");
                type("测试任务","修改后的事项");
                click("保存");
                waitForIdleSync();
                long until=SystemClock.uptimeMillis()+8000;
                while(count(db,"SELECT count(*) FROM deadlines WHERE title='修改后的事项'")!=1&&SystemClock.uptimeMillis()<until)
                    SystemClock.sleep(200);
                check(count(db,"SELECT count(*) FROM deadlines WHERE title='修改后的事项'")==1,"database title updated");
                onPage("修改后的事项",false);
                check(day.equals(ui.days.selected()),"edit returns to deadline date");
                onPage("完成 修改后的事项",true);
                onPage("撤销完成 修改后的事项",false);
                check(new DayBook(book,day,today).completed==1,"completion saved");
                onPage("撤销完成 修改后的事项",true);
                long originalId=new DayBook(book,day,day).tasks.get(0).id;
                onPage("编辑 修改后的事项",true);
                node("编辑截止事项");click("删除");node("删除截止事项？");click("删除");
                onPage("当天没有截止事项",false);
                check(count(db,"SELECT count(*) FROM deadlines")==0,"confirmed delete");
                onPage("撤销刚才的删除",true);
                onPage("完成 修改后的事项",false);
                DayBook recovered=new DayBook(book,day,day);
                check(recovered.tasks.size()==1&&recovered.tasks.get(0).id==originalId
                    &&!recovered.tasks.get(0).done,"undo restored the same open task and date");
                onPage("+ 手记",true);node(day.toString());
                type("金额（元）","12.34");
                click("保存");onPage("¥ 12.34",false);
                check(new DayBook(book,day,today).totals.net()==1234&&new DayBook(book,today,today).entries.isEmpty(),"dated transaction");
            }finally{
                runOnMainSync(()->ui.finish());
                db.delete("deadlines","title IN ('测试任务','修改后的事项')",null);
                db.delete("entries","source='m' AND cents=1234 AND id<>'simulator_only_100'",null);
            }
            out.putString("dialogs","PASS "+checked);finish(Activity.RESULT_OK,out);
        }catch(Throwable t){
            out.putString("problem",android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,out);
        }
    }
}
