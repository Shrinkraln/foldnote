package io.qyh.wxbook;
import org.json.*;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.*;
import static io.qyh.wxbook.Ledger.*;
public class DeviceChecks extends Instrumentation {
    int count;
    public void onCreate(Bundle args){super.onCreate(args);start();}
    void check(boolean pass,String name){count++;if(!pass)throw new AssertionError(name);}
    public void onStart(){
        Bundle result=new Bundle();
        try{
            Context c=getTargetContext();
            check(android.os.Build.FINGERPRINT.contains("generic")&&!Prefs.of(c).contains(BotService.ACCOUNT)&&!Prefs.of(c).contains(PublicQueries.MODEL),"use dedicated emulator");
            check(c.getPackageName().equals("io.qyh.wxbook"),"wrong package");
            check(!Prefs.of(c).contains("refresh"),"use blank emulator exclusively");
            check(Outlook.signature(c).equals("63EuxzpCpAV2wBZNrxwuTiXcYCU="),"wrong certificate");
            check(Outlook.redirect(c).equals("msauth://io.qyh.wxbook/63EuxzpCpAV2wBZNrxwuTiXcYCU%3D"),"wrong URI");
            check(Prefs.open(Prefs.wrap("dummy local sample")).equals("dummy local sample"),"keystore");
            Uri u=Outlook.start(c,"00000000-0000-0000-0000-000000000000");
            check(u.getQueryParameter("redirect_uri").equals(Outlook.redirect(c)),"redirect escaping");
            check(u.getQueryParameter("code_challenge_method").equals("S256"),"PKCE");
            check(u.getQueryParameter("scope").equals(Outlook.SCOPE),"scope");
            boolean rejected=false;
            try{Outlook.finish(c,Uri.parse(Outlook.redirect(c)+"?state=unrelated"));}catch(Outlook.Problem x){rejected=true;}
            check(rejected,"unrelated callback");
            Prefs.of(c).edit().remove("pending").commit();
            Book db=Book.get(c);
            WeChatFile f=WeChatFile.read(getContext().getAssets().open("shared.xlsx"));
            check(f.rows.size()==7,"SAX count");
            Period p=Period.current(true,f.rows.get(0).at);
            // All manipulations occur inside a rolled-back test transaction on our blank simulator.
            android.database.sqlite.SQLiteDatabase mock=db.getWritableDatabase();
            try(android.database.Cursor seed=mock.rawQuery("SELECT cents,cat FROM entries WHERE id='simulator_only_100'",null)){
                boolean retained=seed.moveToFirst()&&seed.getLong(0)==4735&&seed.getInt(1)==9;
                result.putString("migration",retained?"PASS 1.0 -> 1.1, 4735 cents preserved":"Not seeded");
            }
            mock.beginTransaction();
            try{
                db.wipe();
                long at=f.rows.get(0).at;
                Parse a=notice("微信支付","茶百道 支付成功 ¥14.00",at,"dummy");
                db.receive(a,at,"dummy");
                db.receive(a,at,"dummy");
                db.receive(notice("微信支付","茶百道 支付成功 ¥14.00",at+60000,"different"),at+60000,"different");
                check(db.summary(p).sum[0]==2800,"dedup");
                db.receive(notice("微信支付","支付凭证",at+22,"masked"),at+22,"masked");
                check(db.summary(p).unclear==1,"unknown");
                int[] first=db.importAll(f.rows);
                check(first[0]==7&&first[1]==2,"two provisional replaced");
                int[] again=db.importAll(f.rows);
                check(again[0]==0&&again[1]==0,"idempotent");
                Summary s=db.summary(p);
                check(s.size()==7&&s.net()==4970&&s.balance()==115030,"aggregate");
                check(!s.detail(p,System.currentTimeMillis()).contains("茶百道"),"mail privacy");
                check(!Timer.enabled(c),"mail inactive");
                testDesk(c,db,mock);
                testLink(c);
            }finally{mock.endTransaction();}
            result.putString("passed","PASS "+count);
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("problem",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}
    }
    private void testDesk(Context c,Book db,android.database.sqlite.SQLiteDatabase mock)throws Exception{
        db.wipe();mock.delete("study",null,null);mock.delete("jobs",null,null);
        mock.delete("replay",null,null);
        long t=time(java.time.LocalDateTime.parse("2026-12-28T12:45"));
        Period p=Period.current(true,t);
        Desk d=new Desk(db);
        check(mock.getVersion()==2,"schema");
        check(!d.run("local","","本周账单",t,t).contains("¥0.00"),"no false zero");
        check(d.run("local","","记账 午饭18，咖啡14，地铁3",t,t).contains("待记 3"),"multi draft");
        check(db.rows(p).isEmpty(),"no unconfirmed entries");
        check(d.run("wechat","m01","确认记账",t,t).contains("没有待确认"),"separate channels");
        check(d.run("local","","确认记账",t,t).contains("3 笔"),"commit");
        check(db.summary(p).net()==3500&&db.summary(p).cats[10]==1400,"coffee totals");
        check(d.run("local","","这个月咖啡花了多少钱",t,t).contains("¥14.00"),"category query");
        check(d.run("local","","今天花了多少",t,t).contains("¥35.00"),"daily query");
        check(d.run("local","","本周账单",t,t).contains("35.00"),"week query");
        check(d.run("local","","上月报表",t,t).contains("没有可统计"),"last month");
        check(d.run("wechat","m02","午饭18",t+5000,t+5000).contains("同额"),"same amount");
        check(d.run("wechat","m02","午饭18",t+5000,t+5000)==null,"receipt replay");
        check(db.summary(p).size()==3,"replay no write");
        check(d.run("wechat","m03","记账 晚饭-5",t,t).contains("未入账"),"reject negative");
        check(d.run("wechat","m04","记账 奶茶9.989",t,t).contains("未入账"),"reject fractions");
        check(d.run("wechat","m05","记账 购物1,000",t,t).contains("未入账"),"reject ambiguous comma");
        check(d.run("wechat","m06","记账 午饭8",t,t).contains("待确认"),"draft for expiry");
        check(d.run("wechat","m07","确认记账",t+600001,t+600001).contains("过期"),"expired draft");
        check(d.run("wechat","m08","午饭10.50",t,t).contains("待确认"),"implicit entry");
        check(d.run("wechat","m09","取消",t,t).contains("已取消")&&db.summary(p).size()==3,"cancel");
        d.run("wechat","m10","记账 午饭15",t,t);
        db.receive(notice("微信支付","支付成功 ¥15.00",t+1,"drop"),t+1,"drop");
        check(d.run("wechat","m11","确认",t+2,t+2).contains("跳过"),"late notification");
        db.receive(notice("微信支付","支付成功 ¥14.00",t+4,"late"),t+4,"late");
        check(db.summary(p).size()==4,"notification after manual");
        check(db.importAll(java.util.Collections.singletonList(new Row("x1",t+3,1400,OUT,10,"x")))[1]==1 && db.summary(p).net()==5000,"replace one manual");
        check(d.run("wechat","m12","记账 工资2200，购物退款5.25，提现80",t,t).contains("待记 3"),"different directions");
        check(d.run("wechat","m13","确认记账",t,t).contains("3 笔"),"three writes");
        check(d.run("wechat","m13","确认记账",t,t)==null,"confirmation dedup");
        Summary s=db.summary(p);
        check(s.net()==4475&&s.sum[IN]==220000&&s.sum[INTERNAL]==8000&&s.size()==7,"direction correctness");
        check(d.run("wechat","m14","今天数学学了两个小时",t,t).contains("数学 120 分钟"),"study words");
        check(d.run("local","","学习 英语 90分钟",t,t).contains("英语 90 分钟"),"study explicit");
        check(d.run("wechat","m14","今天数学学了两个小时",t,t)==null,"study replay");
        check(d.run("wechat","m15","本周学习",t,t).contains("210 分钟"),"study total");
        check(d.run("wechat","m16","记录一下今天投递了英杰",t,t).contains("英杰 / 已投递"),"application");
        check(d.run("wechat","m17","面试 英杰",t,t).contains("英杰 / 面试"),"interview");
        String jobs=d.run("wechat","m18","求职进度",t,t);
        check(jobs.contains("英杰")&&!jobs.contains("已投递"),"update company status");
        check(!db.summary(p).detail(p,t).contains("英杰")&&!db.summary(p).detail(p,t).contains("数学"),"private mail");
        check(d.run("local","","问助手 帮我记账",t,t).contains("未开启"),"no key no call");
        check(PublicQueries.matches("小车进度")&&PublicQueries.matches("BMS进度")&&PublicQueries.matches("AI简报"),"fixed lookups");
        check(!PublicQueries.matches("我今天午饭花了14")&&!PublicQueries.matches("https://example.com"),"no implicit online");
        String rss="<rss><channel><item><title>Mock item</title><link>https://openai.com/news/1</link><pubDate>Wed, 23 Dec 2026 00:00:00 GMT</pubDate></item></channel></rss>";
        check(PublicQueries.headlines(rss,"OpenAI","openai.com").contains("12/23  Mock item"),"rss");
        String git="[{\"sha\":\"abcdef123\",\"commit\":{\"message\":\"mock entry\",\"committer\":{\"date\":\"2026-12-02T16:01:00Z\"}}}]";
        check(PublicQueries.commits(git,"mock/repo").contains("12/03  abcdef1"),"git timestamps");
        check(!notice("微信ClawBot","支付成功 ¥14",t,"none").relevant,"chat ignored");
        check(!Timer.enabled(c),"test never enabled Outlook");
    }
    private void testLink(Context c)throws Exception{
        String safe="https://ilinkai.weixin.qq.com";
        check(Ilink.origin(safe+"/").equals(safe),"origin normalized");
        for(String uri:new String[]{"http://ilinkai.weixin.qq.com","https://example.org","https://ilinkai.weixin.qq.com.example.org","https://user@ilinkai.weixin.qq.com","https://ilinkai.weixin.qq.com:8050","https://ilinkai.weixin.qq.com/#hash"}){
            boolean rejected=false;try{Ilink.origin(uri);}catch(Exception ex){rejected=true;}
            check(rejected,"reject non-API origin");
        }
        android.graphics.Bitmap b=Ilink.image("https://example.org/qr?sample=1");
        check(b.getWidth()==640&&b.getHeight()==640,"QR");
        int[] px=new int[640*640];b.getPixels(px,0,640,0,0,640,640);
        com.google.zxing.LuminanceSource lum=new com.google.zxing.RGBLuminanceSource(640,640,px);
        com.google.zxing.BinaryBitmap bin=new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(lum));
        check(new com.google.zxing.qrcode.QRCodeReader().decode(bin).getText().equals("https://example.org/qr?sample=1"),"QR roundtrip");b.recycle();
        JSONObject in=new JSONObject("{\"message_type\":1,\"from_user_id\":\"sample-user\",\"to_user_id\":\"bot\",\"context_token\":\"mock-context\",\"message_id\":\"123\",\"create_time_ms\":1769871112222,\"item_list\":[{\"type\":1,\"text_item\":{\"text\":\"本周账单\"}}]}");
        check(Ilink.direct(in)&&Ilink.request(in).equals("本周账单"),"read text");
        check(!Ilink.direct(new JSONObject(in.toString()).put("group_id","group")),"reject group");
        check(!Ilink.direct(new JSONObject(in.toString()).put("message_type",2)),"no feedback loop");
        check(Ilink.request(new JSONObject(in.toString()).put("item_list",new JSONArray("[{\"type\":2}]"))).isEmpty(),"reject image");
        JSONObject msg=Ilink.makeReply(in,"sample response",Ilink.event(in)).getJSONObject("msg");
        check(msg.getString("context_token").equals("mock-context")&&msg.getString("to_user_id").equals("sample-user")&&msg.getInt("message_type")==2,"reply target");
        check(!msg.toString().contains("本周账单"),"no raw input in reply envelope");
        SharedPreferences prefs=Prefs.of(c);
        check(!prefs.contains(BotService.ACCOUNT),"no real bot in tests");
        JSONObject login=new JSONObject().put("bot_token","local-test").put("ilink_bot_id","bot").put("ilink_user_id","sample-user").put("baseurl",safe);
        try{
            BotService.store(c,Ilink.account(login));
            String seal=prefs.getString(BotService.ACCOUNT,"");
            check(!seal.contains("local-test")&&Prefs.open(seal,BotService.ALIAS).contains("local-test"),"bot token encrypted");
            String own="sample-user",other="other";
            String first=BotService.phrase(prefs);
            check(first.matches("配对 [0-9]{8}"),"pair format");
            check(BotService.ownerGate(c,own,"本周账单",seal)==null,"no reply before pairing");
            check(BotService.ownerGate(c,other,"配对 000",seal)==null,"wrong pair phrase");
            prefs.edit().putLong("wxUntil",1).commit();
            check(BotService.ownerGate(c,own,first,seal)==null,"expired");
            BotService.renew(c);String current=BotService.phrase(prefs);
            check(BotService.ownerGate(c,own,current,seal).contains("配对完成"),"pair successful");
            check(BotService.ownerGate(c,other,current,seal)==null&&!prefs.contains("wxPair"),"no reuse");
            check(BotService.ownerGate(c,other,"本周账单",seal)==null,"deny other users");
            check(BotService.ownerGate(c,own,"本周账单",seal).equals(""),"allow owner");
            check(BotService.ownerGate(c,own,"最新流水","stale")==null,"deny old auth");
            Prefs.unbind(c);
            check(Prefs.open(seal,BotService.ALIAS).contains("local-test"),"Outlook disconnect isolation");
            BotService.unlink(c);
            check(!prefs.contains(BotService.OWNER)&&!prefs.contains(BotService.ACCOUNT),"unlink");
        }finally{BotService.unlink(c);}
    }
}
