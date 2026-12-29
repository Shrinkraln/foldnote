package io.qyh.wxbook;

import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.util.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;

/** Native public client. The system browser owns login. No client secret or mailbox password. */
final class Outlook {
    static final String LOGIN="https://login.microsoftonline.com/consumers/oauth2/v2.0/";
    static final String GRAPH="https://graph.microsoft.com/v1.0/me";
    static final String SCOPE="offline_access https://graph.microsoft.com/User.Read https://graph.microsoft.com/Mail.Send";
    // Local binding to the requested primary Outlook address. No plaintext email is embedded.
    static final String UNSET="此构建未配置本人邮箱，Outlook 自寄已关闭。";
    static boolean configured(){return !OutlookTarget.DIGEST.isEmpty();}
    static final class Problem extends Exception{
        final boolean retry,unknown;
        Problem(String reason,boolean retry,boolean unknown){super(reason);this.retry=retry;this.unknown=unknown;}
        Problem(String reason){this(reason,false,false);}
    }
    @SuppressWarnings("deprecation")
    static String signature(Context c)throws Exception{
        byte[] cert=c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNATURES).signatures[0].toByteArray();
        return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(cert));
    }
    static String redirect(Context c)throws Exception{return "msauth://"+c.getPackageName()+"/"+Uri.encode(signature(c));}
    static String b64(byte[] bytes){return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
    static String random(){byte[] b=new byte[40];new SecureRandom().nextBytes(b);return b64(b);}
    static String form(String...pairs)throws Exception{
        StringBuilder s=new StringBuilder();
        for(int i=0;i<pairs.length;i+=2){if(i>0)s.append('&');s.append(pairs[i]).append('=').append(URLEncoder.encode(pairs[i+1],"UTF-8"));}
        return s.toString();
    }
    static Uri start(Context c,String id)throws Exception{
        if(!configured())throw new Problem(UNSET);
        if(!id.matches("(?i)[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}"))throw new Problem("请粘贴完整的应用程序（客户端）ID");
        String state=random(),verifier=random();
        String challenge=b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        JSONObject saved=new JSONObject().put("id",id).put("time",System.currentTimeMillis()).put("state",state).put("pkce",verifier);
        if(!Prefs.of(c).edit().putString("pending",Prefs.wrap(saved.toString())).commit())throw new Problem("无法在本机安全保存登录状态");
        return Uri.parse(LOGIN+"authorize?"+form("client_id",id,"response_type","code","response_mode","query","redirect_uri",redirect(c),
            "scope",SCOPE,"state",state,"code_challenge",challenge,"code_challenge_method","S256","prompt","select_account"));
    }
    static synchronized void finish(Context c,Uri data)throws Exception{
        SharedPreferences p=Prefs.of(c);
        if(!p.contains("pending")||!data.isHierarchical()||!"msauth".equals(data.getScheme())||!c.getPackageName().equals(data.getAuthority())||
            !("/"+signature(c)).equals(data.getPath()))throw new Problem("请从应用内重新发起授权");
        JSONObject tmp=new JSONObject(Prefs.open(p.getString("pending","")));
        if(!tmp.getString("state").equals(data.getQueryParameter("state")))throw new Problem("授权会话不一致，已取消");
        p.edit().remove("pending").commit();
        long age=System.currentTimeMillis()-tmp.getLong("time");
        if(age<0||age>900000)throw new Problem("授权已过期，请重新登录");
        String code=data.getQueryParameter("code");
        if(code==null||code.length()>16000)throw new Problem("授权未完成，请检查微软应用的权限与平台设置");
        String id=tmp.getString("id");
        JSONObject tokens=http(LOGIN+"token",form("grant_type","authorization_code","client_id",id,"code",code,
            "redirect_uri",redirect(c),"code_verifier",tmp.getString("pkce"),"scope",SCOPE),null);
        String address=verify(tokens.getString("access_token"));
        if(!tokens.has("refresh_token"))throw new Problem("未获得离线授权，请重新登录");
        if(!p.edit().putString("client",id).putString("account",address).putString("refresh",Prefs.wrap(tokens.getString("refresh_token")))
            .remove("authInvalid").remove("issue").commit())throw new Problem("保存失败，请检查存储空间");
    }
    static boolean isOwner(String address){return configured()&&OutlookTarget.DIGEST.equals(Ledger.hash(address.trim().toLowerCase(Locale.ROOT)));}
    static String verify(String access)throws Exception{
        JSONObject who=http(GRAPH+"?$select=mail,userPrincipalName",null,access);
        String mail=who.isNull("mail")?"":who.optString("mail","").trim().toLowerCase(Locale.ROOT);
        if(mail.isEmpty())mail=who.optString("userPrincipalName","").trim().toLowerCase(Locale.ROOT);
        if(!isOwner(mail))throw new Problem("登录账号与原 Outlook 主地址不符，已停止绑定");
        return mail;
    }
    private static JSONObject http(String url,String body,String bearer)throws Exception{
        boolean sending=url.equals(GRAPH+"/sendMail");
        HttpsURLConnection h=(HttpsURLConnection)new URL(url).openConnection();
        boolean started=false;
        try{
            h.setInstanceFollowRedirects(false);h.setUseCaches(false);h.setConnectTimeout(15000);h.setReadTimeout(20000);
            if(bearer!=null)h.setRequestProperty("Authorization","Bearer "+bearer);
            if(body!=null){
                h.setRequestMethod("POST");h.setDoOutput(true);
                h.setRequestProperty("Content-Type",sending?"application/json; charset=UTF-8":"application/x-www-form-urlencoded");
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);h.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=h.getOutputStream()){started=true;out.write(bytes);}
            }
            int status=h.getResponseCode();
            if(sending&&status==202)return new JSONObject();
            if(status==429||status>=500)throw new Problem("微软服务暂不可用（"+status+"）",true,false);
            if(status==403)throw new Problem("请检查 Microsoft Graph 委托权限并重新登录");
            if(status==400||status==401)throw new Problem("授权未生效或已过期（"+status+"），请检查应用配置并重新登录");
            if(status!=200||sending)throw new Problem("微软请求失败（"+status+"）");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[4096];
            try(InputStream in=h.getInputStream()){
                for(int n;(n=in.read(buf))!=-1;){if(bytes.size()>256*1024)throw new IOException();bytes.write(buf,0,n);}
            }
            return new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
        }catch(IOException e){
            if(sending&&started)throw new Problem("提交状态未知，请先核对已发送邮件",false,true);
            throw new Problem("网络不可用，请稍后再试",true,false);
        }finally{h.disconnect();}
    }
    static String card(String title,String report){
        String safe=report.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\n","<br>");
        return "<div style='background:#eff5f2;padding:18px;font:15px/1.85 sans-serif;color:#163c33'><div style='max-width:540px;margin:auto;background:white;border-radius:16px;overflow:hidden'>"+
            "<div style='background:#13483c;color:#e7f7ee;padding:22px 24px'><div style='letter-spacing:3px;font-size:12px'>收支小记 · 微信</div><b style='font-size:23px'>"+title+"</b></div>"+
            "<div style='padding:24px'>"+safe+"</div><div style='padding:0 24px 22px;color:#527569;font-size:12px'>仅发送给本人 · 人民币 / 北京时间</div></div></div>";
    }
    static synchronized void send(Context c,String subject,String report,boolean auto)throws Exception{
        SharedPreferences p=Prefs.of(c);
        if(auto&&!Timer.enabled(c))throw new Problem("自动寄送已关闭");
        if(!configured())throw new Problem(UNSET);
        if(!p.contains("refresh"))throw new Problem("请先登录 Outlook");
        if(!isOwner(p.getString("account","")))throw new Problem("授权邮箱与当前构建不符，请重新授权");
        String token=Prefs.open(p.getString("refresh",""));
        JSONObject t=http(LOGIN+"token",form("client_id",p.getString("client",""),"refresh_token",token,"grant_type","refresh_token","scope",SCOPE),null);
        if(t.has("refresh_token")&&!p.edit().putString("refresh",Prefs.wrap(t.getString("refresh_token"))).commit())throw new Problem("本机未能保存新授权");
        String access=t.getString("access_token"),address=verify(access);
        if(!address.equals(p.getString("account","")))throw new Problem("账号不一致，已停止发信");
        JSONObject message=new JSONObject().put("subject",subject)
            .put("body",new JSONObject().put("contentType","HTML").put("content",card(subject,report)))
            .put("toRecipients",new JSONArray().put(new JSONObject().put("emailAddress",new JSONObject().put("address",address))));
        if(auto&&!Timer.enabled(c))throw new Problem("自动寄送已关闭");
        http(GRAPH+"/sendMail",new JSONObject().put("message",message).put("saveToSentItems",true).toString(),access);
        p.edit().putString("lastMail",Ledger.date(System.currentTimeMillis(),"MM-dd HH:mm")+" · "+subject+" 已提交").remove("issue").remove("authInvalid").commit();
    }
    static String reason(Exception e){return e instanceof Problem?e.getMessage():"操作未完成，请检查网络或重新授权";}
}
