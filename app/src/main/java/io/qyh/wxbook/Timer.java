package io.qyh.wxbook;

import android.app.*;
import android.app.job.*;
import android.content.*;
import static io.qyh.wxbook.Ledger.*;

public final class Timer extends BroadcastReceiver {
    static final int JOB=8207;
    static boolean enabled(Context c){
        SharedPreferences s=Prefs.of(c);
        return s.getBoolean("auto",false)&&s.getBoolean("tested",false)&&s.contains("refresh")&&!s.getBoolean("authInvalid",false);
    }
    static String field(boolean m){return m?"nextM":"nextW";}
    static synchronized void enable(Context c,boolean on){
        SharedPreferences p=Prefs.of(c);long now=System.currentTimeMillis();
        SharedPreferences.Editor e=p.edit().putBoolean("auto",on);
        if(on){
            for(boolean m:new boolean[]{false,true})
                e.putLong(field(m),Period.next(m,now).due);
            e.remove("uncertain");
        }
        e.commit();arm(c);
    }
    // Only a delivery attempt is scheduled. No wake lock, foreground service or exact-alarm permission.
    static synchronized void arm(Context c){
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        AlarmManager am=c.getSystemService(AlarmManager.class);
        PendingIntent trigger=PendingIntent.getBroadcast(c,45,new Intent(c,Timer.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        if(!enabled(c)){
            am.cancel(trigger);jobs.cancel(JOB);return;
        }
        SharedPreferences p=Prefs.of(c);long now=System.currentTimeMillis();
        long next=Math.min(p.getLong("nextW",Long.MAX_VALUE),p.getLong("nextM",Long.MAX_VALUE));
        if(next<=now){
            if(jobs.getPendingJob(JOB)==null){
                JobInfo job=new JobInfo.Builder(JOB,new ComponentName(c,Delivery.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                    .setBackoffCriteria(900000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
                if(jobs.schedule(job)!=JobScheduler.RESULT_SUCCESS)
                    p.edit().putString("issue","系统暂未接受任务，稍后重试").apply();
            }
            next=now+3600000L;
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,trigger);
    }
    public void onReceive(Context c,Intent intent){arm(c);}
}
