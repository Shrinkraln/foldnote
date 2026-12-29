package io.qyh.wxbook;

import android.content.*;
import android.util.Xml;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;
import static io.qyh.wxbook.Ledger.*;

/** Optional read-only lookups. These endpoints have no access to the local database. */
final class PublicQueries {
    static final String AI="(?i)(?:总结一下|看看)?(?:今天的?)?\\s*AI\\s*(简报|日报|进展|新闻|更新)";
    static final String PROJECT="(?i)(?:查看|查一下|看看)?(?:我的)?(?:BMS|小车|ROS2)\\s*(?:项目)?(?:进度|提交|动态)";
    static final String MODEL="deskModelKey", ALIAS="shouzhi-ds";
    static boolean matches(String s){return s.matches(AI)||s.matches(PROJECT)||s.startsWith("问助手");}
    static String fetch(Context c,String s){
        try{
            if(s.startsWith("问助手"))return ask(c,s.substring(3).trim());
            if(s.matches(AI))return news();
            if(s.matches(PROJECT)){
                boolean bms=s.toUpperCase(Locale.ROOT).contains("BMS");
                String repo="Shrinkraln/"+(bms?"bms_learning":"Yahboom_Rover");
                String raw=readUrl("https://api.github.com/repos/"+repo+"/commits?per_page=3",null,null);
                return commits(raw,repo);
            }
        }catch(Exception ignored){}
        return s.startsWith("问助手")?"error: 模型未返回有效回答。请检查网络、服务余量和 API Key。未写入记录。":"error: 暂时无法读取公开信息，请检查网络、仓库可见性和访问频率。";
    }
    private static String readUrl(String dest,String bearer,JSONObject json)throws Exception{
        HttpsURLConnection h=(HttpsURLConnection)new URL(dest).openConnection();
        try{
            h.setConnectTimeout(11000);h.setReadTimeout(json==null?13000:40000);
            h.setInstanceFollowRedirects(false);h.setUseCaches(false);
            h.setRequestProperty("User-Agent","Foldnote/"+Terminal.VERSION+" Android");
            if(bearer!=null)h.setRequestProperty("Authorization","Bearer "+bearer);
            if(json!=null)Ilink.post(h,json);
            if(h.getResponseCode()!=200)throw new IOException();
            return new String(Ilink.read(h.getInputStream(),4_000_000),StandardCharsets.UTF_8);
        }finally{h.disconnect();}
    }
    static String ask(Context c,String q)throws Exception{
        SharedPreferences p=Prefs.of(c);
        if(!p.contains(MODEL))return "error: 可选问答未开启\n# 在「助手」配置 DeepSeek，记账无需模型";
        if(q.isEmpty()||q.length()>800)return "usage: 问助手 <1 至 800 字的问题>";
        if(has(q,"(?i)sk-[A-Za-z0-9_-]{10,}|验证码|登录密码|账号密码|银行卡号|授权码|配对\\s*\\d{8}"))return "error: 问题可能含有凭据，未发送。请去掉敏感信息。";
        String key=Prefs.open(p.getString(MODEL,""),ALIAS);
        JSONArray prompt=new JSONArray()
            .put(new JSONObject().put("role","system").put("content","请用中文简洁回答。你没有账本、消息、设备或操作权限。请勿声称你已执行任何操作。"))
            .put(new JSONObject().put("role","user").put("content",q));
        JSONObject data=new JSONObject().put("model","deepseek-flash").put("messages",prompt)
            .put("stream",false).put("max_tokens",900).put("thinking",new JSONObject().put("type","disabled"));
        String json=readUrl("https://api.deepseek.com/chat/completions",key,data);
        String answer=new JSONObject(json).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
        if(answer.isEmpty())throw new IOException();
        return "# DeepSeek  仅答疑\n| "+clip(answer,1250).replace("\n","\n| ");
    }
    static String clip(String s,int n){return s.length()>n?s.substring(0,n-1)+"…":s;}
    static String commits(String raw,String repo)throws Exception{
        JSONArray list=new JSONArray(raw);
        if(list.length()==0)throw new IOException();
        StringBuilder out=new StringBuilder("# git log  "+repo.substring(repo.lastIndexOf('/')+1)+"\nDATE   COMMIT   MESSAGE");
        for(int i=0;i<Math.min(3,list.length());i++){
            JSONObject item=list.getJSONObject(i),meta=item.getJSONObject("commit");
            long t=java.time.Instant.parse(meta.getJSONObject("committer").getString("date")).toEpochMilli();
            out.append("\n").append(date(t,"MM/dd")).append("  ").append(item.getString("sha").substring(0,7)).append("  ")
                .append(clip(meta.getString("message").split("\n")[0].trim(),80));
        }
        return out+"\nhttps://github.com/"+repo;
    }
    static String headlines(String xml,String name,String host)throws Exception{
        if(xml.contains("<!DOCTYPE")||xml.contains("<!ENTITY"))throw new IOException();
        XmlPullParser x=Xml.newPullParser();
        x.setInput(new StringReader(xml));
        String head="",link="",date="";
        int count=0;boolean inside=false;
        StringBuilder out=new StringBuilder(name);
        for(int e=x.getEventType();e!=XmlPullParser.END_DOCUMENT;e=x.next()){
            if(e==XmlPullParser.START_TAG){
                String k=x.getName();
                if(k.equals("item")){head="";link="";date="";inside=true;}
                else if(inside&&k.equals("title"))head=x.nextText().trim().replaceAll("\\s+"," ");
                else if(inside&&k.equals("link"))link=x.nextText().trim();
                else if(inside&&k.equals("pubDate"))date=x.nextText().trim();
            }else if(inside&&e==XmlPullParser.END_TAG&&x.getName().equals("item")){
                inside=false;
                if(!head.isEmpty()&&link.startsWith("https://"+host+"/")&&link.length()<175&&!date.isEmpty()){
                    try{
                        long at=ZonedDateTime.parse(date,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
                        out.append("\n").append(Ledger.date(at,"MM/dd")).append("  ").append(clip(head,86)).append("\n").append(link);
                        if(++count==2)break;
                    }catch(Exception ignored){}
                }
            }
        }
        if(count==0)throw new IOException();
        return out.toString();
    }
    static String news(){
        StringBuilder r=new StringBuilder("# AI 简报  官方动态\n# 按发布顺序，时间为 UTC+8");
        for(String[] x:new String[][]{{"OpenAI","openai.com","/news/rss.xml"},{"Hugging Face","huggingface.co","/blog/feed.xml"}}){
            r.append("\n\n");
            try{r.append(headlines(readUrl("https://"+x[1]+x[2],null,null),x[0],x[1]));}
            catch(Exception e){r.append(x[0]).append(" 暂时无法读取。");}
        }
        return r.toString();
    }
}
