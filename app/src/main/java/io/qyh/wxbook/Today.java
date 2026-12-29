package io.qyh.wxbook;

import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import static io.qyh.wxbook.Home.*;
import static io.qyh.wxbook.Ledger.*;

/** A local day, independent of the weekly cut at Sunday 22:00. */
final class Today {
    static final String MASK="homeHideAmount";
    final Home a;
    final TextView value,detail;
    final Ui.Glyph eye;
    final FrameLayout card;
    boolean masked;
    long net;
    int count=-1;
    long now;
    int generation;
    Today(Home home){
        a=home;
        masked=a.pref.getBoolean(MASK,false);
        card=new FrameLayout(a);
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff163832,0xff133035,0xff122830});
        bg.setCornerRadius(a.dp(17));bg.setStroke(a.dp(1),0xff275047);card.setBackground(bg);
        card.addView(new Mascot(a),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout fields=a.col();a.pad(fields,16,a.compact()?0:3,3,a.compact()?9:13);
        FrameLayout.LayoutParams field=new FrameLayout.LayoutParams(-1,-2);
        field.rightMargin=a.dp(a.getResources().getConfiguration().screenWidthDp<345?102:120);
        card.addView(fields,field);
        LinearLayout title=a.line();fields.addView(title);
        title.addView(a.label("今日净支出",13,0xffb4d6ce,true));
        eye=Ui.action(a,"eye",0xffa6c8bf,18,"隐藏首页金额",()->{
            masked=!masked;
            a.pref.edit().putBoolean(MASK,masked).apply();
            display();
        });
        title.addView(eye);
        value=a.text("",32,INK,true);a.pad(value,0,0,0,0);
        value.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));value.setMaxLines(1);
        value.setAutoSizeTextTypeUniformWithConfiguration(10,34,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        value.setGravity(Gravity.CENTER_VERTICAL);
        fields.addView(value,new LinearLayout.LayoutParams(-1,a.dp(41)));
        a.gap(fields,a.compact()?1:5);detail=a.label("",12,0xffb4d6ce,false);fields.addView(detail);
        // Make the amount and date an entry point, keeping the eye a separate control.
        Runnable day=()->{a.days.select(DayPanel.today());a.go(Home.WORK);};
        Ui.tap(a,value,"打开今日工作台",day);
        detail.setOnClickListener(v->day.run());
        a.body.addView(card);reload();
    }
    void reload(){
        final long at=System.currentTimeMillis();
        final long since=time(local(at).toLocalDate().atStartOfDay());
        final int id=++generation;
        if(count<0){now=at;display();}
        Home.work.execute(()->{
            long[] result=null;
            try(Cursor c=a.book.getReadableDatabase().rawQuery(
                    "SELECT COUNT(*),COALESCE(SUM(CASE WHEN kind=? THEN cents WHEN kind=? THEN -cents ELSE 0 END),0) "+
                    "FROM entries WHERE stamp>=? AND stamp<=?",
                    new String[]{""+OUT,""+REFUND,""+since,""+at})){
                if(c.moveToFirst())result=new long[]{c.getInt(0),c.getLong(1)};
            }catch(android.database.SQLException ignored){}
            final long[] values=result;
            a.runOnUiThread(()->{
                if(a.isDestroyed()||generation!=id||card.getParent()!=a.body)return;
                now=at;count=values==null?-2:(int)values[0];net=values==null?0:values[1];display();
            });
        });
    }
    void display(){
        eye.name=masked?"hide":"eye";eye.invalidate();
        eye.setContentDescription(masked?"显示首页金额":"隐藏首页金额");
        value.setText(masked?"¥ ••••":count<=0?"¥  —":"¥ "+fmt(net));
        detail.setText(date(now,"MM/dd  E")+"  ·  "+(count==-2?"暂不可用":count<0?"读取中":count==0?"暂无记录":count+" 笔记录"));
    }

    /** The terminal cat is drawn once on an integer grid. No animation or image fetch. */
    static final class Mascot extends View {
        static final int EDGE=0xff0a1a21,CREAM=0xffffefce,COAT=0xfffbbb6c,STRIPE=0xffd98145,
            SHADE=0xffedc38f,MINT=0xff70ebc6,KEY=0xff315269,BLUEGREY=0xff263d53;
        final Paint brush=new Paint();
        final Bitmap sprite=Bitmap.createBitmap(56,40,Bitmap.Config.ARGB_8888);
        final Canvas grid=new Canvas(sprite);
        final float dp;
        void rect(int x,int y,int w,int h,int color){brush.setColor(color);grid.drawRect(x,y,x+w,y+h,brush);}
        void star(int x,int y,int tint){
            rect(x-2,y,5,1,tint);rect(x,y-2,1,5,tint);
        }
        Mascot(Home a){
            super(a);dp=getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            rect(4,36,43,2,0xff0b2126);rect(1,35,52,1,0xff47796c);
            star(8,11,MINT);star(45,6,0xffffd284);star(51,17,0xff6fc3b9);
            rect(4,18,1,1,CREAM);rect(41,12,1,1,CREAM);rect(12,3,1,1,MINT);
            // Curled, striped tail
            rect(33,30,14,6,EDGE);rect(44,27,6,8,EDGE);rect(45,21,6,9,EDGE);rect(43,21,4,6,EDGE);
            rect(44,20,5,1,EDGE);rect(35,31,11,4,COAT);rect(45,28,4,6,COAT);
            rect(46,23,4,7,COAT);rect(44,22,5,4,CREAM);rect(45,21,3,1,CREAM);
            rect(46,26,4,2,STRIPE);rect(45,31,4,1,STRIPE);rect(41,31,2,4,STRIPE);
            // Body and two pointed ears
            rect(16,20,23,15,EDGE);rect(18,21,20,13,COAT);rect(22,23,13,11,CREAM);
            rect(36,26,2,2,STRIPE);rect(36,30,2,2,STRIPE);
            for(int r=0;r<8;r++){
                rect(15,4+r,r+3,1,EDGE);rect(34-r,4+r,r+3,1,EDGE);
                if(r>0){rect(16,4+r,r+1,1,COAT);rect(35-r,4+r,r+1,1,COAT);}
                if(r>2){rect(17,4+r,r-2,1,0xffffad94);rect(37-r,4+r,r-2,1,0xffffad94);}
            }
            rect(14,11,24,10,EDGE);rect(13,14,26,6,EDGE);rect(16,20,20,3,EDGE);rect(19,22,14,2,EDGE);
            rect(20,8,12,3,EDGE);rect(17,10,18,3,COAT);rect(21,9,10,2,COAT);
            rect(15,11,22,9,COAT);rect(14,15,24,4,COAT);rect(17,19,18,3,CREAM);
            rect(16,17,19,4,CREAM);rect(17,14,16,5,CREAM);rect(21,13,9,2,CREAM);
            rect(20,21,12,2,CREAM);rect(15,19,2,1,SHADE);rect(35,19,2,1,SHADE);
            rect(24,9,2,3,STRIPE);rect(21,9,1,2,STRIPE);rect(28,9,1,2,STRIPE);
            rect(35,14,2,1,STRIPE);rect(35,17,3,1,STRIPE);
            rect(19,15,2,3,EDGE);rect(29,15,2,3,EDGE);rect(17,18,3,1,0xfff69d8b);rect(31,18,3,1,0xfff69d8b);
            rect(24,17,2,1,STRIPE);rect(23,18,1,1,EDGE);rect(26,18,1,1,EDGE);rect(24,19,2,1,EDGE);
            rect(11,17,4,1,0xff8fae9a);rect(37,19,4,1,0xff8fae9a);
            // Laptop, hinge, paws and prompt
            rect(7,21,20,1,EDGE);
            for(int r=0;r<12;r++){
                int x=6+r/4;
                rect(x,22+r,22,1,EDGE);rect(x+1,22+r,20,1,r==0?0xff70929c:r<3?KEY:BLUEGREY);
                rect(x+20,22+r,1,1,KEY);
            }
            rect(30,30,5,4,EDGE);rect(31,31,3,3,CREAM);rect(34,32,1,2,SHADE);
            rect(8,33,29,3,EDGE);rect(9,34,27,1,0xff71979c);rect(29,34,7,1,0xffadc5bb);
            for(int r=0;r<5;r++)rect(15+2-Math.abs(2-r),26+r,2,1,MINT);
            rect(20,30,4,1,MINT);
        }
        @Override protected void onMeasure(int width,int height){
            // The text determines the card size. Never expand the card to the
            // ScrollView's AT_MOST bound on a tall screen.
            setMeasuredDimension(resolveSize(Math.round(dp*110),width),resolveSize(Math.round(dp*98),height));
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();
            int scale=Math.max(1,(int)Math.min(w*.445f/56,h*.85f/40));
            float area=Math.min(dp*124,w*.43f);
            float left=w-area-6*dp;
            for(int x=0;x<13;x++){
                brush.setColor(Color.argb(14+3*x,113,226,190));
                for(float y=10*dp;y<h-8*dp;y+=10*dp)c.drawCircle(left+x*area/13,y,.75f*dp,brush);
            }
            brush.setAlpha(255);brush.setFilterBitmap(false);
            int right=(int)(w-10*dp),bottom=(int)(h-9*dp);
            c.drawBitmap(sprite,null,new Rect(right-56*scale,bottom-40*scale,right,bottom),brush);
        }
    }
}
