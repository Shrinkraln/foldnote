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
    static final int INK=0xffe1e9f4,SUB=0xff9aaec3,SEA=0xff68e2b1,PALE=0xff1a3435,
        DARK=0xff13232c,GOLD=0xffffce7d,WHITE=0xff121e2a,BG=0xff0b111a,RED=0xffff938d,
        BLUE=0xff89cafa,LINE=0xff263849,BLACK=0xff081710,TERM=4;
    static final ExecutorService work=Executors.newSingleThreadExecutor();
    int tab=TERM,offset=0,visible=40;
    boolean month=false,busy=false;
    ScrollView sc;LinearLayout body,nav,head,dock;ProgressBar progress;
    SharedPreferences pref; Book book; DeskPanel panel; boolean active;
    final BroadcastReceiver updated=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(active)panel.refresh();}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);pref=Prefs.of(this);book=Book.get(this);panel=new DeskPanel(this);
        if(state!=null){tab=state.getInt("tab",TERM);offset=state.getInt("offset");month=state.getBoolean("month");}
        LinearLayout root=col();root.setBackgroundColor(BG);root.setFocusableInTouchMode(true);root.requestFocus();
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(b.left,b.top,b.right,b.bottom);return i;
        });
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.INVISIBLE);
        root.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
        head=col();root.addView(head);
        sc=new ScrollView(this);sc.setFillViewport(true);
        body=col();pad(body,18,8,18,22);sc.addView(body);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        dock=col();root.addView(dock);
        nav=line();nav.setBackgroundColor(WHITE);pad(nav,5,4,5,4);root.addView(nav);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int height=b-t-v.getPaddingTop()-v.getPaddingBottom();
            boolean compact=tab==TERM&&height<dp(440)&&panel.editor!=null&&panel.editor.hasFocus();
            nav.setVisibility(compact?View.GONE:View.VISIBLE);
            head.setVisibility(compact?View.GONE:View.VISIBLE);
        });
        setContentView(root);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(updated,new IntentFilter(Prefs.UPDATE),Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updated,new IntentFilter(Prefs.UPDATE));
        callback(getIntent());
    }
    @Override public void onSaveInstanceState(Bundle s){super.onSaveInstanceState(s);s.putInt("tab",tab);s.putInt("offset",offset);s.putBoolean("month",month);}
    @Override protected void onDestroy(){if(panel.login!=null)panel.login.cancel();unregisterReceiver(updated);super.onDestroy();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);callback(i);}
    @Override public void onResume(){super.onResume();active=true;panel.refresh();if(panel.login!=null)panel.login.resume();Timer.arm(this);}
    @Override public void onPause(){active=false;super.onPause();}
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] grants){
        super.onRequestPermissionsResult(request,names,grants);
        if(request==73){
            if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)panel.launch();
            else confirm("通知未允许","微信助手在后台运行时，状态通知可能被隐藏。仍可从小记中暂停。是否继续运行？","启动",panel::launch);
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
            }catch(RuntimeException ex){info("无法打开分享文件","请在小记内选择微信导出的 XLSX 账单。");}
            return;
        }
        Uri u=intent.getData();if(u==null||!"msauth".equals(u.getScheme()))return;
        intent.setData(null);setIntent(new Intent(this,Home.class));tab=2;
        task(()->{Outlook.finish(this,u);Timer.arm(this);return "本人邮箱已核对。点「发送测试并启用」完成设置。";});
    }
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
    TextView button(String s,int color,int back,Runnable r){
        TextView v=text(s,14,color,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(46));v.setBackground(bg(back,7));pad(v,11,10,11,10);
        v.setFocusable(true);v.setOnClickListener(w->{if(!busy)r.run();else toast("正在处理，请稍候");});return v;
    }
    TextView primary(String s,Runnable action){return button(s,BLACK,SEA,action);}
    TextView light(String s,Runnable action){return button(s,SEA,PALE,action);}
    void smallLine(LinearLayout l,String s){l.addView(text(s,13,0xffc8e9d9,false));}
    void small(LinearLayout l,String s){l.addView(text(s,13,SUB,false));}
    void section(LinearLayout l,String s){l.addView(text("# "+s,16,SEA,true));}
    LinearLayout card(int color){
        LinearLayout view=col();view.setBackground(bg(color,8));pad(view,14,13,14,14);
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
            runOnUiThread(()->{if(isDestroyed())return;busy=false;progress.setVisibility(View.INVISIBLE);render(true);if(msg!=null)info("收支小记",msg);});
        });
    }
    void go(int n){
        if(tab!=n)getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(nav.getWindowToken(),0);
        tab=n;render(false);
    }
    void render(boolean keep){
        panel.remember();int y=keep?sc.getScrollY():0;
        head.removeAllViews();dock.removeAllViews();body.removeAllViews();nav.removeAllViews();
        head.setVisibility(View.VISIBLE);nav.setVisibility(View.VISIBLE);
        pad(body,14,8,14,16);
        String[] tabs={"概览","流水","自动化","助手","终端"};
        for(int n:new int[]{TERM,0,1,2,3}){
            TextView link=button(tabs[n],n==tab?SEA:SUB,n==tab?PALE:WHITE,()->go(n));
            link.setTextSize(14);pad(link,1,8,1,8);link.setMinHeight(dp(44));flex(nav,link);
        }
        if(tab==TERM){panel.terminal.show();return;}
        LinearLayout top=line();body.addView(top);
        flex(top,text("~/"+tabs[tab],21,INK,true));
        if(tab<2)top.addView(button("+ 手记",SEA,BG,()->edit(null)));
        else top.addView(text("UTC+8",13,SUB,false));
        if(tab==2)settings();
        else if(tab==3)panel.show();
        else{
            long now=System.currentTimeMillis();Period period=Period.current(month,now).plus(offset);
            List<Row> list=book.rows(period);Summary s=book.summary(period,list);
            LinearLayout sw=line();gap(body,8);body.addView(sw);
            for(int i=0;i<2;i++){
                boolean m=i==1;
                if(i>0)gap(sw,8);
                flex(sw,button(m?"按月":"按周",m==month?BLACK:SUB,m==month?SEA:WHITE,()->{month=m;offset=0;render(false);}));
            }
            LinearLayout range=line();gap(body,4);body.addView(range);
            range.addView(button("‹",SEA,BG,()->{if(offset> -520)offset--;visible=40;render(false);}));
            TextView dates=button(period.label(),INK,BG,()->{offset=0;render(false);});dates.setTextSize(13);pad(dates,0,6,0,6);flex(range,dates);
            range.addView(button("›",offset<0?SEA:0xff587282,BG,()->{if(offset<0)offset++;visible=40;render(false);}));
            if(tab==0)overview(period,s,list);
            else{
                LinearLayout tools=line();gap(body,7);body.addView(tools);flex(tools,text(list.size()+" 笔记录",16,INK,true));
                tools.addView(light("导入微信账单",this::choose));
                LinearLayout entries=card(WHITE);
                if(list.size()==0)small(entries,"本期没有记录。可导入微信个人对账表，或用右上角的手记补录。");
                else{
                    small(entries,"点击记录可更正或删除。时间为北京时间。");
                    for(int i=0;i<Math.min(visible,list.size());i++)row(entries,list.get(i));
                    if(list.size()>visible)entries.addView(light("再看 40 笔",()->{visible+=40;render(true);}));
                }
            }
        }
        sc.post(()->sc.scrollTo(0,y));
    }
    void row(LinearLayout l,Row r){
        LinearLayout item=line();pad(item,0,9,0,9);l.addView(item);
        LinearLayout desc=col();flex(item,desc);
        desc.addView(text(Types.ACTION[r.kind]+"  "+Types.ALL[r.cat].code+"  "+Types.ALL[r.cat].zh,14,INK,true));
        if(!r.memo.isEmpty())small(desc,"# "+r.memo);
        small(desc,date(r.at,"MM/dd HH:mm")+" · "+r.source());
        item.addView(text((r.kind==OUT?"−":r.kind==IN||r.kind==REFUND?"+":"")+"¥"+fmt(r.amt),16,r.kind==OUT?INK:SEA,true));
        item.setOnClickListener(v->edit(r));
    }
    void overview(Period p,Summary s,List<Row> list){
        LinearLayout hero=card(DARK);
        LinearLayout heading=line();hero.addView(heading);
        flex(heading,text("net  "+(offset==0?"本":"所选")+(month?"月":"周")+"净支出  /  元",14,0xffc8e9d9,false));
        heading.addView(text(s.size()==0?"no data":s.auto>0?"含预记":s.size()+" 笔",13,GOLD,true));
        TextView amount=text(s.size()==0?"—":fmt(s.net()),35,SEA,true);amount.setMaxLines(1);amount.setAutoSizeTextTypeUniformWithConfiguration(17,35,1,2);
        hero.addView(amount,new LinearLayout.LayoutParams(-1,dp(61)));
        LinearLayout sums=line();hero.addView(sums);
        for(int i=0;i<3;i++){
            LinearLayout l=col();flex(sums,l);l.addView(text(Types.ACTION[i]+" "+KINDS[i],12,0xffbcdece,false));
            l.addView(text(s.size()==0?"—":fmt(s.sum[i]),14,INK,true));
        }
        gap(hero,10);hero.addView(text(s.size()==0?"没有记录时不推断消费为零":s.note(),12,0xffc8e9d9,false));
        if(s.unclear>0)hero.addView(text("另有 "+s.unclear+" 条提醒信息不全，请核对账单",12,GOLD,false));
        boolean capture=pref.getBoolean("capture",false)&&Payments.allowed(this);
        if(!capture||!Timer.enabled(this)){
            LinearLayout setup=card(WHITE);section(setup,"开启自动记录和寄送");
            small(setup,(capture?"通知预记已开启":"微信通知预记待开启")+"  ·  "+(Timer.enabled(this)?"自动邮件已启用":"Outlook 待设置"));
            gap(setup,8);setup.addView(primary("设置自动化",()->{tab=2;render(false);}));
        }
        LinearLayout tools=line();gap(body,12);body.addView(tools);flex(tools,light("导入微信账单",this::choose));gap(tools,8);
        flex(tools,light("预览"+p.title(),()->preview(p,s)));
        if(s.size()==0){
            LinearLayout empty=card(WHITE);section(empty,"从微信账单开始");
            small(empty,"微信 → 我 → 服务 → 钱包 → 账单。在账单页找到「下载账单」，选择「用于个人对账」和全部交易，保存并导入原始 XLSX。");
            small(empty,"也可以从文件管理器分享 XLSX 给小记。微信通知没有金额时会漏记，建议每月核对一次。");
            return;
        }
        if(s.sum[OUT]>0){
            LinearLayout chart=card(WHITE);section(chart,"支出去向");small(chart,"按退款前的支出计算占比");
            for(int i:s.ranking()){
                gap(chart,9);LinearLayout l=line();chart.addView(l);
                flex(l,text(CATS[i]+"   "+Math.round(100.0*s.cats[i]/s.sum[OUT])+"%",14,INK,false));
                l.addView(text("¥"+fmt(s.cats[i]),14,INK,true));
                FrameLayout b=new FrameLayout(this);b.setBackground(bg(PALE,4));chart.addView(b,new LinearLayout.LayoutParams(-1,dp(7)));
                View bar=new View(this);bar.setBackground(bg(SEA,4));b.addView(bar,new FrameLayout.LayoutParams(1,-1));
                b.post(()->bar.getLayoutParams().width=Math.max(dp(3),(int)(b.getWidth()*1.0*s.cats[i]/s.sum[OUT])));
                b.post(bar::requestLayout);
            }
        }
        LinearLayout recent=card(WHITE);section(recent,"最近记录");
        for(int i=0;i<Math.min(4,list.size());i++)row(recent,list.get(i));
        recent.addView(light("查看全部流水",()->{tab=1;render(false);}));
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
                runOnUiThread(()->{offset=Math.min(0,shift);month=true;tab=0;});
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
        if(row!=null)b.setNeutralButton("删除",(v,w)->confirm("删除这笔记录？","删除后可通过原账单重新导入。","删除",()->{book.remove(row);render(true);}));
        AlertDialog a=b.create();a.show();a.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                long amount=fen(input.getText().toString().trim()),at=time(chosen[0]);
                if(amount<=0)throw new IllegalArgumentException();
                if(at>System.currentTimeMillis()+60000||at<1262304000000L){toast("请使用过去的交易时间");return;}
                int kind=dir.getSelectedItemPosition();
                if(lastKind[0]!=kind){toast("请先核对分类");return;}
                int cat=Types.ids(kind)[category.getSelectedItemPosition()];
                Row out=new Row(row==null?"m"+UUID.randomUUID():row.id,at,amount,kind,cat,row==null?"m":row.src,memo.getText().toString().trim(),true);
                book.put(out);a.dismiss();
                if(row==null){month=true;offset=(int)java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.now(Z),YearMonth.from(local(at)));}
                render(false);toast("已保存");
            }catch(Exception e){input.setError("请输入正确的正数金额，精确到分");}
        });
    }
    void settings(){
        boolean allowed=Payments.allowed(this),cap=pref.getBoolean("capture",false);
        LinearLayout a=card(WHITE);
        section(a,"01    微信通知预记");
        String state=!cap?"未开启":!allowed?"等待系统授权":Payments.running?"监听已连接":"等待系统连接";
        a.addView(text(state,14,cap&&allowed&&Payments.running?SEA:RED,true));
        small(a,"系统的通知使用权涵盖其他应用。小记按应用包名过滤，只处理微信中带支付标识的通知，不保存通知原文。");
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
        LinearLayout mail=card(WHITE);section(mail,"02    Outlook 自寄");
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
                    Outlook.send(this,"收支小记｜投递测试","这是来自本机的连接测试，不含收支明细。\n请核对邮件是否送达。",false);
                    pref.edit().putBoolean("tested",true).commit();if(first)Timer.enable(this,true);
                    return "微软已接受测试邮件，请在 Outlook 核对收件箱和垃圾邮件。"+(first?"自动寄送已开启。":"");
                }));
            }));
        }
        if(bound)mail.addView(button("断开邮箱并停止寄送",RED,WHITE,()->confirm("断开邮箱？","清除本机授权并取消自动寄送，账目将保留。也可在微软账户端撤销许可。","断开",()->task(()->{
            synchronized(Outlook.class){Prefs.unbind(this);}return "已清除本机授权。";
        }))));
        LinearLayout schedule=card(WHITE);section(schedule,"03    报告安排");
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
        small(file,"本机私有数据库 · 人民币 · 暂不云备份。卸载前请保留微信导出的原始表格。");
        if(pref.contains("importTime"))small(file,"上次导入  "+date(pref.getLong("importTime",0),"yyyy-MM-dd HH:mm"));
        gap(file,7);file.addView(light("导入微信 XLSX",this::choose));
        file.addView(button("清空本机流水",RED,WHITE,()->confirm("永久清空账本？","所有流水、预记和匹配记录都会删除。将暂停预记和定时寄送，邮箱仍保持绑定。","清空",()->{
            Timer.enable(this,false);pref.edit().putBoolean("capture",false).remove("lastSignal").remove("importTime").remove("captureError").apply();book.wipe();panel.forget();render(true);
        })));
    }
    void access(){
        try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
        catch(Exception e){info("通知使用权","请在系统设置搜索「通知使用权」，选择收支小记。");}
    }
    void copy(String value){getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("App",value));toast("已复制");}
    void guide(){
        String signature;
        try{signature=Outlook.signature(this);}catch(Exception e){toast("读取签名失败");return;}
        String how="1. 在 Microsoft Entra 的「应用注册」新建应用，账号类型须支持个人 Microsoft 账户。需有注册应用权限。\n\n"+
            "2. 身份验证 → 添加平台 → Android。包名和签名如下，可点按复制。\n\n"+
            "3. API 权限 → Microsoft Graph → 委托的权限，添加 User.Read 和 Mail.Send。登录时同时请求 offline_access，无需任何客户端密码。\n\n"+
            "4. 复制概述页的应用程序（客户端）ID，回到小记连接 Outlook，只使用原来的个人邮箱。";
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
