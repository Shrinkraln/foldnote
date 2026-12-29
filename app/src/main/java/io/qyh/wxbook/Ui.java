package io.qyh.wxbook;

import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import static io.qyh.wxbook.Home.*;

/** Density-independent pictograms for the five tabs and ledger commands. */
final class Ui {
    static final int LILAC=0xffc0abff,PEACH=0xffffb284,SKY=0xff82c4ff;
    static int muted(int ink){return Color.rgb((Color.red(ink)+18*5)/6,(Color.green(ink)+25*5)/6,(Color.blue(ink)+36*5)/6);}
    static int tint(int cat){
        switch(cat){
            case 0:return PEACH;
            case 10:case 13:return SEA;
            case 3:case 5:return SKY;
            case 2:case 6:return LILAC;
            case 8:case 7:return RED;
            default:return BLUE;
        }
    }
    static String icon(int cat){
        switch(cat){
            case 0:return "food";
            case 1:case 10:return "coffee";
            case 2:return "bag";
            case 3:return "train";
            case 5:return "book";
            case 13:case 14:case 15:case 16:return "coin";
            default:return "tag";
        }
    }
    static GradientDrawable border(Home a,int fill,int stroke,int radius){
        GradientDrawable d=a.bg(fill,radius);d.setStroke(Math.max(1,a.dp(1)),stroke);return d;
    }
    static void touch(View v,Drawable surface){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35b7dccc),surface,null));
        v.setFocusable(true);
    }
    static void tap(Home a,View view,String name,Runnable action){
        view.setContentDescription(name);
        view.setFocusable(true);
        view.setOnClickListener(x->{if(!a.busy)action.run();else a.toast("正在处理，请稍候");});
    }
    static Glyph glyph(Home a,String icon,int tint,int size){
        return new Glyph(a,icon,tint,size);
    }
    static Glyph action(Home a,String icon,int tint,int size,String desc,Runnable act){
        Glyph v=glyph(a,icon,tint,size);
        v.setMinimumWidth(a.dp(44));v.setMinimumHeight(a.dp(44));
        touch(v,a.bg(0,10));tap(a,v,desc,act);return v;
    }
    static class Glyph extends View {
        String name;
        int color;
        final int side;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        Glyph(Home a,String icon,int tint,int size){
            super(a);name=icon;color=tint;side=a.dp(size);
            setMinimumWidth(side);setMinimumHeight(side);
            paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onMeasure(int w,int h){
            setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(),w),resolveSize(getSuggestedMinimumHeight(),h));
        }
        private void line(Canvas c,float... n){
            path.rewind();path.moveTo(n[0],n[1]);
            for(int i=2;i<n.length;i+=2)path.lineTo(n[i],n[i+1]);
            c.drawPath(path,paint);
        }
        private void box(Canvas c,float x,float y,float r,float b,float radius){
            c.drawRoundRect(x,y,r,b,radius,radius,paint);
        }
        @Override protected void onDraw(Canvas c){
            int dim=Math.min(side,Math.min(getWidth(),getHeight()));
            c.save();c.translate((getWidth()-dim)/2f,(getHeight()-dim)/2f);c.scale(dim/24f,dim/24f);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.85f);paint.setColor(color);
            switch(name){
                case "terminal":
                    box(c,2,3.5f,22,20.5f,3);line(c,6.5f,8.5f,10,12,6.5f,15.5f);line(c,12.5f,15.5f,17.5f,15.5f);break;
                case "prompt":
                    paint.setStrokeWidth(2.6f);line(c,4,6,10,12,4,18);line(c,12,18,20,18);break;
                case "calendar":
                    box(c,3,5,21,21,3);line(c,3,10,21,10);line(c,8,3,8,7);line(c,16,3,16,7);
                    line(c,8,15,11,18,16,13);break;
                case "pie":
                    c.drawArc(2.7f,3.7f,20.3f,21.3f,0,270,true,paint);
                    c.drawArc(4.5f,1.5f,22.5f,19.5f,270,90,true,paint);break;
                case "ledger":
                    box(c,4,2.5f,20,21.5f,3);line(c,8,8,16,8);line(c,8,12,16,12);line(c,8,16,12,16);break;
                case "sliders":
                    line(c,3,7,6,7);line(c,11,7,21,7);line(c,3,17,13,17);line(c,18,17,21,17);
                    c.drawCircle(8.5f,7,2.5f,paint);c.drawCircle(15.5f,17,2.5f,paint);break;
                case "bot":
                    box(c,4,6.5f,20,20,4);line(c,12,6.5f,12,3);line(c,10.7f,3,13.3f,3);
                    line(c,2,12,2,15);line(c,22,12,22,15);line(c,9,12,9,14);line(c,15,12,15,14);break;
                case "food":
                    line(c,3,11,21,11);c.drawArc(4,4,20,19,0,180,false,paint);
                    line(c,8.5f,20.5f,15.5f,20.5f);line(c,6,8,18,2.5f);line(c,7,8,21,6);break;
                case "coffee":
                    box(c,3,8,17,20,3);c.drawArc(14,9,21.5f,16,270,180,false,paint);
                    line(c,6,5,6,3);line(c,10,5,10,2);line(c,14,5,14,3);break;
                case "bag":
                    box(c,4,6.5f,20,21,2.5f);c.drawArc(8.5f,2,15.5f,11,180,180,false,paint);
                    c.drawArc(8.5f,7,15.5f,14,0,180,false,paint);break;
                case "train":
                    box(c,4.5f,2.5f,19.5f,18.5f,3.5f);line(c,5,11,19,11);line(c,8,6,16,6);
                    line(c,8,15,8.4f,15);line(c,16,15,15.6f,15);line(c,8,18.5f,5,22);line(c,16,18.5f,19,22);break;
                case "book":
                    box(c,4,3,20,21,2);line(c,8,3,8,21);line(c,11,8,16,8);break;
                case "coin":
                    c.drawCircle(12,12,9,paint);line(c,8.5f,8,12,12,15.5f,8);line(c,9,12,15,12);line(c,9,15,15,15);line(c,12,12,12,17);break;
                case "tag":
                    line(c,3,4,12,4,21,13,13,21,3,11,3,4);c.drawCircle(8,8.5f,1,paint);break;
                case "send":
                    paint.setStrokeWidth(2.4f);line(c,20,5,20,14,4,14);line(c,10,8,4,14,10,20);break;
                case "eye":case "hide":
                    path.rewind();path.moveTo(2,12);path.quadTo(12,-1.5f,22,12);path.quadTo(12,25.5f,2,12);c.drawPath(path,paint);
                    c.drawCircle(12,12,2.7f,paint);if(name.equals("hide"))line(c,4,3,20,21);break;
                case "next":line(c,9,6,15,12,9,18);break;
                case "prev":line(c,15,6,9,12,15,18);break;
                case "add":line(c,12,4,12,20);line(c,4,12,20,12);break;
                case "search":c.drawCircle(10.5f,10.5f,7,paint);line(c,16,16,21,21);break;
                case "close":line(c,6,6,18,18);line(c,6,18,18,6);break;
                case "back":line(c,10,5,3,12,10,19);line(c,3,12,21,12);break;
                case "list":line(c,4,5,20,5);line(c,4,12,16,12);line(c,4,19,12,19);break;
            }
            c.restore();
        }
    }
}
