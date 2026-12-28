package io.qyh.wxbook;

import android.app.*;
import android.content.*;
import android.service.notification.*;
import android.os.Bundle;
import static io.qyh.wxbook.Ledger.*;

public final class Payments extends NotificationListenerService {
    static volatile boolean running;
    static boolean allowed(Context c){
        NotificationManager mgr=c.getSystemService(NotificationManager.class);
        if(android.os.Build.VERSION.SDK_INT>=27)return mgr.isNotificationListenerAccessGranted(new ComponentName(c,Payments.class));
        String v=android.provider.Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
        return v!=null&&v.contains(c.getPackageName()+"/");
    }
    public void onListenerConnected(){running=true;Timer.arm(this);}
    public void onListenerDisconnected(){running=false;}
    public void onDestroy(){running=false;super.onDestroy();}
    static String field(Bundle b,String key){CharSequence s=b.getCharSequence(key);return s==null?"":s.toString();}
    @Override public void onNotificationPosted(StatusBarNotification sbn){
        if(sbn==null||!"com.tencent.mm".equals(sbn.getPackageName())||!Prefs.of(this).getBoolean("capture",false))return;
        try{
            Notification n=sbn.getNotification();
            if(n==null||n.extras==null||(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0)return;
            String title=field(n.extras,Notification.EXTRA_TITLE);
            String body=field(n.extras,Notification.EXTRA_BIG_TEXT);
            if(body.trim().isEmpty())body=field(n.extras,Notification.EXTRA_TEXT);
            long time=sbn.getPostTime();
            if(time<=0||time>System.currentTimeMillis()+300000L)return;
            String key=hash(sbn.getKey());
            Parse p=notice(title,body,time,key);
            if(!p.relevant)return;
            Book.get(this).receive(p,time,key);
            Prefs.of(this).edit().putLong("lastSignal",time).putBoolean("lastOk",p.row!=null).apply();
            sendBroadcast(new Intent(Prefs.UPDATE).setPackage(getPackageName()));
        }catch(RuntimeException e){Prefs.of(this).edit().putBoolean("captureError",true).apply();}
    }
}
