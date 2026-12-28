package io.qyh.wxbook;

import android.app.*;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;
import static io.qyh.wxbook.Home.*;

/** The user opens this dialog to bind their own ClawBot. No third-party relay or stored QR. */
final class WeixinLogin {
    final Home ui;
    final Ilink api=new Ilink();
    final BlockingQueue<String> input=new ArrayBlockingQueue<>(1);
    final TextView status;
    final ImageView image;
    final AlertDialog dialog;
    private Thread task;
    private volatile boolean stopped;
    private boolean delayPin;
    private AlertDialog pinDialog;
    WeixinLogin(Home a){
        ui=a;
        LinearLayout layout=a.col();a.pad(layout,18,8,18,10);
        status=a.text("正在向微信请求连接码…",15,SEA,true);layout.addView(status);
        image=new ImageView(a);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("仅限本人微信扫描的临时绑定二维码");
        layout.addView(image,new LinearLayout.LayoutParams(-1,a.dp(245)));
        a.small(layout,"① 截图保存二维码，切到微信「扫一扫 → 相册」识别。\n② 只在微信里确认连接自己的 ClawBot。回到小记后点击「启动并配对」。");
        a.small(layout,"不要转发截图。绑定后删除截图。如果相册不可用，可借另一块屏幕临时显示二维码。");
        ScrollView sv=new ScrollView(a);sv.addView(layout);
        dialog=new AlertDialog.Builder(a).setTitle("连接我的微信").setView(sv).setNegativeButton("取消",null).create();
        dialog.setOnDismissListener(d->cancel());
    }
    void start(){
        dialog.show();
        task=new Thread(this::run,"Weixin-self-bind");task.start();
    }
    void cancel(){
        stopped=true;api.close();
        if(task!=null)task.interrupt();
        if(pinDialog!=null&&pinDialog.isShowing())pinDialog.dismiss();
        if(dialog.isShowing())dialog.dismiss();
    }
    private void post(Runnable action){
        ui.runOnUiThread(()->{if(!stopped&&!ui.isFinishing()&&!ui.isDestroyed())action.run();});
    }
    void resume(){
        if(delayPin&&!stopped&&ui.active)pin();
    }
    private void pin(){
        if(!ui.active){delayPin=true;return;}
        delayPin=false;
        LinearLayout layout=ui.col();ui.pad(layout,20,10,20,10);
        ui.small(layout,"仅输入本次 ClawBot 连接页面显示的数字，直接提交给微信。不要输入短信验证码、微信登录密码或支付密码。");
        EditText digits=new EditText(ui);digits.setHint("本次 ClawBot 配对数字");
        digits.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        digits.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        digits.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        layout.addView(digits);
        pinDialog=new AlertDialog.Builder(ui).setTitle("微信要求额外验证").setView(layout)
            .setNegativeButton("取消连接",(d,w)->cancel()).setPositiveButton("提交给微信",null).create();
        pinDialog.setOnCancelListener(d->cancel());pinDialog.show();
        pinDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        pinDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=digits.getText().toString();
            if(!s.matches("[0-9]{3,12}")){digits.setError("请核对微信显示的数字");return;}
            input.offer(s);digits.setText("");pinDialog.dismiss();
        });
    }
    private void fail(String reason){
        post(()->{dialog.dismiss();ui.info("未完成微信连接",reason);});
    }
    private void run(){
        try{
            JSONObject qr=api.qr();
            String key=Ilink.nonempty(qr,"qrcode");
            Bitmap bitmap=Ilink.image(Ilink.nonempty(qr,"qrcode_img_content"));
            post(()->{image.setImageBitmap(bitmap);status.setText("请用本人的微信扫码");});
            String host=Ilink.FIRST,code="";
            long until=SystemClock.elapsedRealtime()+300000;
            while(!stopped&&SystemClock.elapsedRealtime()<until){
                JSONObject reply;
                try{reply=api.status(host,key,code);}
                catch(Ilink.Failure e){throw e;}
                catch(IOException e){if(stopped)return;Thread.sleep(1750);continue;}
                if(stopped)return;
                String state=reply.optString("status","");
                if(state.contains("need_verifycode")){
                    post(this::pin);
                    code=input.poll(Math.max(1,until-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
                    if(code==null)break;
                }else if(state.equals("confirmed")){
                    JSONObject account=Ilink.account(reply);
                    if(stopped)return;
                    BotService.store(ui.getApplicationContext(),account);
                    post(()->{dialog.dismiss();ui.render(false);ui.toast("微信已授权，请启动助手并发送配对口令");});
                    return;
                }else if(state.equals("scaned_but_redirect")){
                    String redirect=Ilink.nonempty(reply,"redirect_host");
                    host=Ilink.origin(redirect.startsWith("https://")?redirect:"https://"+redirect);
                }else if(state.equals("scaned")||state.equals("scanned")){
                    code="";
                    post(()->status.setText("已扫码，等待微信内确认…"));
                }else if(state.equals("expired")||state.equals("verify_code_blocked")){
                    fail("二维码已过期或验证次数过多。请稍后重新发起连接。");return;
                }else if(state.equals("binded_redirect")){
                    fail("微信提示已绑定，未下发新授权。请先检查微信的 ClawBot 连接设置。");return;
                }else if(!state.equals("wait")){
                    fail("微信返回了无法识别的连接状态。可以继续用本机助手。");return;
                }
                Thread.sleep(950);
            }
            if(!stopped)fail("二维码已超时，请重新开始。");
        }catch(InterruptedException ignored){}
        catch(Exception e){
            fail("请检查网络和微信 ClawBot 可用性，再重新连接。"+(e instanceof Ilink.Failure?"微信返回码 "+((Ilink.Failure)e).code+"。":"")+"本机功能不受影响。");
        }
    }
}
