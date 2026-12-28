package io.qyh.wxbook;

import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.time.*;
import java.time.format.*;
import java.math.BigDecimal;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;
import static io.qyh.wxbook.Ledger.*;

/** Bounded OOXML import. Neither original cells nor payee names are written to the ledger. */
final class WeChatFile {
    final List<Row> rows=new ArrayList<>();
    int ignored,invalid;
    private final List<String> strings=new ArrayList<>();
    private final Map<String,Integer> columns=new HashMap<>();
    private final Set<String> seen=new HashSet<>();
    static final int LIMIT=16*1024*1024;
    private long scanned;
    static WeChatFile read(InputStream input)throws Exception{
        if(input==null)throw new IOException();
        WeChatFile f=new WeChatFile();
        Map<String,byte[]> parts=new HashMap<>();
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(input))){
            int count=0;ZipEntry e;byte[] buf=new byte[8192];
            while((e=zip.getNextEntry())!=null){
                if(++count>450)throw new IOException();
                String name=e.getName();
                boolean needed=name.equals("xl/sharedStrings.xml")||name.matches("xl/worksheets/sheet[0-9]+\\.xml");
                ByteArrayOutputStream out=needed?new ByteArrayOutputStream():null;
                for(int n;(n=zip.read(buf))!=-1;){
                    f.scanned+=n;if(f.scanned>32L*1024*1024)throw new IOException();
                    if(needed){out.write(buf,0,n);if(out.size()>LIMIT)throw new IOException();}
                }
                if(needed)parts.put(name,out.toByteArray());
            }
        }
        if(parts.containsKey("xl/sharedStrings.xml"))f.parse(parts.remove("xl/sharedStrings.xml"),true);
        for(String name:new TreeSet<>(parts.keySet())){
            f.parse(parts.get(name),false);
            if(!f.columns.isEmpty())break;
        }
        f.strings.clear();if(f.columns.isEmpty()||f.rows.isEmpty())throw new IOException();
        return f;
    }
    private void parse(byte[] data,boolean shared)throws Exception{
        String head=new String(data,StandardCharsets.UTF_8);
        if(head.indexOf(0)>=0||head.contains("<!DOCTYPE")||head.contains("<!ENTITY"))throw new IOException();
        SAXParserFactory factory=SAXParserFactory.newInstance();factory.setNamespaceAware(true);
        XMLReader parser=factory.newSAXParser().getXMLReader();
        try{parser.setFeature("http://xml.org/sax/features/external-general-entities",false);}catch(SAXException ignored){}
        try{parser.setFeature("http://xml.org/sax/features/external-parameter-entities",false);}catch(SAXException ignored){}
        parser.setEntityResolver((a,b)->{throw new SAXException("external content");});
        parser.setContentHandler(new DefaultHandler(){
            final Map<Integer,String> cells=new HashMap<>();StringBuilder val=new StringBuilder();
            boolean text=false;String type;int column=-1,depth=0;
            public void startElement(String uri,String local,String q,Attributes a)throws SAXException{
                if(++depth>60)throw new SAXException();
                if("row".equals(local)){cells.clear();column=-1;}
                if("si".equals(local)||"c".equals(local))val.setLength(0);
                if("c".equals(local)){
                    type=a.getValue("t");String r=a.getValue("r");int v=0;
                    if(r!=null)for(int i=0;i<r.length()&&Character.isLetter(r.charAt(i));i++)v=v*26+r.charAt(i)-64;
                    column=v>0?v-1:column+1;
                }
                if("t".equals(local)||"v".equals(local))text=true;
            }
            public void characters(char[] c,int s,int n)throws SAXException{
                if(text){if(val.length()+n>24000)throw new SAXException();val.append(c,s,n);}
            }
            public void endElement(String uri,String local,String q)throws SAXException{
                depth--;
                if("v".equals(local)||"t".equals(local))text=false;
                if(shared&&"si".equals(local)){if(strings.size()>120000)throw new SAXException();strings.add(val.toString());}
                if(!shared&&"c".equals(local)){
                    String v=val.toString().trim();
                    if("s".equals(type)&&!v.isEmpty())v=strings.get(Integer.parseInt(v));
                    cells.put(column,v.trim());
                }
                if(!shared&&"row".equals(local)){if(rows.size()>40000)throw new SAXException();accept(cells);}
            }
        });
        parser.parse(new InputSource(new StringReader(head)));
    }
    private String get(Map<Integer,String> cells,String field){String s=cells.get(columns.get(field));return s==null?"":s.trim();}
    private long dateValue(String v){
        if(v.matches("[0-9]{5}(\\.[0-9]+)?")){
            long sec=Math.round(Double.parseDouble(v)*86400.0);
            return time(LocalDate.of(1899,12,30).atStartOfDay().plusSeconds(sec));
        }
        String raw=v.replace('/','-').replace('T',' ').replaceAll("\\.[0-9]+$","").trim();
        return time(LocalDateTime.parse(raw,DateTimeFormatter.ofPattern("uuuu-M-d H:mm[:ss]").withResolverStyle(ResolverStyle.STRICT)));
    }
    void accept(Map<Integer,String> cells){
        if(columns.isEmpty()){
            Map<String,Integer> header=new HashMap<>();
            for(Map.Entry<Integer,String> me:cells.entrySet()){
                String field=me.getValue().replaceAll("[\\s\\uFEFF]","").replace('（','(').replace('）',')');
                if(field.startsWith("金额"))field="金额";
                if(field.equals("收支类型")||field.equals("收支"))field="收/支";
                if(field.equals("交易状态"))field="当前状态";
                header.put(field,me.getKey());
            }
            if(header.keySet().containsAll(Arrays.asList("交易时间","收/支","金额","交易类型","交易单号","当前状态","交易对方")))columns.putAll(header);
            return;
        }
        String ts=get(cells,"交易时间"),type=get(cells,"交易类型"),dir=get(cells,"收/支"),state=get(cells,"当前状态");
        if(ts.isEmpty()&&get(cells,"金额").isEmpty())return;
        String ref=get(cells,"交易单号").replaceAll("[\\s']","");
        if(has(state,"失败|已关闭|已取消|已撤销|已过期|待付款|待收款|对方未收|未支付|待入账|处理中|退款中|已拒收|待对方确认")){ignored++;return;}
        try{
            long t=dateValue(ts);
            if(t<1262304000000L||t>System.currentTimeMillis()+86400000L)throw new IllegalArgumentException();
            long a=fen(get(cells,"金额"));
            if(a==0){ignored++;return;}
            int k;
            if(has(type,"零钱充值|零钱提现|提现到银行卡|零钱通转入|零钱通转出|信用卡还款|理财通|银行卡转入|^充值$|^提现$"))k=INTERNAL;
            else if(has(type,"退款|退还|退回")&&!dir.equals("支出"))k=REFUND;
            else if(dir.equals("支出"))k=OUT;
            else if(dir.equals("收入"))k=IN;
            else if(dir.equals("/")||dir.equals("中性交易")||dir.equals("不计收支")||dir.equals("其他")){
                if(has(state,"退款成功|已退还")&&has(type,"退"))k=REFUND;
                else {ignored++;return;}
            }else throw new IllegalArgumentException();
            String info=type+" "+get(cells,"交易对方")+" "+get(cells,"商品")+" "+get(cells,"商品说明");
            String uid=ref.isEmpty()||ref.equals("/")?t+"|"+a+"|"+info:ref;
            String id="x"+hash(uid+"|"+k);
            if(!seen.add(id)){ignored++;return;}
            rows.add(new Row(id,t,a,k,Types.infer(k,info),"x"));
        }catch(Exception e){invalid++;}
    }
}
