package io.qyh.wxbook;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import android.provider.Settings;
import android.net.Uri;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import static io.qyh.wxbook.Ledger.*;

public final class Home extends Activity {
    static final int INK=0xffecf1f7,SUB=0xff9aaabd,SEA=0xff69e8ba,PALE=0xff183934,
        DARK=0xff142c31,GOLD=0xffffc575,WHITE=0xff161f2b,BG=0xff0c121c,RED=0xffff9489,
        BLUE=0xff8dcaff,LINE=0xff263342,BLACK=0xff082117,TERM=4,WORK=5,BACKUP=6;
    final BackupPanel backups=new BackupPanel(this);
    final UndoBar undo=new UndoBar(this);
    final DayPanel days=new DayPanel(this);
    final LedgerPanel ledger=new LedgerPanel(this);
    static final ExecutorService work=Executors.newSingleThreadExecutor();
    int tab=TERM,offset=0,visible=40;
    boolean month=false,busy=false;
    ScrollView sc;LinearLayout body,nav,head,dock;ProgressBar progress;
    SharedPreferences pref; Book book; DeskPanel panel; boolean active;
    final BroadcastReceiver updated=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(active)panel.refresh();}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);pref=Prefs.of(this);book=Book.get(this);panel=new DeskPanel(this);
        if(state!=null){days.restore(state);tab=state.getInt("tab",TERM);offset=state.getInt("offset");month=state.getBoolean("month");ledger.kind=state.getInt("filter",-1);ledger.category=state.getInt("category",-1);}
        LinearLayout root=col();root.setBackgroundColor(BG);root.setFocusableInTouchMode(true);root.requestFocus();
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(b.left,b.top,b.right,b.bottom);return i;
        });
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.INVISIBLE);
        root.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
        head=col();root.addView(head);
        sc=new ScrollView(this);sc.setFillViewport(false);
        body=col();pad(body,18,8,18,22);sc.addView(body);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        backups.resume(getLastNonConfigurationInstance());
        dock=col();root.addView(dock);undo.attach(root);
        nav=line();nav.setBackgroundColor(0xff111a25);pad(nav,4,1,4,2);root.addView(nav);
        // Changing child visibility inside onLayout can leave empty bars until
        // the next input event. Do the compact layout in the following UI turn.
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->root.post(()->{
            if(isDestroyed())return;
            int height=root.getHeight()-root.getPaddingTop()-root.getPaddingBottom();
            boolean compact=tab==TERM&&height<dp(485)&&panel.editor!=null&&panel.editor.hasFocus();
            nav.setVisibility(compact?View.GONE:View.VISIBLE);
            head.setVisibility(compact?View.GONE:View.VISIBLE);
        }));
        setContentView(root);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(updated,new IntentFilter(Prefs.UPDATE),Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updated,new IntentFilter(Prefs.UPDATE));
        callback(getIntent());
    }
    @Override public void onSaveInstanceState(Bundle s){super.onSaveInstanceState(s);days.save(s);s.putInt("tab",tab);s.putInt("offset",offset);s.putBoolean("month",month);s.putInt("filter",ledger.kind);s.putInt("category",ledger.category);}
    @Override public Object onRetainNonConfigurationInstance(){return backups.retain();}
    @Override public void onBackPressed(){
        if(tab==BACKUP)go(2);else super.onBackPressed();
    }
    @Override protected void onStop(){undo.clear();super.onStop();}
    @Override protected void onDestroy(){backups.close();undo.clear();if(panel.login!=null)panel.login.cancel();unregisterReceiver(updated);super.onDestroy();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);callback(i);}
    // One UI callback while visible. No alarm, wake lock or background refresh.
    final Runnable dayChange=new Runnable(){
        public void run(){
            if(!active||isDestroyed())return;
            panel.refresh();scheduleDayChange();
        }
    };
    void scheduleDayChange(){
        long now=System.currentTimeMillis();
        long midnight=time(local(now).toLocalDate().plusDays(1).atStartOfDay());
        sc.removeCallbacks(dayChange);
        sc.postDelayed(dayChange,midnight-now+100);
    }
    @Override public void onResume(){super.onResume();active=true;scheduleDayChange();panel.refresh();if(panel.login!=null)panel.login.resume();Timer.arm(this);}
    @Override public void onPause(){active=false;sc.removeCallbacks(dayChange);super.onPause();}
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] grants){
        super.onRequestPermissionsResult(request,names,grants);
        if(request==73){
            if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)panel.launch();
            else confirm("通知未允许","微信助手在后台运行时，状态通知可能被隐藏。仍可从折页中暂停。是否继续运行？","启动",panel::launch);
        }
    }
    void callback(Intent intent){
        if("io.qyh.wxbook.DESK".equals(intent.getAction())){tab=3;intent.setAction(null);return;}
        if(Intent.ACTION_SEND.equals(intent.getAction())){
            setIntent(new Intent(this,Home.class));
            try{
                Uri stream=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class):intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if(stream==null && intent.getClipData()!=null && intent.getClipData().getItemCount()>0)stream=intent.getClipData().getItemAt(0).getUri();
                if(stream==null||!"content".equals(stream.getScheme())||
                        checkUriPermission(stream,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        !=android.content.pm.PackageManager.PERMISSION_GRANTED){
                    info("分享权限不足","请使用「导入微信账单」从系统文件选择器选取原始表格。");return;
                }
                readSheet(stream);
            }catch(RuntimeException ex){info("无法打开分享文件","请在折页内选择微信导出的 XLSX 账单。");}
            return;
        }
        Uri u=intent.getData();if(u==null||!"msauth".equals(u.getScheme()))return;
        intent.setData(null);setIntent(new Intent(this,Home.class));tab=2;
        task(()->{Outlook.finish(this,u);Timer.arm(this);return "本人邮箱已核对。点「发送测试并启用」完成设置。";});
    }
    boolean compact(){return getResources().getConfiguration().screenHeightDp<=700;}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void pad(View v,int l,int t,int r,int b){v.setPadding(dp(l),dp(t),dp(r),dp(b));}
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout line(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    GradientDrawable bg(int c,int rad){GradientDrawable b=new GradientDrawable();b.setColor(c);b.setCornerRadius(dp(rad));return b;}
    void flex(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    void gap(LinearLayout l,int size){l.addView(new Space(this),new LinearLayout.LayoutParams(dp(size),dp(size)));}
    TextView text(String s,float size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setLineSpacing(dp(2),1);
        v.setTypeface(Typeface.MONOSPACE,bold?Typeface.BOLD:Typeface.NORMAL);
        v.setIncludeFontPadding(false);pad(v,0,3,0,3);return v;
    }
    TextView label(String s,float size,int color,boolean bold){
        TextView v=text(s,size,color,bold);
        v.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        return v;
    }
    void rule(LinearLayout parent){
        View divider=new View(this);divider.setBackgroundColor(LINE);
        parent.addView(divider,new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)/2)));
    }
    TextView button(String s,int color,int back,Runnable r){
        TextView v=text(s,14,color,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(46));Ui.touch(v,bg(back,11));pad(v,11,10,11,10);
        v.setFocusable(true);v.setOnClickListener(w->{if(!busy)r.run();else toast("正在处理，请稍候");});return v;
    }
    TextView primary(String s,Runnable action){return button(s,BLACK,SEA,action);}
    TextView light(String s,Runnable action){return button(s,SEA,PALE,action);}
    void smallLine(LinearLayout l,String s){l.addView(text(s,13,0xffc8e9d9,false));}
    void small(LinearLayout l,String s){l.addView(label(s,13,SUB,false));}
    void section(LinearLayout l,String s){LinearLayout line=line();l.addView(line);
        line.addView(text("# ",15,SEA,true));line.addView(label(s,16,INK,true));gap(l,4);}
    LinearLayout card(int color){
        LinearLayout view=col();view.setBackground(bg(color,15));pad(view,15,13,15,14);
        gap(body,12);body.addView(view);return view;
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void info(String t,String desc){new AlertDialog.Builder(this).setTitle(t).setMessage(desc).setPositiveButton("知道了",null).show();}
    void confirm(String t,String s,String action,Runnable ok){
        new AlertDialog.Builder(this).setTitle(t).setMessage(s).setNegativeButton("取消",null).setPositiveButton(action,(d,w)->ok.run()).show();
    }
    interface Task{String run()throws Exception;}
    void task(Task t){
        if(busy)return;busy=true;progress.setVisibility(View.VISIBLE);
        work.execute(()->{
            String result;
            try{result=t.run();}catch(Exception ex){result=Outlook.reason(ex);}
            final String msg=result;
            runOnUiThread(()->{if(isDestroyed())return;busy=false;progress.setVisibility(View.INVISIBLE);render(true);if(msg!=null)info("折页",msg);});
        });
    }
    // Dismiss the keyboard before removing the editor from the window.
    void hideEditor(EditText input){
        input.setShowSoftInputOnFocus(false);
        android.os.IBinder token=input.getWindowToken();
        if(token!=null)getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(token,0);
        input.clearFocus();
    }
    void go(int n){
        if(tab!=n)getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(nav.getWindowToken(),0);
        tab=n;render(false);
    }
    void navigation(){
        String[] labels={"概览","流水","自动化","助手","终端","工作台"};
        String[] icons={"pie","ledger","sliders","bot","terminal","calendar"};
        for(int n:new int[]{TERM,WORK,0,1,2,3}){
            boolean selected=n==tab||n==2&&tab==BACKUP;
            LinearLayout link=col();link.setGravity(Gravity.CENTER);pad(link,0,7,0,4);
            int tint=selected?SEA:SUB;
            link.addView(Ui.glyph(this,icons[n],tint,22),new LinearLayout.LayoutParams(dp(22),dp(22)));
            gap(link,2);TextView name=label(labels[n],11,tint,selected);name.setGravity(Gravity.CENTER);pad(name,0,1,0,0);link.addView(name);
            link.setMinimumHeight(dp(55));link.setSelected(selected);
            Ui.touch(link,bg(0,10));Ui.tap(this,link,labels[n],()->{
                if(n==tab){sc.smoothScrollTo(0,0);return;}
                go(n);
            });
            flex(nav,link);
        }
    }
    void heading(){
        LinearLayout row=line();pad(row,17,2,14,4);head.addView(row);row.setMinimumHeight(dp(51));
        row.addView(text("~/",17,SEA,true));gap(row,6);
        String[] names={"概览","流水","自动化","助手","终端","工作台","备份与恢复"};
        TextView title=label(names[tab],19,INK,true);flex(row,title);
        if(tab==WORK)days.header(row);
        else if(tab==2)row.addView(days.chip("备份与恢复",SEA,PALE,()->go(BACKUP)));
        else if(tab==BACKUP)row.addView(days.chip("返回自动化",SEA,PALE,()->go(2)));
        else if(tab<2){
            if(tab==1)row.addView(Ui.action(this,"search",SUB,20,"查找流水",ledger::search));
            TextView add=button("+ 手记",SEA,PALE,()->edit(null));
            add.setMinHeight(dp(38));add.setTextSize(13);pad(add,12,5,12,5);row.addView(add);
        }else row.addView(text("UTC+8",12,SUB,false));
        rule(head);
    }
    void render(boolean keep){
        ledger.budgets.closeInput();
        panel.remember();int y=keep?sc.getScrollY():0;
        head.removeAllViews();dock.removeAllViews();body.removeAllViews();nav.removeAllViews();
        head.setVisibility(View.VISIBLE);nav.setVisibility(View.VISIBLE);
        pad(body,16,2,16,20);
        navigation();
        if(tab==TERM){panel.terminal.show();return;}
        heading();
        if(tab==WORK)days.show();
        else if(tab==2)settings();
        else if(tab==BACKUP)backups.show();
        else if(tab==3)panel.show();
        else ledger.show();
        final int screen=tab;
        sc.post(()->{if(tab==screen)sc.scrollTo(0,y);});
    }
    void preview(Period p,Summary summary){
        String data=summary.detail(p,System.currentTimeMillis());
        AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle("微信收支"+p.title()).setMessage(data).setNegativeButton("关闭",null);
        if(!Outlook.configured()){d.setNeutralButton("自寄说明",(v,w)->info("Outlook",Outlook.UNSET));d.show();return;}
        if(pref.contains("refresh"))d.setPositiveButton("寄给自己",(v,w)->confirm("确认提交到本人 Outlook？","只发送以上汇总，不附逐笔明细。","确认发送",()->task(()->{
            Outlook.send(this,"微信收支"+p.title()+"｜"+date(p.from,"yyyy-MM-dd")+" · 手动汇总",data,false);return "Microsoft 已接受邮件，请在 Outlook 中核对。";
        })));
        else d.setPositiveButton("设置邮箱",(v,w)->{tab=2;render(false);});
        d.setNeutralButton("手动发信",(v,w)->openDraft(p,data));d.show();
    }
    void openDraft(Period period,String data){
        LinearLayout l=col();pad(l,22,8,22,12);
        small(l,"将汇总交给手机上的 Outlook 编写邮件。请核对发件人和收件人，最后在 Outlook 点发送。此功能不会启用定时寄送。");
        EditText addr=new EditText(this);addr.setHint("原 Outlook 本人地址");addr.setTextSize(15);
        addr.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);addr.setText(pref.getString("account",""));
        l.addView(addr);
        new AlertDialog.Builder(this).setTitle("打开 Outlook 写信").setView(l).setNegativeButton("取消",null)
            .setPositiveButton("打开",(v,w)->{
                String to=addr.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
                if(!Outlook.isOwner(to)){toast("与原 Outlook 地址不符");return;}
                Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage("com.microsoft.office.outlook");
                intent.putExtra(Intent.EXTRA_EMAIL,new String[]{to}).putExtra(Intent.EXTRA_SUBJECT,"微信收支"+period.title()+"｜"+date(period.from,"yyyy-MM-dd")).putExtra(Intent.EXTRA_TEXT,data);
                try{startActivity(intent);}catch(Exception ex){info("找不到 Outlook","手动发信需在手机上安装 Outlook。自动寄送只需完成微软授权。");}
            }).show();
    }
    void choose(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{startActivityForResult(i,80);}catch(Exception e){info("未找到文件选择器","请先启用系统文件管理器。");}
    }
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request==BackupPanel.SAVE||request==BackupPanel.READ){backups.result(request,code,data);return;}
        if(request!=80||code!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){info("无法打开","请通过系统文件管理器选择账单。");return;}
        readSheet(uri);
    }
    void readSheet(Uri uri){
        if(busy){toast("有任务正在进行，请稍后再导入");return;}
        task(()->{
            WeChatFile file;
            try{file=WeChatFile.read(getContentResolver().openInputStream(uri));}
            catch(Exception e){return "未读到可用的微信明细。请选择「全部交易」导出的原始 .xlsx，若下载的是压缩包请先解压。";}
            long first=Long.MAX_VALUE,last=0;
            for(Row r:file.rows){first=Math.min(first,r.at);last=Math.max(last,r.at);}
            final String span=date(first,"yyyy-MM-dd")+" 至 "+date(last,"yyyy-MM-dd");
            final int shift=(int)java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.now(Z),YearMonth.from(local(last)));
            runOnUiThread(()->{if(!isDestroyed())confirm("导入 "+file.rows.size()+" 笔微信流水？",span+"\n忽略 "+file.ignored+" 行（如非收支、重复或失败），无法识别 "+file.invalid+" 行。\n\n同额、同方向且相差不超过 2 分钟的通知或手记，将逐笔替换为账单记录。匹配成功后保留你明确指定的分类和备注。","确认导入",()->task(()->{
                int[] result=book.importAll(file.rows);
                pref.edit().putLong("importTime",System.currentTimeMillis()).apply();
                runOnUiThread(()->{undo.clear();offset=Math.min(0,shift);month=true;tab=0;});
                return "新增账单 "+result[0]+" 笔，其中替换预记或手记 "+result[1]+" 笔。已存在 "+(file.rows.size()-result[0])+" 笔。\n如需补发，切换到对应月份，点「预览月报」。";
            }));});
            return null;
        });
    }
    Spinner spinner(String[] options,int chosen){
        Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,options);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection(chosen);return s;
    }
    void setCategories(Spinner widget,int k,int selected){
        int[] ids=Types.ids(k);String[] labels=new String[ids.length];int pos=0;
        for(int n=0;n<ids.length;n++){
            labels[n]=Types.ALL[ids[n]].label();if(ids[n]==selected)pos=n;
        }
        ArrayAdapter<String> ad=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);widget.setAdapter(ad);widget.setSelection(pos);
    }
    void edit(Row row){
        LinearLayout l=col();pad(l,22,10,22,10);
        EditText input=new EditText(this);input.setHint("金额（元）");input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(11)});
        if(row!=null)input.setText(fmt(row.amt).replace(",",""));
        l.addView(input);small(l,"收支方向");Spinner dir=spinner(KINDS,row==null?0:row.kind);l.addView(dir);
        small(l,"账目分类");Spinner category=new Spinner(this);l.addView(category);
        int[] lastKind={row==null?OUT:row.kind};
        int[] lastCat={row==null?Types.OTHER:row.cat};
        setCategories(category,lastKind[0],lastCat[0]);
        dir.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int k,long id){
                if(k==lastKind[0])return;
                int selected=category.getSelectedItemPosition();
                if(selected>=0)lastCat[0]=Types.ids(lastKind[0])[selected];
                lastKind[0]=k;setCategories(category,k,Types.norm(k,lastCat[0]));
            }
        });
        EditText memo=new EditText(this);memo.setSingleLine();memo.setHint("备注（可选，限 40 字）");
        memo.setTextSize(15);memo.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        if(row!=null)memo.setText(row.memo);
        l.addView(memo);small(l,"备注会保存在本机。ls .v 可查，邮件不含备注。");
        LocalDateTime[] chosen={local(row==null?System.currentTimeMillis():row.at)};
        if(row==null&&tab==WORK)chosen[0]=days.selected().atTime(chosen[0].toLocalTime());
        LinearLayout dates=line();gap(l,8);l.addView(dates);
        TextView d=light("",()->{}),t=light("",()->{});
        flex(dates,d);gap(dates,5);flex(dates,t);
        Runnable update=()->{d.setText(date(time(chosen[0]),"yyyy-MM-dd"));t.setText(date(time(chosen[0]),"HH:mm"));};
        update.run();
        d.setOnClickListener(v->new DatePickerDialog(this,(a,y,m,day)->{
            chosen[0]=LocalDate.of(y,m+1,day).atTime(chosen[0].toLocalTime());update.run();
        },chosen[0].getYear(),chosen[0].getMonthValue()-1,chosen[0].getDayOfMonth()).show());
        t.setOnClickListener(v->new TimePickerDialog(this,(a,h,m)->{
            chosen[0]=chosen[0].withHour(h).withMinute(m).withSecond(0);update.run();
        },chosen[0].getHour(),chosen[0].getMinute(),true).show());
        small(l,"北京时间。更正只影响本地账本。");
        ScrollView view=new ScrollView(this);view.addView(l);
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(row==null?"补记微信流水":"更正 · "+row.source()).setView(view)
            .setNegativeButton("取消",null).setPositiveButton("保存",null);
        if(row!=null)b.setNeutralButton("删除",(v,w)->confirm("删除这笔记录？","删除后留在折页，可在 30 秒内撤销最近一次删除。","删除",()->{
            try{undo.offer("流水",Changes.erase(book,row));}
            catch(RuntimeException problem){toast("删除失败，请检查存储空间");}
            render(true);
        }));
        AlertDialog a=b.create();a.show();a.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                long amount=fen(input.getText().toString().trim()),at=time(chosen[0]);
                if(amount<=0)throw new IllegalArgumentException();
                if(at>System.currentTimeMillis()+60000||at<1262304000000L){toast("请使用过去的交易时间");return;}
                int kind=dir.getSelectedItemPosition();
                if(lastKind[0]!=kind){toast("请先核对分类");return;}
                int cat=Types.ids(kind)[category.getSelectedItemPosition()];
                Row out=new Row(row==null?"m"+UUID.randomUUID():row.id,at,amount,kind,cat,row==null?"m":row.src,memo.getText().toString().trim(),true);
                if(row==null)book.put(out);
                else if(!Changes.edit(book,row,out)){
                    a.dismiss();render(true);toast("流水已变更或已被账单替换，请重新核对");return;
                }
                a.dismiss();
                if(tab==WORK)days.select(local(at).toLocalDate());
                else if(row==null){ledger.reset();month=true;offset=(int)java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.now(Z),YearMonth.from(local(at)));}
                render(false);toast("已保存");
            }catch(Exception e){input.setError("请输入正确的正数金额，精确到分");}
        });
    }
    void settings(){
        boolean allowed=Payments.allowed(this),cap=pref.getBoolean("capture",false);
        LinearLayout a=card(WHITE);
        section(a,"微信通知预记");
        String state=!cap?"未开启":!allowed?"等待系统授权":Payments.running?"监听已连接":"等待系统连接";
        a.addView(text(state,14,cap&&allowed&&Payments.running?SEA:cap?GOLD:SUB,true));
        small(a,"系统的通知使用权涵盖其他应用。折页按应用包名过滤，只处理微信中带支付标识的通知，不保存通知原文。");
        long t=pref.getLong("lastSignal",0);
        if(t>0)small(a,"最近提醒  "+date(t,"MM/dd HH:mm")+(pref.getBoolean("lastOk",false)?" · 已识别":" · 金额或方向不清"));
        else small(a,"还没有收到可用的支付提醒。只有标题或没有通知时可能漏记。");
        if(pref.getBoolean("captureError",false))small(a,"部分提醒未处理，请用账单核对。");
        gap(a,8);
        if(cap&&allowed){
            a.addView(light("暂停预记",()->{pref.edit().putBoolean("capture",false).apply();render(true);}));
            a.addView(button("管理系统通知使用权",SUB,WHITE,this::access));
        }else{
            a.addView(primary("开启微信预记",()->confirm("授权前请核对","仅处理本机微信支付相关通知。系统授权覆盖全部通知，可随时撤回。流水保存在本机。主动通过已配对的微信助手查账会在微信中返回结果，启用 Outlook 后会发送邮件汇总。","继续",()->{
                pref.edit().putBoolean("capture",true).apply();if(!Payments.allowed(this))access();else render(true);
            })));
            if(allowed)a.addView(button("管理系统通知使用权",SUB,WHITE,this::access));
        }
        LinearLayout mail=card(WHITE);section(mail,"Outlook 自寄");
        boolean bound=pref.contains("refresh"),bad=pref.getBoolean("authInvalid",false);
        if(bound)mail.addView(text(pref.getString("account",""),15,SEA,true));
        small(mail,"仅发到原 Outlook 本人邮箱。微软登录授权包含核对本人、代发邮件和离线续期，不读取收件箱。");
        gap(mail,8);
        if(!Outlook.configured())small(mail,Outlook.UNSET);
        else if(!bound||bad){
            mail.addView(primary(bad?"重新授权":"连接 Outlook",this::login));
            mail.addView(button("首次注册指南与签名",SEA,WHITE,this::guide));
            small(mail,"暂不能注册时，可从报告预览点「手动发信」，由手机 Outlook 打开写信页。");
        }
        if(Outlook.configured()&&bound&&!bad){
            mail.addView(primary(pref.getBoolean("tested",false)?"发送测试邮件":"发送测试并启用",()->{
                boolean first=!pref.getBoolean("tested",false);
                confirm("发送到本人的 Outlook？","测试邮件不含账目。"+(first?"微软接受请求后，将启用每周日 22:00 的周报和每月 1 日 08:00 的月报。":""),"确认",()->task(()->{
                    Outlook.send(this,"折页｜投递测试","这是来自本机的连接测试，不含收支明细。\n请核对邮件是否送达。",false);
                    pref.edit().putBoolean("tested",true).commit();if(first)Timer.enable(this,true);
                    return "微软已接受测试邮件，请在 Outlook 核对收件箱和垃圾邮件。"+(first?"自动寄送已开启。":"");
                }));
            }));
        }
        if(bound)mail.addView(button("断开邮箱并停止寄送",RED,WHITE,()->confirm("断开邮箱？","清除本机授权并取消自动寄送，账目将保留。也可在微软账户端撤销许可。","断开",()->task(()->{
            synchronized(Outlook.class){Prefs.unbind(this);}return "已清除本机授权。";
        }))));
        LinearLayout schedule=card(WHITE);section(schedule,"报告安排");
        boolean enabled=Timer.enabled(this);
        schedule.addView(text(enabled?"已启用":bad?"需要重新授权":"未启用",14,enabled?SEA:SUB,true));
        small(schedule,"周日 22:00  ·  过去七天的周报\n每月 1 日 08:00  ·  上个自然月的月报");
        if(enabled){
            long next=Math.min(pref.getLong("nextW",0),pref.getLong("nextM",0));
            small(schedule,"下次计划  "+date(next,"yyyy-MM-dd HH:mm"));
        }
        for(String k:new String[]{"lastMail","issue","uncertain"})if(pref.contains(k))
            schedule.addView(text(pref.getString(k,""),13,k.equals("lastMail")?SEA:RED,false));
        small(schedule,"按北京时间统计。系统省电或离线可能延迟，网络恢复后会尝试补发。没有可统计记录时会说明数据不足。");
        if(Outlook.configured()&&bound&&pref.getBoolean("tested",false)&&!bad){
            gap(schedule,8);schedule.addView(light(enabled?"暂停自动寄送":"恢复自动寄送",()->{Timer.enable(this,!enabled);render(true);}));
        }
        LinearLayout file=card(WHITE);section(file,"账单与隐私");
        small(file,"账本保存在本机。换机或卸载前请先创建加密备份，并保留微信原始表格。");
        if(pref.contains("importTime"))small(file,"上次导入  "+date(pref.getLong("importTime",0),"yyyy-MM-dd HH:mm"));
        gap(file,7);file.addView(light("导入微信 XLSX",this::choose));
        gap(file,6);file.addView(light("管理加密备份",()->go(BACKUP)));
        file.addView(button("清空本机流水",RED,WHITE,()->new AlertDialog.Builder(this)
            .setTitle("永久清空账本？")
            .setMessage("将删除所有流水、预记、账单匹配、记账草稿和历月预算。暂停预记和定时寄送，保留邮箱绑定及工作台记录。清空无法撤销。")
            .setNeutralButton("先备份",(d,w)->go(BACKUP)).setNegativeButton("取消",null)
            .setPositiveButton("清空",(d,w)->{
                try{book.wipe();}catch(RuntimeException e){toast("未清空，请检查本机存储");return;}
                undo.clear();Timer.enable(this,false);
                pref.edit().putBoolean("capture",false).remove("lastSignal").remove("importTime").remove("captureError").apply();
                panel.forget();render(true);
            }).show()));
    }
    void access(){
        try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
        catch(Exception e){info("通知使用权","请在系统设置搜索「通知使用权」，选择折页。");}
    }
    void copy(String value){getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("App",value));toast("已复制");}
    void guide(){
        String signature;
        try{signature=Outlook.signature(this);}catch(Exception e){toast("读取签名失败");return;}
        String how="1. 在 Microsoft Entra 的「应用注册」新建应用，账号类型须支持个人 Microsoft 账户。需有注册应用权限。\n\n"+
            "2. 身份验证 → 添加平台 → Android。包名和签名如下，可点按复制。\n\n"+
            "3. API 权限 → Microsoft Graph → 委托的权限，添加 User.Read 和 Mail.Send。登录时同时请求 offline_access，无需任何客户端密码。\n\n"+
            "4. 复制概述页的应用程序（客户端）ID，回到折页连接 Outlook，只使用原来的个人邮箱。";
        LinearLayout l=col();pad(l,22,8,22,12);l.addView(text(how,14,INK,false));gap(l,10);
        l.addView(light(getPackageName(),()->copy(getPackageName())));gap(l,6);
        l.addView(light(signature,()->copy(signature)));
        ScrollView sc=new ScrollView(this);sc.addView(l);
        new AlertDialog.Builder(this).setTitle("微软应用注册").setView(sc).setPositiveButton("关闭",null)
            .setNeutralButton("前往微软",(v,w)->browser(Uri.parse("https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade"))).show();
    }
    void browser(Uri uri){
        try{startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(Exception e){toast("请先安装可用的浏览器");}
    }
    void login(){
        LinearLayout l=col();pad(l,22,10,22,10);
        small(l,"仅填应用程序（客户端）ID。请勿输入邮箱密码、客户端密码或验证码。");
        EditText id=new EditText(this);id.setText(pref.getString("client",""));id.setHint("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx");
        id.setTextSize(14);id.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        l.addView(id);
        new AlertDialog.Builder(this).setTitle("连接本人 Outlook").setView(l).setNeutralButton("注册指南",(v,w)->guide())
            .setNegativeButton("取消",null).setPositiveButton("微软登录",(v,w)->{
                String key=id.getText().toString().trim();
                task(()->{Uri target=Outlook.start(this,key);runOnUiThread(()->browser(target));return null;});
            }).show();
    }
}
