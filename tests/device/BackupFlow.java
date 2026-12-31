package io.qyh.wxbook;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Exercise the production dialogs, password derivation, content resolver, readback and restore.
 * Only the external picker is simulated. Run after verify-upgrade.sh in a disposable AVD.
 */
public final class BackupFlow extends Instrumentation {
    private Home ui;
    private Field modal;
    private int checked;
    private boolean verifyOnly;
    public void onCreate(Bundle extras){
        super.onCreate(extras);
        verifyOnly="yes".equals(extras.getString("verifyOnly"));
        start();
    }
    private void check(boolean pass,String name){if(!pass)throw new AssertionError(name);checked++;}
    private void logStep(String name){Bundle b=new Bundle();b.putString("step",name);sendStatus(1,b);}
    private AlertDialog dialog(){
        try{return (AlertDialog)modal.get(ui.backups);}
        catch(IllegalAccessException ex){throw new AssertionError(ex);}
    }
    private <T> void views(View v,Class<T> type,List<T> target){
        if(type.isInstance(v))target.add(type.cast(v));
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)views(group.getChildAt(i),type,target);
        }
    }
    private <T> List<T> fields(Class<T> type){
        List<T> result=new ArrayList<>();
        views(dialog().getWindow().getDecorView(),type,result);return result;
    }
    private ActivityMonitor choose(String action)throws Exception{
        IntentFilter filter=new IntentFilter(action);
        filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType("*/*");
        return addMonitor(filter,new ActivityResult(Activity.RESULT_OK,new Intent().setData(TestDocument.URI)),true);
    }
    private void waitReady(boolean needDialog){
        long end=SystemClock.elapsedRealtime()+900000;
        boolean[] ready={false};
        do{
            runOnMainSync(()->ready[0]=!ui.busy&&(!needDialog||(dialog()!=null&&dialog().isShowing())));
            if(ready[0])return;
            SystemClock.sleep(500);
        }while(SystemClock.elapsedRealtime()<end);
        throw new AssertionError("timed out");
    }
    private void submitPassword(boolean export){
        waitReady(true);
        runOnMainSync(()->{
            List<EditText> inputs=fields(EditText.class);
            check(inputs.size()==(export?2:1),"password fields");
            check((dialog().getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0,"secure window");
            for(EditText input:inputs)input.setText("测试-only-123456");
            if(export){
                inputs.get(1).setText("different-value-only");
                dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                check(inputs.get(1).getError()!=null&&!ui.busy,"password equality");
                inputs.get(1).setText("测试-only-123456");
            }
            dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
    }
    private long scalar(SQLiteDatabase db,String sql){
        try(Cursor c=db.rawQuery(sql,null)){c.moveToFirst();return c.getLong(0);}
    }
    /** On the original device every backed-up group is occupied. Only a preview is allowed. */
    private void cancelPreview(SQLiteDatabase db,ActivityMonitor read)throws Exception{
        long now=System.currentTimeMillis();
        byte[] original=BackupStore.snapshot(db,now);
        runOnMainSync(()->{
            ui.panel.terminal.request("restore inline-value",true);
            check(ui.tab==Home.TERM&&ui.panel.terminal.log.history.isEmpty(),"reject inline passwords without retaining them");
            ui.panel.terminal.request("restore",true);
        });
        logStep("verify-only");
        submitPassword(false);waitReady(true);
        check(read.getHits()==1,"opened exactly one document");
        runOnMainSync(()->{
            List<CheckBox> items=fields(CheckBox.class);
            check(items.size()==5&&items.get(0).getText().toString().contains("本机已有"),"occupied item");
            for(CheckBox box:items)check(!box.isChecked()&&!box.isEnabled(),"unavailable group");
            Button confirm=dialog().getButton(AlertDialog.BUTTON_POSITIVE);
            check(confirm==null||!confirm.isShown(),"no overwrite action");
            dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        });
        waitForIdleSync();
        runOnMainSync(()->check(!ui.busy&&(dialog()==null||!dialog().isShowing()),"preview closed"));
        check(java.util.Arrays.equals(original,BackupStore.snapshot(db,now)),"cancel preserved every byte");
        runOnMainSync(()->ui.finish());
    }
    public void onStart(){
        Bundle result=new Bundle();
        ActivityMonitor save=null,read=null;
        try{
            Context ctx=getTargetContext();
            SharedPreferences p=Prefs.of(ctx);
            check(Build.FINGERPRINT.contains("generic")&&!p.contains("refresh")&&!p.contains(BotService.ACCOUNT)
                &&!p.contains(PublicQueries.MODEL),"emulator only");
            Book book=Book.get(ctx);SQLiteDatabase db=book.getWritableDatabase();
            check(BackupStore.occupied(db)==BackupStore.LEDGER&&scalar(db,"SELECT COUNT(*) FROM entries")==1&&
                scalar(db,"SELECT COUNT(*) FROM entries WHERE id='simulator_only_100' AND cents=4735")==1&&
                scalar(db,"SELECT COUNT(*) FROM gaps")==0&&scalar(db,"SELECT COUNT(*) FROM matches")==0,"synthetic seed only");
            if(verifyOnly)check(p.contains(BackupPanel.VERIFIED),"run BackupFlow before verifyOnly");
            else p.edit().remove(BackupPanel.VERIFIED).commit();
            modal=BackupPanel.class.getDeclaredField("modal");modal.setAccessible(true);
            save=choose(Intent.ACTION_CREATE_DOCUMENT);read=choose(Intent.ACTION_OPEN_DOCUMENT);
            ui=(Home)startActivitySync(new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            waitForIdleSync();
            if(verifyOnly){
                cancelPreview(db,read);
                result.putString("cancel","PASS "+checked+" checks, occupied preview, inline password rejected, no change on cancel");
                finish(Activity.RESULT_OK,result);return;
            }
            runOnMainSync(()->{
                ui.go(Home.BACKUP);
                ArrayList<View> button=new ArrayList<>();
                ui.body.findViewsWithText(button,"创建加密备份",View.FIND_VIEWS_WITH_TEXT);
                check(button.size()==1&&button.get(0).performClick(),"open export");
            });
            logStep("seal");
            submitPassword(true);
            // Creating the encrypted bytes and writing the URI are separate jobs.
            // The picker result is posted asynchronously. The UI may be idle between
            // them even when key derivation took longer than the idle timeout.
            long end=SystemClock.elapsedRealtime()+900000,idleSince=0;
            boolean seenPicker=false;
            while(!p.contains(BackupPanel.VERIFIED)&&SystemClock.elapsedRealtime()<end){
                SystemClock.sleep(500);
                boolean[] busy={false};runOnMainSync(()->busy[0]=ui.busy);
                if(!seenPicker&&save.getHits()>0){seenPicker=true;logStep("write");}
                if(busy[0])idleSince=0;
                else if(idleSince==0)idleSince=SystemClock.elapsedRealtime();
                else if(SystemClock.elapsedRealtime()-idleSince>60000)break;
            }
            check(save.getHits()==1&&p.contains(BackupPanel.VERIFIED),"real provider write and verification, picker hits="+save.getHits());
            waitReady(false);waitForIdleSync();
            logStep("read");
            // Dismiss the save receipt before recreating the activity.
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
            runOnMainSync(()->ui.finish());waitForIdleSync();
            ui=(Home)startActivitySync(new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            waitForIdleSync();
            check(db.delete("entries","id='simulator_only_100' AND cents=4735",null)==1,"remove only the exact upgrade fixture");
            runOnMainSync(()->ui.panel.terminal.request("restore",true));
            submitPassword(false);waitReady(true);
            check(read.getHits()==1&&BackupStore.occupied(db)==0,"preview does not mutate");
            runOnMainSync(()->{
                List<CheckBox> items=fields(CheckBox.class);
                check(items.size()==5&&items.get(0).isChecked()&&!items.get(1).isEnabled(),"preview eligibility");
                items.get(0).performClick();
                check(!dialog().getButton(AlertDialog.BUTTON_POSITIVE).isEnabled(),"no empty commit");
                items.get(0).performClick();dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            });
            waitReady(false);
            check(scalar(db,"SELECT COUNT(*) FROM entries WHERE id='simulator_only_100' AND cents=4735")==1,"restored exact seed");
            check(BackupStore.occupied(db)==BackupStore.LEDGER&&!p.contains("refresh"),"no unrelated state");
            waitForIdleSync();sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
            runOnMainSync(()->ui.finish());
            result.putString("flow","PASS "+checked+" checks, app dialogs, encrypted provider write/read, preview and restore");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable t){
            result.putString("problem",android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,result);
        }
    }
}
