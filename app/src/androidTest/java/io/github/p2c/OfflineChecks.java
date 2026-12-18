package io.github.p2c;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;

// Run only in a clean, isolated emulator. No Bluetooth connection or persistent test device.
public final class OfflineChecks extends Instrumentation {
    private boolean testReconnect;
    private boolean testRadio;
    private boolean testFan;
    private String wakeTest;
    private void verify(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        testReconnect=args!=null && "true".equals(args.getString("reconnect"));
        testRadio=args!=null && "true".equals(args.getString("radio"));
        testFan=args!=null && "true".equals(args.getString("fan"));
        wakeTest=args==null?null:args.getString("wake");
        start();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context c=getTargetContext();
            if(testFan){
                CardControlsChecks.renderFan(c);
                result.putString("status","PASS: Android SystemUI resource resolution, 28dp fan, day/night tint and transparent center");
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(wakeTest!=null){
                checkSystemWake(c,result);
                finish(Activity.RESULT_OK,result);
                return;
            }
            ContentResolver resolver=c.getContentResolver();
            Bundle snapshot=Bridge.rpc(c,"state",null);
            verify(snapshot.getString("id","").isEmpty(),"requires a clean install");
            verify(!Bridge.fresh(snapshot,"statusAt") && !Bridge.fresh(snapshot,"metricsAt"),"empty state");
            try(Cursor rows=resolver.query(Bridge.URI,null,null,null,null)){
                verify(rows!=null && rows.getCount()==0 && rows.getColumnCount()==4,"empty provider");
                verify(Bridge.URI.equals(rows.getNotificationUri()),"notification URI");
            }
            boolean rejected=false;
            try{Bridge.rpc(c,"gear",new Bundle());}
            catch(SecurityException|IllegalArgumentException expected){rejected=true;}
            verify(rejected,"stale control");
            rejected=false;
            try{Bridge.rpc(c,"light",LightPanel.request(snapshot,Lights.POWER,1));}
            catch(SecurityException|IllegalArgumentException expected){rejected=true;}
            verify(rejected,"stale light control");
            rejected=false;
            try{Bridge.rpc(c,"scan",new Bundle());}
            catch(SecurityException|IllegalArgumentException expected){rejected=true;}
            verify(rejected,"unbound panel scan");
            rejected=false;
            try{Bridge.rpc(c,"timedOff",new Bundle());}
            catch(SecurityException|IllegalArgumentException expected){rejected=true;}
            verify(rejected,"unbound timer");
            // Exercise serialization in isolation. No fake device or reading is published.
            JSONObject json=new JSONObject(CardProvider.json(snapshot));
            verify("OTHER".equals(json.getString("mDeviceType")),"type");
            verify("DISCONNECTED".equals(json.getJSONObject("connection").getString("connectState")),"default connection");
            verify(json.getJSONArray("mBatteryInfoList").length()==0,"no battery");
            try(java.io.InputStream stream=resolver.openInputStream(Bridge.ICON)){
                android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();
                options.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeStream(stream,null,options);
                verify(options.outWidth==1000 && options.outHeight==1000,"X35 Pro provider image");
            }
            Activity a=startActivitySync(new Intent(c,DebugActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            PanelChecks.routes(c);
            checkCardLoss(c);
            if(testReconnect)checkReconnect(c);
            runOnMainSync(()->{
                CardControlsChecks.icon(a);
                CardControlsChecks.timer(a);
                int[] scans={0};
                Controls panel=new Controls(a,g->{throw new AssertionError("offline write");},r->{throw new AssertionError("offline light");},
                        r->{throw new AssertionError("offline timer");},()->{},()->scans[0]++,true);
                panel.render(snapshot);
                PanelChecks.layout(a,panel);
                verify(disabled(panel)==5,"offline panel");
                Bundle unavailable=new Bundle();
                unavailable.putBoolean("unavailable",true);
                panel.render(unavailable);
                verify(disabled(panel)==5 && find(panel,"打开 P2C")!=null && find(panel,"无法读取状态")!=null,
                        "unreachable provider should offer recovery, not a scan");
                panel.render(snapshot);
                find(panel,"开始扫描").performClick();
                verify(scans[0]==1,"scan action");
                Bundle live=new Bundle();
                live.putLong("statusAt",SystemClock.elapsedRealtime());live.putBoolean("known",true);
                live.putBoolean("on",true);live.putInt("mode",1);
                panel.render(live);
                verify(disabled(panel)==0 && find(panel,"开始扫描").getParent() instanceof View layer
                    && layer.getVisibility()==View.GONE,"mask removed on valid status");
                live.putLong("statusAt",SystemClock.elapsedRealtime()-Bridge.FRESH);
                panel.render(live);
                verify(disabled(panel)==5 && ((View)find(panel,"开始扫描").getParent()).getVisibility()==View.VISIBLE,
                    "expired status restores scan mask");
                checkLights(a,snapshot);
                LightingChecks.render(a);
                a.finish();
            });
            result.putString("status","PASS: scoped fan, timer draft, readback, expiry and cancellation, provider, stale requests, product image, home route isolation and fallback, sheet height/corners/scrolling, offline scan mask, readback expiry, lighting drafts, 13 motion illustrations, palette/brightness rendering, pause/page/detach lifecycle, provider lifetime and loss, isolated offline card, recovery"+(testReconnect?", automatic wait/pause/disable":"")+(testRadio && testReconnect?", long wait and radio restart":""));
            finish(Activity.RESULT_OK,result);
        }catch(Throwable t){
            result.putString("failure",android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void checkCardLoss(Context c)throws Exception {
        Bundle watchRequest=new Bundle();watchRequest.putBoolean("watch",true);
        IBinder token=Bridge.rpc(c,"state",watchRequest).getBinder("lifetime");
        verify(token!=null && token.isBinderAlive() && token==Bridge.rpc(c,"state",watchRequest).getBinder("lifetime"),
                "stable provider lifetime");
        CardWatch watch=new CardWatch();
        String id="p2c_"+"1".repeat(32),uri=Bridge.URI.toString();
        Bundle sample=new Bundle();
        sample.putString("id",id);sample.putBoolean("enabled",true);
        sample.putString("mac","02:00:00:00:00:35");sample.putString("label","极冷");
        sample.putBoolean("known",true);sample.putLong("statusAt",SystemClock.elapsedRealtime());
        watch.accept(sample);
        verify(watch.live(id) && !watch.live("other") && watch.fallback(uri)==null,"fresh snapshot");
        watch.lost();
        JSONObject row=new JSONObject(watch.fallback(uri));
        verify(!watch.live(id) && watch.fallback(uri+"/other")==null && id.equals(row.getString("mDeviceId"))
                && "DISCONNECTED".equals(row.getString("mConnectState")) && !row.getBoolean("isActive")
                && "DISCONNECTED".equals(row.getJSONObject("connection").getString("connectState"))
                && !row.getString("mDeviceName").contains("极冷"),"no stale green card or mode");
        watch.accept(sample);
        verify(watch.live(id) && watch.fallback(uri)==null,"recovery");
        sample.putLong("statusAt",SystemClock.elapsedRealtime()-Bridge.FRESH);
        watch.accept(sample);
        verify(!watch.live(id),"expired");
        sample.putBoolean("enabled",false);
        watch.accept(sample);watch.lost();
        verify(watch.fallback(uri)==null,"disabled integration must not recreate card");
    }
    private void await(java.util.function.BooleanSupplier done,String failure){
        long end=SystemClock.elapsedRealtime()+5000;
        while(!done.getAsBoolean() && SystemClock.elapsedRealtime()<end)SystemClock.sleep(50);
        verify(done.getAsBoolean(),failure);
    }
    private void checkReconnect(Context c){
        verify(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone"),"emulator only");
        verify(CoolerService.permitted(c) && Store.service==null,"requires BLE permissions, no service");
        SharedPreferences prefs=Bridge.prefs(c);
        verify(!prefs.contains("mac") && !prefs.contains("id"),"clean emulator only");
        // An unreachable address, never a fake BLE status or command.
        try{
            verify(AutoConnect.target(c)==null,"do not scan before binding");
            Store.remember(c,"02:00:00:00:00:01");
            AutoConnect.pause(c,true);
            AutoConnect.restore(c);
            waitForIdleSync();
            verify(AutoConnect.target(c)==null && Store.service==null,"manual pause");
            runOnMainSync(()->AutoConnect.setEnabled(c,true));
            await(()->Store.current.getBoolean("automatic"),"service failed to wait");
            if(testRadio){
                // Only on the dedicated read-only emulator, with its Bluetooth initially on.
                verify("等待 X35 Pro 上线".equals(Store.current.getString("phase")),"Bluetooth must be on");
                long session=Store.current.getLong("session");
                SystemClock.sleep(16500);
                verify(Store.service!=null && session==Store.current.getLong("session"),"unexpected 15s timeout");
                try{
                    radio("disable");
                    await(()->"等待蓝牙开启".equals(Store.current.getString("phase")),"did not suspend");
                    SystemClock.sleep(1500);
                }finally{radio("enable");}
                await(()->"等待 X35 Pro 上线".equals(Store.current.getString("phase")),"did not resume scan");
            }
            verify(!new DisplayState(Store.read(c)).ready && !Bridge.fresh(Store.read(c),"metricsAt"),
                "no synthetic readings while waiting");
            runOnMainSync(()->Store.service.disconnect());
            await(()->Store.service==null,"pause did not stop service");
            AutoConnect.restore(c);
            waitForIdleSync();
            verify(AutoConnect.paused(c) && Store.service==null,"manual disconnect was ignored");
            runOnMainSync(()->AutoConnect.setEnabled(c,true));
            await(()->Store.current.getBoolean("automatic"),"cannot resume after pause");
            runOnMainSync(()->AutoConnect.setEnabled(c,false));
            await(()->Store.service==null,"switch did not stop waiting");
            verify(AutoConnect.target(c)==null,"disabled resumed");
        }finally{
            runOnMainSync(()->{if(Store.service!=null)Store.service.disconnect();});
            prefs.edit().remove("id").remove("mac").remove("autoConnect").remove("autoPaused").apply();
            Store.publish(c,new Bundle());
        }
    }
    // Invoked only by the isolated AVD test. Association is provided by Android's CDM shell.
    private void checkSystemWake(Context c,Bundle result){
        String mac="02:00:00:00:00:35";
        verify(Build.MODEL.contains("sdk_gphone") && SystemWake.supported(c) && CoolerService.permitted(c),
                "use the dedicated AVD with nearby devices granted");
        SharedPreferences p=Bridge.prefs(c);
        android.companion.CompanionDeviceManager manager=c.getSystemService(android.companion.CompanionDeviceManager.class);
        java.util.List<android.companion.AssociationInfo> links=manager.getMyAssociations();
        verify(links.size()==1 && mac.equalsIgnoreCase(String.valueOf(links.get(0).getDeviceMacAddress())),"test association only");
        int id=links.get(0).getId();
        if("prepare".equals(wakeTest)){
            verify(!p.contains("id") && !p.contains("mac") && Store.service==null,"expected clean emulator");
            runOnMainSync(()->{
                Store.remember(c,mac);
                AutoConnect.restore(c);
                verify(SystemWake.accepts(c,id) && !SystemWake.accepts(c,id+1),"wrong association gate");
                SystemWake.appeared(c,id+1);
                AutoConnect.pause(c,true);
                SystemWake.appeared(c,id);
                verify(!SystemWake.armed(c),"paused but armed");
                AutoConnect.pause(c,false);
                AutoConnect.setEnabled(c,false);
                SystemWake.appeared(c,id);
                verify(!SystemWake.armed(c),"disabled but armed");
            });
            waitForIdleSync();
            verify(Store.service==null,"stale wake started a service");
            runOnMainSync(()->AutoConnect.setEnabled(c,true));
            waitForIdleSync();
            verify(Store.service==null && SystemWake.accepts(c,id),"did not hand off to Android");
            verify("系统等待中".equals(new DisplayState(Store.read(c)).status),"idle phase");
            verify(p.edit().commit(),"could not flush test fixture");
            result.putString("status","PASS: association "+id+", wrong ID, pause, disable, re-arm without service");
        }else if("cleanup".equals(wakeTest)){
            verify(mac.equals(p.getString("mac",null)),"not a test fixture");
            verify(!new DisplayState(Store.read(c)).ready,"unexpected reading");
            runOnMainSync(()->{
                AutoConnect.pause(c,true);
                verify(SystemWake.remove(c),"disassociate");
                p.edit().remove("id").remove("mac").remove("autoConnect").remove("autoPaused").apply();
                SystemWake.appeared(c,id);
            });
            waitForIdleSync();
            verify(!SystemWake.armed(c) && Store.service==null && p.edit().commit(),"stale association");
            result.putString("status","PASS: unlinked, stale event ignored");
        }else throw new AssertionError("unknown wake test");
    }
    private void radio(String command){
        try(java.io.InputStream stream=new ParcelFileDescriptor.AutoCloseInputStream(
                getUiAutomation().executeShellCommand("svc bluetooth "+command))){
            while(stream.read()!=-1){}
        }catch(java.io.IOException e){throw new AssertionError(e);}
    }
    private TextView find(View v,String text){
        if(v instanceof TextView t && text.contentEquals(t.getText()))return t;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            TextView t=find(g.getChildAt(i),text);if(t!=null)return t;
        }
        return null;
    }
    private TextView selected(View v,String text){
        if(v instanceof TextView t && text.contentEquals(t.getText()) && t.isSelected())return t;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            TextView t=selected(g.getChildAt(i),text);if(t!=null)return t;
        }
        return null;
    }
    // Detached test view only. No service, no Store publication and no GATT writes.
    private void checkLights(Activity a,Bundle snapshot){
        java.util.List<Bundle> out=new java.util.ArrayList<>();
        LightPanel ui=new LightPanel(a,out::add,()->{});
        ui.render(snapshot);
        for(int i=1;i<=13;i++)verify(find(ui,Lights.NAMES[i])!=null,"missing effect "+i);
        // The full-page editor can be torn down when another tab is selected.
        LightPanel.Draft draft=new LightPanel.Draft();
        LightPanel tab=new LightPanel(a,out::add,null,draft);
        tab.render(snapshot);
        find(tab,"常亮").performClick();find(tab,"三色").performClick();
        LightPanel returned=new LightPanel(a,out::add,null,draft);
        returned.render(snapshot);
        verify(find(returned,"灯效设置")==null && find(returned,"三色").isSelected() &&
               find(returned,"应用设置")==null && out.isEmpty(),"offline draft across tabs");
        draft.slot=2;draft.colors[2]=0x36b1ed;
        LightPanel.Draft reopened=draft.preview(13);
        LightPanel quick=new LightPanel(a,out::add,null,reopened);
        quick.render(snapshot);
        verify(find(quick,"三色").isSelected() && find(quick,"HEX  #36B1ED")!=null &&
                find(quick,"应用设置")==null,"reopen same effect and slot");
        LightPanel list=new LightPanel(a,out::add,null,reopened.open(true));
        list.render(snapshot);
        for(int i=1;i<=13;i++)verify(find(list,Lights.NAMES[i])!=null,"all effects from home");
        find(list,"极光").performClick();
        verify(find(list,"双色")!=null && find(list,"三色")==null && out.isEmpty(),"offline shortcut color limits");
        find(ui,"常亮").performClick();find(ui,"三色").performClick();
        verify(find(ui,"灯效速度")==null && find(ui,"应用设置")==null && out.isEmpty(),"offline controls");
        Bundle b=new Bundle();
        b.putLong("session",42);b.putLong("statusAt",SystemClock.elapsedRealtime());
        b.putBoolean("known",true);b.putBoolean("on",true);b.putInt("mode",2);b.putInt("gear",3);
        b.putLong("ledAt",SystemClock.elapsedRealtime());
        b.putByteArray("led",Protocol.frame(0x20a8,1,12,4,2,0,11,22,33,44,55,66,77,88,99));
        LightPanel onlineList=new LightPanel(a,out::add,null,new LightPanel.Draft().open(true));
        onlineList.render(b);
        verify(selected(onlineList,"缓冲")!=null,"open all on first readback");
        selected(onlineList,"缓冲").performClick();
        verify(find(onlineList,"炫彩").isSelected() && out.isEmpty(),"current effect does not send");
        returned.render(b);
        verify(find(returned,"三色")==null && find(returned,"炫彩").isSelected() &&
               !find(returned,"应用设置").isEnabled() && out.isEmpty(),"discard offline draft on connection");
        ui.render(b);
        verify(new DisplayState(b).selected==Protocol.SMART,"smart ignores previous gear");
        verify(find(ui,"灯效速度")!=null && find(ui,"颜色选取")==null,"rainbow controls");
        find(ui,"双色").performClick();
        verify(find(ui,"颜色选取")!=null && out.isEmpty(),"draft");
        find(ui,"应用设置").performClick();
        verify(out.size()==1 && out.get(0).getInt("command")==Lights.PARAMS &&
            java.util.Arrays.equals(out.get(0).getIntArray("payload"),new int[]{12,4,2,2,11,22,33,44,55,66,77,88,99}),"color preservation");
        b.putLong("ledAt",SystemClock.elapsedRealtime()-Bridge.FRESH);ui.render(b);
        verify(find(ui,"应用设置")==null && !new DisplayState(b).canToggle(),"expired lights");
    }
    private int disabled(View v){
        if(v instanceof Button && !v.isEnabled())return 1;
        int count=0;
        if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)count+=disabled(group.getChildAt(i));
        return count;
    }
}
