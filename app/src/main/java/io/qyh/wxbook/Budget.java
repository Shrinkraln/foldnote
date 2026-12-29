package io.qyh.wxbook;

import java.time.LocalDate;
import java.util.*;
import static io.qyh.wxbook.Ledger.*;

/** One calendar month. All amounts, including daily allowances, are integer fen. */
final class Budget {
    static final int TOTAL=-1;
    static final long READ=-1, OFF=0;
    static final String USAGE="usage: bud [AMT|off] [.c CAT]\n       bud [m|lm] [.c CAT]\nhint: man bud";
    static final String MAN="usage: bud [AMT|off] [.c CAT]\n"+
        "  bud            本月全部预算\n  bud lm         上月预算\n"+
        "  bud 1800       月总预算 1800 元\n  bud .c c 200   咖啡月预算 200 元\n"+
        "  bud .c c       只看咖啡\n  bud .c c off   关闭咖啡预算\n  bud off        只关闭总预算\n"+
        "# 保存后当月生效，逐月沿用，过去月份不变\n"+
        "# 净支出 = 支出 − 当月到账退款，含通知预记\n# 总额与分类独立，日均可用包含今天";
    static void parse(Cli request,List<String> args,long sent,long now){
        String action=null;
        for(int i=0;i<args.size();i++){
            String token=args.get(i);
            if(token.equals(".c")||token.equals(".cat")){
                if(request.cat!=TOTAL||++i>=args.size())throw new Cli.Bad(USAGE);
                int id=Types.lookup(args.get(i));
                if(id<0||!Types.ALL[id].allows(OUT))throw new Cli.Bad("预算只支持支出分类\nhint: cat out");
                request.cat=id;
            }else{
                if(action!=null||Cli.option(token))throw new Cli.Bad(USAGE);
                action=token.toLowerCase(Locale.ROOT);
            }
        }
        Period month=Period.current(true,now);
        request.amount=READ;
        if("lm".equals(action))month=month.plus(-1);
        else if(action!=null&&!"m".equals(action)){
            if(sent<now-600000||sent>now+60000||sent<month.from||sent>=month.to)
                throw new Cli.Bad("消息已过期或跨月，预算未修改。请重发。");
            request.amount=action.equals("off")?OFF:amount(action);
        }
        request.from=month.from;request.to=month.to;
    }
    static long amount(String input){
        String raw=input.trim().replace('。','.').replace('．','.');
        if(!raw.matches("[0-9]{1,8}(?:[.][0-9]{1,2})?"))
            throw new Cli.Bad("预算金额需为正数，最多 8 位整数、2 位小数\nhint: bud 1800");
        long value=fen(raw);
        if(value==0)throw new Cli.Bad("预算需大于 0，关闭请用 off");
        return value;
    }
    static String label(int cat){return cat==TOTAL?"总预算":Types.ALL[cat].zh;}
    static final class Line {
        final int cat;
        final long limit;
        long used;
        Line(int id,long cap){cat=id;limit=cap;}
        long left(){return limit-used;}
        long daily(int days){return days<=0?0:Math.max(0,left())/days;}
        String balance(){return left()<0?"超出 ¥"+fmt(-left()):left()==0?"已用完":"剩余 ¥"+fmt(left());}
        int level(){return used>=limit?2:used*5>=limit*4?1:0;}
        float progress(){return Math.max(0f,Math.min(1f,used/(float)limit));}
        String use(){return "净支出 ¥"+fmt(used)+" / ¥"+fmt(limit);}
    }
    final Period month;
    final int days;
    final Map<Integer,Line> lines=new TreeMap<>();
    Budget(Period p,long now){
        if(!p.month)throw new IllegalArgumentException("monthly period required");
        month=p;
        LocalDate today=local(now).toLocalDate();
        days=(now>=p.from&&now<p.to)?today.lengthOfMonth()-today.getDayOfMonth()+1:0;
    }
    void add(int kind,int cat,long cents){
        if(kind!=OUT&&kind!=REFUND)return;
        long signed=kind==OUT?cents:-cents;
        Line total=lines.get(TOTAL),part=lines.get(Types.norm(kind,cat));
        if(total!=null)total.used+=signed;
        if(part!=null)part.used+=signed;
    }
    String describe(int filter){
        StringBuilder out=new StringBuilder("# bud  ").append(date(month.from,"yyyy-MM"));
        if(days>0)out.append("  剩 ").append(days).append(" 天（含今天）");
        if(lines.isEmpty()||(filter!=TOTAL&&!lines.containsKey(filter))){
            out.append("\n# ").append(filter==TOTAL?"本月":label(filter)).append("未设预算");
            if(days>0)out.append(filter==TOTAL?"\nhint: bud 1800 | bud .c c 200":"\nhint: bud .c "+Types.ALL[filter].code+" 200");
            return out.toString();
        }
        for(Line line:lines.values()){
            if(filter!=TOTAL&&filter!=line.cat)continue;
            out.append("\n").append(label(line.cat)).append("  ").append(line.balance());
            out.append("\n  ").append(line.use());
            if(days>0&&line.left()>0)out.append("\n  日均可用 ¥").append(fmt(line.daily(days)));
        }
        return out.toString();
    }
    String receipt(Set<Integer> affected){
        StringBuilder out=new StringBuilder();
        for(Line line:lines.values()){
            if(line.cat!=TOTAL&&!affected.contains(line.cat))continue;
            out.append("\n").append(line.level()==2?"warn: ":"# ").append("本月")
                .append(label(line.cat)).append("  ").append(line.balance());
        }
        return out.toString();
    }
}
