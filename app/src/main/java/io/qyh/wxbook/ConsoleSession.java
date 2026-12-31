package io.qyh.wxbook;

import java.util.*;

/** One activity, one bounded, transient scrollback. Not shared with WeChat or saved in Bundle. */
final class ConsoleSession {
    static final int MAX=30;
    static final class Turn {
        final String cmd,out;
        Turn(String c,String o){cmd=c;out=o;}
    }
    final ArrayDeque<Turn> screen=new ArrayDeque<>();
    final ArrayList<String> history=new ArrayList<>();
    boolean welcome=true;
    int pos;
    String edit="";
    void clear(boolean all){
        welcome=false;screen.clear();edit="";
        if(all)history.clear();
        pos=history.size();
    }
    // Give arrow-up a draft instead of a second one-step write.
    static String recallable(String cmd){
        if(cmd.isEmpty()||cmd.matches("(?i)power\\s+.*")||Cli.first(cmd).matches("y|n|ok|cancel|history|clear|ddl|bud|budget|backup|restore"))return "";
        if(Cli.write(cmd))return cmd.replaceAll("(?i)(^|[\\s\\p{Zs}])(?:[.。．]|--?)y(?:es)?(?=$|[\\s\\p{Zs}])","").trim();
        return cmd;
    }
    void append(String raw,String out){
        welcome=false;
        if(screen.size()==MAX)screen.removeFirst();
        screen.addLast(new Turn(Terminal.shown(raw,out),out));
        String line=out.startsWith("error:")?"":recallable(Terminal.echo(raw));
        if(!line.isEmpty()&&(history.isEmpty()||!line.equals(history.get(history.size()-1)))){
            if(history.size()==MAX)history.remove(0);
            history.add(line);
        }
        pos=history.size();edit="";
    }
    boolean confirming(){return !screen.isEmpty()&&screen.getLast().out.startsWith("pending: ");}
    String step(int delta,String current){
        if(pos==history.size())edit=current;
        pos=Math.max(0,Math.min(history.size(),pos+delta));
        return pos==history.size()?edit:history.get(pos);
    }
    boolean local(String raw){
        if(!Cli.first(raw).matches("history|clear"))return false;
        Cli q;
        try{q=Cli.parse(raw,0,0);}catch(Cli.Bad bad){append(raw,"error: "+bad.getMessage());return true;}
        if(q.op!=Cli.Op.SESSION)return false;
        if(q.title.equals("history")){
            StringBuilder sb=new StringBuilder();
            for(int k=0;k<history.size();k++){
                sb.append(Terminal.right(""+(k+1),3)).append("  ").append(history.get(k)).append('\n');
            }
            append(raw,sb.length()==0?"# history  0 rows":sb.substring(0,sb.length()-1));
        }else clear(q.title.equals("history .c"));
        return true;
    }

    static final String[] WORDS={"out","in","ref","mv","pending","cancel","ok","ls","sum","cat",
        "power","bud","day","ddl","status","help","man","history","clear","version","backup","restore"};
    static List<String> complete(String input){
        // Only complete the last token; never rewrite notes or submit a command.
        if(input.length()>512||input.contains("\n")||input.contains("\"")||input.contains("'")||input.contains("“"))
            return Collections.emptyList();
        String[] t=input.replaceFirst("^[\\s\\p{Zs}]+","").toLowerCase(Locale.ROOT).split("[\\s\\p{Zs}]+",-1);
        String head=t[0],tail=t[t.length-1];
        List<String> options=new ArrayList<>();
        boolean budget=head.matches("bud|budget");
        int kind=Types.kind(head);
        if(t.length==1){
            if(kind!=-1)return Collections.singletonList(Types.ACTION[kind]);
            options.addAll(Arrays.asList(WORDS));
        }else if(t.length==2&&head.matches("help|man"))options.addAll(Arrays.asList(WORDS));
        else if(t.length==2&&head.equals("ddl"))options.addAll(Arrays.asList("add","done","undo","mv","d","tm","yd","late","closed",".p"));
        else if((t.length==2&&head.equals("day"))||(head.equals("ddl")&&
            (t[t.length-2].matches("[.。．]d")||t.length==4&&t[1].equals("mv"))))
            options.addAll(Arrays.asList("d","yd","tm"));
        else if(t.length==2&&head.equals("power"))options.addAll(Arrays.asList("eco","sleep","live","now","quiet",".v"));
        else if(t.length==3&&head.equals("power")&&t[1].equals("quiet"))options.add("off");
        else if((t.length==2&&head.matches("cat|cats"))||(head.matches("ls|sum")&&t[t.length-2].matches("[.。．]k")))
            options.addAll(Arrays.asList(Types.ACTION));
        else if(budget&&t[t.length-2].matches("[.。．]c(at)?")){
            int code=Types.lookup(tail);
            if(code>=0&&Types.ALL[code].allows(Ledger.OUT))return Collections.singletonList(Types.ALL[code].code);
            for(int cat:Types.ids(Ledger.OUT))options.add(Types.ALL[cat].code);
        }else if(budget){
            if(t.length==2)options.addAll(Arrays.asList("lm","off",".c"));
            else if(t.length==4&&t[1].matches("[.。．]c(at)?"))options.addAll(Arrays.asList("lm","off"));
            else if(t.length==3)options.add(".c");
        }else if((t.length==2&&kind!=-1)||(head.matches("ls|sum")&&t[t.length-2].matches("[.。．]c"))){
            int code=Types.lookup(tail);
            if(code>=0&&(kind<0||Types.ALL[code].allows(kind)))return Collections.singletonList(Types.ALL[code].code);
            for(Types.Cat cat:Types.ALL)if(kind<0||cat.allows(kind))options.add(cat.code);
        }else if(head.matches("ls|sum")){
            if(t.length==2&&!Cli.option(tail))options.addAll(Arrays.asList("d","yd","w","lw","m","lm","all"));
            else options.addAll(Arrays.asList(head.equals("ls")?new String[]{".v",".c",".k",".n"}:new String[]{".c",".k"}));
        }else if(kind>=0&&t.length>=4&&Cli.option(tail))options.addAll(Arrays.asList(".d",".t",".y"));
        ArrayList<String> matches=new ArrayList<>();
        for(String word:options)if(word.startsWith(tail.replace('。','.').replace('．','.')))matches.add(word);
        return matches;
    }
}
