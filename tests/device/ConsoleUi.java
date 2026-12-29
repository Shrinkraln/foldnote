package io.qyh.wxbook;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** Optional UI smoke test on an isolated emulator. Only synthetic input, no confirmed writes. */
public final class ConsoleUi extends Instrumentation {
    private Home ui;
    private int count;
    private boolean capture;
    public void onCreate(Bundle args){super.onCreate(args);capture="yes".equals(args.getString("capture"));start();}
    void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;}
    void dispatch(String value)throws Exception{
        runOnMainSync(()->{
            ui.panel.editor.setText(value);
            ui.panel.editor.onEditorAction(EditorInfo.IME_ACTION_SEND);
        });
        Home.work.submit(()->{}).get(45,TimeUnit.SECONDS);
        runOnMainSync(()->{});
        waitForIdleSync();
    }
    void shot(String name)throws Exception{
        if(!capture)return;
        waitForIdleSync();SystemClock.sleep(900);
        Bitmap image=getUiAutomation().takeScreenshot();
        try(FileOutputStream out=new FileOutputStream(new File(ui.getExternalFilesDir(null),name+".png"))){
            if(image==null||!image.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();
        }finally{if(image!=null)image.recycle();}
    }
    public void onStart(){
        Bundle results=new Bundle();
        try{
            Context ctx=getTargetContext();SharedPreferences p=Prefs.of(ctx);
            check(Build.FINGERPRINT.contains("generic")&&!p.contains("refresh")&&!p.contains(BotService.ACCOUNT)&&!p.contains(PublicQueries.MODEL),"test device only");
            try(android.database.Cursor cursor=Book.get(ctx).getReadableDatabase().rawQuery(
                "SELECT count(*) FROM entries WHERE id != 'simulator_only_100'",null)){
                check(cursor.moveToFirst()&&cursor.getInt(0)==0,"requires isolated emulator ledger");
            }
            ui=(Home)startActivitySync(new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            waitForIdleSync();
            ConsolePanel shell=ui.panel.terminal;
            check(ui.tab==Home.TERM&&ui.panel.editor!=null&&shell.log.welcome,"terminal first");
            shot("start");
            runOnMainSync(()->{shell.fill("pe",false);shell.complete();});
            check(ui.panel.editor.getText().toString().equals("pending "),"tab");
            dispatch("power now");
            check(shell.log.screen.getLast().out.contains("未运行")&&!BotService.running,"no accidental launch");
            dispatch("man power");
            check(shell.log.screen.getLast().out.contains("now"),"power manual");
            dispatch("history .c");
            runOnMainSync(()->{shell.fill("power qu",false);shell.complete();});
            check(ui.panel.editor.getText().toString().equals("power quiet "),"quiet completion");
            dispatch("power quiet 2300 0700");
            check(Prefs.quiet(p).label().equals("23:00–07:00")&&!BotService.running,"quiet setup");
            dispatch("power quiet off");
            check(!Prefs.quiet(p).enabled()&&shell.log.history.isEmpty(),"quiet cancel and history");
            dispatch("power sleep");
            check(Prefs.mode(p)==Pace.Mode.SLEEP,"sleep");
            dispatch("power 。v");
            check(shell.log.screen.getLast().out.contains("stopped")&&Prefs.mode(p)==Pace.Mode.SLEEP,"view stats");
            dispatch("power eco");
            check(Prefs.mode(p)==Pace.Mode.ECO,"eco");
            dispatch("clear");
            dispatch("power");
            check(shell.log.screen.getLast().out.contains("eco"),"power read");
            dispatch("o f 9.49 华莱士");
            check(shell.log.confirming()&&shell.log.screen.size()==2,"draft");
            check(shell.keys.getChildCount()>=3&&ui.panel.editor.getText().length()==0,"keys");
            shot("console");
            dispatch("n");
            check(shell.log.screen.getLast().out.startsWith("ok:"),"cancel");
            runOnMainSync(()->{shell.fill("half",false);shell.recall(-1);});
            check(ui.panel.editor.getText().toString().startsWith("o f"),"recall");
            runOnMainSync(()->shell.recall(1));
            check(ui.panel.editor.getText().toString().equals("half"),"preserve scratch");
            dispatch("clear");
            check(shell.log.screen.isEmpty()&&shell.log.history.size()==2,"clear");
            dispatch("history .c");
            check(shell.log.screen.isEmpty()&&shell.log.history.isEmpty(),"purge history");
            dispatch("ls d .v");check(shell.log.screen.getLast().out.contains("0 rows"),"no actual entries");
            runOnMainSync(()->ui.go(3));waitForIdleSync();shot("modes");
            java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
            runOnMainSync(()->ui.body.findViewsWithText(matches,"power quiet",android.view.View.FIND_VIEWS_WITH_TEXT));
            check(matches.size()==1&&matches.get(0).isClickable(),"schedule button");
            runOnMainSync(()->ui.go(Home.TERM));waitForIdleSync();
            check(ui.panel.editor!=null&&shell.log.screen.size()==1,"restore");
            runOnMainSync(()->ui.finish());
            results.putString("terminal","PASS "+count);finish(Activity.RESULT_OK,results);
        }catch(Throwable bad){
            results.putString("problem",android.util.Log.getStackTraceString(bad));finish(Activity.RESULT_CANCELED,results);
        }
    }
}
