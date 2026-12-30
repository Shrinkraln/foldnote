package io.qyh.wxbook;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import static io.qyh.wxbook.Ledger.*;
import android.view.inputmethod.EditorInfo;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** Optional UI smoke test on an isolated emulator. Only synthetic entries and limits, removed after the test. */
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
    void settle()throws Exception{
        waitForIdleSync();
        Home.work.submit(()->{}).get(45,TimeUnit.SECONDS);
        runOnMainSync(()->{});
        waitForIdleSync();
    }
    void tap(String description)throws Exception{
        runOnMainSync(()->{
            java.util.ArrayList<View> list=new java.util.ArrayList<>();
            ui.getWindow().getDecorView().findViewsWithText(list,description,View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            for(View view:list)if(view.isClickable()&&description.contentEquals(view.getContentDescription())){
                view.performClick();return;
            }
            throw new AssertionError("missing "+description);
        });
        settle();
    }
    void hideKeyboard()throws Exception{
        runOnMainSync(()->ui.getSystemService(InputMethodManager.class)
            .hideSoftInputFromWindow(ui.panel.editor.getWindowToken(),0));
        SystemClock.sleep(550);waitForIdleSync();
    }
    void exerciseBudget(Book book,long at)throws Exception{
        Period period=Period.current(true,at);
        tap("打开本月预算");
        check(ui.tab==0&&ui.month&&ui.offset==0,"jump to current month");
        check(hasText("管理月预算",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION),"budget action");
        Budget first=BudgetStore.limits(book.getReadableDatabase(),period,at);
        check(first.lines.isEmpty(),"new budget starts empty");
        int originalHeight=ui.sc.getHeight();
        runOnMainSync(()->ui.ledger.budgets.edit(first,Budget.TOTAL));
        settle();SystemClock.sleep(2500);shot("budget-editor");
        runOnMainSync(()->{
            android.widget.EditText input=ui.body.findViewWithTag(BudgetPanel.INPUT);
            input.setText("0");
        });
        tap("保存月预算");
        check(ui.ledger.budgets.editing()&&hasText("请输入大于 0",View.FIND_VIEWS_WITH_TEXT),"invalid limit stays inline");
        runOnMainSync(()->{
            android.widget.EditText input=ui.body.findViewWithTag(BudgetPanel.INPUT);
            input.setText("100");ui.panel.refresh();
        });
        tap("保存月预算");
        SystemClock.sleep(1800);waitForIdleSync();
        for(int i=0;i<40&&ui.sc.getHeight()<originalHeight;i++){SystemClock.sleep(300);waitForIdleSync();}
        check(originalHeight>0&&ui.sc.getHeight()>=originalHeight,"keyboard closed on budget save");
        check(!ui.ledger.budgets.editing()&&hasText("剩余 ¥57.50",View.FIND_VIEWS_WITH_TEXT),"editor uses net spend");
        Budget changed=BudgetStore.limits(book.getReadableDatabase(),period,at);
        runOnMainSync(()->ui.ledger.budgets.edit(changed,Budget.TOTAL));settle();
        runOnMainSync(()->{
            android.widget.EditText input=ui.body.findViewWithTag(BudgetPanel.INPUT);
            input.setText("88");
        });
        tap("取消预算编辑");
        check(!ui.ledger.budgets.editing()&&hasText("剩余 ¥57.50",View.FIND_VIEWS_WITH_TEXT),"cancel keeps current limit");
        Desk d=new Desk(book);
        d.run("wechat","","bud .c c 15",at,at);
        d.run("local","","bud .c f 18",at,at);
        runOnMainSync(()->ui.render(false));settle();
        check(hasText("剩余 ¥1.00",View.FIND_VIEWS_WITH_TEXT)&&hasText("超出 ¥0.50",View.FIND_VIEWS_WITH_TEXT),"limits and overrun");
        runOnMainSync(()->{
            java.util.ArrayList<View> list=new java.util.ArrayList<>();
            ui.body.findViewsWithText(list,"管理月预算",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            View card=(View)list.get(0).getParent().getParent();
            ui.sc.scrollTo(0,Math.max(0,card.getTop()-ui.dp(10)));
        });
        settle();shot("budget");
        runOnMainSync(()->ui.ledger.period(true,-1));settle();
        check(!hasText("管理月预算",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION),"read-only history");
        runOnMainSync(()->ui.ledger.period(true,0));settle();
        check(hasText("剩余 ¥57.50",View.FIND_VIEWS_WITH_TEXT),"current budget restored");
    }
    boolean hasText(String phrase,int flags){
        boolean[] found={false};
        runOnMainSync(()->{
            java.util.ArrayList<View> views=new java.util.ArrayList<>();
            ui.body.findViewsWithText(views,phrase,flags);found[0]=!views.isEmpty();
        });
        return found[0];
    }
    void exerciseDay(Book book)throws Exception{
        java.time.LocalDate day=DayPanel.today();
        long id=DayBook.save(book,0,"整理面试中的追问",day);
        long next=DayBook.save(book,0,"提交实验报告",day.plusDays(1));
        long far=DayBook.save(book,0,"复盘本月错题",day.plusDays(9));
        long stamp=System.currentTimeMillis();
        book.getWritableDatabase().execSQL("INSERT INTO study VALUES(?,?,?)",new Object[]{stamp,"数字电路",45});
        try{
            tap("工作台");
            check(ui.tab==Home.WORK&&hasText("金额与流水已隐藏",View.FIND_VIEWS_WITH_TEXT),"privacy on day");
            tap("显示金额");
            check(hasText("42.50",View.FIND_VIEWS_WITH_TEXT)&&hasText("学习 45 分钟",View.FIND_VIEWS_WITH_TEXT),"day overview");
            check(hasText("切换到 "+day+"，待办 1 项",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION),"week count");
            shot("day");
            tap("查看全部待办");
            check(hasText("返回当天事项",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)&&
                hasText("完成 复盘本月错题",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION),"all open includes distant");
            shot("agenda");
            tap("返回当天事项");
            java.time.LocalDate other=day.getDayOfWeek().getValue()==7?day.minusDays(1):day.plusDays(1);
            tap("切换到 "+other+"，待办 "+(other.isAfter(day)?1:0)+" 项");
            check(ui.days.selected().equals(other),"select week cell");
            tap("切换到 "+day+"，待办 1 项");
            check(ui.days.selected().equals(day),"return via week cell");
            tap("完成 整理面试中的追问");
            check(hasText("已完成",View.FIND_VIEWS_WITH_TEXT),"finish deadline");
            check(hasText("切换到 "+day+"，待办 0 项",View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION),"completion marker");
            tap("撤销完成 整理面试中的追问");
            check(hasText("点此编辑",View.FIND_VIEWS_WITH_TEXT),"reopen deadline");
            tap("查看 "+day.plusDays(1)+" 提交实验报告");
            check(ui.days.selected().equals(day.plusDays(1))&&!hasText("午餐",View.FIND_VIEWS_WITH_TEXT),"jump to future");
            tap("前一天");
            check(ui.days.selected().equals(day)&&hasText("午餐",View.FIND_VIEWS_WITH_TEXT),"day back");
            tap("隐藏金额");
        }finally{
            DayBook.remove(book,id);DayBook.remove(book,next);DayBook.remove(book,far);
            book.getWritableDatabase().delete("study","subject=? AND stamp=?",new String[]{"数字电路",""+stamp});
        }
    }
    void exerciseDashboard(ConsolePanel shell)throws Exception{
        long at=System.currentTimeMillis();
        long midnight=time(local(at).toLocalDate().atStartOfDay());
        long step=Math.min(3600000,(at-midnight)/8);
        Row[] data={
            new Row("ui-demo-a",at-step,1850,OUT,0,"b","午餐",true),
            new Row("ui-demo-b",at-step*2,1400,OUT,10,"m","冰美式",true),
            new Row("ui-demo-c",at-step*3,300,OUT,3,"x","地铁",true),
            new Row("ui-demo-d",at-step*4,900,OUT,2,"b","收纳袋",true),
            new Row("ui-demo-e",at-step*5,200,REFUND,2,"x","差价退款",true),
            new Row("ui-demo-f",at-step*6,16000,IN,15,"m","兼职",true),
            new Row("ui-demo-g",at-step*7,5000,INTERNAL,17,"x","零钱充值",true)
        };
        Book book=ui.book;
        try{
            for(Row r:data)book.put(r);
            tap("返回终端首页");
            check(shell.log.welcome&&shell.today.count==7&&shell.today.net==4250,"today excludes income and transfers");
            check(shell.today.value.getText().toString().contains("42.50"),"show net");
            shot("today");
            tap("隐藏首页金额");check(shell.today.masked&&!shell.today.value.getText().toString().contains("42.50"),"mask");
            exerciseDay(book);
            tap("终端");
            dispatch("day");
            check(shell.log.screen.getLast().out.contains("净支出 ¥42.50"),"terminal daily aggregate");
            dispatch("ddl");
            check(shell.log.screen.getLast().out.contains("0 项")&&
                !shell.log.history.contains("ddl"),"no recall of deadline edits");
            tap("概览");check(ui.tab==0,"overview navigation");
            exerciseBudget(book,at);shot("overview");
            tap("查看餐饮支出 ¥18.50");
            check(ui.tab==1&&ui.ledger.category==0&&ui.ledger.kind==OUT,"chart to filtered rows");
            check(ui.ledger.include(data[0])&&!ui.ledger.include(data[1]),"category inclusion");
            runOnMainSync(()->{ui.ledger.reset();ui.render(false);});settle();
            shot("entries");
            runOnMainSync(()->ui.ledger.filter("美式"));settle();
            check(ui.ledger.include(data[1])&&!ui.ledger.include(data[0]),"keyword");
            runOnMainSync(()->{ui.ledger.kind=OUT;ui.ledger.filter("14");});settle();
            check(ui.ledger.include(data[1])&&!ui.ledger.include(data[4]),"amount and kind");
            runOnMainSync(()->ui.ledger.filter("￥14.0"));settle();
            check(ui.ledger.include(data[1])&&!ui.ledger.include(data[0]),"decimal amount");
            runOnMainSync(()->ui.ledger.filter("f"));settle();
            check(ui.ledger.include(data[0])&&!ui.ledger.include(data[1]),"category alias, not code substring");
            check(book.summary(Period.current(true,at)).size()==7,"view filters never alter report");
            runOnMainSync(()->ui.ledger.reset());
            tap("自动化");check(ui.tab==2,"automation navigation");shot("settings");
            tap("终端");tap("返回终端首页");check(shell.today.masked&&shell.log.welcome,"remember hidden amount");
            tap("显示首页金额");
            tap("返回上次会话");check(shell.log.screen.size()==3&&!shell.log.welcome,"restore transcript");
        }finally{
            book.getWritableDatabase().delete("budgets",null,null);
            for(Row row:data)book.remove(row);
            Prefs.of(ui).edit().remove(Today.MASK).commit();
        }
    }
    void shot(String name)throws Exception{
        if(!capture)return;
        waitForIdleSync();SystemClock.sleep(900);
        // Capture only this activity, without emulator system bars or notifications.
        Bitmap[] buffer=new Bitmap[1];
        runOnMainSync(()->{
            View content=ui.findViewById(android.R.id.content);
            buffer[0]=Bitmap.createBitmap(content.getWidth(),content.getHeight(),Bitmap.Config.ARGB_8888);
            content.draw(new Canvas(buffer[0]));
        });
        Bitmap image=buffer[0];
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
            try(android.database.Cursor budgets=Book.get(ctx).getReadableDatabase().rawQuery(
                "SELECT count(*) FROM budgets",null)){
                check(budgets.moveToFirst()&&budgets.getInt(0)==0,"requires empty test budgets");
            }
            ui=(Home)startActivitySync(new Intent(ctx,Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            waitForIdleSync();
            ConsolePanel shell=ui.panel.terminal;
            check(ui.tab==Home.TERM&&ui.panel.editor!=null&&shell.log.welcome,"terminal first");
            settle();
            check(shell.today.count==0&&shell.today.detail.getText().toString().contains("暂无记录"),"empty day");
            check(shell.today.card.getHeight()<ui.dp(200),"illustration does not expand the header");
            if(ui.getResources().getConfiguration().screenHeightDp>=645&&ui.getResources().getConfiguration().fontScale<=1.0f){
                View last=ui.body.getChildAt(ui.body.getChildCount()-1);
                check(last.getBottom()<=ui.sc.getHeight(),"home controls fit without keyboard");
            }
            shot("start");
            tap("咖啡，填入 o c");
            check(ui.panel.editor.getText().toString().equals("o c ")&&shell.log.screen.isEmpty(),"tap only fills category");
            check(shell.amountPad&&ui.panel.editor.getSelectionStart()==4,"numeric keyboard after shortcut");
            if(capture)SystemClock.sleep(4500);
            shot("keyboard");
            runOnMainSync(()->{ui.panel.editor.append("14.50");shell.note();});
            check(!shell.amountPad&&ui.panel.editor.getText().toString().equals("o c 14.50 "),"switch to note preserves amount");
            runOnMainSync(()->{shell.fill("12.50",false);shell.prefix("f");});
            check(ui.panel.editor.getText().toString().equals("o f 12.50"),"number before category");
            runOnMainSync(()->shell.prefix("c"));
            check(ui.panel.editor.getText().toString().equals("o f 12.50"),"protect entered command");
            hideKeyboard();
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
            check(!shell.amountPad,"text mode for confirmation");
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
            exerciseDashboard(shell);
            runOnMainSync(()->ui.finish());
            results.putString("terminal","PASS "+count);finish(Activity.RESULT_OK,results);
        }catch(Throwable bad){
            results.putString("problem",android.util.Log.getStackTraceString(bad));finish(Activity.RESULT_CANCELED,results);
        }
    }
}
