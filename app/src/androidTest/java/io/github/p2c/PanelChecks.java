package io.github.p2c;

import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import static android.view.View.MeasureSpec.*;

// Exercise the real adapter with minimal stand-ins for 17.1.5 classes, not an LSPosed runtime.
public final class PanelChecks {
    private static final String ID="p2c_"+"1".repeat(32);
    private enum State { CONNECTED, DISCONNECTED }
    public static final class Device {
        String owner=Bridge.APP, id=ID;
        State state=State.CONNECTED;
        public String getDeviceAppPackage(){return owner;}
        public String getMyDeviceId(){return id;}
        public State getDeviceConnectState(){return state;}
    }
    public static final class Action {
        Device device=new Device();
        public Bundle w(String id){throw new AssertionError("original entry");}
        public Device n(String id){return device;}
    }
    private static final class Launches extends ContextWrapper {
        Intent last;
        boolean denied;
        int count;
        Launches(Context c){super(c);}
        @Override public void startActivity(Intent i){
            if(denied && Bridge.HOST.equals(i.getComponent().getPackageName()))throw new SecurityException();
            count++;
            last=new Intent(i);
        }
    }
    static void routes(Context c)throws Exception {
        PanelRoute r=new PanelRoute(Action.class,Device.class);
        Action a=new Action();
        Launches launches=new Launches(c);
        if(r.home(launches,a,ID,false,true) || r.home(launches,a,"headphones",true,true))
            throw new AssertionError("unrelated/disabled intercepted");
        a.device.owner="com.oplus.melody";
        if(r.home(launches,a,ID,true,true))throw new AssertionError("foreign owner");
        a.device=new Device();
        a.device.id="p2c_"+"2".repeat(32);
        if(r.home(launches,a,ID,true,true))throw new AssertionError("stale id");
        a.device=null;
        if(r.home(launches,a,ID,true,true) || launches.count!=0)throw new AssertionError("missing device");
        a.device=new Device();
        if(!r.home(launches,a,ID,true,true) || launches.count!=1 ||
                !PanelRoute.DETAIL.equals(launches.last.getComponent().getClassName()) ||
                !Bridge.HOST.equals(launches.last.getComponent().getPackageName()) ||
                !ID.equals(launches.last.getStringExtra("device_id")) ||
                !Bridge.PANEL.equals(launches.last.getAction()) ||
                (launches.last.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)==0)
            throw new AssertionError("host launch");
        a.device.state=State.DISCONNECTED;
        if(!r.home(launches,a,ID,true,true) || !Bridge.APP.equals(launches.last.getComponent().getPackageName()))
            throw new AssertionError("offline launch");
        a.device.state=State.CONNECTED;
        if(!r.home(launches,a,ID,true,false) || !Bridge.APP.equals(launches.last.getComponent().getPackageName()))
            throw new AssertionError("local mode");
        launches.denied=true;
        if(!r.home(launches,a,ID,true,true) || launches.count!=4 ||
            !Bridge.APP.equals(launches.last.getComponent().getPackageName()))throw new AssertionError("denied fallback");
    }
    public static final class Sheet extends Dialog {
        final LinearLayout surface;
        boolean full=true;
        public Sheet(Activity a){
            super(a);
            surface=new LinearLayout(a);
            surface.setOrientation(LinearLayout.VERTICAL);
            surface.setBackgroundColor(Color.WHITE);
        }
        public void setIsShowInMaxHeight(boolean value){full=value;}
        @Override public void setContentView(View content){
            surface.addView(content,new LinearLayout.LayoutParams(-1,-1));
        }
        public void setPanelBackground(Drawable d){surface.setBackground(d);}
        void measure(int width,int height){
            surface.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(height,full?EXACTLY:AT_MOST));
            surface.layout(0,0,width,surface.getMeasuredHeight());
        }
    }
    static void layout(Activity a,Controls controls){
        Sheet sheet=new Sheet(a);
        ScrollView scroll=controls.scrollContainer();
        try{PanelSheet.bind(sheet,scroll);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        float density=a.getResources().getDisplayMetrics().density;
        int width=Math.round(344*density);
        sheet.measure(width,Math.round(800*density));
        if(scroll.getHeight()!=controls.getHeight() || scroll.getHeight()==0 ||
                sheet.surface.getHeight()-scroll.getHeight()>10*density)
            throw new AssertionError("unnecessary sheet height");
        Bitmap bitmap=Bitmap.createBitmap(width,sheet.surface.getHeight(),Bitmap.Config.ARGB_8888);
        sheet.surface.draw(new Canvas(bitmap));
        if(Color.alpha(bitmap.getPixel(scroll.getLeft()+5,5))!=0 ||
                Color.alpha(bitmap.getPixel(width/2,10))!=255)throw new AssertionError("outer corner covered");
        bitmap.recycle();
        sheet.measure(width,Math.round(295*density));
        if(!scroll.canScrollVertically(1) || scroll.getHeight()>295*density+1)
            throw new AssertionError("short display cannot scroll");
    }
}
