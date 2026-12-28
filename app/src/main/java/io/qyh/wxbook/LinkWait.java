package io.qyh.wxbook;

import android.content.*;
import android.net.*;
import android.os.*;

/** One callback per running assistant. A missing default network blocks the next request. */
final class LinkWait {
    final Context context;
    final ConnectivityManager net;
    final PowerManager power;
    final SharedPreferences p;
    private boolean monitor,receiver,closed;
    private long generation;
    private final ConnectivityManager.NetworkCallback changes=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network network){signal();}
        @Override public void onLost(Network network){signal();}
    };
    private final BroadcastReceiver display=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){signal();}
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener mode=(prefs,key)->{
        if(Pace.KEY.equals(key)||BotService.OWNER.equals(key))signal();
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
        p.registerOnSharedPreferenceChangeListener(mode);
    }
    private synchronized void signal(){generation++;notifyAll();}
    boolean connected(){
        if(!monitor)return true; // Callback registration failed. Use bounded failure backoff instead.
        try{return net.getActiveNetwork()!=null;}catch(RuntimeException ignored){return true;}
    }
    // Callback arrives before or after inspection. Re-check while holding the signal lock.
    synchronized boolean online()throws InterruptedException{
        while(!closed&&!connected())wait();
        return !closed;
    }
    synchronized void pause(Pace policy,long base)throws InterruptedException{
        if(closed||!connected())return;
        long now=SystemClock.elapsedRealtime();
        long gap=policy.delay(now,base,p.getBoolean(Pace.KEY,true),p.contains(BotService.OWNER),power.isInteractive());
        if(gap<=0)return;
        long deadline=now+gap,version=generation;
        while(!closed&&version==generation&&gap>0){
            wait(gap);
            gap=deadline-SystemClock.elapsedRealtime();
        }
    }
    void close(){
        synchronized(this){closed=true;notifyAll();}
        if(monitor)try{net.unregisterNetworkCallback(changes);}catch(RuntimeException ignored){}
        if(receiver)try{context.unregisterReceiver(display);}catch(RuntimeException ignored){}
        p.unregisterOnSharedPreferenceChangeListener(mode);
    }
}
