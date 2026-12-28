package io.qyh.wxbook;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import static io.qyh.wxbook.Ledger.*;
import static io.qyh.wxbook.Home.*;

/** Optional bot setup and the always usable on-device command box. */
final class DeskPanel {
    final Home a;
    final SharedPreferences p;
    EditText editor;
    String draft="",last="";
    WeixinLogin login;
    DeskPanel(Home ui){a=ui;p=a.pref;}
    void forget(){last="";draft="";if(editor!=null)editor.setText("");}
    void refresh(){
        if(editor!=null&&a.tab==3&&editor.hasFocus()&&editor.getText().length()>0)return;
        a.render(true);
    }
    void remember(){
        if(editor!=null){draft=editor.getText().toString();editor=null;}
    }
    void show(){
        boolean paired=p.contains(BotService.OWNER),auth=p.contains(BotService.ACCOUNT),running=BotService.running;
        if(auth&&!paired)connection(true,false,running);
        LinearLayout chat=a.card(DARK);
        LinearLayout title=a.line();chat.addView(title);a.flex(title,a.text("记账命令",18,WHITE,true));
        title.addView(a.button("命令速查",GOLD,DARK,()->a.info("常用命令",Cli.HELP)));
        a.smallLine(chat,"方向  分类  金额  [备注]     ·     默认需确认");
        a.gap(chat,10);
        editor=new EditText(a);editor.setTextColor(INK);editor.setHintTextColor(SUB);
        editor.setSingleLine();editor.setTextSize(15);editor.setBackground(a.bg(WHITE,12));
        editor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});
        editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        editor.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        editor.setHint("o f 9.49 华莱士");editor.setText(draft);editor.setSelection(draft.length());
        a.pad(editor,12,12,10,12);editor.setMinHeight(a.dp(47));
        LinearLayout send=a.line();chat.addView(send);a.flex(send,editor);a.gap(send,7);
        send.addView(a.button("发送",INK,GOLD,()->request(editor.getText().toString(),true)));
        editor.setOnEditorActionListener((v,action,event)->{
            if(action==EditorInfo.IME_ACTION_SEND){request(v.getText().toString(),true);return true;}return false;
        });
        LinearLayout shortCuts=a.line();a.gap(chat,10);chat.addView(shortCuts);
        for(String item:new String[]{"选择分类","本周汇总","最近流水"}){
            if(shortCuts.getChildCount()!=0)a.gap(shortCuts,5);
            TextView key=a.button(item,WHITE,0xff256051,()->{
                if(item.equals("选择分类"))chooseKind();
                else request(item.equals("本周汇总")?"sum w":"ls",false);
            });
            key.setTextSize(13);key.setMinHeight(a.dp(39));a.pad(key,3,6,3,6);a.flex(shortCuts,key);
        }
        a.gap(chat,7);
        a.smallLine(chat,"ok 确认  ·  cancel 取消  ·  .y 直接入账");
        if(!last.isEmpty()){
            LinearLayout answer=a.card(WHITE);
            LinearLayout head=a.line();answer.addView(head);a.flex(head,a.text("助手回复",15,SEA,true));
            head.addView(a.button("收起",SUB,WHITE,()->{last="";a.render(false);}));
            TextView txt=a.text(last,15,INK,false);txt.setTextIsSelectable(true);txt.setLineSpacing(a.dp(2),1.06f);answer.addView(txt);
            if(last.contains("共待记 ")&&last.startsWith("待确认")){
                a.gap(answer,10);LinearLayout actions=a.line();answer.addView(actions);
                a.flex(actions,a.light("取消  cancel",()->request("cancel",false)));a.gap(actions,8);
                a.flex(actions,a.primary("确认  ok",()->request("ok",false)));
            }
        }
        if(!auth||paired)connection(auth,paired,running);
        LinearLayout box=a.card(WHITE);a.section(box,"快捷查询");
        a.small(box,"点按运行。输入 cat 可查看所有分类码。");
        quick(box,"sum m .c f","本月餐饮");
        quick(box,"sum m .c c","本月咖啡");
        quick(box,"ls d .v","今日流水与备注");
        quick(box,"pending","查看草稿");
        quick(box,"cat","分类速查");
        LinearLayout tools=a.card(WHITE);a.section(tools,"更多指令");
        tools.addView(a.button("查看中文指令",SEA,WHITE,()->a.info("中文指令",Desk.HELP)));
        a.small(tools,"学习和求职记录仅在本机保存，邮件只含收支汇总。");
        a.gap(tools,8);LinearLayout row=a.line();tools.addView(row);
        a.flex(row,a.light("本周学习",()->request("本周学习",false)));a.gap(row,7);
        a.flex(row,a.light("求职进度",()->request("求职进度",false)));
        a.gap(tools,9);a.small(tools,"以下指令会访问公开网页，分别查看项目最近提交和官方消息源的标题。");
        LinearLayout web=a.line();tools.addView(web);
        for(String s:new String[]{"BMS进度","小车进度","AI简报"}){
            if(web.getChildCount()!=0)a.gap(web,4);
            TextView btn=a.button(s,SEA,WHITE,()->request(s,false));btn.setTextSize(13);a.pad(btn,1,3,1,3);a.flex(web,btn);
        }
        boolean key=p.contains(PublicQueries.MODEL);
        a.gap(tools,5);a.small(tools,key?"DeepSeek 已配置。只有「问助手」后的问题会发给模型，可能计费。":"记账和查询无需模型。可另开 DeepSeek 回答一般问题，默认关闭。");
        tools.addView(a.light(key?"关闭模型并清除密钥":"配置可选问答",()->{
            if(key)a.confirm("关闭 DeepSeek？","删除本机保存的 API Key，账本不受影响。","关闭",()->{
                p.edit().remove(PublicQueries.MODEL).apply();last="";a.render(true);});
            else keyDialog();
        }));
        tools.addView(a.button("管理学习和求职记录",SUB,WHITE,this::manage));
    }
    void quick(LinearLayout box,String command,String label){
        LinearLayout row=a.line();
        a.gap(box,5);box.addView(row);row.setBackground(a.bg(BG,10));a.pad(row,10,7,10,7);
        TextView cmd=a.text(command,14,SEA,true);cmd.setTypeface(android.graphics.Typeface.MONOSPACE);
        a.flex(row,cmd);row.addView(a.text(label,13,SUB,false));
        row.setMinimumHeight(a.dp(44));row.setFocusable(true);
        row.setOnClickListener(v->request(command,false));
    }
    void chooseKind(){
        String[] options=new String[4];
        for(int k=0;k<4;k++)options[k]=KINDS[k]+"     "+Types.ACTION[k]+" / "+Types.SHORT[k];
        new AlertDialog.Builder(a).setTitle("先选收支方向").setItems(options,(d,k)->chooseCat(k))
            .setNegativeButton("返回",null).show();
    }
    void chooseCat(int kind){
        int[] ids=Types.ids(kind);String[] labels=new String[ids.length];
        for(int i=0;i<ids.length;i++){
            Types.Cat c=Types.ALL[ids[i]];labels[i]=c.zh+"     "+c.key();
        }
        new AlertDialog.Builder(a).setTitle(KINDS[kind]+" · 填入分类码").setItems(labels,(d,i)->{
            Types.Cat type=Types.ALL[ids[i]];
            String command=Types.SHORT[kind]+" "+(type.alias.isEmpty()?type.code:type.alias)+" ";
            if(editor==null)return;
            String old=editor.getText().toString().trim();
            if(old.matches("[0-9]+([.。．][0-9]{1,2})?( +.*)?"))command+=old;
            else if(Cli.write(old)){
                String[] fields=old.split("\\s+",3);
                if(fields.length==3)command+=fields[2];
            }
            editor.setText(command);editor.setSelection(command.length());editor.requestFocus();
            a.getSystemService(InputMethodManager.class).showSoftInput(editor,InputMethodManager.SHOW_IMPLICIT);
        }).setNegativeButton("重选方向",(d,w)->chooseKind()).show();
    }
    void request(String s,boolean clearInput){
        String input=s.trim();
        if(input.isEmpty()){a.toast("请先输入指令，或点下方的快捷查询");return;}
        if(a.busy)return;
        if(editor!=null){
            a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(editor.getWindowToken(),0);
            if(clearInput)editor.setText("");
            editor.clearFocus();
        }
        a.busy=true;a.progress.setVisibility(View.VISIBLE);
        Home.work.execute(()->{
            String out;
            try{
                long now=System.currentTimeMillis();
                out=new Desk(a.book).run("local","",input,now,now);
            }catch(Exception e){out="未能完成。请先核对最近记录，稍后再试。";}
            final String result=out;
            a.runOnUiThread(()->{
                if(a.isDestroyed())return;
                last=result==null?"已处理过这条消息。":result;
                a.busy=false;a.progress.setVisibility(View.INVISIBLE);a.render(false);
            });
        });
    }
    void connection(boolean auth,boolean paired,boolean running){
        LinearLayout wx=a.card(WHITE);
        LinearLayout top=a.line();wx.addView(top);
        a.flex(top,a.text("微信 ClawBot",17,INK,true));
        top.addView(a.text(!auth?"未连接":!paired?"待配对":running?"运行中":"已暂停",13,paired&&running?SEA:SUB,true));
        if(!auth){
            a.small(wx,"在微信里直接发文字查账或补记。只回应已配对的私聊。支付通知预记请在「自动化」里单独开启。");
            a.gap(wx,10);wx.addView(a.primary("连接我的微信",()->a.confirm("授权本人微信 ClawBot",
                "仅用于自己的微信。请先检查微信「我 → 设置 → 插件」中的 ClawBot，连接可能影响已有绑定。\n\n可截图后从微信扫一扫相册识别。配对后，发给助手的指令和回复会经过微信，查账结果可能出现在微信聊天里。助手无法直接读取完整账单。","获取连接码",()->{
                    login=new WeixinLogin(a);login.start();
                })));
            return;
        }
        String status=p.getString(BotService.STATE,"");
        if(running||status.contains("授权"))a.small(wx,status);
        else a.small(wx,"请从这里启动。重启手机或被系统停止后需手动恢复。");
        if(running&&!paired){
            String pin="";
            try{pin=BotService.phrase(p);}catch(Exception ignored){}
            if(!pin.isEmpty()){
                a.small(wx,"把下面的整行口令发给自己的「微信 ClawBot」，10 分钟内有效，请勿转发。");
                TextView token=a.text(pin,22,INK,true);token.setGravity(Gravity.CENTER);token.setTextIsSelectable(true);
                a.pad(token,6,11,6,11);token.setBackground(a.bg(PALE,11));wx.addView(token);
            }else a.small(wx,"本机口令已过期，请刷新后再发。");
            wx.addView(a.button("刷新配对口令",SEA,WHITE,()->{try{BotService.renew(a);a.render(false);}catch(Exception e){a.toast("不能刷新，请重试");}}));
        }
        if(p.contains("wxLast"))a.small(wx,"上次回复已提交  "+date(p.getLong("wxLast",0),"MM/dd HH:mm"));
        if(p.contains("wxError"))wx.addView(a.text(p.getString("wxError",""),13,RED,false));
        a.gap(wx,8);
        if(running)wx.addView(a.light("暂停微信助手",()->BotService.pause(a)));
        else wx.addView(a.primary(paired?"恢复微信助手":"启动并配对",this::startBot));
        a.gap(wx,6);a.small(wx,"手机需联网。后台运行会增加耗电，系统省电可能延迟回复。暂停助手不影响预记或邮件。");
        LinearLayout actions=a.line();wx.addView(actions);
        a.flex(actions,a.button("系统设置",SEA,WHITE,()->{
            try{a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+a.getPackageName())));}
            catch(Exception ex){a.toast("请在系统设置的应用管理中找到收支小记");}
        }));
        a.flex(actions,a.button("解除绑定",RED,WHITE,()->a.confirm("断开微信助手？","将停止接收并删除本地授权、配对信息和微信草稿，保留已记流水。请另在微信的 ClawBot 设置中断开授权。","断开",()->{
            BotService.unlink(a);a.render(false);
        })));
    }
    void startBot(){
        if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},73);return;
        }
        launch();
    }
    void launch(){
        try{
            if(!p.contains(BotService.ACCOUNT))return;
            if(!p.contains(BotService.OWNER))BotService.renew(a);
            BotService.launch(a);a.toast("微信助手启动中");
        }catch(Exception ex){a.toast("未能启动，请检查系统后台与通知设置");}
    }
    void keyDialog(){
        LinearLayout l=a.col();a.pad(l,22,8,22,10);
        a.small(l,"仅「问助手」后的问题发给 DeepSeek API。问题可来自本机或已配对的微信。模型不接收账本和历史对话，不能代你执行操作。调用可能按量收费。请勿在问题中输入隐私信息。");
        EditText secret=new EditText(a);secret.setHint("个人 DeepSeek API Key");
        secret.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        secret.setSaveEnabled(false);
        l.addView(secret);
        AlertDialog box=new AlertDialog.Builder(a).setTitle("可选问答").setView(l).setNegativeButton("取消",null)
            .setPositiveButton("加密保存",(d,w)->{
                String v=secret.getText().toString().trim();secret.setText("");
                if(!v.matches("sk-[a-zA-Z0-9_-]{16,240}")){a.toast("未保存，请核对 API Key 格式");return;}
                a.task(()->{try{
                    if(!p.edit().putString(PublicQueries.MODEL,Prefs.wrap(v,PublicQueries.ALIAS)).commit())return "未能保存";
                    return "已保存在本机，未验证可用性。可输入「问助手 加上你的问题」调用。";
                }catch(Exception e){return "加密保存失败";}});
            }).create();
        box.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);box.show();
    }
    void manage(){
        new AlertDialog.Builder(a).setTitle("本机记录").setItems(new String[]{"学习记录","求职状态"},(d,i)->manage(i==0)).show();
    }
    void manage(boolean learning){
        String table=learning?"study":"jobs";
        java.util.ArrayList<String> labels=new java.util.ArrayList<>(),ids=new java.util.ArrayList<>();
        try(android.database.Cursor c=a.book.getReadableDatabase().rawQuery(learning?
                "SELECT rowid,stamp,subject,minutes FROM study ORDER BY stamp DESC LIMIT 60":
                "SELECT rowid,stamp,name,stage FROM jobs ORDER BY stamp DESC LIMIT 60",null)){
            while(c.moveToNext()){
                labels.add(date(c.getLong(1),"MM/dd HH:mm")+"  "+c.getString(2)+" · "+c.getString(3)+(learning?" 分钟":""));
                ids.add(c.getString(0));
            }
        }
        if(labels.isEmpty()){a.info("暂无记录",learning?"如「学习 数学 80分钟」":"如「投递 英杰」");return;}
        new AlertDialog.Builder(a).setTitle("最近 60 项 · 点选可删除").setItems(labels.toArray(new String[0]),(d,i)->{
            a.confirm("删除这一条？",labels.get(i),"删除",()->{
                a.book.getWritableDatabase().delete(table,"rowid=?",new String[]{ids.get(i)});last="";a.render(true);
            });
        }).setNegativeButton("关闭",null).setNeutralButton("清空此类",(d,k)->{
            a.confirm("清空全部"+(learning?"学习":"求职")+"记录？","含较早的记录，清空后无法撤销。收支账本保留。","清空",()->{
                a.book.getWritableDatabase().delete(table,null,null);last="";a.render(true);
            });
        }).show();
    }
}
