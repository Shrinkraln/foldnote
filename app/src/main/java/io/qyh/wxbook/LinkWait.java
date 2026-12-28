package io.qyh.wxbook;

import android.app.KeyguardManager;
import android.content.*;
import android.net.*;
import android.os.*;

/** All waits use the existing receiver thread. No alarm or wake lock. */
final class LinkWait {
    final Context context;
    final ConnectivityManager net;
    final PowerManager power;
    final KeyguardManager keyguard;
    final SharedPreferences p;
    private boolean monitor,receiver,closed;
    private final Pace.Screen screen=new Pace.Screen();
    private final ConnectivityManager.NetworkCallback changes=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network network){signal();}
        @Override public void onLost(Network network){signal();}
    };
    private final BroadcastReceiver display=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            synchronized(LinkWait.this){
                syncScreen(SystemClock.elapsedRealtime());
                signal();
            }
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener mode=(prefs,key)->{
        if(Pace.KEY.equals(key)||BotService.OWNER.equals(key)||"wxUntil".equals(key))signal();
    };
    LinkWait(Context context){
        this.context=context;
        net=context.getSystemService(ConnectivityManager.class);
        power=context.getSystemService(PowerManager.class);
        keyguard=context.getSystemService(KeyguardManager.class);
        p=Prefs.of(context);
    }
    void start(){
        try{net.registerDefaultNetworkCallback(changes);monitor=true;}catch(RuntimeException ignored){}
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        try{
            if(Build.VERSION.SDK_INT>=33)context.registerReceiver(display,f,Context.RECEIVER_NOT_EXPORTED);
            else context.registerReceiver(display,f);
            receiver=true;
        }catch(RuntimeException ignored){}
        syncScreen(SystemClock.elapsedRealtime());
        p.registerOnSharedPreferenceChangeListener(mode);
    }
    private synchronized void signal(){notifyAll();}
    private void syncScreen(long now){
        boolean interactive=power.isInteractive();
        screen.observe(now,interactive,interactive&&keyguard!=null&&keyguard.isKeyguardLocked());
    }
    synchronized boolean prioritize(){
        if(closed||!p.contains(BotService.OWNER))return false;
        long now=SystemClock.elapsedRealtime();
        syncScreen(now);
        if(!screen.prioritize(now))return false;
        notifyAll();
        return true;
    }
    boolean connected(){
        if(!monitor)return true; // Without callback delivery, use bounded failure backoff.
        try{return net.getActiveNetwork()!=null;}catch(RuntimeException ignored){return true;}
    }
    // Check the current screen again after notification work, right at dispatch.
    synchronized boolean begin(Pace policy,PollStats stats){
        if(closed)return false;
        long now=SystemClock.elapsedRealtime();
        syncScreen(now);
        boolean paired=p.contains(BotService.OWNER);
        if(!paired&&p.getLong("wxUntil",0)<=System.currentTimeMillis())return false;
        if(policy.remaining(now,Prefs.mode(p),paired,screen)>0)return false;
        stats.poll(screen.state);
        return true;
    }
    synchronized boolean await(Pace policy,PollStats stats,Runnable offline)throws InterruptedException{
        boolean reported=false;
        while(!closed){
            boolean paired=p.contains(BotService.OWNER);
            long left=paired?Pace.FOREVER:p.getLong("wxUntil",0)-System.currentTimeMillis();
            if(left<=0)return false;
            long now=SystemClock.elapsedRealtime();
            syncScreen(now);
            long gap=policy.remaining(now,Prefs.mode(p),paired,screen);
            if(!connected()){
                stats.mark("offline",now,Pace.FOREVER);
                if(!reported){offline.run();reported=true;}
                gap=Pace.FOREVER;
            }else if(gap==0)return true;
            else if(gap==Pace.FOREVER){
                stats.mark("sleep",now,gap);
                // A lost unlock broadcast must not leave a lit phone waiting forever.
                // This fallback only checks local state. A dark phone waits for events.
                if(!receiver||screen.state==Pace.Screen.State.LOCKED)gap=30000;
            }else stats.mark(policy.failures>0?"retry":"waiting",now,gap);
            long delay=Math.min(gap,left);
            if(delay==Pace.FOREVER)wait();else wait(delay);
        }
        return false;
    }
    void close(){
        synchronized(this){closed=true;notifyAll();}
        if(monitor)try{net.unregisterNetworkCallback(changes);}catch(RuntimeException ignored){}
        if(receiver)try{context.unregisterReceiver(display);}catch(RuntimeException ignored){}
        p.unregisterOnSharedPreferenceChangeListener(mode);
    }
}
