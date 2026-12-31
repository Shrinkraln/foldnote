package io.qyh.wxbook;

import java.io.*;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Portable, versioned file envelope. Version 1 fixes the algorithm and work factor.
 * The entire header is authenticated. No password, recipient or record count is stored in it. */
final class Vault {
    private static final byte[] MAGIC={'F','O','L','D','B','A','K',1};
    private static final int HEADER=MAGIC.length+16+12, TAG=16;
    static final int LIMIT=8*1024*1024, FILE_LIMIT=LIMIT+HEADER+TAG;
    private static final int ITERATIONS=600000;
    static final class TooLarge extends IOException {}
    static final class Invalid extends IOException {}
    static void require(boolean valid)throws Invalid{if(!valid)throw new Invalid();}
    static boolean valid(char[] password){
        if(password.length<10||password.length>128)return false;
        boolean nonSpace=false;
        for(int i=0;i<password.length;i++){
            char c=password[i];
            if(Character.isISOControl(c))return false;
            if(Character.isHighSurrogate(c)){
                if(++i==password.length||!Character.isLowSurrogate(password[i]))return false;
            }else if(Character.isLowSurrogate(c))return false;
            if(!Character.isSpaceChar(c)&&!Character.isWhitespace(c))nonSpace=true;
        }
        return nonSpace;
    }
    private static Cipher cipher(int mode,byte[] header,char[] password)throws GeneralSecurityException{
        byte[] salt=Arrays.copyOfRange(header,MAGIC.length,MAGIC.length+16);
        byte[] nonce=Arrays.copyOfRange(header,MAGIC.length+16,HEADER);
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        byte[] key=null;
        try{
            key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(TAG*8,nonce));
            c.updateAAD(header);
            return c;
        }finally{
            spec.clearPassword();
            if(key!=null)Arrays.fill(key,(byte)0);
        }
    }
    static byte[] seal(byte[] clear,char[] password)throws IOException,GeneralSecurityException{
        if(clear.length>LIMIT)throw new TooLarge();
        require(clear.length>0&&valid(password));
        byte[] header=new byte[HEADER];
        new SecureRandom().nextBytes(header);
        System.arraycopy(MAGIC,0,header,0,MAGIC.length);
        Cipher c=cipher(Cipher.ENCRYPT_MODE,header,password);
        byte[] result=Arrays.copyOf(header,HEADER+clear.length+TAG);
        require(c.doFinal(clear,0,clear.length,result,HEADER)==clear.length+TAG);
        return result;
    }
    static byte[] open(byte[] data,char[] password)throws IOException,GeneralSecurityException{
        if(data.length>FILE_LIMIT)throw new TooLarge();
        require(data.length>HEADER+TAG&&valid(password)&&Arrays.equals(MAGIC,Arrays.copyOf(data,MAGIC.length)));
        Cipher c=cipher(Cipher.DECRYPT_MODE,Arrays.copyOf(data,HEADER),password);
        return c.doFinal(data,HEADER,data.length-HEADER);
    }
    static byte[] read(InputStream stream)throws IOException{
        if(stream==null)throw new IOException();
        byte[] buf=new byte[16384];
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        int n;
        while((n=stream.read(buf))!=-1){
            if(n==0)throw new IOException();
            if(n>FILE_LIMIT-out.size())throw new TooLarge();
            out.write(buf,0,n);
        }
        return out.toByteArray();
    }
    // Verify the saved ciphertext without allocating a second full archive.
    static boolean same(InputStream stream,byte[] expected)throws IOException{
        if(stream==null)throw new IOException();
        byte[] buf=new byte[16384];
        int n,at=0;
        while((n=stream.read(buf))!=-1){
            if(n==0||n>expected.length-at)return false;
            for(int i=0;i<n;i++)if(buf[i]!=expected[at++])return false;
        }
        return at==expected.length;
    }
    private Vault(){}
}
