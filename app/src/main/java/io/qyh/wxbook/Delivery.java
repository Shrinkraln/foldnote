package io.qyh.wxbook;

import android.app.job.*;
import android.content.*;
import android.os.*;
import static io.qyh.wxbook.Ledger.*;

public final class Delivery extends JobService {
    private volatile Thread current;
    public boolean onStartJob(JobParameters params){
        Thread worker=new Thread(()->{
            boolean retry;
            try{retry=process(this);}catch(Exception e){retry=true;}
            final boolean again=retry;Thread me=Thread.currentThread();
            new Handler(Looper.getMainLooper()).post(()->{
                if(me==current){
                    current=null;jobFinished(params,again);
                    if(!again)Timer.arm(this);
                    sendBroadcast(new Intent(Prefs.UPDATE).setPackage(getPackageName()));
                }
            });
        },"Outlook report delivery");
        current=worker;worker.start();return true;
    }
    public boolean onStopJob(JobParameters params){
        Thread t=current;current=null;if(t!=null)t.interrupt();return Timer.enabled(this);
    }
    static synchronized boolean process(Context c){
        SharedPreferences pref=Prefs.of(c);
        for(boolean m:new boolean[]{false,true}){
            String field=Timer.field(m);
            for(int i=0;i<4;i++){
                long due=pref.getLong(field,Long.MAX_VALUE),now=System.currentTimeMillis();
                if(!Timer.enabled(c)||Thread.currentThread().isInterrupted())return false;
                if(due>now)break;
                Period p=Period.next(m,due-1);
                if(p.due!=due){pref.edit().putLong(field,Period.next(m,now).due).commit();break;}
                Summary s=Book.get(c).summary(p);
                String tag=p.key(),subject="微信收支"+p.title()+"｜"+(m?date(p.from,"yyyy-MM"):date(p.to,"yyyy-MM-dd"));
                if(s.size()==0)subject+=" · 数据不足";
                if(s.auto>0||s.imported==0)subject+="（预记）";
                String status=null;
                if(tag.equals(pref.getString("sending",""))){
                    status="上次发送中断，请检查已发送邮件";
                }else{
                    if(!pref.edit().putString("sending",tag).commit())return true;
                    try{
                        Outlook.send(c,subject,s.detail(p,now),true);
                    }catch(Exception e){
                        Outlook.Problem er=e instanceof Outlook.Problem?(Outlook.Problem)e:new Outlook.Problem("本机授权不可用，请重新登录");
                        if(er.unknown)status=er.getMessage();
                        else{
                            SharedPreferences.Editor a=pref.edit().remove("sending").putString("issue",er.getMessage());
                            if(!er.retry)a.putBoolean("authInvalid",true);
                            a.commit();return er.retry;
                        }
                    }
                }
                if(!Timer.enabled(c)||pref.getLong(field,0)!=due){pref.edit().remove("sending").commit();return false;}
                SharedPreferences.Editor ed=pref.edit().putLong(field,p.plus(1).due).remove("sending");
                if(status!=null)ed.putString("uncertain",p.title()+" "+date(p.to-1,"MM/dd")+" · "+status);
                if(!ed.commit())return false;
            }
        }
        return pref.getLong("nextW",Long.MAX_VALUE)<=System.currentTimeMillis()||pref.getLong("nextM",Long.MAX_VALUE)<=System.currentTimeMillis();
    }
}
