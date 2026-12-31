package io.qyh.wxbook;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import java.io.*;
import java.time.LocalDate;
import java.util.Arrays;
import static io.qyh.wxbook.Vault.require;

/** Typed, fixed order snapshot. Never execute table names, SQL, or instructions from a file. */
final class BackupStore {
    static final int LEDGER=1,BUDGET=2,DEADLINE=4,STUDY=8,JOB=16,ALL=31;
    static final String[] GROUPS={"收支流水","历月预算","截止事项","学习记录","求职记录"};
    static final int MAX_ROWS=100000;
    static final class Changed extends IOException {}
    static final class Empty extends IOException {}
    private enum Sheet {
        ENTRIES(LEDGER,"entries","id,stamp,cents,kind,cat,source,memo,marked","sllllssl"),
        GAPS(LEDGER,"gaps","id,stamp","sl"),
        MATCHES(LEDGER,"matches","official,provisional","ss"),
        BUDGETS(BUDGET,"budgets","category,month,cents","lll"),
        TASKS(DEADLINE,"deadlines","id,title,due,done","lssl"),
        LEARNING(STUDY,"study","stamp,subject,minutes","lsl"),
        JOBS(JOB,"jobs","name,stage,stamp","ssl");
        final int group;
        final String table,columns,types;
        Sheet(int group,String table,String columns,String types){
            this.group=group;this.table=table;this.columns=columns;this.types=types;
        }
        SQLiteStatement statement(SQLiteDatabase db){
            String args="?,?,?,?,?,?,?,?,?".substring(0,types.length()*2-1);
            return db.compileStatement("INSERT INTO "+table+"("+columns+") VALUES ("+args+")");
        }
    }
    static final class Preview {
        final long created;
        final int[] counts=new int[5];
        int present;
        int gaps,matches;
        Preview(long date){created=date;}
        int eligible(int occupied){return present&~occupied;}
        String count(int i){
            String detail=i==0&&(gaps>0||matches>0)?" · 提醒 "+gaps+" / 匹配 "+matches:"";
            return GROUPS[i]+"  "+counts[i]+detail;
        }
    }
    private static final class Bounded extends OutputStream {
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        public void write(int b)throws IOException{
            if(bytes.size()>=Vault.LIMIT)throw new Vault.TooLarge();
            bytes.write(b);
        }
        public void write(byte[] b,int off,int len)throws IOException{
            if(len>Vault.LIMIT-bytes.size())throw new Vault.TooLarge();
            bytes.write(b,off,len);
        }
    }

    // Only the short database copy runs inside the transaction. Encryption and file I/O do not.
    static byte[] snapshot(SQLiteDatabase db,long created)throws IOException{
        Bounded output=new Bounded();
        DataOutputStream out=new DataOutputStream(output);
        out.writeLong(created);
        int rows=0;
        db.beginTransactionNonExclusive();
        try{
            for(Sheet sheet:Sheet.values()){
                try(Cursor c=db.rawQuery("SELECT "+sheet.columns+" FROM "+sheet.table+" ORDER BY rowid",null)){
                    int count=c.getCount();
                    if(count>MAX_ROWS-rows)throw new Vault.TooLarge();
                    rows+=count;out.writeInt(count);
                    while(c.moveToNext()){
                        for(int i=0;i<sheet.types.length();i++){
                            require(!c.isNull(i));
                            if(sheet.types.charAt(i)=='s')out.writeUTF(c.getString(i));
                            else out.writeLong(c.getLong(i));
                        }
                    }
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        if(rows==0)throw new Empty();
        byte[] result=output.bytes.toByteArray();
        try{inspect(result);return result;}
        catch(IOException|RuntimeException e){Arrays.fill(result,(byte)0);throw e;}
    }
    static int occupied(SQLiteDatabase db){
        int used=0;
        for(Sheet sheet:Sheet.values()){
            if((used&sheet.group)!=0)continue;
            try(Cursor c=db.rawQuery("SELECT 1 FROM "+sheet.table+" LIMIT 1",null)){
                if(c.moveToFirst())used|=sheet.group;
            }
        }
        return used;
    }
    static Preview inspect(byte[] data)throws IOException{return decode(data,null,0);}
    static Preview restore(SQLiteDatabase db,byte[] data,int selected)throws IOException{
        require(selected!=0&&(selected&~ALL)==0);
        db.beginTransaction();
        try{
            // If anything arrived after the preview, commit none of the selected groups.
            if((occupied(db)&selected)!=0)throw new Changed();
            Preview result=decode(data,db,selected);
            require((result.present&selected)==selected);
            db.setTransactionSuccessful();
            return result;
        }finally{db.endTransaction();}
    }
    private static Preview decode(byte[] data,SQLiteDatabase db,int selected)throws IOException{
        if(data.length>Vault.LIMIT)throw new Vault.TooLarge();
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
        Preview preview=new Preview(in.readLong());stamp(preview.created);
        int rows=0;
        for(Sheet sheet:Sheet.values()){
            int count=in.readInt();
            require(count>=0&&count<=MAX_ROWS-rows);
            rows+=count;
            if(count>0)preview.present|=sheet.group;
            if(sheet==Sheet.GAPS)preview.gaps=count;
            else if(sheet==Sheet.MATCHES)preview.matches=count;
            else preview.counts[Integer.numberOfTrailingZeros(sheet.group)]=count;
            final long[] n=new long[sheet.types.length()];
            final String[] s=new String[n.length];
            try(SQLiteStatement stmt=(sheet.group&selected)==0?null:sheet.statement(db)){
                for(int row=0;row<count;row++){
                    for(int i=0;i<n.length;i++){
                        if(sheet.types.charAt(i)=='s'){
                            s[i]=in.readUTF();require(s[i].length()<=512&&s[i].indexOf(0)<0);
                            if(stmt!=null)stmt.bindString(i+1,s[i]);
                        }else{
                            n[i]=in.readLong();
                            if(stmt!=null)stmt.bindLong(i+1,n[i]);
                        }
                    }
                    validate(sheet,n,s);
                    if(stmt!=null)stmt.executeInsert();
                }
            }
        }
        require(rows!=0&&in.read()==-1);
        return preview;
    }
    private static void stamp(long value)throws IOException{require(value>=0&&value<253402214400000L);}
    private static void validate(Sheet table,long[] n,String[] s)throws IOException{
        switch(table){
            case ENTRIES:
                stamp(n[1]);
                require(!s[0].isEmpty()&&n[2]>0&&n[2]<=9999999999L&&n[3]>=0&&n[3]<=3);
                require(n[4]>=0&&n[4]<Types.ALL.length&&s[5].length()==1&&"nbxm".contains(s[5])&&(n[7]==0||n[7]==1));
                break;
            case GAPS:require(!s[0].isEmpty());stamp(n[1]);break;
            case MATCHES:require(!s[0].isEmpty()&&!s[1].isEmpty());break;
            case BUDGETS:
                require(n[0]==Budget.TOTAL||(n[0]>=0&&n[0]<Types.ALL.length&&Types.ALL[(int)n[0]].allows(Ledger.OUT)));
                stamp(n[1]);require(n[2]>=0&&n[2]<=9999999999L);break;
            case TASKS:
                require(n[0]>0&&n[0]<Long.MAX_VALUE&&s[2].length()==10&&(n[3]==0||n[3]==1));
                try{require(Agenda.title(s[1]).equals(s[1])&&LocalDate.parse(s[2]).getYear()>0);}
                catch(RuntimeException bad){throw new Vault.Invalid();}
                break;
            case LEARNING:stamp(n[0]);require(!s[1].isEmpty()&&n[2]>0&&n[2]<=1440);break;
            case JOBS:require(!s[0].isEmpty()&&!s[1].isEmpty());stamp(n[2]);break;
        }
    }
    private BackupStore(){}
}
