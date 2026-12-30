package io.qyh.wxbook;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;
import java.net.SocketTimeoutException;
import java.util.Locale;
import static io.qyh.wxbook.Ledger.*;

public final class BotService extends Service {
    static final String ALIAS="shouzhi-weixin", ACCOUNT="wxAuth", OWNER="wxOwner", STATE="wxState", PAUSE="io.qyh.wxbook.PAUSE";
    static final String QUICK="io.qyh.wxbook.QUICK";
    static final String CHANNEL="assistant-v1";
    static final int ID=891;
    static volatile boolean running;
    private volatile boolean done;
    private final Ilink api=new Ilink();
    private SharedPreferences prefs;
    private Thread worker;
    private String auth;
    private LinkWait gate;
    private static volatile LinkWait activeGate;
    static String prioritize(){
        LinkWait g=activeGate;
        if(!running||g==null)return "warn: 微信助手未运行\n# 请先在助手页启动并配对";
        if(!g.prioritize())return "warn: 请解锁手机并完成微信配对";
        return "ok: power now\n# 解锁状态下优先收信 2 分钟，保持原模式\n# 断网、失败及快速空响应仍需等待";
    }
    private PollStats stats;
    private static volatile PollStats session;
    static final String EXPIRED="配对口令已过期，已停止收信。点「启动并配对」获取新口令。";
    static String statistics(){
        PollStats current=session;
        return current==null?"state      stopped\n# 暂无运行记录，启动微信助手后开始计数":
            current.report(SystemClock.elapsedRealtime());
    }
    static void launch(Context c){
        c.startForegroundService(new Intent(c,BotService.class));
    }
    static void pause(Context c){
        Prefs.of(c).edit().putString(STATE,"已暂停").apply();
        c.stopService(new Intent(c,BotService.class));
    }
    static synchronized void unlink(Context c){
        pause(c);session=null;activeGate=null;
        Prefs.of(c).edit().remove(ACCOUNT).remove(OWNER).remove(AgendaStore.ACCESS).remove(STATE).remove("wxCursor").remove("wxPair").remove("wxUntil")
            .remove("wxError").remove("wxLast").remove("wxPoll").commit();
        Book.get(c).getWritableDatabase().delete("todo","channel='wechat'",null);
    }
    static synchronized void store(Context c,JSONObject account)throws Exception{
        String encrypted=Prefs.wrap(account.toString(),ALIAS);
        unlink(c);
        Prefs.of(c).edit().putString(ACCOUNT,encrypted).commit();
        renew(c);
    }
    static synchronized void renew(Context c)throws Exception{
        String phrase=String.format(Locale.US,"配对 %08d",Ilink.RAND.nextInt(100000000));
        Prefs.of(c).edit().putString("wxPair",Prefs.wrap(phrase,ALIAS)).putLong("wxUntil",System.currentTimeMillis()+600000).commit();
    }
    static String phrase(SharedPreferences p)throws Exception{
        if(p.getLong("wxUntil",0)<System.currentTimeMillis()||!p.contains("wxPair"))return "";
        return Prefs.open(p.getString("wxPair",""),ALIAS);
    }
    static synchronized String ownerGate(Context c,String sender,String input,String auth)throws Exception{
        SharedPreferences p=Prefs.of(c);
        if(sender.isEmpty()||!auth.equals(p.getString(ACCOUNT,"")))return null;
        if(p.contains(OWNER))return hash(sender).equals(p.getString(OWNER,""))?"":null;
        String wanted=phrase(p);
        if(wanted.isEmpty()||!wanted.replace(" ","").equals(input.replace(" ","")))return null;
        if(!p.edit().putString(OWNER,hash(sender)).remove("wxPair").remove("wxUntil").commit())return null;
        c.sendBroadcast(new Intent(Prefs.UPDATE).setPackage(c.getPackageName()));
        return "ok: 配对完成\n$ help\n$ cat\n$ o f 9.49 华莱士";
    }
    public IBinder onBind(Intent i){return null;}
    public void onCreate(){
        super.onCreate();prefs=Prefs.of(this);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"微信助手运行状态",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    private Notification notification(String state){
        int flags=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open=PendingIntent.getActivity(this,91,new Intent(this,Home.class).setAction("io.qyh.wxbook.DESK"),flags);
        PendingIntent pause=PendingIntent.getService(this,92,new Intent(this,BotService.class).setAction(PAUSE),flags);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("折页 · 微信助手").setContentText(state).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open).setOngoing(true);
        if(prefs.contains(OWNER)){
            PendingIntent now=PendingIntent.getService(this,93,new Intent(this,BotService.class).setAction(QUICK),flags);
            builder.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_play,"加速 2 分钟",now).build());
        }
        return builder.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,"暂停",pause).build()).build();
    }
    public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null&&QUICK.equals(intent.getAction())){
            // A pending action from an old notification must never start a receiver.
            if(worker==null||done)stopSelf(id);
            else if(gate.prioritize())android.widget.Toast.makeText(this,"已请求优先收信 2 分钟",android.widget.Toast.LENGTH_SHORT).show();
            else android.widget.Toast.makeText(this,"请先解锁并配对",android.widget.Toast.LENGTH_SHORT).show();
            return START_NOT_STICKY;
        }
        if(intent!=null&&PAUSE.equals(intent.getAction())){
            prefs.edit().putString(STATE,"已暂停").apply();stopSelf();return START_NOT_STICKY;
        }
        if(worker!=null)return START_NOT_STICKY;
        auth=prefs.getString(ACCOUNT,"");
        if(auth.isEmpty()){stopSelf();return START_NOT_STICKY;}
        startForeground(ID,notification("连接中"));running=true;
        prefs.edit().putString(STATE,"连接中").apply();
        stats=new PollStats(SystemClock.elapsedRealtime());session=stats;
        gate=new LinkWait(this);gate.start();activeGate=gate;
        worker=new Thread(this::loop,"weixin-text");worker.start();
        sendBroadcast(new Intent(Prefs.UPDATE).setPackage(getPackageName()));
        return START_NOT_STICKY;
    }
    public void onDestroy(){
        done=true;running=false;
        if(activeGate==gate)activeGate=null;
        if(stats!=null)stats.stop(SystemClock.elapsedRealtime());
        api.close();if(gate!=null)gate.close();if(worker!=null)worker.interrupt();
        stopForeground(STOP_FOREGROUND_REMOVE);
        sendBroadcast(new Intent(Prefs.UPDATE).setPackage(getPackageName()));super.onDestroy();
    }
    boolean usable(){return !done && auth.equals(prefs.getString(ACCOUNT,""));}
    void state(String v){
        if(!usable()||v.equals(prefs.getString(STATE,"")))return;
        prefs.edit().putString(STATE,v).apply();
        try{getSystemService(NotificationManager.class).notify(ID,notification(v));}catch(RuntimeException ignored){}
        sendBroadcast(new Intent(Prefs.UPDATE).setPackage(getPackageName()));
    }
    void loop(){
        JSONObject account=null;boolean announced=false;
        try{
            account=new JSONObject(Prefs.open(auth,ALIAS));
            String cursor=prefs.contains("wxCursor")?Prefs.open(prefs.getString("wxCursor",""),ALIAS):"";
            Pace policy=new Pace();
            int timeout=40000;
            while(usable()){
                if(!gate.await(policy,stats,()->state("等待网络恢复"))){
                    if(usable()&&!prefs.contains(OWNER))state(EXPIRED);
                    break;
                }
                if(!usable())break;
                if(!announced){
                    api.presence(account,true);announced=true;
                    continue; // The screen, network or pairing deadline may have changed during presence.
                }
                if(policy.failures==0||"等待网络恢复".equals(prefs.getString(STATE,"")))
                    state(prefs.contains(OWNER)?"正在接收私聊":"等待配对口令");
                try{
                    if(!gate.begin(policy,stats))continue;
                    long before=SystemClock.elapsedRealtime();
                    JSONObject data;
                    try{data=api.updates(account,cursor,timeout);}
                    catch(SocketTimeoutException e){
                        long spent=SystemClock.elapsedRealtime()-before;
                        if(spent<timeout-1000)throw e;
                        stats.empty();policy.success(SystemClock.elapsedRealtime(),spent,false);
                        state(prefs.contains(OWNER)?"正在接收私聊":"等待配对口令");
                        continue;
                    }
                    if(!usable())break;
                    boolean active=false;
                    JSONArray items=data.optJSONArray("msgs");
                    if(items==null||items.length()==0)stats.empty();
                    if(items!=null)for(int i=0;i<items.length()&&usable();i++){
                        JSONObject m=items.optJSONObject(i);
                        if(m!=null&&Ilink.direct(m))active|=handle(account,m);
                    }
                    if(!usable())break;
                    timeout=Math.min(75000,Math.max(20000,data.optInt("longpolling_timeout_ms",35000)+5000));
                    String after=data.optString("get_updates_buf","");
                    if(!after.isEmpty()&&!cursor.equals(after)){
                        String encoded=Prefs.wrap(after,ALIAS);
                        synchronized(BotService.class){
                            if(usable())prefs.edit().putString("wxCursor",encoded).commit();
                        }
                        cursor=after;
                    }
                    // Persist a new cursor immediately for replay safety, but never write a polling heartbeat.
                    long tick=SystemClock.elapsedRealtime();
                    policy.success(tick,tick-before,active);
                    state(prefs.contains(OWNER)?"正在接收私聊":"等待配对口令");
                }catch(Exception ex){
                    if(!usable())break;
                    stats.failed();
                    int code=ex instanceof Ilink.Failure?((Ilink.Failure)ex).code:0;
                    if(code==-14||code==401||code==403){state("微信授权失效，请解绑并重新连接");break;}
                    if(gate.connected())state("连接中断，稍后重试"+(code==0?"":"（"+code+"）"));
                    policy.failure(SystemClock.elapsedRealtime());
                }
            }
        }catch(InterruptedException stopping){Thread.currentThread().interrupt();}
        catch(Exception e){state("无法读取本机授权，请解绑后重新连接");}
        finally{
            if(!done)stopSelf();
            if(announced&&done&&account!=null&&gate.connected()&&auth.equals(prefs.getString(ACCOUNT,""))&&"已暂停".equals(prefs.getString(STATE,""))){
                Thread.interrupted();
                new Ilink().presence(account,false);
            }
        }
    }
    boolean handle(JSONObject account,JSONObject in)throws Exception{
        if(!usable())return false;
        String sender=in.getString("from_user_id"),input=Ilink.request(in),eid=Ilink.event(in);
        long now=System.currentTimeMillis(),at=in.optLong("create_time_ms",0);
        if(at<account.optLong("since",0)-60000L||at<=0||at>now+60000||at<now-86400000L)return false;
        if(!in.isNull("to_user_id")&&!in.optString("to_user_id","").isEmpty()&&!account.getString("bot").equals(in.getString("to_user_id")))return false;
        String reply=ownerGate(this,sender,input,auth);
        if(reply==null||!usable())return false;
        if(reply.isEmpty()){
            if(now-at>600000L||input.isEmpty()){
                reply=input.isEmpty()?"error: 仅支持单条文字\nhint: help":"error: 消息延迟超过 10 分钟，未执行";
            }else{
                try{
                    reply=new Desk(Book.get(this)).run("wechat",eid,input,Math.min(at,now),now);
                    if(reply!=null)reply=Terminal.PROMPT+Terminal.shown(input,reply)+"\n"+reply;
                }
                catch(Exception e){reply=Terminal.FAILURE;}
            }
        }
        if(reply==null||!usable())return false;
        try{
            api.send(account,in,reply,eid);
            if(usable())prefs.edit().putLong("wxLast",System.currentTimeMillis()).remove("wxError").apply();
        }catch(Exception e){
            if(usable())prefs.edit().putString("wxError","上次回复未确认送达，操作可能已执行，请核对流水。").apply();
            if(e instanceof Ilink.Failure&&((Ilink.Failure)e).code==-14)throw e;
        }
        if(usable())sendBroadcast(new Intent(Prefs.UPDATE).setPackage(getPackageName()));
        return !input.isEmpty()&&now-at<=600000L;
    }
}
