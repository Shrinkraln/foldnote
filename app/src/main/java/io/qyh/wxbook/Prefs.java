package io.qyh.wxbook;

import android.content.*;
import android.security.keystore.*;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class Prefs {
    static final String UPDATE="io.qyh.wxbook.REFRESH",ALIAS="wxbook1";
    static SharedPreferences of(Context c){return c.getSharedPreferences("private",Context.MODE_PRIVATE);}
    static QuietHours quiet(SharedPreferences p){
        return QuietHours.read(p.getInt(QuietHours.KEY,-1));
    }
    static boolean saveQuiet(SharedPreferences p,QuietHours hours){
        if(quiet(p).value()==hours.value())return true;
        SharedPreferences.Editor edit=p.edit();
        if(hours.enabled())edit.putInt(QuietHours.KEY,hours.value());
        else edit.remove(QuietHours.KEY);
        return edit.commit();
    }
    static Pace.Mode mode(SharedPreferences p){
        if(p.contains(Pace.KEY))return Pace.Mode.from(p.getString(Pace.KEY,"eco"));
        return p.getBoolean(Pace.LEGACY,true)?Pace.Mode.ECO:Pace.Mode.LIVE;
    }
    private static synchronized SecretKey key(String alias)throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(alias))return (SecretKey)ks.getKey(alias,null);
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    static String wrap(String data)throws Exception{return wrap(data,ALIAS);}
    static String wrap(String data,String alias)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(alias));
        return Base64.getEncoder().encodeToString(c.getIV())+"."+Base64.getEncoder().encodeToString(c.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }
    static String open(String s)throws Exception{return open(s,ALIAS);}
    static String open(String s,String alias)throws Exception{
        String[] pair=s.split("\\.");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(alias),new GCMParameterSpec(128,Base64.getDecoder().decode(pair[0])));
        return new String(c.doFinal(Base64.getDecoder().decode(pair[1])),StandardCharsets.UTF_8);
    }
    static synchronized void unbind(Context context){
        of(context).edit().remove("account").remove("pending").remove("client").remove("refresh").remove("tested")
            .remove("auto").remove("nextW").remove("nextM").remove("lastMail").remove("issue").remove("authInvalid").commit();
        try{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(ALIAS);}catch(Exception ignored){}
        Timer.arm(context);
    }
}
