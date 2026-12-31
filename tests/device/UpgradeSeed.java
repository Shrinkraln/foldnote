package io.qyh.wxbook;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import static io.qyh.wxbook.Ledger.*;
/** Optional pre-upgrade check on the developer's disposable emulator only. */
public class UpgradeSeed extends Instrumentation {
  public void onCreate(Bundle args){super.onCreate(args);start();}
  public void onStart(){
    Bundle out=new Bundle();
    try{
      Context ctx=getTargetContext();
      String version=ctx.getPackageManager().getPackageInfo(ctx.getPackageName(),0).versionName;
      if(!("1.0".equals(version)||"1.3".equals(version)||"1.4".equals(version)||"1.5".equals(version)||"1.6".equals(version)||"1.7".equals(version)||"1.8".equals(version)||"1.9".equals(version)||"1.10".equals(version))
           ||Prefs.of(ctx).contains("refresh")||Prefs.of(ctx).contains("wxAuth")||!android.os.Build.FINGERPRINT.contains("generic"))throw new IllegalStateException();
      Book b=Book.get(ctx);
      b.put(new Row("simulator_only_100",1609459200000L,4735,OUT,9,"m"));
      if("1.3".equals(version))Prefs.of(ctx).edit().putBoolean("wxEconomy",false).commit();
      if("1.4".equals(version)||"1.5".equals(version)||"1.6".equals(version)||"1.7".equals(version)||"1.8".equals(version)||"1.9".equals(version)||"1.10".equals(version))Prefs.of(ctx).edit().putString("wxPollMode","sleep").commit();
      if("1.9".equals(version)||"1.10".equals(version)){
        android.database.sqlite.SQLiteDatabase db=b.getWritableDatabase();
        db.execSQL("INSERT INTO deadlines(title,due,done) VALUES('seed-deadline','2021-01-02',0)");
        db.execSQL("INSERT INTO budgets(category,month,cents) VALUES(-1,1609430400000,23456)");
        db.execSQL("INSERT INTO study VALUES(1609459200000,'seed-course',30)");
      }
      out.putString("seed","PASS "+version+", schema="+b.getReadableDatabase().getVersion());finish(Activity.RESULT_OK,out);
    }catch(Throwable e){out.putString("error",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,out);}
  }
}
