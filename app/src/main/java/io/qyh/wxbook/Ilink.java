package io.qyh.wxbook;

import android.graphics.Bitmap;
import android.net.Uri;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static io.qyh.wxbook.Ledger.*;

/** Text-only self binding. Only the documented Weixin API receives bot authorization. */
final class Ilink {
    static final String FIRST="https://ilinkai.weixin.qq.com", API="/ilink/bot/";
    static final SecureRandom RAND=new SecureRandom();
    static String origin(String base)throws Exception{
        URI u=new URI(base);
        String host=u.getHost();
        if(!"https".equals(u.getScheme())||host==null||u.getUserInfo()!=null||u.getPort()!=-1||
          u.getQuery()!=null||u.getFragment()!=null||!(u.getRawPath().isEmpty()||"/".equals(u.getRawPath()))||
          !(host.endsWith(".weixin.qq.com")||host.endsWith(".wechat.com")))throw new IOException();
        return "https://"+host;
    }
    static final class Failure extends IOException{
        final int code;
        Failure(int v){code=v;}
    }
    static byte[] read(InputStream source,int limit)throws IOException{
        try(InputStream input=source;ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=input.read(buf))!=-1){
                if(bytes.size()+n>limit)throw new IOException();
                bytes.write(buf,0,n);
            }
            return bytes.toByteArray();
        }
    }
    static void post(HttpsURLConnection h,JSONObject body)throws Exception{
        byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
        h.setRequestMethod("POST");h.setDoOutput(true);
        h.setRequestProperty("Content-Type","application/json; charset=utf-8");
        h.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream out=h.getOutputStream()){out.write(bytes);}
    }
    volatile HttpsURLConnection active;
    volatile boolean closed;
    void close(){
        closed=true;HttpsURLConnection a=active;
        if(a!=null)new Thread(a::disconnect).start();
    }
    JSONObject call(String host,String path,String token,JSONObject payload,int timeout)throws Exception{
        if(closed)throw new InterruptedIOException();
        HttpsURLConnection h=(HttpsURLConnection)new URL(origin(host)+API+path).openConnection();active=h;
        try{
            if(closed)throw new InterruptedIOException();
            h.setConnectTimeout(12000);h.setReadTimeout(timeout);h.setInstanceFollowRedirects(false);h.setUseCaches(false);
            h.setRequestProperty("iLink-App-Id","bot");h.setRequestProperty("iLink-App-ClientVersion","196608");
            h.setRequestProperty("Accept","application/json");
            if(payload!=null){
                h.setRequestProperty("AuthorizationType","ilink_bot_token");
                String n=Long.toString(RAND.nextInt() & 0xffffffffL);
                h.setRequestProperty("X-WECHAT-UIN",Base64.getEncoder().encodeToString(n.getBytes(StandardCharsets.US_ASCII)));
                if(token!=null){
                    h.setRequestProperty("Authorization","Bearer "+token);
                    payload.put("base_info",new JSONObject().put("channel_version","3.0.0/foldnote-"+Terminal.VERSION).put("bot_agent","Foldnote/"+Terminal.VERSION));
                }
                post(h,payload);
            }
            int status=h.getResponseCode();
            if(status<200||status>=300)throw new Failure(status);
            String response=new String(read(h.getInputStream(),2*1024*1024),StandardCharsets.UTF_8);
            JSONObject r=new JSONObject(response);
            int ret=r.optInt("ret",0),err=r.optInt("errcode",0);
            if(ret!=0||err!=0)throw new Failure(ret==-14||err==-14?-14:ret!=0?ret:err);
            return r;
        }finally{active=null;h.disconnect();}
    }
    JSONObject qr()throws Exception{
        return call(FIRST,"get_bot_qrcode?bot_type=3",null,new JSONObject().put("local_token_list",new JSONArray()),15000);
    }
    JSONObject status(String host,String qr,String code)throws Exception{
        return call(host,"get_qrcode_status?qrcode="+Uri.encode(qr)+(code.isEmpty()?"":"&verify_code="+Uri.encode(code)),null,null,35000);
    }
    static Bitmap image(String content)throws Exception{
        if(content.isEmpty()||content.length()>2400)throw new IOException();
        BitMatrix matrix=new QRCodeWriter().encode(content,BarcodeFormat.QR_CODE,640,640,Collections.singletonMap(EncodeHintType.CHARACTER_SET,"UTF-8"));
        int w=matrix.getWidth(),h=matrix.getHeight();
        int[] pixels=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=matrix.get(x,y)?0xff000000:0xffffffff;
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
    }
    static String nonempty(JSONObject obj,String key)throws Exception{
        if(obj.isNull(key)||obj.getString(key).trim().isEmpty())throw new IOException();
        return obj.getString(key);
    }
    static JSONObject account(JSONObject info)throws Exception{
        String base=info.optString("baseurl","");
        return new JSONObject().put("origin",origin(base.isEmpty()?FIRST:base))
            .put("token",nonempty(info,"bot_token")).put("bot",nonempty(info,"ilink_bot_id"))
            .put("scanner",info.optString("ilink_user_id","")).put("since",System.currentTimeMillis());
    }
    void presence(JSONObject a,boolean start){
        try{call(a.getString("origin"),"msg/notify"+(start?"start":"stop"),a.getString("token"),new JSONObject(),5000);}
        catch(Exception ignored){} // Presence is informational, not the authorization check.
    }
    JSONObject updates(JSONObject a,String cursor,int timeout)throws Exception{
        return call(a.getString("origin"),"getupdates",a.getString("token"),new JSONObject().put("get_updates_buf",cursor),timeout);
    }
    static JSONObject makeReply(JSONObject in,String text,String eid)throws Exception{
        JSONObject message=new JSONObject().put("from_user_id","").put("to_user_id",nonempty(in,"from_user_id"))
            .put("client_id","shouzhi-"+eid.substring(0,32)).put("message_type",2).put("message_state",2)
            .put("item_list",new JSONArray().put(new JSONObject().put("type",1).put("text_item",new JSONObject().put("text",text))));
        if(!in.optString("context_token","").isEmpty())message.put("context_token",in.getString("context_token"));
        return new JSONObject().put("msg",message);
    }
    void send(JSONObject a,JSONObject in,String text,String eid)throws Exception{
        call(a.getString("origin"),"sendmessage",a.getString("token"),makeReply(in,text,eid),15000);
    }
    static boolean direct(JSONObject in){
        return in.optInt("message_type",0)==1 && in.optLong("delete_time_ms",0)==0 &&
            !in.isNull("from_user_id") && !in.optString("from_user_id","").trim().isEmpty() &&
            (in.isNull("group_id")||in.optString("group_id","").isEmpty()) && (in.isNull("room_id")||in.optString("room_id","").isEmpty()) &&
            !in.optString("from_user_id","").contains("@chatroom");
    }
    static String request(JSONObject in){
        JSONArray list=in.optJSONArray("item_list");
        if(list==null||list.length()!=1)return "";
        JSONObject item=list.optJSONObject(0);
        if(item==null||item.optInt("type")!=1||item.optJSONObject("text_item")==null)return "";
        return item.optJSONObject("text_item").optString("text","").trim();
    }
    static String event(JSONObject in){
        return hash(in.optString("from_user_id")+"|"+in.optString("message_id")+"|"+
            in.optString("create_time_ms")+"|"+in.optString("client_id")+"|"+request(in));
    }
}
