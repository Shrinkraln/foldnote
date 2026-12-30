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
    String draft="";
    WeixinLogin login;
    final ConsolePanel terminal;
    DeskPanel(Home ui){a=ui;p=a.pref;terminal=new ConsolePanel(this);}
    void forget(){terminal.log.clear(true);draft="";if(editor!=null)editor.setText("");}
    void refresh(){
        if(a.tab==0&&a.ledger.budgets.editing())return;
        if(a.tab==TERM&&editor!=null){terminal.updateStatus();terminal.refreshToday();return;}
        a.render(true);
    }
    void remember(){
        if(editor!=null){draft=editor.getText().toString();editor=null;}
    }
    void show(){
        boolean paired=p.contains(BotService.OWNER),auth=p.contains(BotService.ACCOUNT),running=BotService.running;
        connection(auth,paired,running);
        LinearLayout energy=a.card(WHITE);a.section(energy,"收信模式");
        Pace.Mode current=Prefs.mode(p);
        a.gap(energy,6);LinearLayout modes=a.line();energy.addView(modes);
        for(Pace.Mode mode:Pace.Mode.values()){
            boolean chosen=mode==current;
            if(modes.getChildCount()>0)a.gap(modes,6);
            TextView button=a.button(mode.id+"\n"+mode.label,chosen?BLACK:SUB,chosen?SEA:BG,()->{
                if(!chosen){p.edit().putString(Pace.KEY,mode.id).apply();a.render(true);}
            });
            button.setSelected(chosen);button.setTextSize(13);a.pad(button,2,8,2,8);a.flex(modes,button);
        }
        a.gap(energy,6);
        a.small(energy,current.description);
        if(current==Pace.Mode.ECO)a.small(energy,"系统省电时改为 300 / 420 秒。");
        a.small(energy,"支付预记与邮件计划独立运行。");
        QuietHours hours=Prefs.quiet(p);
        a.gap(energy,6);
        String range=hours.enabled()?hours.label()+(current==Pace.Mode.ECO?"":" · 暂停"):"关闭";
        energy.addView(a.light("power quiet   "+range,()->editQuiet(hours)));
        if(running&&paired&&current!=Pace.Mode.LIVE)quick(energy,"power now","加速 2 分钟");
        quick(energy,"power .v","收信统计与等待");
        LinearLayout box=a.card(WHITE);a.section(box,"快捷查询");

        quick(box,"day","今日概况");
        quick(box,"ddl","全部待办");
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
                p.edit().remove(PublicQueries.MODEL).apply();forget();a.render(true);});
            else keyDialog();
        }));
        tools.addView(a.button("管理学习和求职记录",SUB,WHITE,this::manage));
    }
    void quick(LinearLayout box,String command,String label){
        LinearLayout row=a.line();
        a.gap(box,5);box.addView(row);Ui.touch(row,a.bg(BG,10));a.pad(row,10,7,10,7);
        TextView cmd=a.text("$ "+command,14,SEA,true);cmd.setTypeface(android.graphics.Typeface.MONOSPACE);
        a.flex(row,cmd);row.addView(a.text(label,13,SUB,false));
        row.setMinimumHeight(a.dp(44));row.setFocusable(true);
        row.setOnClickListener(v->request(command,false));
    }
    private void editQuiet(QuietHours hours){
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle("定时停收 · 北京时间")
            .setMessage((hours.enabled()?hours.label():"当前关闭")+"\n仅在 eco 已配对且锁屏或息屏时暂停新收信，解锁即恢复。"+
                "停收期间超过 10 分钟的指令不会执行。可跨午夜。")
            .setNegativeButton("取消",null).setPositiveButton("设置时段",(d,w)->pickQuiet(hours,-1));
        if(hours.enabled())dialog.setNeutralButton("关闭时段",(d,w)->storeQuiet(QuietHours.OFF));
        dialog.show();
    }
    private void pickQuiet(QuietHours hours,int start){
        boolean first=start<0;
        int time=first?(hours.enabled()?hours.start:23*60):(hours.enabled()?hours.end:7*60);
        TimePickerDialog dialog=new TimePickerDialog(a,(picker,h,m)->{
            int value=h*60+m;
            if(first)pickQuiet(hours,value);
            else if(start==value)a.toast("开始和结束不能相同，原设置已保留");
            else storeQuiet(QuietHours.of(start,value));
        },time/60,time%60,true);
        dialog.setTitle((first?"开始停收":"恢复收信")+" · 北京时间");
        dialog.show();
    }
    private void storeQuiet(QuietHours hours){
        a.task(()->Prefs.saveQuiet(p,hours)?null:"无法保存停收时段");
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
            else if(!old.isEmpty()){a.toast("已保留输入，请先提交或清空");return;}
            terminal.fill(command,true);
        }).setNegativeButton("重选方向",(d,w)->chooseKind()).show();
    }
    void request(String s,boolean clearInput){
        if(a.busy)return;
        if(a.tab!=TERM)a.go(TERM);
        terminal.request(s,clearInput);
    }
    void connection(boolean auth,boolean paired,boolean running){
        LinearLayout wx=a.card(WHITE);
        LinearLayout top=a.line();wx.addView(top);
        a.flex(top,a.text("微信 ClawBot",17,INK,true));
        top.addView(a.text(!auth?"未连接":!paired?"待配对":running?"运行中":"已暂停",13,paired&&running?SEA:SUB,true));
        if(!auth){
            a.small(wx,"配对后可以在微信私聊里查账、补记。支付预记在「自动化」中单独开启。");
            a.gap(wx,10);wx.addView(a.primary("连接我的微信",()->a.confirm("授权本人微信 ClawBot",
                "仅用于自己的微信。请先检查微信「我 → 设置 → 插件」中的 ClawBot，连接可能影响已有绑定。\n\n可截图后从微信扫一扫相册识别。配对后，发给助手的指令和回复会经过微信，查账结果可能出现在微信聊天里。助手无法直接读取完整账单。","获取连接码",()->{
                    login=new WeixinLogin(a);login.start();
                })));
            return;
        }
        String status=p.getString(BotService.STATE,"");
        if(running||status.contains("授权")||BotService.EXPIRED.equals(status))a.small(wx,status);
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
        if(paired){
            a.gap(wx,8);a.rule(wx);a.gap(wx,6);
            boolean shared=AgendaStore.enabled(p);
            String owner=p.getString(BotService.OWNER,"");
            LinearLayout access=a.line();wx.addView(access);
            a.flex(access,a.label("微信事项访问",15,INK,true));
            access.addView(a.button(shared?"关闭访问":"开启访问",shared?GOLD:SEA,PALE,()->{
                if(shared)setAccess(owner,false);
                else a.confirm("允许微信访问截止事项？",
                    "当前配对的私聊可查询所有事项标题和日期，也能新增、完成、撤销和改期。指令与回复会进入微信会话。解除绑定后自动关闭。",
                    "允许",()->setAccess(owner,true));
            }));
            a.small(wx,shared?"已开启。微信发送 ddl 查看待办。":"已关闭。仅可在本机管理截止事项。");
        }
        LinearLayout actions=a.line();wx.addView(actions);
        a.flex(actions,a.button("系统设置",SEA,WHITE,()->{
            try{a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+a.getPackageName())));}
            catch(Exception ex){a.toast("请在系统设置的应用管理中找到折页");}
        }));
        a.flex(actions,a.button("解除绑定",RED,WHITE,()->a.confirm("断开微信助手？","将停止接收并删除本地授权、配对信息和微信草稿，保留已记流水。请另在微信的 ClawBot 设置中断开授权。","断开",()->{
            BotService.unlink(a);a.render(false);
        })));
    }
    private void setAccess(String owner,boolean allow){
        if(!AgendaStore.allow(p,owner,allow))a.toast("保存失败，请核对配对状态");
        a.render(true);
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
                a.book.getWritableDatabase().delete(table,"rowid=?",new String[]{ids.get(i)});forget();a.render(true);
            });
        }).setNegativeButton("关闭",null).setNeutralButton("清空此类",(d,k)->{
            a.confirm("清空全部"+(learning?"学习":"求职")+"记录？","含较早的记录，清空后无法撤销。收支账本保留。","清空",()->{
                a.book.getWritableDatabase().delete(table,null,null);forget();a.render(true);
            });
        }).show();
    }
}
