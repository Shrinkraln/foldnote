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
            if(!Outlook.configured()){
                boolean blocked=false;
                try{Outlook.start(c,"00000000-0000-0000-0000-000000000000");}catch(Outlook.Problem error){blocked=true;}
                check(blocked&&!Outlook.isOwner("fixture@example.invalid")&&!Prefs.of(c).contains("pending"),"mail disabled without a configured owner");
            }else{
                Uri u=Outlook.start(c,"00000000-0000-0000-0000-000000000000");
                check(u.getQueryParameter("redirect_uri").equals(Outlook.redirect(c)),"redirect escaping");
                check(u.getQueryParameter("code_challenge_method").equals("S256"),"PKCE");
                check(u.getQueryParameter("scope").equals(Outlook.SCOPE),"scope");
                boolean rejected=false;
                try{Outlook.finish(c,Uri.parse(Outlook.redirect(c)+"?state=unrelated"));}catch(Outlook.Problem x){rejected=true;}
                check(rejected,"unrelated callback");
                Prefs.of(c).edit().remove("pending").commit();
            }
            Book db=Book.get(c);
            WeChatFile f=WeChatFile.read(getContext().getAssets().open("shared.xlsx"));
            check(f.rows.size()==7,"SAX count");
            Period p=Period.current(true,f.rows.get(0).at);
            // All manipulations occur inside a rolled-back test transaction on our blank simulator.
            android.database.sqlite.SQLiteDatabase mock=db.getWritableDatabase();
            try(android.database.Cursor seed=mock.rawQuery("SELECT cents,cat FROM entries WHERE id='simulator_only_100'",null)){
                boolean retained=seed.moveToFirst()&&seed.getLong(0)==4735&&seed.getInt(1)==9;
                boolean legacyLive=Prefs.of(c).contains(Pace.LEGACY)&&!Prefs.of(c).getBoolean(Pace.LEGACY,true)&&!Prefs.of(c).contains(Pace.KEY);
                if(retained&&legacyLive)check(Prefs.mode(Prefs.of(c))==Pace.Mode.LIVE,"upgrade from live");
                boolean migratedSleep="sleep".equals(Prefs.of(c).getString(Pace.KEY,""));
                if(retained&&migratedSleep)check(Prefs.mode(Prefs.of(c))==Pace.Mode.SLEEP,"upgrade from sleep");
                result.putString("migration",retained?"PASS 4735 cents preserved"+
                    (legacyLive?", v1.3 live mode preserved":migratedSleep?", legacy sleep mode preserved":""):"Not seeded");
            }
            mock.beginTransaction();
            try{
                db.wipe();
                calendar(db);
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
                testCli(db,mock);
                testConsole(c,db,mock);
                testBudget(db,mock);
            }finally{mock.endTransaction();}
            result.putString("passed","PASS "+count);
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("problem",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}
    }
    private void testBudget(Book book,android.database.sqlite.SQLiteDatabase sql)throws Exception{
        book.wipe();sql.delete("replay",null,null);
        long t=time(java.time.LocalDateTime.parse("2026-12-29T11:00"));
        Period p=Period.current(true,t);
        Desk d=new Desk(book);
        check(d.run("local","","bud",t,t).contains("未设预算"),"initially disabled");
        check(d.run("local","","o c 14",t,t).startsWith("pending:"),"pending coffee");
        check(d.run("wechat","budget01","bud 100",t,t).startsWith("ok:"),"set from WeChat");
        check(d.run("wechat","budget01","bud 200",t,t)==null,"duplicate message id");
        check(d.run("local","","bud .c c 15",t,t).contains("剩余 ¥15.00"),"draft ignored");
        check(d.run("local","","bud .c c -5",t,t).startsWith("error:"),"invalid budget");
        check(d.run("local","","pending",t,t).contains("14.00"),"settings leave draft alone");
        String receipt=d.run("local","","y",t,t);
        check(receipt.contains("本月总预算  剩余 ¥86.00")&&receipt.contains("本月咖啡  剩余 ¥1.00"),"two limits after confirmation");
        check(d.run("wechat","budget02","o c 14 .y",t,t).startsWith("warn:"),"duplicate purchase");
        check(d.run("wechat","budget03","bud .c c",t,t).contains("剩余 ¥1.00"),"duplicate amount unchanged");
        check(d.run("wechat","budget04","o c 2 .y",t,t).contains("超出 ¥1.00"),"direct spend");
        check(d.run("local","","r c 3.01 .y",t,t).contains("剩余 ¥2.01"),"refund to scope");
        check(!d.run("local","","i pay 60 .y",t,t).contains("本月"),"income silent");
        check(!d.run("local","","m cash 20 .y",t,t).contains("本月"),"transfer silent");
        check(!d.run("local","","o f 20 .y .d 20261115",t,t).contains("本月"),"prior month silent");
        check(d.run("local","","bud",t,t).contains("剩余 ¥87.01"),"net budget");
        check(d.run("local","","bud lm",t,t).contains("未设预算"),"never retroactive");
        check(d.run("local","","bud 90",t,t).contains("剩余 ¥77.01"),"replace same month");
        check(d.run("local","","bud .c f 10",t,t).contains("剩余 ¥10.00"),"food scope");
        check(d.run("local","","记账 午饭11，地铁3",t,t).contains("待记 2"),"multiple pending");
        receipt=d.run("local","","y",t,t);
        check(receipt.contains("剩余 ¥63.01")&&receipt.contains("本月餐饮  超出 ¥1.00")&&!receipt.contains("本月咖啡"),"batch affected scopes only");
        Budget ui=BudgetStore.overview(sql,p,t,book.rows(p));
        check(ui.lines.get(-1).used==book.summary(p).net(),"UI and report agree");
        check(ui.describe(-1).equals(d.run("wechat","budget05","bud",t,t)),"app and CLI agree");
        check(!book.summary(p).detail(p,t).contains("预算"),"no budget in report");
        Row row=new Row("budget-fixture",t,175,OUT,10,"n");
        book.put(row);
        check(d.run("local","","bud .c coffee",t,t).contains("剩余 ¥0.26"),"notification included");
        row.cat=0;book.put(row);
        check(d.run("local","","bud .c coffee",t,t).contains("剩余 ¥2.01"),"edit recategorizes");
        book.remove(row);
        check(d.run("local","","bud .c f",t,t).contains("超出 ¥1.00"),"remove reverts");
        long jan=p.to;
        check(d.run("wechat","budget06","bud",jan,jan).contains("剩余 ¥90.00"),"year rollover resets spending");
        check(d.run("wechat","budget07","bud 88",jan-1,jan).startsWith("error:"),"reject delayed previous month write");
        check(d.run("local","","bud .c c off",jan,jan).startsWith("ok:"),"disable category");
        check(d.run("local","","bud .c c",jan,jan).contains("未设预算"),"category disabled");
        check(d.run("local","","bud .c c lm",jan,jan).contains("剩余 ¥2.01"),"preserve disabled history");
        check(d.run("local","","bud 200",jan,jan).contains("剩余 ¥200.00"),"new total");
        check(d.run("local","","bud lm",jan,jan).contains("剩余 ¥63.01"),"old total unchanged");
        check(d.run("local","","bud off",jan,jan).startsWith("ok:"),"disable total");
        String now=d.run("local","","bud",jan,jan);
        check(!now.contains("总预算")&&now.contains("餐饮"),"disable total preserves category");
        long feb=p.plus(1).to;
        check(d.run("local","","bud .c coffee",feb,feb).contains("未设预算"),"disabled stays off");
        check(d.run("local","","bud .c c 55",feb,feb).contains("剩余 ¥55.00"),"restart");
        check(d.run("local","","bud lm .c c",feb,feb).contains("未设预算"),"preserve off interval");
        book.wipe();
        check(BudgetStore.limits(sql,p,t).lines.isEmpty()&&BudgetStore.limits(sql,p.plus(2),feb).lines.isEmpty(),"ledger reset clears settings");
    }
    private void testDesk(Context c,Book db,android.database.sqlite.SQLiteDatabase mock)throws Exception{
        db.wipe();mock.delete("study",null,null);mock.delete("jobs",null,null);
        mock.delete("replay",null,null);
        long t=time(java.time.LocalDateTime.parse("2026-12-28T12:45"));
        Period p=Period.current(true,t);
        Desk d=new Desk(db);
        check(mock.getVersion()==5,"schema");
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
    private void testCli(Book db,android.database.sqlite.SQLiteDatabase mock)throws Exception{
        db.wipe();mock.delete("replay",null,null);
        Desk d=new Desk(db);
        long now=time(java.time.LocalDateTime.parse("2026-12-28T14:00"));
        long at=time(java.time.LocalDateTime.parse("2026-12-28T11:26"));
        Period p=Period.current(true,now);
        String input="o f 9.49 华莱士 .t 1126";
        String draft=d.run("wechat","test1",input,now,now);
        check(draft.contains("餐饮")&&draft.contains("9.49")&&draft.contains("华莱士")&&draft.contains("11:26"),"draft fields");
        check(db.rows(p).size()==0,"preview no write");
        check(d.run("wechat","test2","pending",now,now).contains("华莱士"),"pending");
        check(d.run("local","","ok",now,now).contains("没有待确认"),"silo");
        check(d.run("wechat","test3","ok",now,now).contains("已记入"),"commit");
        Row paid=db.rows(p).get(0);
        check(paid.at==at&&paid.marked&&paid.cat==0&&paid.amt==949&&paid.memo.equals("华莱士"),"specific time");
        check(d.run("wechat","test3","ok",now,now)==null,"repeat confirmation");
        check(d.run("local","","ls d",now,now).contains("9.49")&&!d.run("local","","ls",now,now).contains("华莱士"),"ls privacy");
        check(d.run("local","","ls d .v",now,now).contains("华莱士"),"detail");
        check(d.run("local","","ls d 。v",now,now).contains("华莱士"),"keyboard");
        check(d.run("local","",input+" .y",now,now).contains("未重复"),"direct respects duplicate");
        check(d.run("local","","o c 14 .y",now,now).contains("咖啡"),"direct coffee");
        check(d.run("local","","i pay 3000 .y",now,now).contains("工资"),"direct income");
        check(d.run("local","","m cash 100 .y",now,now).contains("提现"),"direct internal");
        check(d.run("local","","r f 2 .y",now,now).contains("退款"),"direct refund");
        check(db.summary(p).net()==2149&&db.summary(p).balance()==297851,"net");
        check(d.run("wechat","test4","sum m .c f",now,now).contains("净支出 ¥7.49"),"category refunds");
        String sum=d.run("local","","sum w",now,now);
        check(sum.contains("收支差额 ¥2,978.51")&&sum.contains("¥21.49")&&sum.contains("内部划转"),"sum");
        String income=d.run("local","","ls m .k i .n 1",now,now);
        check(income.contains("salary")&&income.contains("3,000.00")&&!income.contains("coffee"),"income filter");
        check(d.run("local","","ls 20261228 .k out .c f .v",now,now).contains("华莱士"),"exact date");
        check(d.run("local","","sum 20261226",now,now).contains("暂无匹配"),"empty");
        check(d.run("local","","cat",now,now).contains("转账红包"),"types");
        check(d.run("local","","help",now,now).contains(".y"),"keyboard docs");
        check(d.run("local","","o s 70",now,now).contains("待确认"),"pending invalidation");
        check(d.run("local","","o pay 9 .y",now,now).contains("不支持"),"wrong type");
        check(d.run("local","","ok",now,now).contains("没有待确认"),"no stale confirmation");
        check(db.rows(p).size()==5,"invalid no writes");
        check(db.importAll(java.util.Collections.singletonList(new Row("x-official",at+1000,949,OUT,9,"x")))[1]==1,"official match");
        Row matched=db.rows(p).stream().filter(r->r.id.equals("x-official")).findFirst().get();
        check(matched.marked&&matched.cat==0&&matched.memo.equals("华莱士")&&matched.at==at+1000,"classification survives import");
        check(!db.summary(p).detail(p,now).contains("华莱士")&&db.summary(p).detail(p,now).contains("工资"),"report privacy");
        check(d.run("local","","记账 华莱士 9.49",now,now).contains("餐饮"),"legacy recognition");
        check(d.run("local","","cancel",now,now).contains("已取消"),"cancel legacy");
        mock.execSQL("INSERT INTO todo VALUES('local',?,?)",new Object[]{now,"[[0,1,1290]]"});
        check(d.run("local","","ok",now,now).contains("饮品"),"confirm 1.1 draft");
        check(db.summary(p).size()==6,"final count");
    }
    private void testConsole(Context c,Book db,android.database.sqlite.SQLiteDatabase mock)throws Exception{
        db.wipe();mock.delete("replay",null,null);
        Desk shell=new Desk(db);
        SharedPreferences pref=Prefs.of(c);
        boolean saved=pref.contains(Pace.LEGACY),eco=pref.getBoolean(Pace.LEGACY,true);
        String savedMode=pref.getString(Pace.KEY,null);
        QuietHours savedQuiet=Prefs.quiet(pref);
        try{
            long now=time(java.time.LocalDateTime.parse("2026-12-28T14:00"));
            pref.edit().remove(Pace.KEY).remove(Pace.LEGACY).remove(QuietHours.KEY).commit();
            check(shell.run("local","","power",now,now).startsWith("power  eco"),"default mode");
            check(shell.run("local","","power live",now,now).startsWith("ok: power  live")&&Prefs.mode(pref)==Pace.Mode.LIVE,"persist live");
            check(shell.run("wechat","w1","power eco",now,now).startsWith("ok: power  eco")&&Prefs.mode(pref)==Pace.Mode.ECO,"persist eco");
            check(shell.run("local","","power sleep",now,now).contains("息屏")&&Prefs.mode(pref)==Pace.Mode.SLEEP,"persist sleep");
            check(shell.run("local","","status",now,now).contains("power      sleep"),"status sleep");
            check(shell.run("local","","power 。v",now,now).contains("stopped")&&Prefs.mode(pref)==Pace.Mode.SLEEP,"stats read only");
            check(shell.run("wechat","w1.v","power .v",now,now).contains("stopped"),"wx stats");
            check(shell.run("wechat","w1.q","power now",now,now).startsWith("error:"),"cannot boost via WeChat");
            check(shell.run("local","","power now",now,now).startsWith("warn:"),"no start from manual boost");
            check(!BotService.running&&Prefs.mode(pref)==Pace.Mode.SLEEP,"power now cannot start or change mode");
            check(shell.run("local","","power bad",now,now).contains("usage")&&Prefs.mode(pref)==Pace.Mode.SLEEP,"invalid no mutation");
            check(shell.run("local","","power eco",now,now).contains("ok: power  eco"),"back to eco");
            check(shell.run("local","","power quiet",now,now).startsWith("quiet  off"),"quiet off by default");
            check(shell.run("local","","power quiet 2315 07:30",now,now).startsWith("ok: quiet  23:15–07:30"),"configure interval");
            check(shell.run("local","","power quiet 2400 0100",now,now).startsWith("error:")&&Prefs.quiet(pref).start==1395,"reject invalid without mutation");
            check(shell.run("local","","power quiet 0100 0100",now,now).startsWith("error:")&&Prefs.quiet(pref).end==450,"reject equal time");
            check(shell.run("wechat","quiet1","power quiet off",now,now).startsWith("error:")&&Prefs.quiet(pref).enabled(),"no remote writes");
            check(shell.run("wechat","quiet2","power quiet",now,now).startsWith("error:"),"no remote reads");
            check(!shell.run("wechat","quiet3","power .v",now,now).contains("23:15")&&!shell.run("wechat","quiet4","power",now,now).contains("07:30"),"no schedule in remote stats");
            String stats=shell.run("local","","power .v",now,now);
            check(stats.contains("23:15–07:30")&&stats.contains("saver      "),"local schedule and saver");
            check(shell.run("local","","power live",now,now).contains("live")&&shell.run("local","","power quiet",now,now).contains("已保存"),"inactive schedule preserved");
            check(shell.run("local","","power eco",now,now).contains("23:15–07:30"),"eco reuses interval");
            check(shell.run("local","","power quiet off",now,now).startsWith("ok: quiet  off")&&!pref.contains(QuietHours.KEY),"cancel interval");
            check(!BotService.running&&Prefs.mode(pref)==Pace.Mode.ECO,"no accidental launch or mode change");
            check(!Timer.enabled(c)&&!pref.getBoolean("capture",false),"no other services enabled");
            String stat=shell.run("local","","status",now,now);
            check(stat.contains("power      eco")&&stat.contains("wechat     unbound"),"status");
            check(shell.run("wechat","w2","history",now,now).startsWith("error:"),"no remote history");
            check(shell.run("wechat","w3","clear",now,now).startsWith("error:"),"no remote clear");
            check(shell.run("wechat","w4","$ o f 9.49 华莱士",now,now).startsWith("pending:"),"draft prompt");
            check(shell.run("wechat","w5","n",now,now).startsWith("ok:"),"n cancels");
            check(shell.run("wechat","w6","y",now,now).startsWith("warn:"),"nothing confirmed");
            check(shell.run("wechat","w7","o f 9.49 华莱士",now,now).contains("[y/n]"),"hint");
            check(shell.run("wechat","w8","wx@book:~$ y",now,now).startsWith("ok:"),"confirm prefix");
            check(shell.run("wechat","w8","y",now,now)==null,"replay");
            String ls=shell.run("local","","ls d",now,now);
            check(ls.contains("TIME")&&ls.contains("food")&&!ls.contains("华莱士"),"default table");
            check(shell.run("local","","ls d 。v",now,now).contains("餐饮  华莱士"),"verbose notes");
            check(shell.run("local","","o f 9.49 .y",now,now).startsWith("warn:"),"warn duplicate");
            check(shell.run("local","","ls .bad",now,now).contains("usage:"),"usage");
            check(shell.run("local","","pwd",now,now).contains("command not found"),"no shell");
            check(db.summary(Period.current(true,now)).size()==1,"no extra writes");
        }finally{
            Prefs.saveQuiet(pref,savedQuiet);
            SharedPreferences.Editor restore=pref.edit().putString(Pace.KEY,savedMode);
            if(saved)restore.putBoolean(Pace.LEGACY,eco);else restore.remove(Pace.LEGACY);
            restore.commit();
        }
    }
    // Called inside the existing rolled-back test transaction.
    void calendar(Book book){
        java.time.LocalDate d=java.time.LocalDate.of(2026,12,31),next=d.plusDays(1);
        long midnight=time(d.atStartOfDay()),end=time(next.atStartOfDay());
        book.put(new Row("day-left",midnight-1,9900,OUT,0,"m"));
        book.put(new Row("day-start",midnight,3000,OUT,0,"m"));
        book.put(new Row("day-refund",midnight+5000,400,REFUND,0,"x"));
        book.put(new Row("day-transfer",end-2,7500,INTERNAL,17,"m"));
        book.put(new Row("day-income",end-1,2000,IN,15,"m"));
        book.put(new Row("day-right",end,8800,OUT,0,"m"));
        android.database.sqlite.SQLiteDatabase db=book.getWritableDatabase();
        db.execSQL("INSERT INTO study VALUES(?,?,?)",new Object[]{midnight,"测试科目",35});
        db.execSQL("INSERT INTO study VALUES(?,?,?)",new Object[]{end,"测试科目",10});
        db.execSQL("INSERT INTO jobs VALUES(?,?,?)",new Object[]{"测试公司","待复盘",end-1});
        long id=DayBook.save(book,0,"  整理记录  ",d);
        long old=DayBook.save(book,0,"未完成",d.minusDays(1));
        long future=DayBook.save(book,0,"下月复练",next);
        DayBook page=new DayBook(book,d,d);
        check(page.entries.size()==4&&page.totals.net()==2600&&page.totals.balance()==-600,"day totals");
        check(page.entries.get(0).at==end-1&&page.entries.get(3).at==midnight,"half open day");
        check(page.minutes==35&&page.activity.size()==2,"daily activities");
        check(page.tasks.size()==2&&page.late==1&&page.tasks.get(0).id==old,"overdue");
        check(page.tasks.get(1).title.equals("整理记录"),"trim title");
        check(DayBook.upcoming(book,d).get(0).id==future,"upcoming across year");
        DayBook.complete(book,old,true);
        check(new DayBook(book,d,d).tasks.size()==1,"closed late task no longer overdue");
        DayBook.complete(book,id,true);
        check(new DayBook(book,d,d).completed==1,"done");
        DayBook.complete(book,id,false);
        DayBook.save(book,id,"已改期",next);
        check(new DayBook(book,d,d).tasks.isEmpty(),"move out");
        DayBook tomorrow=new DayBook(book,next,d);
        check(tomorrow.tasks.size()==2&&tomorrow.completed==0&&tomorrow.tasks.get(0).id==id,"move in and reopen");
        DayBook.remove(book,id);
        check(new DayBook(book,next,d).tasks.size()==1,"delete by id");
        boolean rejected=false;
        try{DayBook.save(book,0,"   ",d);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"blank task");
        for(String name:new String[]{"job","interview","note","study"}){
            Intent i=DayPanel.module("https://fixture.test.chatgpt.site",name);
            check(Intent.ACTION_VIEW.equals(i.getAction())&&i.getData().toString().equals("https://fixture.test.chatgpt.site/#"+name)&&i.getExtras()==null,"web destination only");
        }
        rejected=false;
        try{DayPanel.module("https://fixture.test.chatgpt.site.example.org","job");}
        catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"reject foreign site");
        book.wipe();
        check(new DayBook(book,next,d).tasks.size()==1,"ledger wipe leaves deadlines intact");
        db.delete("study","subject=?",new String[]{"测试科目"});
        db.delete("jobs","name=?",new String[]{"测试公司"});
        db.delete("deadlines",null,null);
    }
}
