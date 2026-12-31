package io.qyh.wxbook;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.*;

public final class VaultCheck {
    static int count;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);count++;}
    interface Attempt {void run()throws Exception;}
    static void reject(Attempt action)throws Exception{
        try{action.run();throw new AssertionError("unexpected success");}
        catch(IOException|GeneralSecurityException expected){count++;}
    }
    public static void main(String[] args)throws Exception{
        char[] pw="示例-only-Foldnote-123".toCharArray();
        check(Vault.valid(pw),"multi-language");
        check(Vault.valid("1234567890".toCharArray()),"lower bound");
        check(Vault.valid(String.join("",Collections.nCopies(128,"A")).toCharArray()),"upper bound");
        for(String invalid:new String[]{"","123456789","           ","   　　          ","123456789\n","a123456789\ud834",
                String.join("",Collections.nCopies(129,"x"))})check(!Vault.valid(invalid.toCharArray()),"invalid password");
        byte[] raw="demo-calendar-only-2026-12-31 午饭＋咖啡".getBytes(StandardCharsets.UTF_8);
        byte[] first=Vault.seal(raw,pw),second=Vault.seal(raw,pw);
        check(!Arrays.equals(first,second),"new salt and nonce");
        check(Arrays.equals(raw,Vault.open(first,pw)),"round trip");
        check(Arrays.equals(raw,Vault.open(second,pw)),"second round trip");
        check(!new String(first,StandardCharsets.ISO_8859_1).contains("demo-calendar"),"no plaintext label");
        reject(()->Vault.open(first,"example-other-password".toCharArray()));
        for(int pos:new int[]{0,7,9,29,first.length/2,first.length-1}){
            byte[] changed=first.clone();changed[pos]^=1;
            reject(()->Vault.open(changed,pw));
        }
        for(int n:new int[]{0,1,8,35,first.length-1,first.length+1})reject(()->Vault.open(Arrays.copyOf(first,n),pw));
        reject(()->Vault.seal(new byte[0],pw));
        reject(()->Vault.seal(new byte[Vault.LIMIT+1],pw));
        reject(()->Vault.read(new ByteArrayInputStream(new byte[Vault.FILE_LIMIT+1])));
        reject(()->Vault.read(null));
        check(Arrays.equals(first,Vault.read(new ByteArrayInputStream(first))),"provider read");
        check(Vault.same(new ByteArrayInputStream(first),first),"verified");
        check(!Vault.same(new ByteArrayInputStream(second),first),"different");
        check(!Vault.same(new ByteArrayInputStream(Arrays.copyOf(first,first.length-1)),first),"short");
        check(!Vault.same(new ByteArrayInputStream(Arrays.copyOf(first,first.length+1)),first),"long");
        byte[] large=new byte[131073];new Random(111).nextBytes(large);
        check(Vault.same(new ByteArrayInputStream(large),large),"many chunks");
        check(ConsoleSession.complete("backu").contains("backup"),"backup completion");
        check(ConsoleSession.complete("resto").contains("restore"),"restore completion");
        for(String cmd:new String[]{"backup","restore","backup example","restore example"}){
            check(!Cli.accepts(cmd),"no remote command");
            check(ConsoleSession.recallable(cmd).isEmpty(),"no recall");
            check(Terminal.echo(cmd).isEmpty(),"never echo password");
        }
        System.out.println("VAULT PASS: "+count+" assertions.");
    }
}
