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
    LinearLayout keys;
    HorizontalScrollView strip;
    int epoch;
    static final java.util.regex.Pattern HEADER=java.util.regex.Pattern.compile("^(DATE|TIME|DIR|CODE|SUBJECT|usage:|hint:|commands|local|options|period|examples)");
    ConsolePanel(DeskPanel owner){panel=owner;a=owner.a;}
    void updateStatus(){
        if(wx==null)return;
        boolean linked=panel.p.contains(BotService.OWNER);
        boolean live=linked&&BotService.running;
        String state=panel.p.getString(BotService.STATE,"");
        boolean retry=live&&state.startsWith("连接中断");
        boolean offline=live&&state.equals("等待网络恢复");
        wx.setText(offline?"微信 离线 ›":live?(retry?"微信 重试 ›":"微信 运行中 ›"):linked?"微信 已暂停 ›":
            panel.p.contains(BotService.ACCOUNT)?"微信 待配对 ›":"微信 未连接 ›");
        wx.setTextColor(live&&!retry&&!offline?SEA:linked?GOLD:SUB);
    }
    void rule(LinearLayout box){
        View line=new View(a);line.setBackgroundColor(LINE);box.addView(line,new LinearLayout.LayoutParams(-1,a.dp(1)));
    }
    void show(){
        LinearLayout title=a.line();a.pad(title,15,4,10,5);a.head.addView(title);
        TextView glyph=a.text(">_",17,SEA,true);glyph.setBackground(a.bg(PALE,6));a.pad(glyph,5,3,5,4);
        title.addView(glyph);a.gap(title,9);
        title.addView(a.text("shouzhi",18,INK,true));a.gap(title,6);
        a.flex(title,a.text("v"+Terminal.VERSION,12,SUB,false));
        wx=a.button("",SUB,BG,()->a.go(3));wx.setMinHeight(a.dp(40));wx.setTextSize(12);
        a.pad(wx,5,6,3,6);title.addView(wx);updateStatus();rule(a.head);

        a.pad(a.body,15,10,15,14);
        actionsHint=a.text("",13,BLUE,false);
        a.pad(actionsHint,14,6,14,6);actionsHint.setVisibility(View.GONE);
        a.dock.addView(actionsHint);
        rule(a.dock);
        LinearLayout cmd=a.line();a.pad(cmd,14,6,10,6);a.dock.addView(cmd);
        cmd.addView(a.text("~",18,BLUE,true));cmd.addView(a.text("$ ",18,SEA,true));
        EditText e=panel.editor=new EditText(a);
        e.setBackground(null);e.setTextColor(INK);e.setHintTextColor(SUB);e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setTypeface(Typeface.MONOSPACE);e.setTextSize(16);e.setMinHeight(a.dp(45));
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
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){hint("");}
            public void afterTextChanged(Editable text){}
        });
        TextView run=a.button("↵",BLACK,SEA,this::submit);
        run.setContentDescription("执行命令");run.setTypeface(Typeface.DEFAULT_BOLD);run.setTextSize(22);
        run.setMinHeight(a.dp(42));a.pad(run,10,1,10,1);run.setMinWidth(a.dp(52));cmd.addView(run);
        strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);
        keys=a.line();a.pad(keys,10,0,6,7);strip.addView(keys);a.dock.addView(strip);
        redraw();
    }
    void hint(String msg){
        actionsHint.setText(msg);actionsHint.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
    }
    void fill(String text,boolean keyboard){
        EditText e=panel.editor;if(e==null)return;
        e.setText(text);e.setSelection(e.length());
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
        TextView v=a.button(text,color,WHITE,r);
        v.setMinWidth(a.dp(42));v.setMinHeight(a.dp(41));v.setTextSize(14);
        a.pad(v,10,5,10,5);keys.addView(v);a.gap(keys,5);
    }
    void option(String flag){
        String s=panel.editor.getText().toString().trim();
        fill((s.isEmpty()?"":s+" ")+flag+" ",true);
    }
    void shortcuts(){
        keys.removeAllViews();
        if(log.confirming()){
            key("y 确认",SEA,()->request("y",false));
            key("n 取消",GOLD,()->request("n",false));
        }
        key("Tab",BLUE,this::complete);
        key("↑",INK,()->recall(-1));key("↓",INK,()->recall(1));
        key("分类",GOLD,panel::chooseKind);
        key("ls",SEA,()->request("ls",false));key("sum",SEA,()->request("sum w",false));
        key(".v",BLUE,()->option(".v"));key(".y",BLUE,()->option(".y"));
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
    void demo(String cmd,String label,boolean run){
        LinearLayout row=a.line();row.setMinimumHeight(a.dp(43));
        TextView code=a.text(cmd,14,INK,true);
        row.addView(a.text("$ ",14,SEA,true));a.flex(row,code);row.addView(a.text(label,13,SUB,false));
        row.setFocusable(true);row.setOnClickListener(v->{if(run)request(cmd,false);else fill(cmd,true);});
        a.body.addView(row);
    }
    void welcome(){
        a.gap(a.body,2);
        a.body.addView(a.text("# 收支小记  /  本机终端",15,SEA,true));
        a.gap(a.body,5);
        a.body.addView(a.text("方向  分类  金额  [备注]  [选项]",14,INK,false));
        a.body.addView(a.text("o 支出   i 收入   r 退款   m 划转",13,SUB,false));
        a.gap(a.body,14);rule(a.body);a.gap(a.body,2);
        a.body.addView(a.text("# 录入示例 · 点击填入",13,BLUE,true));
        demo("o f 9.49 华莱士","餐饮支出",false);
        demo("i pay 3000","工资收入",false);
        a.body.addView(a.text("y 确认   n 取消   .y 直接记入",13,GOLD,false));
        a.gap(a.body,8);rule(a.body);a.gap(a.body,4);
        a.body.addView(a.text("# 常用查询 · 点击运行",13,BLUE,true));
        demo("ls d .v","今日流水和备注",true);
        demo("sum m .c f","本月餐饮",true);
        demo("cat","全部分类",true);
        demo("help","命令手册",true);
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
    void redraw(){
        a.body.removeAllViews();shortcuts();
        panel.editor.setHint(log.confirming()?"y / n":"输入命令");
        final int stamp=++epoch;
        if(log.welcome){welcome();a.sc.scrollTo(0,0);return;}
        if(log.screen.isEmpty()){a.sc.scrollTo(0,0);return;}
        SpannableStringBuilder buf=new SpannableStringBuilder();int line=0;
        for(ConsoleSession.Turn turn:log.screen){
            if(buf.length()>0)buf.append("\n\n");
            line=buf.length();
            color(buf,"wx@book",SEA,true);color(buf,":~",BLUE,true);color(buf,"$ ",SEA,true);
            color(buf,turn.cmd,INK,true);
            for(String part:turn.out.split("\n",-1)){buf.append('\n');format(buf,part);}
        }
        TextView v=a.text("",14,INK,false);
        v.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);v.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        v.setTextIsSelectable(true);v.setLineSpacing(a.dp(4),1);v.setText(buf);v.setSaveEnabled(false);
        int offset=line;
        v.addOnLayoutChangeListener((child,l,t,r,b,ol,ot,or,ob)->{
            if(stamp!=epoch||a.tab!=TERM||v.getLayout()==null)return;
            Layout layout=v.getLayout();
            int y=layout.getLineTop(layout.getLineForOffset(offset));
            a.sc.post(()->{if(stamp==epoch&&a.tab==TERM)a.sc.scrollTo(0,y);});
        });
        a.body.addView(v);
    }
}
