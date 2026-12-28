package io.qyh.wxbook;
import static io.qyh.wxbook.Ledger.*;
import java.time.LocalDateTime;
import java.io.*;
import java.util.zip.*;
public class Check {
    static int n;
    static void check(boolean result,String message){
        if(!result)throw new AssertionError(message);
        n++;
    }
    static long at(String s){return time(LocalDateTime.parse(s));}
    static Parse msg(String body){return notice("微信支付",body,1000,"test");}
    public static void main(String...args)throws Exception{
        check(fen("￥1,045.42")==104542,"fen");
        check(fmt(-4530).equals("-45.30"),"negative");
        check(!notice("普通联系人","支付成功 ¥54.00",1,"").relevant,"private chat");
        check(!msg("支付失败 ￥28.50").relevant,"failed");
        check(msg("支付凭证").relevant&&msg("支付凭证").row==null,"masked");
        check(msg("已支付￥12.00，优惠1.00元").row==null,"two amounts");
        check(msg("支付凭证  茶百道  ¥14.00").row.cat==1,"drink");
        check(msg("支付成功，商户食堂，支付金额：21.5元").row.amt==2150,"canteen");
        check(msg("退款成功：￥5.00").row.kind==REFUND,"refund");
        check(msg("已收款，2.35元").row.kind==IN,"income");
        check(msg("零钱提现成功，￥50.00").row.kind==INTERNAL,"transfer");
        check(msg("微信支付收款到账12.50元").row.kind==IN,"sale");
        check(!msg("请付款：￥1.00").relevant,"request");
        check(notice("微信","微信支付：成功支付￥9.00",1,"").row.kind==OUT,"banner");
        check(msg("支付凭证 ¥1.011").row==null,"bad fraction");
        long cut=at("2026-12-27T22:00");
        Period w=Period.current(false,cut-1);
        check(w.to==cut&&w.from==at("2026-12-20T22:00"),"Sunday week");
        check(Period.current(false,cut).from==cut,"Sunday no gap");
        check(Period.next(false,cut).due==at("2027-01-03T22:00"),"next year");
        long first=at("2027-01-01T08:00");
        Period m=Period.next(true,first-1);
        check(m.due==first&&m.from==at("2026-12-01T00:00")&&m.to==at("2027-01-01T00:00"),"closing delay");
        check(Period.next(true,first).due==at("2027-02-01T08:00"),"next month");
        check(Period.next(true,at("2028-02-28T23:59")).to==at("2028-03-01T00:00"),"leap");
        check(new Summary().detail(w,cut).contains("不能据此判断"),"no data");
        for(String file:args){
            WeChatFile f=WeChatFile.read(new FileInputStream(file));
            check(f.rows.size()==7&&f.invalid==0&&f.ignored==1,"row count "+file);
            Summary a=new Summary();
            for(Row r:f.rows)a.add(r);
            check(a.sum[IN]==120000,"income");
            check(a.cats[1]==2800,"two purchases");
            check(a.sum[OUT]==5470,"expense");
            check(a.sum[REFUND]==500,"refund sum");
            check(a.sum[INTERNAL]==12000,"internal");
            check(a.net()==4970&&a.balance()==115030,"net");
            check(f.rows.get(6).at==at("2025-12-21T14:08:32"),"Excel serial");
            String data=a.detail(w,cut);
            check(!data.contains("茶百道")&&!data.contains("test1")&&!data.contains("家人"),"privacy");
        }
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(b)){
            z.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            z.write("<!DOCTYPE doc><doc/>".getBytes("UTF-8"));z.closeEntry();
        }
        try{WeChatFile.read(new ByteArrayInputStream(b.toByteArray()));throw new AssertionError("DTD");}catch(IOException ok){n++;}
        System.out.println("PASS: "+n+" assertions.");
    }
}
