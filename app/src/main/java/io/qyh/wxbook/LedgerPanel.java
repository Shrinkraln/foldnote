package io.qyh.wxbook;

import android.app.AlertDialog;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static io.qyh.wxbook.Home.*;
import static io.qyh.wxbook.Ledger.*;

/** Period, direction and keyword are view filters. Never apply them to a mailed report. */
final class LedgerPanel {
    final Home a;
    final BudgetPanel budgets;
    int kind=-1,category=-1;
    String query="";
    private long amountFilter=-1;
    LedgerPanel(Home home){a=home;budgets=new BudgetPanel(home);}
    void reset(){category=-1;kind=-1;query="";amountFilter=-1;a.visible=40;}
    void search(){
        EditText input=new EditText(a);input.setSingleLine(true);input.setTextSize(16);
        input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|
            android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        input.setHint("备注、分类、分类码或金额");input.setText(query);input.setSelection(input.length());
        LinearLayout box=a.col();a.pad(box,20,10,20,4);box.addView(input);
        a.small(box,"只查所选周或月。搜索词不会写入终端历史。");
        AlertDialog d=new AlertDialog.Builder(a).setTitle("查找流水").setView(box)
            .setNegativeButton("取消",(x,y)->a.hideEditor(input)).setNeutralButton("清空",(x,y)->{a.hideEditor(input);filter("");})
            .setPositiveButton("查找",(x,y)->{a.hideEditor(input);filter(input.getText().toString());}).create();
        input.setOnEditorActionListener((v,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;
            a.hideEditor(input);d.dismiss();filter(input.getText().toString());return true;
        });
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();input.requestFocus();
    }
    void filter(String text){
        query=text.trim();amountFilter=-1;
        String amount=query.replace('。','.').replace('．','.');
        if(amount.matches("[¥￥]?(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:[.][0-9]{1,2})?元?")){
            try{amountFilter=fen(amount);}catch(IllegalArgumentException ignored){}
        }
        a.visible=40;a.render(false);
    }
    boolean include(Row r){
        if((kind>=0&&r.kind!=kind)||(category>=0&&r.cat!=category))return false;
        if(query.isEmpty())return true;
        Types.Cat cat=Types.ALL[r.cat];
        String term=query.toLowerCase(Locale.ROOT);
        return r.memo.toLowerCase(Locale.ROOT).contains(term)||cat.zh.contains(term)||
            cat.code.equals(term)||cat.alias.equals(term)||r.amt==amountFilter;
    }
    void period(boolean month,int offset){
        a.month=month;a.offset=offset;a.visible=40;a.render(false);
    }
    void show(){
        Period p=Period.current(a.month,System.currentTimeMillis()).plus(a.offset);
        List<Row> entries=a.book.rows(p);
        LinearLayout tools=a.line();a.gap(a.body,9);a.body.addView(tools);
        LinearLayout selector=a.line();selector.setBackground(a.bg(WHITE,11));a.pad(selector,3,3,3,3);tools.addView(selector);
        for(int i=0;i<2;i++){
            final boolean month=i==1,chosen=month==a.month;
            TextView chip=a.button(month?"月":"周",chosen?BLACK:SUB,chosen?SEA:WHITE,()->period(month,0));
            a.pad(chip,11,4,11,4);chip.setSelected(chosen);chip.setMinHeight(a.dp(36));chip.setMinWidth(a.dp(40));
            chip.setContentDescription(month?"按月":"按周");selector.addView(chip);
        }
        Ui.Glyph prev=Ui.action(a,"prev",a.offset>-520?SUB:LINE,18,"上一期",()->period(a.month,a.offset-1));
        prev.setEnabled(a.offset>-520);tools.addView(prev);
        String span=a.month?date(p.from,"yyyy 年 M 月"):date(p.from,"MM/dd")+" – "+date(p.to,"MM/dd");
        TextView label=a.button(span,INK,BG,()->period(a.month,0));a.pad(label,0,4,0,4);
        label.setMaxLines(1);label.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        label.setContentDescription(p.span()+"，点按回到本期");a.flex(tools,label);
        Ui.Glyph next=Ui.action(a,"next",a.offset<0?SUB:0xff435365,18,"下一期",()->period(a.month,a.offset+1));
        next.setEnabled(a.offset<0);tools.addView(next);
        if(a.tab==0)overview(p,a.book.summary(p,entries),entries);
        else list(entries);
    }
    void list(List<Row> entries){
        LinearLayout bar=a.line();a.gap(a.body,8);a.body.addView(bar);
        for(int i=-1;i<4;i++){
            int id=i;
            if(i!=-1)a.gap(bar,4);
            boolean chosen=kind==id;
            TextView v=a.button(id<0?"全部":id==INTERNAL?"划转":KINDS[id],chosen?SEA:SUB,chosen?PALE:WHITE,()->{
                kind=id;category=-1;a.visible=40;a.render(false);
            });
            v.setSelected(chosen);v.setTextSize(13);v.setMinHeight(a.dp(39));a.pad(v,1,4,1,4);a.flex(bar,v);
        }
        if(category>=0){
            a.gap(a.body,7);a.body.addView(a.button(CATS[category]+"   ×",SEA,PALE,()->{category=-1;a.visible=40;a.render(false);}));
        }
        if(!query.isEmpty()){
            a.gap(a.body,9);
            TextView value=a.button("查找  "+query+"   ×",BLUE,WHITE,()->filter(""));
            value.setContentDescription("清空搜索条件 "+query);a.body.addView(value);
        }
        ArrayList<Row> shown=new ArrayList<>();
        for(Row row:entries)if(include(row))shown.add(row);
        LinearLayout count=a.line();a.gap(a.body,6);a.body.addView(count);
        a.flex(count,a.label(shown.size()+" 笔"+(a.month?"  ·  北京时间":"  ·  周日 22:00 分界"),12,SUB,false));
        TextView upload=a.button("导入账单",SEA,BG,a::choose);
        a.pad(upload,7,6,3,6);upload.setTextSize(13);count.addView(upload);
        if(shown.isEmpty()){
            boolean filtered=!query.isEmpty()||kind>=0||category>=0;
            LinearLayout empty=a.card(WHITE);
            a.section(empty,filtered?"没有匹配的流水":"本期暂无记录");
            a.small(empty,filtered?"试试其他搜索词或切换时间范围。":"用右上角的手记添加，或导入微信个人对账表。");
            a.gap(empty,10);
            if(filtered)empty.addView(a.light("清除筛选",()->{reset();a.render(false);}));
            else empty.addView(a.light("去终端记一笔",()->a.go(TERM)));
            return;
        }
        String previous="";
        LinearLayout group=null;
        for(int i=0;i<Math.min(a.visible,shown.size());i++){
            Row r=shown.get(i);
            String title=date(r.at,"MM/dd  E");
            if(!title.equals(previous)){
                if(i>0)a.gap(a.body,17);
                a.body.addView(a.label(title,13,SUB,true));a.gap(a.body,6);
                group=a.col();group.setBackground(a.bg(WHITE,14));a.pad(group,12,2,12,2);
                a.body.addView(group);previous=title;
            }else a.rule(group);
            entry(group,r,false);
        }
        if(shown.size()>a.visible){
            a.gap(a.body,12);a.body.addView(a.light("再看 40 笔",()->{a.visible+=40;a.render(true);}));
        }
    }
    void entry(LinearLayout box,Row row,boolean fullDate){
        LinearLayout item=a.line();a.pad(item,0,10,0,10);box.addView(item);
        int tint=Ui.tint(row.cat);
        Ui.Glyph icon=Ui.glyph(a,Ui.icon(row.cat),tint,19);
        icon.setBackground(a.bg(Ui.muted(tint),11));
        item.addView(icon,new LinearLayout.LayoutParams(a.dp(36),a.dp(36)));a.gap(item,10);
        LinearLayout desc=a.col();a.flex(item,desc);
        String category=Types.ALL[row.cat].zh;
        TextView name=a.label(row.memo.isEmpty()?category:row.memo,15,INK,true);
        name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);desc.addView(name);
        String date=date(row.at,fullDate?"MM/dd HH:mm":"HH:mm");
        String source="n".equals(row.src)?" · 预记":"";
        String info=date+" · "+(row.memo.isEmpty()?row.source():category+source);
        desc.addView(a.label(info,12,"n".equals(row.src)?GOLD:SUB,false));
        a.gap(item,6);
        LinearLayout details=a.col();details.setGravity(Gravity.END);item.addView(details);
        String amount=(row.kind==OUT?"−":row.kind==INTERNAL?"":"+")+"¥"+fmt(row.amt);
        TextView price=a.text(amount,15,row.kind==OUT?INK:row.kind==INTERNAL?BLUE:SEA,true);
        int width=Math.max(96,Math.min(a.getResources().getConfiguration().screenWidthDp/3,155));
        price.setMaxLines(1);price.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        price.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        a.pad(price,0,0,0,0);details.addView(price,new LinearLayout.LayoutParams(a.dp(width),a.dp(24)));
        TextView kind=a.text(Types.ACTION[row.kind]+"  "+(row.kind==INTERNAL?"划转":KINDS[row.kind]),11,SUB,false);
        kind.setGravity(Gravity.END);a.pad(kind,0,0,0,1);details.addView(kind);
        Ui.touch(item,a.bg(0,8));
        Ui.tap(a,item,date+" "+category+" "+row.source()+" "+row.memo+" "+KINDS[row.kind]+" "+amount+"，点按更正",()->a.edit(row));
    }
    void overview(Period p,Summary s,List<Row> list){
        LinearLayout hero=a.card(DARK);
        LinearLayout heading=a.line();hero.addView(heading);
        a.flex(heading,a.label((a.offset==0?"本":"所选")+(a.month?"月":"周")+"净支出",14,0xffb7d5cf,true));
        heading.addView(a.text(s.size()+" 笔",13,SEA,false));
        TextView amount=a.label(s.size()==0?"¥  —":"¥ "+fmt(s.net()),33,INK,true);
        amount.setMaxLines(1);amount.setAutoSizeTextTypeUniformWithConfiguration(13,34,1,2);
        hero.addView(amount,new LinearLayout.LayoutParams(-1,a.dp(a.compact()?45:53)));
        a.gap(hero,a.compact()?2:6);
        LinearLayout stats=a.line();hero.addView(stats);
        for(int i=0;i<3;i++){
            LinearLayout col=a.col();a.flex(stats,col);
            col.addView(a.label(KINDS[i],12,0xffaac3bf,false));
            TextView val=a.text(s.size()==0?"—":fmt(s.sum[i]),14,i==IN?SEA:INK,true);
            val.setMaxLines(1);val.setAutoSizeTextTypeUniformWithConfiguration(8,14,1,2);a.pad(val,0,0,0,0);
            col.addView(val,new LinearLayout.LayoutParams(-1,a.dp(22)));
        }
        a.gap(hero,a.compact()?4:7);
        a.small(hero,a.month?"按自然月统计 · 北京时间":"周日 22:00 至下周日 22:00 · 北京时间");
        if(s.auto>0||s.unclear>0)hero.addView(a.label(s.auto+" 笔通知预记 · "+s.unclear+" 条待核对",12,GOLD,false));
        LinearLayout tools=a.line();a.gap(a.body,a.compact()?7:10);a.body.addView(tools);
        a.flex(tools,a.light("导入微信账单",a::choose));a.gap(tools,9);
        a.flex(tools,a.light("预览"+p.title(),()->a.preview(p,s)));
        if(a.month)budgets.show(p,list);
        else if(a.offset==0){
            a.gap(tools,9);
            TextView open=a.light("月预算",()->period(true,0));open.setContentDescription("打开本月预算");
            a.flex(tools,open);
            for(int i=0;i<tools.getChildCount();i++){
                if(tools.getChildAt(i) instanceof TextView){
                    TextView button=(TextView)tools.getChildAt(i);
                    a.pad(button,3,9,3,9);button.setTextSize(13);
                }
            }
        }
        if(s.size()==0){
            LinearLayout empty=a.card(WHITE);a.section(empty,"本期暂无记录");
            a.small(empty,"在微信的「服务 → 钱包 → 账单」中下载个人对账表，选择全部交易，再导入原始 XLSX。");
            a.gap(empty,9);empty.addView(a.light("去终端记一笔",()->a.go(TERM)));
        }
        if(s.sum[OUT]>0){
            LinearLayout chart=a.card(WHITE);
            a.section(chart,"支出去向");
            a.small(chart,"按退款前的支出计算，点分类查看本期明细");
            for(int c:s.ranking()){
                int color=Ui.tint(c);
                LinearLayout block=a.col();a.pad(block,0,a.compact()?4:7,0,a.compact()?4:7);chart.addView(block);
                LinearLayout row=a.line();block.addView(row);
                row.addView(Ui.glyph(a,Ui.icon(c),color,18));a.gap(row,8);
                row.addView(a.label(CATS[c],14,INK,true));a.gap(row,10);
                a.flex(row,a.text(Math.round(100.0*s.cats[c]/s.sum[OUT])+"%",12,SUB,false));
                row.addView(a.text("¥"+fmt(s.cats[c]),14,INK,true));
                a.gap(block,a.compact()?4:5);LinearLayout track=a.line();track.setBackground(a.bg(LINE,3));block.addView(track,new LinearLayout.LayoutParams(-1,a.dp(6)));
                float portion=(float)((double)s.cats[c]/s.sum[OUT]);track.setWeightSum(1f);
                View bar=new View(a);bar.setBackground(a.bg(color,3));track.addView(bar,new LinearLayout.LayoutParams(0,-1,portion));
                Ui.touch(block,a.bg(0,7));Ui.tap(a,block,"查看"+CATS[c]+"支出 ¥"+fmt(s.cats[c]),()->{
                    reset();kind=OUT;category=c;a.go(1);
                });
            }
        }
        if(!list.isEmpty()){
            LinearLayout recent=a.card(WHITE);a.section(recent,"最近记录");
            for(int i=0;i<Math.min(4,list.size());i++){
                if(i!=0)a.rule(recent);
                entry(recent,list.get(i),true);
            }
            recent.addView(a.light("查看全部流水",()->{reset();a.go(1);}));
        }
        boolean capture=a.pref.getBoolean("capture",false)&&Payments.allowed(a);
        if(!capture||!Timer.enabled(a)){
            LinearLayout setup=a.card(WHITE);a.section(setup,"自动化");
            a.small(setup,(capture?"通知预记已开启":"通知预记未开启")+"  ·  "+(Timer.enabled(a)?"自动邮件已启用":"自动邮件未开启"));
            a.gap(setup,7);setup.addView(a.light("设置自动化",()->a.go(2)));
        }
    }
}
