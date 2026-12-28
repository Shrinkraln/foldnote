package io.qyh.wxbook;

import java.util.*;
import static io.qyh.wxbook.Ledger.*;

/** The numeric IDs are persistent, including the first eleven from 1.1. Append only. */
final class Types {
    static final int OTHER=9;
    static final String[] ACTION={"out","in","ref","mv"};
    static final String[] SHORT={"o","i","r","m"};
    private static final int BUY=(1<<OUT)|(1<<REFUND),EARN=1<<IN,MOVE=1<<INTERNAL;
    static final class Cat {
        final String code,alias,zh,match;
        final int mask;
        Cat(String code,String alias,String zh,int mask,String match){
            this.code=code;this.alias=alias;this.zh=zh;this.mask=mask;this.match=match;
        }
        boolean allows(int kind){return kind>=0&&kind<4&&(mask&(1<<kind))!=0;}
        String key(){return alias.isEmpty()?code:code+"/"+alias;}
        String label(){return zh+" · "+code;}
    }
    static final Cat[] ALL={
        new Cat("food","f","餐饮",BUY,"华莱士|食堂|外卖|饭|餐|美团|小吃|面馆|汉堡|火锅|肯德基|麦当劳|烧烤|麻辣烫|食府|饿了么|沙县|兰州拉面|必胜客"),
        new Cat("drink","d","饮品",BUY,"茶百道|瑞幸|奶茶|蜜雪|星巴克|霸王茶姬|库迪|喜茶|饮品|茶饮|饮料|脉动"),
        new Cat("shop","s","购物",BUY,"商城|超市|便利店|拼多多|京东|淘宝|零食|百货|买菜|果蔬|商贸|商店|购物"),
        new Cat("trans","t","交通",BUY,"地铁|公交|打车|滴滴|单车|出行|铁路|12306|停车|加油|客运|出租车|车费|交通"),
        new Cat("life","l","生活",BUY,"水费|电费|话费|电信|中国移动|中国联通|宽带|洗衣|理发|快递|日用"),
        new Cat("edu","e","学习",BUY,"教材|书店|考试|学费|打印|复印|文具|网课|教育|课程|学习|资料费|考研"),
        new Cat("fun","","娱乐",BUY,"视频|游戏|电影|音乐|网吧|腾讯充值|哔哩哔哩|演出|娱乐"),
        new Cat("med","","医疗",BUY,"医院|药房|药店|门诊|医疗|诊所|挂号|看病|买药"),
        new Cat("gift","","转账红包",BUY|EARN,"转账|红包|群收款|礼金|随礼"),
        new Cat("other","x","其他",BUY|EARN|MOVE,""),
        new Cat("coffee","c","咖啡",BUY,"(?i)咖啡|美式|拿铁|澳白|卡布奇诺|espresso|coffee|latte"),
        new Cat("rent","","住房",BUY,"房租|租金|住宿费|宿舍费|住房"),
        new Cat("sub","","订阅",BUY,"订阅|续费会员|会员费|连续包[月年季]|视频会员|会员续费"),
        new Cat("salary","pay","工资",EARN,"工资|薪水|薪资|实习薪酬|实习津贴"),
        new Cat("allow","","生活费",EARN,"生活费|家用"),
        new Cat("part","","兼职",EARN,"兼职|家教|稿酬|劳务费"),
        new Cat("award","","奖助金",EARN,"奖学金|助学金|奖助金|竞赛奖金"),
        new Cat("topup","","充值",MOVE,"零钱充值|银行卡转入|^充值$"),
        new Cat("cash","","提现",MOVE,"提现"),
        new Cat("repay","","还款",MOVE,"还信用卡|信用卡还款|还款"),
        new Cat("save","","理财划转",MOVE,"零钱通|理财通|理财划转")
    };
    static final int[] PRIORITY={10,12,11,1,0,5,7,3,4,6,2,16,15,13,14,17,18,19,20,8};
    static int kind(String code){
        for(int k=0;k<4;k++)if(ACTION[k].equalsIgnoreCase(code)||SHORT[k].equalsIgnoreCase(code))return k;
        return -1;
    }
    static int lookup(String token){
        if(token==null||token.isEmpty())return -1;
        for(int n=0;n<ALL.length;n++){
            Cat c=ALL[n];
            if(c.code.equalsIgnoreCase(token)||c.alias.equalsIgnoreCase(token))return n;
        }
        return -1;
    }
    static int norm(int kind,int id){
        return id>=0&&id<ALL.length&&ALL[id].allows(kind)?id:OTHER;
    }
    static String[] expenseNames(){
        String[] names=new String[13];
        for(int i=0;i<names.length;i++)names[i]=ALL[i].zh;
        return names;
    }
    static int infer(int kind,String text){
        for(int i:PRIORITY)if(ALL[i].allows(kind)&&
            (text.equals(ALL[i].zh)||has(text,ALL[i].match)))return i;
        return OTHER;
    }
    static int[] ids(int kind){
        int[] ids=new int[ALL.length];int count=0;
        for(int i=0;i<ALL.length;i++)if(i!=OTHER&&ALL[i].allows(kind))ids[count++]=i;
        ids[count++]=OTHER;return Arrays.copyOf(ids,count);
    }
    static String names(int kind){
        StringBuilder text=new StringBuilder("# "+ACTION[kind]+"/"+SHORT[kind]+"  "+KINDS[kind]+"\nCODE       NAME");
        for(int i:ids(kind))text.append("\n").append(Terminal.padded(ALL[i].key(),11)).append(ALL[i].zh);
        return text.toString();
    }
    static String catalog(){
        return names(OUT)+"\n# ref/r  退款沿用原支出分类\n\n"+names(IN)+"\n\n"+names(INTERNAL)
            +"\n\n# 转给他人用 out gift，自己的账户间用 mv。";
    }
    static String label(int kind,int category){
        return KINDS[kind]+" · "+ALL[norm(kind,category)].zh;
    }
}
