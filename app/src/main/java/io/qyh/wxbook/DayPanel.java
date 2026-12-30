package io.qyh.wxbook;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;
import static io.qyh.wxbook.Home.*;
import static io.qyh.wxbook.Ledger.*;

/** The day page never exports ledger items, deadlines, or study data. */
final class DayPanel {
    private final Home a;
    private LocalDate pinned;
    private boolean allOpen;
    private int shown=5,taskLimit=6;
    DayPanel(Home home){a=home;}
    static LocalDate today(){return LocalDate.now(Z);}
    LocalDate selected(){return pinned==null?today():pinned;}
    void restore(Bundle state){
        allOpen=state.getBoolean("agenda");
        if(state.containsKey("day"))pinned=LocalDate.ofEpochDay(state.getLong("day"));
    }
    void save(Bundle state){state.putBoolean("agenda",allOpen);if(pinned!=null)state.putLong("day",pinned.toEpochDay());}
    void select(LocalDate d){
        pinned=d.equals(today())?null:d;
        shown=5;taskLimit=6;allOpen=false;
    }
    void jump(LocalDate d){select(d);a.render(false);}
    void pick(LocalDate d,Consumer<LocalDate> result){
        new DatePickerDialog(a,(v,y,m,n)->result.accept(LocalDate.of(y,m+1,n)),
            d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();
    }
    TextView chip(String s,int color,int back,Runnable action){
        TextView v=a.button(s,color,back,action);
        v.setTextSize(13);v.setMinHeight(a.dp(40));a.pad(v,9,6,9,6);return v;
    }
    void header(LinearLayout line){
        line.addView(chip("今天",SEA,PALE,()->jump(today())));
        a.gap(line,8);
        line.addView(chip("+ DDL",BLACK,SEA,()->edit(null)));
    }
    void week(LocalDate day,LocalDate today){
        LocalDate monday=Agenda.monday(day);
        int[] open=DayBook.week(a.book,monday);
        LinearLayout strip=a.line();
        a.body.addView(strip);
        for(int i=0;i<7;i++){
            LocalDate cell=monday.plusDays(i);
            boolean active=day.equals(cell),now=today.equals(cell);
            LinearLayout slot=a.col();slot.setGravity(Gravity.CENTER);
            if(i>0)a.gap(strip,3);
            a.flex(strip,slot);a.pad(slot,0,5,0,5);slot.setMinimumHeight(a.dp(58));
            Ui.touch(slot,active?a.bg(SEA,12):now?Ui.border(a,PALE,SEA,12):a.bg(WHITE,12));
            slot.setSelected(active);
            String label=now?"今":String.valueOf("一二三四五六日".charAt(i));
            TextView dow=a.label(label,11,active?BLACK:now?SEA:SUB,false);
            TextView num=a.text(""+cell.getDayOfMonth(),16,active?BLACK:now?SEA:INK,true);
            dow.setGravity(Gravity.CENTER);num.setGravity(Gravity.CENTER);
            a.pad(dow,0,0,0,0);a.pad(num,0,2,0,3);slot.addView(dow);slot.addView(num);
            View mark=new View(a);
            int tint=active?BLACK:cell.isBefore(today)?GOLD:SEA;
            if(open[i]>0)mark.setBackground(a.bg(tint,3));
            slot.addView(mark,new LinearLayout.LayoutParams(a.dp(13),a.dp(3)));
            Ui.tap(a,slot,"切换到 "+cell+"，待办 "+open[i]+" 项",()->jump(cell));
        }
    }
    void show(){
        LocalDate now=today(),day=selected();
        boolean hidden=a.pref.getBoolean(Today.MASK,false);
        DayBook data=new DayBook(a.book,day,now,hidden?0:shown,taskLimit,allOpen);
        LinearLayout bar=a.line();a.gap(a.body,7);a.body.addView(bar);
        bar.addView(Ui.action(a,"prev",SUB,18,"前一天",()->jump(day.minusDays(1))));
        String label=date(time(day.atStartOfDay()),"yyyy.MM.dd  EEE");
        TextView date=a.button(label,INK,BG,()->pick(day,this::jump));
        date.setContentDescription("选择日期 "+label);a.pad(date,0,4,0,4);date.setTextSize(16);
        a.flex(bar,date);
        bar.addView(Ui.action(a,"next",SUB,18,"后一天",()->jump(day.plusDays(1))));

        week(day,now);
        LinearLayout top=a.card(DARK),row=a.line();top.addView(row);
        a.flex(row,a.label((day.equals(now)?"今日":"当日")+"净支出",14,SEA,true));
        row.addView(Ui.action(a,hidden?"hide":"eye",SUB,18,hidden?"显示金额":"隐藏金额",()->{
            a.pref.edit().putBoolean(Today.MASK,!hidden).apply();a.render(true);
        }));
        if(!day.isAfter(now))row.addView(chip("+ 手记",SEA,PALE,()->a.edit(null)));
        TextView money=a.text(hidden?"¥ ••••":"¥ "+fmt(data.totals.net()),27,INK,true);
        money.setMaxLines(1);money.setAutoSizeTextTypeUniformWithConfiguration(14,27,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        top.addView(money,new LinearLayout.LayoutParams(-1,a.dp(40)));
        String stats="流水 "+data.totals.size()+" 笔   ·   学习 "+data.minutes+" 分钟";
        a.small(top,stats);
        if(!hidden&&(data.totals.sum[IN]!=0||data.totals.sum[REFUND]!=0))
            a.small(top,"收入 ¥"+fmt(data.totals.sum[IN])+"   退款 ¥"+fmt(data.totals.sum[REFUND]));

        if(data.totals.auto>0&&!hidden)a.small(top,data.totals.auto+" 笔通知预记，待核对");
        deadlines(data,day,now);
        LinearLayout items=a.card(WHITE);
        a.section(items,"当日流水");
        if(hidden)a.small(items,"金额与流水已隐藏，点上方眼睛图标查看。");
        else if(data.entries.isEmpty())a.small(items,day.isAfter(now)?"未来日期仅安排截止事项。":"当天没有流水");
        else{
            for(int i=0;i<Math.min(shown,data.entries.size());i++){
                if(i>0)a.rule(items);
                a.ledger.entry(items,data.entries.get(i),false);
            }
            if(data.totals.size()>shown)items.addView(a.light("更多流水",()->{shown+=20;a.render(true);}));
        }
        if(!data.activity.isEmpty()){
            LinearLayout log=a.card(WHITE);a.section(log,"学习与求职");
            for(String line:data.activity)log.addView(a.label(line,14,INK,false));
            a.small(log,"求职记录只保留各公司的最新状态。");
        }
        web();
    }

    void deadlines(DayBook data,LocalDate day,LocalDate now){
        LinearLayout box=a.card(WHITE),head=a.line();box.addView(head);
        a.flex(head,a.label(allOpen?"全部待办":"截止事项",16,INK,true));
        TextView scope=chip(allOpen?"返回当天":"全部待办  ›",SEA,PALE,()->{
            allOpen=!allOpen;taskLimit=6;a.render(true);
        });
        scope.setContentDescription(allOpen?"返回当天事项":"查看全部待办");head.addView(scope);
        int open=data.taskCount-data.completed;
        if(data.taskCount==0)a.small(box,allOpen?"没有未完成的事项":"当天没有截止事项");
        else{
            String stats="待办 "+open+(allOpen?"":"   ·   完成 "+data.completed);
            if(data.late>0)stats+="   ·   逾期 "+data.late;
            box.addView(a.label(stats,13,data.late>0?GOLD:SUB,false));
        }
        for(DayBook.Item task:data.tasks){
            a.rule(box);
            LinearLayout line=a.line();box.addView(line);a.pad(line,0,5,0,5);
            boolean late=!task.done&&task.due.isBefore(now);
            LinearLayout content=a.col();
            TextView title=a.label(task.title,15,task.done?SUB:INK,!task.done);
            title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);content.addView(title);
            String detail=late?"已逾期 · "+task.due:task.done?"已完成":
                allOpen?(task.due.equals(now)?"今天到期":task.due.toString()):"点此编辑或改期";
            content.addView(a.label("#"+task.id+"  ·  "+detail,12,late?GOLD:SUB,false));
            Ui.tap(a,content,"编辑 "+task.title,()->edit(task));
            a.flex(line,content);a.gap(line,7);
            TextView toggle=chip(task.done?"撤销":"完成",task.done?SUB:SEA,task.done?BG:PALE,()->{
                try{
                    if(!DayBook.revise(a.book,task,task.title,task.due,!task.done))a.toast("事项已变更，请核对后重试");
                    else if(!task.done&&(allOpen||late&&day.equals(now)))a.toast("已完成 #"+task.id+"，可在 "+task.due+" 撤销");
                }catch(RuntimeException e){a.toast("未保存，请检查本机存储");}
                a.render(true);
            });
            toggle.setContentDescription((task.done?"撤销完成 ":"完成 ")+task.title);line.addView(toggle);
        }
        if(data.taskCount>taskLimit)box.addView(a.light("更多事项",()->{taskLimit+=20;a.render(true);}));
        if(!allOpen&&day.equals(now)){
            List<DayBook.Item> next=DayBook.upcoming(a.book,now);
            if(!next.isEmpty()){
                a.rule(box);a.gap(box,5);a.small(box,"接下来");
                for(DayBook.Item item:next){
                    LinearLayout line=a.line();box.addView(line);line.setMinimumHeight(a.dp(42));
                    line.addView(a.text(date(time(item.due.atStartOfDay()),item.due.getYear()==now.getYear()?"MM/dd":"yy/MM/dd"),13,BLUE,true));
                    a.gap(line,10);TextView name=a.label(item.title,14,INK,false);
                    name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);a.flex(line,name);
                    line.addView(Ui.glyph(a,"next",SUB,15));
                    Ui.tap(a,line,"查看 "+item.due+" "+item.title,()->jump(item.due));
                }
            }
        }
    }
    void edit(DayBook.Item item){
        boolean add=item==null;
        LocalDate[] due={add?selected():item.due};
        LinearLayout box=a.col();a.pad(box,20,9,20,10);
        EditText input=new EditText(a);input.setSingleLine();input.setTextSize(16);input.setHint("事项名称");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);input.setSaveEnabled(false);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
        if(!add){input.setText(item.title);input.setSelection(input.length());}
        box.addView(input);a.gap(box,8);
        TextView date=a.light("截止日  "+due[0],()->{});
        date.setOnClickListener(v->pick(due[0],d->{due[0]=d;date.setText("截止日  "+d);}));
        box.addView(date);a.gap(box,7);a.small(box,"按北京时间计算，保存在本机，不发送提醒。");
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle(add?"新增截止事项":"编辑截止事项")
            .setView(box).setPositiveButton("保存",null).setNegativeButton("取消",null);
        if(!add)dialog.setNeutralButton("删除",(d,w)->a.confirm("删除截止事项？",item.title,"删除",()->{
            try{if(!DayBook.removeIfUnchanged(a.book,item))a.toast("事项已变更，未删除");}
            catch(RuntimeException e){a.toast("未删除，请检查本机存储");}
            a.render(true);
        }));
        AlertDialog d=dialog.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String title=input.getText().toString().trim();
            if(title.isEmpty()){input.setError("请填写事项名称");return;}
            try{
                if(add)DayBook.save(a.book,0,title,due[0]);
                else if(!DayBook.revise(a.book,item,title,due[0],item.done)){
                    a.hideEditor(input);d.dismiss();a.render(true);a.toast("事项已变更，未覆盖最新内容");return;
                }
            }
            catch(Cli.Bad invalid){input.setError(invalid.getMessage());return;}
            catch(RuntimeException ex){a.toast("未保存，请检查本机存储并重试");return;}
            a.hideEditor(input);d.dismiss();jump(due[0]);
        });
    }

    static Intent module(String origin,String id){
        if(!origin.matches("https://[a-z0-9-]+[.][a-z0-9-]+[.]chatgpt[.]site")||
            !id.matches("job|interview|note|study"))throw new IllegalArgumentException();
        return new Intent(Intent.ACTION_VIEW,Uri.parse(origin+"/#"+id));
    }
    void web(){
        if(OutlookTarget.WORKSPACE.isEmpty())return;
        LinearLayout card=a.card(WHITE);a.section(card,"折页 · 私有网页版");
        String[] names={"实习投递","面试复盘","知识库","备考管理"};
        String[] ids={"job","interview","note","study"};
        for(int j=0;j<4;j+=2){
            LinearLayout line=a.line();card.addView(line);
            for(int i=j;i<j+2;i++){
                final String id=ids[i];
                if(i!=j)a.gap(line,8);
                a.flex(line,a.light(names[i],()->{
                    try{a.startActivity(module(OutlookTarget.WORKSPACE,id));}
                    catch(ActivityNotFoundException e){a.toast("请先安装浏览器");}
                }));
            }
            a.gap(card,7);
        }
        a.small(card,"在浏览器中打开。本机流水与事项不会同步到网页。");
    }
}
