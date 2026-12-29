package io.qyh.wxbook;

import android.app.*;
import android.app.job.*;
import android.content.*;
import static io.qyh.wxbook.Ledger.*;

public final class Timer extends BroadcastReceiver {
    static final int JOB=8207;
    private static long armedAt=Long.MIN_VALUE;
    static boolean enabled(Context c){
        SharedPreferences s=Prefs.of(c);
        return Outlook.configured()&&s.getBoolean("auto",false)&&s.getBoolean("tested",false)&&s.contains("refresh")&&!s.getBoolean("authInvalid",false);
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
        boolean on=enabled(c);
        if(!on&&armedAt==0)return;
        PendingIntent trigger=PendingIntent.getBroadcast(c,45,new Intent(c,Timer.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        if(!on){
            am.cancel(trigger);jobs.cancel(JOB);armedAt=0;return;
        }
        SharedPreferences p=Prefs.of(c);long now=System.currentTimeMillis();
        long next=Math.min(p.getLong("nextW",Long.MAX_VALUE),p.getLong("nextM",Long.MAX_VALUE));
        if(next<=now){
            boolean queued=jobs.getPendingJob(JOB)!=null;
            if(!queued){
                JobInfo job=new JobInfo.Builder(JOB,new ComponentName(c,Delivery.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                    .setBackoffCriteria(900000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
                queued=jobs.schedule(job)==JobScheduler.RESULT_SUCCESS;
                if(!queued)
                    p.edit().putString("issue","系统暂未接受任务，稍后重试").apply();
            }
            // A persisted job already waits for the network. Keep only the next report boundary as fallback.
            next=queued?Math.min(Period.next(false,now).due,Period.next(true,now).due):now+3600000L;
        }
        if(next==armedAt)return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,trigger);armedAt=next;
    }
    public void onReceive(Context c,Intent intent){
        synchronized(Timer.class){armedAt=Long.MIN_VALUE;arm(c);}
    }
}
