package io.github.p2c;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.pm.ApplicationInfo;
import java.io.File;
import java.io.FileOutputStream;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.List;

// Run against inert view models. No device is registered or exposed to the app.
final class CardControlsChecks {
    enum Kind { OTHER,HEADSET }
    public static final class Card {
        String id="p2c_"+"a".repeat(32),pkg=Bridge.HOST,model="P2C_X35PRO";
        Kind kind=Kind.OTHER;
        public String getDeviceId(){return id;}
        public Kind getDeviceType(){return kind;}
        public int getDeviceState(){return 1;}
        public List<Card> getClickEvents(){return List.of(this);}
        public List<Card> getParams(){return List.of(this);}
        public String getAction(){return Bridge.PANEL;}
        public String getPackageName(){return pkg;}
        public String getKey(){return "model_id";}
        public String getValue(){return model;}
    }
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    // Optional, test AVD only. Load a table + vector, never the vendor APK's code.
    @android.annotation.SuppressLint("DiscouragedApi")
    static void renderFan(Context c)throws Exception {
        File input=new File(c.getExternalFilesDir(null),"systemui-res.apk");
        ApplicationInfo targetApp=new ApplicationInfo();
        targetApp.packageName=QuickIcon.SYSTEM;
        targetApp.sourceDir=targetApp.publicSourceDir=input.getAbsolutePath();
        for(boolean dark:new boolean[]{false,true}){
            Configuration config=new Configuration();
            config.uiMode=dark?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO;
            config.densityDpi=480;
            Resources r=c.getPackageManager().getResourcesForApplication(targetApp,config);
            int image=r.getIdentifier("device_image","id",QuickIcon.SYSTEM);
            int glyph=r.getIdentifier("ic_device_fan_on","drawable",QuickIcon.SYSTEM);
            int color=r.getIdentifier("coui_color_primary_blue","color",QuickIcon.SYSTEM);
            check(image!=0 && glyph!=0 && color!=0,"missing SystemUI resources");
            int blue=r.getColor(color,null);
            check(blue==(dark?0xff247cff:0xff0066ff),"unexpected palette");
            for(boolean on:new boolean[]{true,false}){
                ImageView target=new ImageView(c);
                target.setScaleType(ImageView.ScaleType.FIT_XY);
                QuickIcon.show(target,r.getDrawable(glyph,null),blue,on,dark);
                target.layout(0,0,84,84);
                Bitmap b=Bitmap.createBitmap(84,84,Bitmap.Config.ARGB_8888);
                target.draw(new Canvas(b));
                check(b.getPixel(0,0)==0 && b.getPixel(0,83)==0 && b.getPixel(83,0)==0 &&
                    b.getPixel(83,83)==0 && b.getPixel(42,42)==0,"not a transparent glyph");
                int blade=b.getPixel(42,14);
                check(blade==(on?blue:dark?0xa0f2f4fa:0xa0ffffff),"bad fan tint "+Integer.toHexString(blade));
                String name="fan-"+(dark?"dark":"light")+(on?"-on":"-off")+".png";
                try(FileOutputStream out=new FileOutputStream(new File(c.getCacheDir(),name))){
                    b.compress(Bitmap.CompressFormat.PNG,100,out);
                }
                b.recycle();
            }
        }
    }
    static void icon(Activity a){
        try{
            QuickIcon icon=new QuickIcon(Card.class,Card.class,Card.class,FrameLayout.class);
            Card c=new Card();
            check(icon.matches(c),"host route");
            c.pkg=Bridge.APP;check(icon.matches(c),"offline route");
            c.kind=Kind.HEADSET;check(!icon.matches(c),"headset");
            c.kind=Kind.OTHER;c.pkg="com.oplus.melody";check(!icon.matches(c),"foreign app");
            c.pkg=Bridge.HOST;c.model="other";check(!icon.matches(c),"other cooler");
            c.model="P2C_X35PRO";c.id="p2c_x";check(!icon.matches(c),"short ID");
        }catch(Exception e){throw new AssertionError(e);}
        ImageView view=new ImageView(a);
        view.setAlpha(.7f);view.setOnClickListener(v->v.setSelected(true));
        ColorDrawable original=new ColorDrawable(Color.BLACK);
        QuickIcon.show(view,original.getConstantState().newDrawable(),0xff0066ff,false,false);
        check(view.getDrawable().getAlpha()<255 && original.getAlpha()==255,"disabled tint leaked");
        view.setImageDrawable(original);
        check(view.getAlpha()==.7f && view.getImageTintList()==null && view.getColorFilter()==null &&
            view.performClick() && view.isSelected(),"reused image modified");
    }
    private static TextView find(View v,String label){
        if(v instanceof TextView t && label.contentEquals(t.getText()))return t;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            TextView t=find(g.getChildAt(i),label);if(t!=null)return t;
        }
        return null;
    }
    static void timer(Activity a){
        Bundle[] sent={null};
        int[] sends={0};
        TimerPanel panel=new TimerPanel(a,r->{sent[0]=r;sends[0]++;},()->{});
        Bundle b=new Bundle();panel.render(b);
        find(panel,"30 分钟").performClick();
        TextView apply=find(panel,"应用定时");
        check(!apply.isEnabled(),"offline timer");
        apply.performClick();check(sent[0]==null,"offline write");
        b.putString("id","p2c_"+"a".repeat(32));b.putLong("session",33L);
        b.putBoolean("on",true);b.putBoolean("known",true);
        b.putLong("statusAt",SystemClock.elapsedRealtime());
        panel.render(b);
        check(!find(panel,"30 分钟").isSelected() && !apply.isEnabled(),"draft after reconnect");
        b.putByteArray("timer",Protocol.frame(0x20a4,0,0,0,0,0));b.putLong("timerAt",SystemClock.elapsedRealtime());
        panel.render(b);
        find(panel,"自定义").performClick();
        check(find(panel,"请选择非零时长")!=null && !apply.isEnabled(),"zero timer");
        find(panel,"1 小时").performClick();
        check(apply.isEnabled() && find(panel,"当前定时：已关闭")!=null,"draft is not a reading");
        b.putBoolean("lighting",true);panel.render(b);
        check(!apply.isEnabled(),"competing command");
        b.putBoolean("lighting",false);panel.render(b);
        apply.performClick();apply.performClick();
        check(sends[0]==1 && sent[0]!=null && sent[0].getLong("session")==33 && sent[0].getInt("option")==2 &&
            sent[0].getInt("duration")==3600 && !apply.isEnabled(),"manual apply");
        b.putBoolean("timing",true);panel.render(b);
        check(!new DisplayState(b).enabled(1) && !apply.isEnabled(),"during shutdown request");
        b.putBoolean("timing",false);b.putByteArray("timer",Protocol.frame(0x20a4,1,2,1,0,0));
        panel.render(b);
        check(find(panel,"当前定时：1 小时")!=null,"readback");
        find(panel,"关闭").performClick();check(apply.isEnabled(),"can cancel");
        b.putLong("timerAt",SystemClock.elapsedRealtime()-Bridge.FRESH);panel.render(b);
        check(!apply.isEnabled() && new DisplayState(b).timer==null,"stale timer");
        b.putLong("timerAt",SystemClock.elapsedRealtime());panel.render(b);
        check(find(panel,"1 小时").isSelected() && !apply.isEnabled(),"expired draft restored");
        find(panel,"关闭").performClick();apply.performClick();
        check(sends[0]==2 && sent[0].getInt("from")==2 && sent[0].getInt("option")==0 &&
            sent[0].getInt("duration")==0,"cancel request");
        // A rejected request can complete between two host refreshes, with no busy frame seen.
        b.putString("timerResult","定时未确认");panel.render(b);
        check(find(panel,"1 小时").isSelected() && !apply.isEnabled() &&
            find(panel,"定时未确认 · 当前定时：1 小时")!=null,"failed cancellation appeared successful");
        b.remove("timerResult");b.putByteArray("timer",Protocol.frame(0x20a4,0,0,0,0,0));panel.render(b);
        check(find(panel,"关闭").isSelected() && !apply.isEnabled(),"cancel readback");
        find(panel,"2 小时").performClick();b.putLong("session",34L);panel.render(b);
        check(!apply.isEnabled() && find(panel,"关闭").isSelected(),"draft survived session replacement");
    }
}
