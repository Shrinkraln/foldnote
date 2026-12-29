package io.qyh.wxbook;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import static io.qyh.wxbook.Home.*;
import static io.qyh.wxbook.Ledger.*;

/** Limits are edited for the current month. Historic views are always read-only. */
final class BudgetPanel {
    final Home a;
    BudgetPanel(Home home){a=home;}

    void show(Period period,List<Row> entries){
        Budget b=BudgetStore.overview(a.book.getReadableDatabase(),period,System.currentTimeMillis(),entries);
        boolean editable=b.days>0;
        if(!editable&&b.lines.isEmpty())return;
        LinearLayout card=a.card(WHITE),header=a.line();card.setTag(CARD);card.addView(header);
        header.addView(a.text("# ",15,SEA,true));
        a.flex(header,a.label("月预算",16,INK,true));
        if(editable){
            TextView manage=a.button(b.lines.isEmpty()?"+ 设置":"管理  ›",SEA,PALE,()->choose(b));
            a.pad(manage,11,5,11,5);manage.setTextSize(13);manage.setMinHeight(a.dp(37));
            manage.setContentDescription("管理月预算");header.addView(manage);
        }else header.addView(a.label("历史额度",12,SUB,false));
        if(b.lines.isEmpty()){
            a.small(card,"设置每月总额或单项上限，记账后查看余额。");
            return;
        }
        a.gap(card,2);
        a.small(card,editable?"本月还剩 "+b.days+" 天（含今天） · 退款抵扣支出":"按当月支出减到账退款计算");
        for(Budget.Line line:b.lines.values()){
            a.gap(card,6);
            LinearLayout block=a.col();card.addView(block);
            a.pad(block,0,5,0,4);
            int color=line.level()==2?RED:line.level()==1?GOLD:SEA;
            LinearLayout row=a.line();block.addView(row);
            if(line.cat!=Budget.TOTAL){
                row.addView(Ui.glyph(a,Ui.icon(line.cat),Ui.tint(line.cat),17));a.gap(row,6);
            }
            String title=Budget.label(line.cat);
            row.addView(a.label(title,14,INK,true));a.gap(row,6);
            TextView left=a.label(line.balance(),15,color,true);
            left.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);left.setMaxLines(1);
            left.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            row.addView(left,new LinearLayout.LayoutParams(0,a.dp(26),1));
            a.gap(block,4);
            LinearLayout track=a.line();track.setBackground(a.bg(LINE,4));track.setWeightSum(1f);
            block.addView(track,new LinearLayout.LayoutParams(-1,a.dp(6)));
            View bar=new View(a);bar.setBackground(a.bg(color,4));
            track.addView(bar,new LinearLayout.LayoutParams(0,-1,line.progress()));
            a.gap(block,4);
            String detail=line.use();
            if(editable&&line.left()>0)detail+="   ·   日均 ¥"+fmt(line.daily(b.days));
            block.addView(a.label(detail,12,SUB,false));
            if(editable){
                Ui.touch(block,a.bg(0,9));
                Ui.tap(a,block,"修改"+title+"，"+line.balance()+"，"+detail,()->edit(b,line.cat));
            }
        }
    }
    void choose(Budget b){
        int[] cats=Types.ids(OUT);
        String[] labels=new String[cats.length+1];
        for(int i=0;i<labels.length;i++){
            int id=i==0?Budget.TOTAL:cats[i-1];Budget.Line line=b.lines.get(id);
            labels[i]=Budget.label(id)+(id<0?"":"  ·  "+Types.ALL[id].code)+(line==null?"":"     ¥"+fmt(line.limit));
        }
        new AlertDialog.Builder(a).setTitle("选择月预算").setItems(labels,(d,i)->a.sc.post(()->edit(b,i==0?Budget.TOTAL:cats[i-1])))
            .setNegativeButton("取消",null).show();
    }
    static final String CARD="budget-card", INPUT="budget-input";
    boolean editing(){return a.body.findViewWithTag(INPUT)!=null;}
    void closeInput(){
        EditText input=a.body.findViewWithTag(INPUT);
        if(input!=null&&input.hasFocus())a.hideEditor(input);
    }
    // Keep validation and the amount editor in the same window as the dashboard.
    void edit(Budget b,int cat){
        LinearLayout box=a.body.findViewWithTag(CARD);
        if(box==null||editing()||b.days<=0)return;
        box.removeAllViews();
        Budget.Line existing=b.lines.get(cat);
        String title=cat==Budget.TOTAL?"每月总预算":Budget.label(cat)+"月预算";
        a.section(box,title);
        a.small(box,"从本月起每月沿用，之前的额度保持不变。");
        a.gap(box,7);
        EditText input=new EditText(a);input.setTag(INPUT);
        input.setSingleLine(true);input.setHint("每月金额（元）");input.setContentDescription("每月金额");
        input.setTextColor(INK);input.setHintTextColor(SUB);input.setTextSize(18);
        input.setBackground(Ui.border(a,BG,0xff38977c,11));a.pad(input,12,9,12,9);
        input.setMinHeight(a.dp(48));
        input.setRawInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);input.setSaveEnabled(false);
        if(existing!=null)input.setText(fmt(existing.limit).replace(",",""));
        box.addView(input);
        TextView error=a.label("",12,RED,false);error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(error);a.gap(box,9);
        LinearLayout actions=a.line();box.addView(actions);
        TextView cancel=a.light("取消",()->a.render(true));
        cancel.setContentDescription("取消预算编辑");a.flex(actions,cancel);a.gap(actions,8);
        TextView confirm=a.primary("保存",()->{
            long amount;
            try{amount=Budget.amount(input.getText().toString());}
            catch(Cli.Bad invalid){
                error.setText("请输入大于 0 的金额，最多 8 位整数、2 位小数");
                error.setVisibility(View.VISIBLE);return;
            }
            closeInput();save(b,cat,amount);
        });
        confirm.setContentDescription("保存月预算");a.flex(actions,confirm);
        if(existing!=null){
            a.gap(box,6);
            box.addView(a.button("关闭此项",RED,WHITE,()->{
                closeInput();input.setShowSoftInputOnFocus(true);
                a.confirm("关闭"+title+"？","从本月开始停用，其他预算和账目保持不变。","关闭此项",()->save(b,cat,Budget.OFF));
            }));
        }
        input.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE)return false;
            confirm.performClick();return true;
        });
        input.requestFocus();input.selectAll();
        box.post(()->{
            if(!input.isAttachedToWindow()||!input.hasFocus())return;
            a.sc.scrollTo(0,Math.max(0,box.getTop()-a.dp(8)));
            a.getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(input,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
    }
    private void save(Budget b,int cat,long amount){
        a.task(()->{
            long now=System.currentTimeMillis();
            if(Period.current(true,now).from!=b.month.from)return "月份已变化，请回到本月重新设置。";
            String command="bud "+(cat==Budget.TOTAL?"":".c "+Types.ALL[cat].code+" ")+
                (amount==Budget.OFF?"off":fmt(amount).replace(",",""));
            String response=new Desk(a.book).run("local","",command,now,now);
            return response.startsWith("ok:")?null:response;
        });
    }
}
