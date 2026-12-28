package io.qyh.wxbook;

import android.content.*;
import android.net.*;
import android.os.*;

/** One set of listeners per running assistant. Never schedules an alarm or takes a wake lock. */
final class LinkWait {
    final Context context;
    final ConnectivityManager net;
    final PowerManager power;
    final SharedPreferences p;
    private boolean monitor,receiver,closed;
    private long offSince=-1;
    private final ConnectivityManager.NetworkCallback changes=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network network){signal();}
        @Override public void onLost(Network network){signal();}
    };
    private final BroadcastReceiver display=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            synchronized(LinkWait.this){
                if(Intent.ACTION_SCREEN_ON.equals(i.getAction()))offSince=-1;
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
        p=Prefs.of(context);
    }
    void start(){
        try{net.registerDefaultNetworkCallback(changes);monitor=true;}catch(RuntimeException ignored){}
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_SCREEN_OFF);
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
        if(power.isInteractive())offSince=-1;
        else if(offSince<0)offSince=now;
    }
    boolean connected(){
        if(!monitor)return true; // Without callback delivery, fall back to bounded error backoff.
        try{return net.getActiveNetwork()!=null;}catch(RuntimeException ignored){return true;}
    }

    // All paths, including reconnect and fast responses, pass here before the next request.
    // A paired phone without a network or in screen-only mode can sleep indefinitely.
    synchronized boolean await(Pace policy,PollStats stats,Runnable offline)throws InterruptedException{
        boolean reported=false;
        while(!closed){
            boolean paired=p.contains(BotService.OWNER);
            long left=paired?Pace.FOREVER:p.getLong("wxUntil",0)-System.currentTimeMillis();
            if(left<=0)return false;
            long now=SystemClock.elapsedRealtime();
            syncScreen(now);
            long gap=policy.remaining(now,Prefs.mode(p),paired,offSince);
            if(!connected()){
                stats.mark("offline");
                if(!reported){offline.run();reported=true;}
                gap=Pace.FOREVER;
            }else if(gap==0)return true;
            else if(gap==Pace.FOREVER){
                stats.mark("sleep");
                if(!receiver)gap=90000; // No screen events. Recheck locally without using the network.
            }else stats.mark(policy.failures>0?"retry":"waiting");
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
