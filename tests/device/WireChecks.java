package io.qyh.wxbook;

import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.security.cert.Certificate;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static io.qyh.wxbook.Ledger.*;

/**
 * Isolated instrumentation process on a disposable emulator. Only fixture credentials.
 * The URL handler never creates a socket. It fails every unrecognized request.
 * Do not build the instrumentation classes into an application.
 */
public class WireChecks extends Instrumentation {
    int count;boolean offline,screen,saver;
    static final String SENDER="sim-owner", ID="sim-bot";
    volatile String owner,phrase,fail;
    volatile int inbox,submitted,opened,closed;
    final List<String> replies=new CopyOnWriteArrayList<>(),mails=new CopyOnWriteArrayList<>();
    public void onCreate(Bundle args){
        super.onCreate(args);saver="yes".equals(args.getString("saver"));screen="yes".equals(args.getString("screen"));offline="yes".equals(args.getString("offline"));owner=args.getString("owner","");start();
    }
    void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;}
    JSONObject inbound(String user,int id,String text)throws Exception{
        return new JSONObject().put("message_type",1).put("message_state",2).put("from_user_id",user)
            .put("message_id","mock"+id).put("to_user_id",ID).put("create_time_ms",System.currentTimeMillis())
            .put("context_token","context"+id).put("item_list",new JSONArray().put(new JSONObject().put("type",1)
            .put("text_item",new JSONObject().put("text",text))));
    }
    final class Simulated extends HttpsURLConnection {
        final ByteArrayOutputStream body=new ByteArrayOutputStream();
        String response;
        Simulated(URL u){super(u);}
        public String getCipherSuite(){return "no-net";}
        public Certificate[] getServerCertificates(){return new Certificate[0];}
        public Certificate[] getLocalCertificates(){return new Certificate[0];}
        public void connect(){}
        public boolean usingProxy(){return false;}
        public void disconnect(){}
        public OutputStream getOutputStream(){return body;}
        public InputStream getInputStream()throws IOException{
            if(response==null)getResponseCode();
            return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
        }
        public int getResponseCode()throws IOException{
            try{return serve();}
            catch(InterruptedException expected){
                if(BotService.running||!url.getPath().equals("/ilink/bot/getupdates"))fail="unexpected cancellation";
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("pending poll closed by pause");
            }
            catch(Throwable bad){fail=bad.getClass().getSimpleName()+" "+url.getPath();throw new IOException("fixture assertion failed");}
        }
        int serve()throws Exception{
            String host=url.getHost(),path=url.getPath(),text=body.toString("UTF-8"),auth=getRequestProperty("Authorization");
            response="{}";
            if("ilinkai.weixin.qq.com".equals(host)){
                check("bot".equals(getRequestProperty("iLink-App-Id")),"app header");
                if(path.endsWith("/get_bot_qrcode")){
                    check("POST".equals(getRequestMethod())&&auth==null&&"bot_type=3".equals(url.getQuery()),"QR request");
                    JSONObject j=new JSONObject(text);
                    check(j.length()==1&&j.getJSONArray("local_token_list").length()==0,"QR self");
                    response="{\"qrcode\":\"sample+ticket\",\"qrcode_img_content\":\"https://example.org/mock\"}";
                }else if(path.endsWith("/get_qrcode_status")){
                    check("GET".equals(getRequestMethod())&&auth==null&&url.getQuery().contains("sample%2Bticket"),"QR status");
                    response=url.getQuery().contains("&verify_code=4444")?
                        new JSONObject().put("status","confirmed").put("bot_token","bot-fixture").put("ilink_bot_id",ID).put("ilink_user_id",SENDER).toString():
                        "{\"status\":\"need_verifycode\"}";
                }else{
                    JSONObject req=new JSONObject(text);
                    check("Bearer bot-fixture".equals(auth)&&req.has("base_info")&&"POST".equals(getRequestMethod()),"auth headers");
                    if(path.endsWith("/notifystart"))opened++;
                    else if(path.endsWith("/notifystop"))closed++;
                    else if(path.endsWith("/getupdates")){
                        JSONArray msgs=new JSONArray();
                        if(inbox++==0){
                            check(req.getString("get_updates_buf").equals(""),"new cursor");
                            JSONObject confirm=inbound(SENDER,4,"y");
                            JSONObject cap=inbound(SENDER,8,"bud .c f 10");
                            JSONObject add=inbound(SENDER,14,"ddl add fixture-deadline .d tm");
                            msgs.put(inbound("someone-else",1,"本周账单")).put(inbound(SENDER,2,phrase))
                                .put(inbound(SENDER,3,"o f 9.49 华莱士")).put(confirm).put(confirm)
                                .put(inbound("someone-else",5,"最近流水")).put(inbound(SENDER,6,"本周账单").put("group_id","group"))
                                .put(inbound(SENDER,7,"$ ls d 。v")).put(cap).put(cap)
                                .put(inbound("someone-else",9,"bud .c f off"))
                                .put(inbound(SENDER,10,"bud .c f 11").put("group_id","group"))
                                .put(inbound(SENDER,11,"bud 。c f"))
                                .put(inbound(SENDER,12,"ddl add blocked"))
                                .put(inbound(SENDER,13,"day"))
                                .put(add).put(add)
                                .put(inbound("someone-else",15,"ddl add outsider"))
                                .put(inbound(SENDER,16,"ddl add group").put("group_id","group"))
                                .put(inbound(SENDER,17,"ddl"));
                        }else{
                            check("next-1".equals(req.getString("get_updates_buf")),"resume cursor");
                            Thread.sleep(200);
                        }
                        response=new JSONObject().put("msgs",msgs).put("get_updates_buf","next-1").put("ret",0).toString();
                    }else if(path.endsWith("/sendmessage")){
                        JSONObject msg=req.getJSONObject("msg");
                        check(msg.getString("to_user_id").equals(SENDER)&&msg.getString("context_token").startsWith("context"),"private response");
                        check(!text.contains("bot-fixture")&&!text.contains(phrase),"no secrets in reply");
                        replies.add(msg.getJSONArray("item_list").getJSONObject(0).getJSONObject("text_item").getString("text"));
                        if(replies.size()==8){
                            // Simulate the phone owner enabling access between two inbound messages.
                            SharedPreferences p=Prefs.of(getTargetContext());
                            check(AgendaStore.allow(p,hash(SENDER),true),"explicit local opt-in");
                        }
                    }else throw new IOException();
                }
                return 200;
            }else if("login.microsoftonline.com".equals(host)&&path.endsWith("/token")){
                check(text.contains("grant_type=")&&!text.contains("client_secret"),"public client");
                response="{\"access_token\":\"simulated-access\",\"refresh_token\":\"simulated-refresh\"}";return 200;
            }else if("graph.microsoft.com".equals(host)&&"Bearer simulated-access".equals(auth)){
                if(path.equals("/v1.0/me")){
                    response=new JSONObject().put("mail",owner).toString();return 200;
                }else if(path.equals("/v1.0/me/sendMail")){
                    JSONObject msg=new JSONObject(text).getJSONObject("message");
                    JSONArray to=msg.getJSONArray("toRecipients");
                    check(to.length()==1&&to.getJSONObject(0).getJSONObject("emailAddress").getString("address").equals(owner),"self only");
                    check(!msg.has("attachments")&&!msg.has("ccRecipients")&&!msg.has("bccRecipients")&&!text.contains("fixture-deadline")&&!text.contains("预算")&&!text.contains("mock-private-id")&&!text.contains("memo-private")&&!text.contains(SENDER),"summary only");
                    mails.add(msg.getString("subject"));submitted++;return 202;
                }
            }
            throw new IOException();
        }
    }
    private void signal(String name){
        Bundle state=new Bundle();state.putString("display",name);sendStatus(2,state);
    }
    private void testScreen(Context ctx,SharedPreferences p,Book db,Bundle results)throws Exception{
        String savedMode=p.getString(Pace.KEY,null);
        QuietHours savedHours=Prefs.quiet(p);
        PowerManager power=ctx.getSystemService(PowerManager.class);
        try{
            Desk shell=new Desk(db);
            check(power.isInteractive(),"start with display on");
            check(shell.power("sleep").startsWith("ok: power  sleep"),"set sleep");
            check(shell.power("now").startsWith("ok: power now")&&Prefs.mode(p)==Pace.Mode.SLEEP,"quick local, keep mode");
            PendingIntent boost=null;
            for(android.service.notification.StatusBarNotification item:ctx.getSystemService(NotificationManager.class).getActiveNotifications()){
                if(item.getId()!=BotService.ID||item.getNotification().actions==null)continue;
                for(Notification.Action action:item.getNotification().actions)
                    if(action.title.toString().contains("加速"))boost=action.actionIntent;
            }
            check(boost!=null,"quick receive notification");
            boost.send();
            Thread.sleep(500);
            check(BotService.running&&opened==1&&Prefs.mode(p)==Pace.Mode.SLEEP,"same worker after boost");
            results.putString("quick","PASS terminal and ongoing notification, no restart or mode change");
            signal("turn-off");
            for(int i=0;i<450&&!BotService.statistics().contains("state      sleep");i++)Thread.sleep(200);
            check(!power.isInteractive()&&BotService.statistics().contains("state      sleep"),"sleep gate");
            check(!shell.power("now").startsWith("ok:"),"cannot boost while asleep");
            int before=inbox;
            Thread.sleep(5500);
            String snapshot=shell.power(".v");
            check(before==inbox&&snapshot.contains("polls      "+before)&&snapshot.contains("state      sleep"),"no sleep polls");
            check(snapshot.contains("screen_off 0")&&!snapshot.contains(phrase)&&!snapshot.contains(SENDER),"session totals only");
            check(snapshot.contains("wait       unlock")&&snapshot.contains("locked_on  0"),"lock stats");
            java.time.LocalDateTime local=Ledger.local(System.currentTimeMillis());
            int minute=local.getHour()*60+local.getMinute();
            QuietHours hours=QuietHours.of((minute+1430)%1440,(minute+40)%1440);
            check(shell.quiet(hours).startsWith("ok:"),"set interval");
            shell.power("eco");
            for(int i=0;i<100&&!BotService.statistics().contains("state      quiet");i++)Thread.sleep(150);
            String held=BotService.statistics();
            check(held.contains("state      quiet")&&held.contains("wait       ")&&inbox==before,"interval blocks");
            Thread.sleep(2600);
            check(inbox==before&&!shell.power("now").startsWith("ok:"),"quiet gate, no boost");
            signal("turn-on");
            for(int i=0;i<400&&!power.isInteractive();i++)Thread.sleep(200);
            KeyguardManager k=ctx.getSystemService(KeyguardManager.class);
            if(k.isKeyguardLocked()){
                Thread.sleep(4000);
                check(k.isKeyguardLocked()&&inbox==before&&BotService.statistics().contains("state      quiet"),"held while lit on lock screen");
                check(!shell.power("now").startsWith("ok:"),"boost cannot skip keyguard");
                results.putString("keyguard","PASS lit lock screen received no new polls, boost blocked");
            }else results.putString("keyguard","SKIP emulator has no swipe lock screen");
            signal("unlock");
            for(int i=0;i<500&&inbox==before;i++)Thread.sleep(200);
            check(power.isInteractive()&&!k.isKeyguardLocked()&&inbox>before&&BotService.running,"unlock resumes");
            check(opened==1&&Prefs.mode(p)==Pace.Mode.ECO&&Prefs.quiet(p).enabled(),"same session after unlock");
            results.putString("quiet","PASS eco blocked when dark and on keyguard, unlock resumed the same session");
            results.putString("screen","PASS real emulator screen cycle, no requests during sleep, automatic resume");
        }finally{p.edit().putString(Pace.KEY,savedMode).commit();Prefs.saveQuiet(p,savedHours);}
    }
    // Exercise the actual battery-saver broadcast on an idle gate with no HTTP worker.
    private int seconds(PollStats stats){
        String report=stats.report(SystemClock.elapsedRealtime());
        for(String line:report.split("\n"))if(line.startsWith("wait ")&&line.endsWith("s"))
            return Integer.parseInt(line.substring(5,line.length()-1).trim());
        return -1;
    }
    private void testSaver(Context ctx,SharedPreferences p,Bundle results)throws Exception{
        PowerManager pm=ctx.getSystemService(PowerManager.class);
        String saved=p.getString(Pace.KEY,null);
        QuietHours hours=Prefs.quiet(p);
        check(!BotService.running&&p.contains(BotService.OWNER)&&!pm.isPowerSaveMode(),"isolated gate before test");
        signal("saver-dark");
        for(int i=0;i<200&&pm.isInteractive();i++)Thread.sleep(150);
        check(!pm.isInteractive(),"off for saver");
        p.edit().putString(Pace.KEY,"eco").remove(QuietHours.KEY).commit();
        LinkWait gate=new LinkWait(ctx);
        gate.start();
        long now=SystemClock.elapsedRealtime();
        Pace policy=new Pace();policy.success(now,35000,false);
        PollStats stats=new PollStats(now);
        Thread listener=new Thread(()->{
            try{gate.await(policy,stats,()->{});}catch(InterruptedException e){Thread.currentThread().interrupt();}
        });
        try{
            listener.start();
            for(int i=0;i<120&&seconds(stats)<0;i++)Thread.sleep(100);
            check(seconds(stats)>0&&seconds(stats)<=90,"initial normal gap");
            signal("saver-on");
            for(int i=0;i<250&&seconds(stats)<=90;i++)Thread.sleep(150);
            check(pm.isPowerSaveMode()&&seconds(stats)>90&&seconds(stats)<=300,"saver change extends wait");
            signal("saver-off");
            for(int i=0;i<250&&seconds(stats)>90;i++)Thread.sleep(150);
            check(!pm.isPowerSaveMode()&&seconds(stats)>0&&seconds(stats)<=90,"saver off shortens wait");
            check(listener.isAlive()&&!BotService.running,"no new service");
            results.putString("saver","PASS Android battery saver off/on/off recalculated idle wait, same worker");
        }finally{
            gate.close();listener.join(3000);
            p.edit().putString(Pace.KEY,saved).commit();Prefs.saveQuiet(p,hours);
            signal("saver-wake");
        }
    }
    private void testExpiry(Context ctx,SharedPreferences pref,Bundle results)throws Exception{
        BotService.launch(ctx);
        for(int i=0;i<200&&!"等待网络恢复".equals(pref.getString(BotService.STATE,""));i++)Thread.sleep(150);
        check(BotService.running&&opened==0&&inbox==0,"waiting for first pair offline");
        pref.edit().putLong("wxUntil",System.currentTimeMillis()+1500).commit();
        for(int i=0;i<200&&BotService.running;i++)Thread.sleep(150);
        check(!BotService.running&&BotService.EXPIRED.equals(pref.getString(BotService.STATE,"")),"auto stop unpaired");
        check(opened==0&&inbox==0&&closed==0,"expired offline, no network calls");
        BotService.renew(ctx);
        results.putString("expiry","PASS unpaired service stopped while offline, no network calls");
    }
    public void onStart(){
        Bundle results=new Bundle();
        Context ctx=getTargetContext();
        long stamp=System.currentTimeMillis();
        Book db=Book.get(ctx);
        SharedPreferences pref=Prefs.of(ctx);
        boolean disposable=false;
        int code=Activity.RESULT_CANCELED;
        try{
            check(android.os.Build.FINGERPRINT.contains("generic")&&!pref.contains("refresh")&&!pref.contains(BotService.ACCOUNT)&&!pref.contains("pending"),"dedicated emulator");
            try(android.database.Cursor cur=db.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM budgets",null)){
                check(cur.moveToFirst()&&cur.getInt(0)==0,"requires empty test budgets");
            }
            try(android.database.Cursor cur=db.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM deadlines",null)){
                check(cur.moveToFirst()&&cur.getInt(0)==0,"requires empty test deadlines");
            }
            URL.setURLStreamHandlerFactory(protocol->new URLStreamHandler(){
                protected URLConnection openConnection(URL u){return new Simulated(u);}
            });
            check(new URL(Ilink.FIRST).openConnection() instanceof Simulated,"local transport only");
            disposable=true;
            Ilink client=new Ilink();
            String ticket=client.qr().getString("qrcode");
            check(client.status(Ilink.FIRST,ticket,"").getString("status").equals("need_verifycode"),"extra verification");
            JSONObject ok=client.status(Ilink.FIRST,ticket,"4444");
            BotService.store(ctx,Ilink.account(ok));
            if(offline)testExpiry(ctx,pref,results);
            phrase=BotService.phrase(pref);
            BotService.launch(ctx);
            if(offline){
                for(int i=0;i<150&&!"等待网络恢复".equals(pref.getString(BotService.STATE,""));i++)Thread.sleep(200);
                Thread.sleep(2200);
                check(BotService.running&&opened==0&&inbox==0&&"等待网络恢复".equals(pref.getString(BotService.STATE,"")),"offline: no presence or polls");
                Bundle state=new Bundle();state.putString("offline","waiting-for-reconnect");sendStatus(1,state);
            }
            for(int i=0;i<650&&inbox<2&&fail==null;i++)Thread.sleep(150);
            check(fail==null,"handler "+fail);
            check(opened==1&&inbox>=2&&BotService.running,"polling");
            check(replies.size()==10,"expected ten replies, got "+replies.size());
            check(replies.get(0).contains("配对完成")&&replies.get(1).contains("待记 1")&&replies.get(2).contains("1 笔")&&replies.get(3).contains("9.49")&&replies.get(3).contains("华莱士"),"full flow");
            check(replies.get(1).startsWith("wx@book:~$ o f ")&&replies.get(2).contains("ok: 已记入")&&replies.get(3).contains("TIME   DIR"),"terminal output");
            check(replies.get(4).contains("餐饮预算 ¥10.00")&&replies.get(5).contains("剩余 ¥0.51"),"budget after replay and group attempts");
            check(replies.get(6).contains("已关闭")&&!replies.get(6).contains("blocked"),"refuse without echo");
            check(replies.get(7).contains("净支出 ¥9.49")&&!replies.get(7).contains("华莱士")&&!replies.get(7).contains("ddl"),"private day");
            check(replies.get(8).contains("ok: ddl #")&&replies.get(9).contains("fixture-deadline")&&replies.get(9).contains("1 项"),"paired DDL and replay");
            results.putString("agenda","PASS off by default, private day, opt in, one item after replay, group and outsider denied");
            results.putString("budget","PASS paired setter and query, duplicate ignored, outsiders and group unable to change limits");
            check(Prefs.open(pref.getString("wxCursor",""),BotService.ALIAS).equals("next-1"),"cursor in keystore");
            if(screen)testScreen(ctx,pref,db,results);
            BotService.pause(ctx);
            for(int i=0;i<70&&(BotService.running||closed==0);i++)Thread.sleep(130);
            check(!BotService.running&&closed==1,"foreground pause");
            int stoppedAt=inbox;
            ctx.startService(new Intent(ctx,BotService.class).setAction(BotService.QUICK));
            Thread.sleep(2300);
            check(inbox==stoppedAt&&BotService.statistics().contains("stopped")&&opened==1&&!BotService.running,"stale quick did not restart");
            if(saver)testSaver(ctx,pref,results);
            if(offline)results.putString("offline","PASS no polls when offline, resumed on system callback");
            results.putString("weixin","PASS QR + validation, 1 pair, 1 CLI entry, 10 replies, no outsider or group, replay, pause");
            BotService.unlink(ctx);
            check(!pref.contains(AgendaStore.ACCESS),"unlink forgets agenda permission");
            check(!BotService.statistics().contains("polls"),"unlink forgets counters");
            if(!owner.isEmpty()){
                check(Outlook.isOwner(owner),"owner hash");
                Uri start=Outlook.start(ctx,"00000000-0000-0000-0000-000000000000");
                Uri uri=Uri.parse(Outlook.redirect(ctx)).buildUpon().appendQueryParameter("state",start.getQueryParameter("state")).appendQueryParameter("code","fixture").build();
                Outlook.finish(ctx,uri);
                check(pref.contains("refresh")&&!Timer.enabled(ctx),"not yet enabled");
                long now=System.currentTimeMillis();
                Period w=Period.current(false,now).plus(-1),m=Period.current(true,now).plus(-1);
                if(m.due>now)m=m.plus(-1);
                db.put(new Row("mock-private-id",m.from+3600000,1897,OUT,2,"m","memo-private",true));
                pref.edit().putBoolean("tested",true).putBoolean("auto",true).putLong("nextW",w.due).putLong("nextM",m.due).commit();
                check(!Delivery.process(ctx)&&submitted==2,"two reports");
                check(mails.get(0).contains("周报")&&mails.get(1).contains("月报"),"correct report title");
                check(!Delivery.process(ctx)&&submitted==2,"no resend");
                check(pref.getLong("nextW",0)==w.plus(1).due&&pref.getLong("nextM",0)==m.plus(1).due,"advance schedule");
                results.putString("graph","PASS mock OAuth, refresh, self-only summary, week/month, no duplicate");
            }
            check(fail==null,"unexpected "+fail);
            results.putString("transport","PASS. All HTTP responses from local fixtures. No socket or real account.");
            code=Activity.RESULT_OK;
        }catch(Throwable e){
            results.putString("problem",android.util.Log.getStackTraceString(e));
            if(fail!=null)results.putString("handler",fail);
        }finally{
            if(disposable){
                BotService.unlink(ctx);Prefs.unbind(ctx);
                db.getWritableDatabase().delete("entries","id=? OR (source='b' AND stamp>=?)",new String[]{"mock-private-id",""+stamp});
                db.getWritableDatabase().delete("deadlines","title IN ('fixture-deadline','blocked','group','outsider')",null);
                db.getWritableDatabase().delete("budgets",null,null);
                db.getWritableDatabase().delete("replay","stamp>=?",new String[]{""+stamp});
            }
        }
        finish(code,results);
    }
}
