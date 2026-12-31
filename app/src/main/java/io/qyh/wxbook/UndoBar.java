package io.qyh.wxbook;

import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import static io.qyh.wxbook.Home.*;

/** Holds no history. Discard the outstanding operation on timeout or leaving the activity. */
final class UndoBar {
    private final Home a;
    private LinearLayout bar;
    private TextView message;
    private Changes.Undo last;
    private long until;
    private final Runnable timeout=this::clear;
    UndoBar(Home a){this.a=a;}
    void attach(LinearLayout root){
        bar=a.line();bar.setBackgroundColor(PALE);a.pad(bar,15,3,8,3);
        message=a.label("",14,INK,true);a.flex(bar,message);
        TextView undo=a.button("撤销删除",SEA,PALE,this::restore);
        undo.setContentDescription("撤销刚才的删除");bar.addView(undo);
        bar.setVisibility(View.GONE);root.addView(bar);
    }
    void offer(String label,Changes.Undo action){
        if(action==null){a.toast("记录已变更，请刷新后核对");return;}
        clear();last=action;until=SystemClock.elapsedRealtime()+30000;
        message.setText("已删除"+label+" · 30 秒内可撤销");
        bar.setVisibility(View.VISIBLE);bar.postDelayed(timeout,30000);
    }
    private void restore(){
        Changes.Undo action=last;boolean expired=SystemClock.elapsedRealtime()>=until;
        clear();
        if(expired||action==null){a.toast("已过撤销时间");return;}
        try{a.toast(action.restore()?"已恢复":"已有相同或匹配的记录，未重复恢复");}
        catch(RuntimeException e){a.toast("恢复失败，请检查存储空间");}
        a.render(true);
    }
    void clear(){
        last=null;
        if(bar!=null){bar.removeCallbacks(timeout);bar.setVisibility(View.GONE);}
    }
}
