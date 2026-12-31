package io.qyh.wxbook;

import android.graphics.Typeface;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import static io.qyh.wxbook.Home.*;

/** A ledger command line, with a separate fixed input area and a scrollable transcript. */
final class ConsolePanel {
    final DeskPanel panel;
    final Home a;
    final ConsoleSession log=new ConsoleSession();
    TextView wx,actionsHint;
    Today today;
    Ui.Glyph home;
    View dot;
    void refreshToday(){if(today!=null&&today.card.getParent()==a.body)today.reload();}
    LinearLayout keys;
    HorizontalScrollView strip;
    int epoch;
    boolean amountPad;
    static final int TEXT_INPUT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    static final java.util.regex.Pattern HEADER=java.util.regex.Pattern.compile("^(DATE|TIME|DIR|CODE|ID |SUBJECT|usage:|hint:|commands|local|options|period|examples)");
    ConsolePanel(DeskPanel owner){panel=owner;a=owner.a;}
    void updateStatus(){
        if(wx==null)return;
        boolean linked=panel.p.contains(BotService.OWNER);
        boolean live=linked&&BotService.running;
        String state=panel.p.getString(BotService.STATE,"");
        boolean retry=live&&state.startsWith("连接中断");
        boolean offline=live&&state.equals("等待网络恢复");
        wx.setText(offline?"微信离线":live?(retry?"微信重试":"微信在线"):linked?"微信已暂停":
            panel.p.contains(BotService.ACCOUNT)?"微信待配对":"微信未连接");
        int tint=live&&!retry&&!offline?SEA:linked?GOLD:SUB;
        dot.setBackground(a.bg(tint,6));wx.setTextColor(tint);
    }
    void show(){
        LinearLayout title=a.line();a.pad(title,16,3,14,5);a.head.addView(title);title.setMinimumHeight(a.dp(51));
        home=Ui.glyph(a,"prompt",BLACK,21);
        Ui.touch(home,a.bg(SEA,9));
        Ui.tap(a,home,"终端首页",()->{
            if(!log.welcome){log.welcome=true;redraw();}
            else if(!log.screen.isEmpty()){log.welcome=false;redraw();}
            else a.sc.smoothScrollTo(0,0);
        });
        title.addView(home,new LinearLayout.LayoutParams(a.dp(33),a.dp(33)));a.gap(title,10);
        TextView name=a.text("foldnote",18,INK,true);title.addView(name);a.gap(title,7);
        TextView version=a.text("v"+Terminal.VERSION,11,SUB,false);version.setMaxLines(1);
        version.setEllipsize(TextUtils.TruncateAt.END);a.flex(title,version);
        LinearLayout state=a.line();a.pad(state,11,7,6,7);state.setMinimumHeight(a.dp(36));
        Ui.touch(state,a.bg(WHITE,18));state.setOnClickListener(v->{if(!a.busy)a.go(3);});
        dot=new View(a);state.addView(dot,new LinearLayout.LayoutParams(a.dp(7),a.dp(7)));a.gap(state,6);
        wx=a.label("",12,SUB,true);a.pad(wx,0,0,0,0);state.addView(wx);
        a.gap(state,3);state.addView(Ui.glyph(a,"next",SUB,14));title.addView(state);updateStatus();
        a.pad(a.body,16,a.compact()?5:8,16,a.compact()?8:14);
        actionsHint=a.text("",13,BLUE,false);
        a.pad(actionsHint,14,6,14,6);actionsHint.setVisibility(View.GONE);
        actionsHint.setMaxLines(3);actionsHint.setEllipsize(TextUtils.TruncateAt.END);
        a.dock.addView(actionsHint);a.rule(a.dock);
        LinearLayout field=a.line();a.pad(field,12,9,12,5);a.dock.addView(field);
        LinearLayout cmd=a.line();a.pad(cmd,12,3,4,3);a.flex(field,cmd);
        cmd.setBackground(Ui.border(a,WHITE,LINE,14));
        cmd.addView(a.text("~",17,BLUE,true));cmd.addView(a.text("$ ",17,SEA,true));
        EditText e=panel.editor=new EditText(a);
        e.setBackground(null);e.setTextColor(INK);e.setHintTextColor(SUB);e.setSingleLine(true);
        amountPad=false;e.setInputType(TEXT_INPUT);
        e.setTypeface(Typeface.MONOSPACE);e.setTextSize(16);e.setMinHeight(a.dp(43));
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        e.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setHint("输入命令");e.setText(panel.draft);e.setSelection(e.length());a.pad(e,0,4,3,4);a.flex(cmd,e);
        e.setOnEditorActionListener((v,action,event)->{
            if(action==EditorInfo.IME_ACTION_SEND||action==EditorInfo.IME_ACTION_DONE||
                (event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER)){
                if(event==null||event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)submit();
                return true;
            }
            return false;
        });
        e.setOnKeyListener((v,key,ev)->{
            if(ev.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(key==KeyEvent.KEYCODE_TAB){complete();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){recall(key==KeyEvent.KEYCODE_DPAD_UP?-1:1);return true;}
            if(ev.isCtrlPressed()&&key==KeyEvent.KEYCODE_L){request("clear",false);return true;}
            if(ev.isCtrlPressed()&&key==KeyEvent.KEYCODE_U){fill("",false);return true;}
            return false;
        });
        e.setOnFocusChangeListener((v,selected)->cmd.setBackground(Ui.border(a,WHITE,selected?0xff38977c:LINE,14)));
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){hint("");}
            public void afterTextChanged(Editable text){if(amountPad&&text.length()==0)keyboardType(false);}
        });
        Ui.Glyph run=Ui.glyph(a,"send",BLACK,22);
        Ui.touch(run,a.bg(SEA,11));Ui.tap(a,run,"执行命令",this::submit);
        cmd.addView(run,new LinearLayout.LayoutParams(a.dp(47),a.dp(40)));
        strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);strip.setHorizontalFadingEdgeEnabled(true);strip.setFadingEdgeLength(a.dp(10));
        keys=a.line();a.pad(keys,12,2,7,8);strip.addView(keys);a.dock.addView(strip);
        redraw();
    }
    void hint(String msg){
        actionsHint.setText(msg);actionsHint.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
    }
    // Keep the text key listener so the prefix, input-method composing spans,
    // physical keys and notes are preserved when switching the soft keyboard.
    void keyboardType(boolean numbers){
        EditText e=panel.editor;
        if(e==null||amountPad==numbers)return;
        amountPad=numbers;
        e.setRawInputType(numbers?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL:TEXT_INPUT);
        if(e.hasFocus())a.getSystemService(InputMethodManager.class).restartInput(e);
        shortcuts();
    }
    void note(){
        String raw=panel.editor.getText().toString();
        fill(raw.trim()+" ",true,false);
    }
    void fill(String text,boolean keyboard){
        boolean numeric=keyboard&&text.matches("(?i)(o|i|r|m|out|in|ref|mv) [a-z]+ +");
        fill(text,keyboard,numeric);
    }
    private void fill(String text,boolean keyboard,boolean numbers){
        EditText e=panel.editor;if(e==null)return;
        e.setText(text);e.setSelection(e.length());keyboardType(numbers);
        if(keyboard){
            e.requestFocus();
            a.getSystemService(InputMethodManager.class).showSoftInput(e,InputMethodManager.SHOW_IMPLICIT);
        }
    }
    void recall(int dir){
        if(log.history.isEmpty()){hint("# history  0 rows");return;}
        fill(log.step(dir,panel.editor.getText().toString()),false);
    }
    void complete(){
        EditText e=panel.editor;String raw=e.getText().toString();
        if(e.getSelectionStart()!=raw.length()){hint("# 把光标移到末尾再补全");return;}
        List<String> matches=ConsoleSession.complete(raw);
        if(matches.size()==1){
            int i=raw.length();
            while(i>0&&!Cli.space(raw.charAt(i-1)))i--;
            fill(raw.substring(0,i)+matches.get(0)+" ",false);
        }else hint(matches.isEmpty()?"# 没有匹配项，输入 help 查看命令":TextUtils.join("  ",matches));
    }
    void key(String text,int color,Runnable r){
        boolean confirm=text.startsWith("y ");
        TextView v=a.button(text,confirm?BLACK:color,confirm?SEA:WHITE,r);
        if(text.equals("↑"))v.setContentDescription("上一条命令");
        if(text.equals("↓"))v.setContentDescription("下一条命令");
        v.setMinWidth(a.dp(43));v.setMinHeight(a.dp(39));v.setTextSize(13);
        a.pad(v,10,5,10,5);keys.addView(v);a.gap(keys,5);
    }
    void option(String flag){
        String s=panel.editor.getText().toString().trim();
        fill((s.isEmpty()?"":s+" ")+flag+" ",true);
    }
    void shortcuts(){
        keys.removeAllViews();
        if(!log.welcome&&log.confirming()){
            key("y 确认",SEA,()->request("y",false));
            key("n 取消",GOLD,()->request("n",false));
        }
        if(amountPad)key("ABC 备注",SEA,this::note);
        key("Tab",BLUE,this::complete);
        key("↑",INK,()->recall(-1));key("↓",INK,()->recall(1));
        key("分类",GOLD,panel::chooseKind);
        key(".v",BLUE,()->option(".v"));key(".y",BLUE,()->option(".y"));
        key("ls",SEA,()->request("ls",false));key("sum",SEA,()->request("sum w",false));
        key("day",SEA,()->request("day",false));key("ddl",GOLD,()->request("ddl",false));
        key("bud",GOLD,()->request("bud",false));
        key("power",BLUE,()->request("power",false));key("cat",INK,()->request("cat",false));key("help",INK,()->request("help",false));
        key("clear",SUB,()->request("clear",false));
        strip.scrollTo(0,0);
    }
    void submit(){request(panel.editor.getText().toString(),true);}
    void request(String raw,boolean clearInput){
        if(a.busy||a.tab!=TERM)return;
        String input=raw.trim();if(input.isEmpty())return;
        hint("");
        if(clearInput)panel.editor.setText("");
        else if(amountPad)keyboardType(false);
        String verb=Cli.first(input);
        if(verb.equals("backup")||verb.equals("restore")){
            if(!Terminal.strip(input).equalsIgnoreCase(verb)){
                hint("usage: "+verb+"  ·  请勿在命令行输入口令");return;
            }
            a.go(Home.BACKUP);
            if(verb.equals("restore"))a.backups.choose();
            return;
        }
        if(log.local(input)){redraw();return;}
        a.busy=true;a.progress.setVisibility(View.VISIBLE);
        Home.work.execute(()->{
            String out;
            try{
                long now=System.currentTimeMillis();
                out=new Desk(a.book).run("local","",input,now,now);
            }catch(Exception e){out=Terminal.FAILURE;}
            String result=out==null?"warn: 已处理过此消息":out;
            a.runOnUiThread(()->{
                if(a.isDestroyed())return;
                a.busy=false;a.progress.setVisibility(View.INVISIBLE);
                log.append(input,result);
                if(a.tab==TERM)redraw();
            });
        });
    }
    void action(LinearLayout row,String action,Runnable run){
        TextView v=a.button(action,SUB,BG,run);
        v.setMinHeight(a.dp(a.compact()?40:44));v.setTextSize(12);a.pad(v,8,3,4,3);row.addView(v);
    }
    void section(String title,String action,Runnable run){
        LinearLayout row=a.line();a.body.addView(row);
        row.addView(a.text("# ",15,SEA,true));a.flex(row,a.label(title,16,INK,true));
        if(title.equals("常用命令")){
            action(row,"day",()->request("day",false));
            action(row,"ddl",()->request("ddl",false));
        }
        action(row,action,run);
    }
    void demo(LinearLayout parent,String cmd,String label){
        if(parent.getChildCount()>0)a.rule(parent);
        LinearLayout row=a.line();row.setMinimumHeight(a.dp(a.compact()?42:47));
        row.addView(a.text("$ ",14,SEA,true));a.flex(row,a.text(cmd,14,INK,true));
        row.addView(a.label(label,13,SUB,false));a.gap(row,8);row.addView(Ui.glyph(a,"next",SUB,15));
        Ui.touch(row,a.bg(0,9));Ui.tap(a,row,label+"，执行 "+cmd,()->request(cmd,false));
        parent.addView(row);
    }
    void prefix(String cat){
        String raw=panel.editor.getText().toString().trim();
        String command="o "+cat+" ";
        if(raw.isEmpty()||raw.matches("(?i)(o|out)( +[a-z]+)?"))fill(command,true);
        else if(raw.matches("[0-9]+([.。．][0-9]{1,2})?( +.*)?"))fill(command+raw,true);
        else hint("# 已保留输入，先提交或清空再选分类");
    }
    void welcome(){
        today=new Today(a);
        a.gap(a.body,a.compact()?2:5);
        section("快速记账","全部分类  ›",panel::chooseKind);
        LinearLayout grid=a.line();a.body.addView(grid);
        for(int cat:new int[]{0,10,3,2}){
            if(grid.getChildCount()>0)a.gap(grid,8);
            Types.Cat type=Types.ALL[cat];
            LinearLayout btn=a.col();btn.setGravity(Gravity.CENTER);
            a.pad(btn,1,a.compact()?8:10,1,a.compact()?6:8);a.flex(grid,btn);
            int tint=Ui.tint(cat);
            btn.addView(Ui.glyph(a,Ui.icon(cat),tint,24),new LinearLayout.LayoutParams(a.dp(24),a.dp(24)));
            a.gap(btn,3);TextView name=a.label(type.zh,14,INK,true);name.setGravity(Gravity.CENTER);a.pad(name,0,1,0,0);btn.addView(name);
            TextView code=a.text("o "+type.alias,12,SUB,false);code.setGravity(Gravity.CENTER);a.pad(code,0,1,0,0);btn.addView(code);
            Ui.touch(btn,a.bg(WHITE,14));Ui.tap(a,btn,type.zh+"，填入 o "+type.alias,()->prefix(type.alias));
        }
        a.gap(a.body,a.compact()?2:5);
        section("常用命令","$ help  ›",()->request("help",false));
        LinearLayout group=a.col();a.pad(group,14,0,10,0);group.setBackground(a.bg(WHITE,14));a.body.addView(group);
        demo(group,"ls d .v","今日流水");
        demo(group,"sum m","本月汇总");
        demo(group,"pending","待确认草稿");
        if(!log.screen.isEmpty()){
            a.gap(a.body,8);
            a.body.addView(a.light("返回上次会话",()->{log.welcome=false;redraw();}));
        }
    }
    static void color(SpannableStringBuilder buf,String text,int color,boolean bold){
        int start=buf.length();if(text.isEmpty())return;
        buf.append(text);
        buf.setSpan(new ForegroundColorSpan(color),start,buf.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(bold)buf.setSpan(new StyleSpan(Typeface.BOLD),start,buf.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    static void format(SpannableStringBuilder buf,String line){
        if(line.startsWith("error:")||line.startsWith("warn:")||line.startsWith("ok:")||line.startsWith("pending:")){
            int n=line.indexOf(':')+1;
            color(buf,line.substring(0,n),line.startsWith("error:")?RED:line.startsWith("ok:")?SEA:GOLD,true);
            buf.append(line.substring(n));
        }else if(line.startsWith("save?"))color(buf,line,GOLD,true);
        else if(line.trim().startsWith("#"))color(buf,line,SUB,false);
        else if(line.startsWith("net ")||line.startsWith("balance "))color(buf,line,SEA,true);
        else if(HEADER.matcher(line).find())color(buf,line,BLUE,true);
        else if(line.startsWith("$ ")){color(buf,"$ ",SEA,true);buf.append(line.substring(2));}
        else buf.append(line);
    }
    TextView turn(ConsoleSession.Turn turn,boolean latest){
        SpannableStringBuilder buf=new SpannableStringBuilder();
        color(buf,"wx@book",SEA,true);color(buf,":~",BLUE,true);color(buf,"$ ",SEA,true);
        color(buf,turn.cmd,INK,true);
        int commandEnd=buf.length();
        buf.setSpan(new RelativeSizeSpan(1.05f),0,commandEnd,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        for(String part:turn.out.split("\n",-1)){
            buf.append('\n');
            int start=buf.length();
            format(buf,part);
            if(part.length()>32&&part.matches("[ -~]+"))buf.setSpan(new RelativeSizeSpan(.88f),start,buf.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView view=a.text("",14,INK,false);
        view.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);view.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        view.setTextIsSelectable(true);view.setLineSpacing(a.dp(5),1);view.setText(buf);view.setSaveEnabled(false);
        if(latest&&turn.out.startsWith("pending: ")){
            view.setBackground(Ui.border(a,0xff20242a,0xff574835,12));a.pad(view,11,12,11,12);
        }else a.pad(view,0,6,0,8);
        return view;
    }
    void redraw(){
        a.body.removeAllViews();today=null;shortcuts();
        home.name=log.welcome?"prompt":"back";
        home.setContentDescription(log.welcome?(log.screen.isEmpty()?"终端首页":"返回上次会话"):"返回终端首页");
        home.invalidate();
        boolean confirm=!log.welcome&&log.confirming();
        panel.editor.setHint(confirm?"y / n":log.welcome?"输入命令…":"输入命令");
        final int stamp=++epoch;
        if(log.welcome){welcome();a.sc.scrollTo(0,0);return;}
        if(log.screen.isEmpty()){
            TextView back=a.button("←  返回终端首页",SUB,BG,()->{log.welcome=true;redraw();});
            a.body.addView(back);a.sc.scrollTo(0,0);return;
        }
        for(ConsoleSession.Turn item:log.screen){
            boolean last=item==log.screen.getLast();
            TextView v=turn(item,last);a.body.addView(v);
            if(!last){a.gap(a.body,4);a.rule(a.body);a.gap(a.body,7);}
            else v.addOnLayoutChangeListener((child,l,t,r,b,ol,ot,or,ob)->{
                if(stamp!=epoch||a.tab!=TERM)return;
                a.sc.post(()->{if(stamp==epoch&&a.tab==TERM)a.sc.scrollTo(0,Math.max(0,v.getTop()-a.dp(9)));});
            });
        }
    }
}
