package io.qyh.wxbook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import static io.qyh.wxbook.Home.*;
import static io.qyh.wxbook.Ledger.date;

/** All backup operations start with a local user gesture. No URI access is retained. */
final class BackupPanel {
    static final int SAVE=81,READ=82;
    static final String VERIFIED="verifiedSnapshot";
    private final Home a;
    private AlertDialog modal;
    private Pending pending;
    static final class Pending {
        final byte[] cipher;
        final long created;
        Pending(byte[] cipher,long created){this.cipher=cipher;this.created=created;}
    }
    BackupPanel(Home home){a=home;}
    void resume(Object retained){if(retained instanceof Pending)pending=(Pending)retained;}
    Pending retain(){return pending;}
    void close(){if(modal!=null)modal.dismiss();pending=null;}

    void show(){
        LinearLayout status=a.card(DARK);
        status.addView(a.text("$ backup",14,SEA,true));
        long last=a.pref.getLong(VERIFIED,0);
        status.addView(a.label(last==0?"还没有验证过备份":"上次验证的备份",19,INK,true));
        if(last!=0)status.addView(a.text(date(last,"yyyy.MM.dd  HH:mm")+"  +08",15,INK,false));
        a.small(status,last==0?"换机或清空前，先把一份加密副本存到手机以外。":"这是快照创建时间。新记录需重新备份，请自行保管文件。");
        a.gap(status,9);status.addView(a.primary("创建加密备份",()->password(null)));
        a.gap(status,7);status.addView(a.light("选择文件恢复",this::choose));
        LinearLayout scope=a.card(WHITE);a.section(scope,"备份范围");
        String[] labels={"收支流水","历月预算","截止事项","学习与求职"};
        String[] detail={"备注、预记与账单匹配","总额和分类的变更记录","含日期和完成状态","科目、时长与投递进度"};
        for(int i=0;i<labels.length;i++){
            if(i>0)a.rule(scope);
            LinearLayout row=a.line();scope.addView(row);a.pad(row,0,7,0,7);
            row.addView(a.label(labels[i],14,INK,true));a.gap(row,12);
            a.flex(row,a.label(detail[i],13,SUB,false));
        }
        a.small(scope,"不含微信和邮箱授权、模型密钥、记账草稿与设备设置。");
        LinearLayout guide=a.card(WHITE);a.section(guide,"恢复规则");
        a.small(guide,"先验证口令和文件，再选择要恢复的类别。已有记录的类别会跳过。恢复不会清空、覆盖本机数据，也不会更改寄送计划。");
        a.gap(guide,6);a.small(guide,"请分开保管文件和口令。忘记口令将无法恢复。");
    }

    private EditText field(String hint){
        EditText v=new EditText(a);v.setSingleLine();v.setHint(hint);v.setTextSize(16);
        v.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        v.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
        v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        // Allow a 129th character so an overlong paste is rejected, never silently cut to 128.
        v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(130)});
        return v;
    }
    private static char[] copy(EditText field){
        char[] value=new char[field.length()];field.getText().getChars(0,value.length,value,0);return value;
    }
    private void password(Uri uri){
        boolean export=uri==null;
        LinearLayout box=a.col();a.pad(box,22,8,22,8);
        a.small(box,export?"请设置独立口令，长度 10 至 128 个字符。折页不保存口令，也无法找回。":"输入创建这份备份时的口令。验证成功后可预览，确认前不会写入。");
        EditText first=field("备份口令"),again=field("再次输入口令");
        box.addView(first);
        if(export){first.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_NEXT);box.addView(again);}
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        AlertDialog d=new AlertDialog.Builder(a).setTitle(export?"创建加密备份":"验证备份").setView(scroll)
            .setPositiveButton(export?"选择保存位置":"验证并预览",null).setNegativeButton("取消",null).create();
        modal=d;d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.setOnDismissListener(v->{first.getText().clear();again.getText().clear();if(modal==d)modal=null;});
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(a.busy)return;
            char[] pass=copy(first),repeat=copy(again);
            boolean same=!export||Arrays.equals(pass,repeat);Arrays.fill(repeat,'\0');
            if(!Vault.valid(pass)||!same){
                Arrays.fill(pass,'\0');
                if(!same)again.setError("两次输入不一致");else first.setError("请使用 10 至 128 个字符，不能全为空白");
                return;
            }
            first.getText().clear();again.getText().clear();d.dismiss();
            if(export)create(pass);else unlock(uri,pass);
        });
    }
    private void create(char[] password){
        run(()->{
            byte[] clear=null;
            try{
                long now=System.currentTimeMillis();
                clear=BackupStore.snapshot(a.book.getReadableDatabase(),now);
                return new Pending(Vault.seal(clear,password),now);
            }finally{Arrays.fill(password,'\0');if(clear!=null)Arrays.fill(clear,(byte)0);}
        },file->{
            pending=file;
            Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE,"Foldnote-"+date(file.created,"yyyyMMdd-HHmmss")+".fnb");
            start(pick,SAVE);
        },"未生成备份。请检查本机记录与可用内存。");
    }
    void choose(){
        if(!a.busy)start(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),READ);
    }
    private void start(Intent pick,int request){
        try{a.startActivityForResult(pick,request);}
        catch(RuntimeException unavailable){pending=null;a.info("无法打开文件选择器","请启用系统文件管理器后重试。");}
    }
    void result(int request,int code,Intent intent){
        Pending file=pending;pending=null;
        if(code!=Activity.RESULT_OK)return;
        Uri uri=intent==null?null:intent.getData();
        if(uri==null||!"content".equals(uri.getScheme())){a.info("文件不可用","请从系统文件选择器重试。");return;}
        if(request==READ){password(uri);return;}
        if(file==null){a.info("备份已中断","请重新创建备份，刚才选定的文件可能为空。");return;}
        run(()->{
            try(OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new IOException();
                out.write(file.cipher);
            }
            try(InputStream in=a.getContentResolver().openInputStream(uri)){
                if(!Vault.same(in,file.cipher))return false;
            }catch(IOException|SecurityException unavailable){return false;}
            a.pref.edit().putLong(VERIFIED,file.created).apply();
            return true;
        },ok->{
            a.render(true);
            if(ok)a.info("备份已保存并回读验证","快照时间  "+date(file.created,"yyyy-MM-dd HH:mm")+"\n请分开保管 .fnb 文件和口令。");
            else a.info("文件尚未验证","文件已写出，但无法回读确认。请换一个位置重新备份，验证前请保留原数据。");
        },"写入未完成，文件可能不完整。请保留本机数据，改选可写位置。");
    }
    private static final class Preview {
        final byte[] data;
        final BackupStore.Preview summary;
        final int available;
        Preview(byte[] bytes,BackupStore.Preview summary,int mask){data=bytes;this.summary=summary;available=mask;}
    }
    private void unlock(Uri uri,char[] password){
        run(()->{
            byte[] data=null;
            try{
                byte[] encrypted;
                try(InputStream in=a.getContentResolver().openInputStream(uri)){encrypted=Vault.read(in);}
                data=Vault.open(encrypted,password);
                BackupStore.Preview summary=BackupStore.inspect(data);
                int mask=summary.eligible(BackupStore.occupied(a.book.getReadableDatabase()));
                Preview preview=new Preview(data,summary,mask);data=null;return preview;
            }finally{Arrays.fill(password,'\0');if(data!=null)Arrays.fill(data,(byte)0);}
        },this::preview,"无法验证。请检查文件是否完整、口令是否正确。没有写入任何记录。");
    }
    private void preview(Preview p){
        LinearLayout box=a.col();a.pad(box,20,8,20,10);
        a.small(box,"创建于 "+date(p.summary.created,"yyyy-MM-dd HH:mm")+"（北京时间）");
        a.small(box,p.available==0?"本机已有相应记录，没有可直接恢复的类别。":"仅可选择本机为空的类别。确认后将写入所选数据。");
        int[] selected={p.available};
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        AlertDialog.Builder builder=new AlertDialog.Builder(a).setTitle("预览备份").setView(scroll).setNegativeButton("取消",null);
        if(p.available!=0)builder.setPositiveButton("确认恢复",null);
        AlertDialog d=builder.create();modal=d;d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        for(int i=0;i<BackupStore.GROUPS.length;i++){
            int bit=1<<i;
            boolean has=(p.summary.present&bit)!=0,ready=(p.available&bit)!=0;
            CheckBox item=new CheckBox(a);item.setTextSize(14);item.setMinHeight(a.dp(46));
            item.setText(p.summary.count(i)+(ready?"":has?"  ·  本机已有":"  ·  备份为空"));
            item.setEnabled(ready);item.setChecked(ready);
            item.setOnCheckedChangeListener((v,on)->{
                if(on)selected[0]|=bit;else selected[0]&=~bit;
                d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(selected[0]!=0);
            });
            box.addView(item);
        }
        boolean[] transferred={false};
        d.setOnDismissListener(v->{if(!transferred[0])Arrays.fill(p.data,(byte)0);if(modal==d)modal=null;});
        d.show();
        if(p.available!=0)d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(a.busy||selected[0]==0)return;
            int mask=selected[0];transferred[0]=true;d.dismiss();a.undo.clear();
            run(()->{
                try{return BackupStore.restore(a.book.getWritableDatabase(),p.data,mask);}
                finally{Arrays.fill(p.data,(byte)0);}
            },result->{
                StringBuilder text=new StringBuilder();
                for(int i=0;i<result.counts.length;i++)if((mask&(1<<i))!=0)text.append(result.count(i)).append('\n');
                a.render(true);a.info("恢复完成",text+"其他类别与授权设置均保持原样。");
            },"恢复未完成。已取消本次写入，请检查备份和本机存储。");
        });
    }
    private <T> void run(Callable<T> job,Consumer<T> done,String error){
        a.busy=true;a.progress.setVisibility(View.VISIBLE);
        Home.work.execute(()->{
            T result=null;String failure=null;
            try{result=job.call();}
            catch(BackupStore.Empty empty){failure="还没有可以备份的记录。";}
            catch(Vault.TooLarge large){failure="备份超出上限。当前支持最多 10 万行、8 MiB 的数据。";}
            catch(BackupStore.Changed changed){failure="预览后本机已有新记录。本次没有写入，请重新预览。";}
            catch(Exception bad){failure=error;}
            T value=result;String message=failure;
            a.runOnUiThread(()->{
                if(a.isDestroyed()||a.isFinishing()){
                    if(value instanceof Preview)Arrays.fill(((Preview)value).data,(byte)0);
                    return;
                }
                a.busy=false;a.progress.setVisibility(View.INVISIBLE);
                if(message==null)done.accept(value);else a.info("备份与恢复",message);
            });
        });
    }
}
