package io.qyh.wxbook;

import java.time.LocalDateTime;
import java.util.Locale;

/** One local-only, half-open interval in the same Beijing clock as the ledger. */
final class QuietHours {
    static final String KEY="wxQuietHours";
    static final String USAGE="usage: power quiet [HHmm HHmm|off]";
    static final QuietHours OFF=new QuietHours(-1,-1);
    final int start,end;
    private QuietHours(int start,int end){this.start=start;this.end=end;}
    static QuietHours of(int from,int to){
        if(from<0||from>=1440||to<0||to>=1440||from==to)return OFF;
        return new QuietHours(from,to);
    }
    static QuietHours read(int value){
        return value<0?OFF:of(value/1440,value%1440);
    }
    int value(){return enabled()?start*1440+end:-1;}
    boolean enabled(){return start>=0;}
    static int minute(String input){
        if(!input.matches("(?:[01][0-9]|2[0-3])[:：]?[0-5][0-9]"))return -1;
        return Integer.parseInt(input.substring(0,2))*60+Integer.parseInt(input.substring(input.length()-2));
    }
    static String clock(int minutes){
        return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
    }
    String label(){return enabled()?clock(start)+"–"+clock(end):"off";}
    long remaining(long wall,Pace.Mode mode,boolean paired,Pace.Screen screen){
        if(!enabled()||mode!=Pace.Mode.ECO||!paired||screen.open())return 0;
        LocalDateTime t=Ledger.local(wall);
        int m=t.getHour()*60+t.getMinute();
        boolean inside=start<end?m>=start&&m<end:m>=start||m<end;
        if(!inside)return 0;
        LocalDateTime until=t.toLocalDate().atStartOfDay().plusMinutes(end);
        if(m>=end)until=until.plusDays(1);
        return Math.max(0,Ledger.time(until)-wall);
    }
}
