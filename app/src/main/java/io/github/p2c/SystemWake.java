package io.github.p2c;

import androidx.annotation.RequiresApi;
import android.bluetooth.le.ScanFilter;
import android.companion.*;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

// Access from the app's main thread. The association lives in Android, not in the BLE service.
// A cached registration is only a gate: validate every wake against the live association list.
final class SystemWake {
    private static final String WATCH="watchId", LINK="associationId", NOTE="wakeNote";
    static boolean supported(Context c){
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)
                && c.getSystemService(CompanionDeviceManager.class)!=null;
    }
    static boolean linked(Context c){return Bridge.prefs(c).getInt(LINK,0)>0;}
    static boolean armed(Context c){
        return Bridge.prefs(c).getInt(WATCH,0)>0 && AutoConnect.target(c)!=null && CoolerService.permitted(c);
    }
    static String note(Context c){return Bridge.prefs(c).getString(NOTE,"");}
    static void report(Context c,String message){
        Bridge.log("系统唤醒 · "+message);
        String time=android.text.format.DateFormat.format("MM-dd HH:mm:ss",System.currentTimeMillis()).toString();
        Bridge.prefs(c).edit().putString(NOTE,time+"  "+message).apply();
    }
    static void request(Context c,CompanionDeviceManager.Callback callback){
        String mac=AutoConnect.target(c);
        if(mac==null || !supported(c) || !CoolerService.permitted(c)){
            callback.onFailure("无法关联");return;
        }
        // Use the BLE filter, not the classic BluetoothDeviceFilter (which can trigger bonding).
        BluetoothLeDeviceFilter filter=new BluetoothLeDeviceFilter.Builder().setScanFilter(
            new ScanFilter.Builder().setDeviceAddress(mac).build()).build();
        AssociationRequest request=new AssociationRequest.Builder().setSingleDevice(true)
                .addDeviceFilter(filter).build();
        c.getSystemService(CompanionDeviceManager.class).associate(request,c.getMainExecutor(),callback);
    }
    private static AssociationInfo find(Context c,String mac){
        if(mac==null || !supported(c))return null;
        for(AssociationInfo info:c.getSystemService(CompanionDeviceManager.class).getMyAssociations()){
            if(info.getDeviceMacAddress()!=null && mac.equalsIgnoreCase(info.getDeviceMacAddress().toString()))
                return info;
        }
        return null;
    }
    @RequiresApi(36)
    private static void observeById(CompanionDeviceManager manager,int id,boolean on){
        ObservingDevicePresenceRequest r=new ObservingDevicePresenceRequest.Builder().setAssociationId(id).build();
        if(on)manager.startObservingDevicePresence(r);
        else manager.stopObservingDevicePresence(r);
    }
    @SuppressWarnings("deprecation")
    private static void observe(Context c,AssociationInfo info,boolean on){
        CompanionDeviceManager manager=c.getSystemService(CompanionDeviceManager.class);
        if(Build.VERSION.SDK_INT>=36)observeById(manager,info.getId(),on);
        else{
            String mac=info.getDeviceMacAddress().toString().toUpperCase(java.util.Locale.ROOT);
            if(on)manager.startObservingDevicePresence(mac);
            else manager.stopObservingDevicePresence(mac);
        }
    }
    // Reconcile after foreground entry, reboot, upgrade, pairing, pause and permission changes.
    static boolean sync(Context c){
        SharedPreferences p=Bridge.prefs(c);
        int old=p.getInt(WATCH,0);
        String mac=p.getString("mac",null);
        boolean on=AutoConnect.target(c)!=null && CoolerService.permitted(c);
        if(!on)p.edit().remove(WATCH).apply();
        try{
            AssociationInfo info=find(c,mac);
            if(info==null){
                if(linked(c) || old!=0){
                    p.edit().remove(LINK).remove(WATCH).apply();
                    report(c,"系统关联已失效，改用应用等待");
                }
                return false;
            }
            p.edit().putInt(LINK,info.getId()).apply();
            observe(c,info,on);
            if(on)p.edit().putInt(WATCH,info.getId()).apply();
            if(on && old!=info.getId())report(c,"已登记，等待散热器通电");
            if(!on && old!=0)report(c,"已停止等待");
            return on;
        }catch(RuntimeException e){
            p.edit().remove(WATCH).apply();
            report(c,(on?"登记失败，改用应用等待":"停止等待失败，已忽略唤醒")+" · "+e.getClass().getSimpleName());
            return false;
        }
    }
    static boolean remove(Context c){
        SharedPreferences p=Bridge.prefs(c);
        String mac=p.getString("mac",null);
        p.edit().remove(WATCH).remove(LINK).remove(NOTE).apply();
        try{
            AssociationInfo info=find(c,mac);
            if(info!=null){
                c.getSystemService(CompanionDeviceManager.class).disassociate(info.getId());
                Bridge.log("系统唤醒 · 已解除关联");
            }
            return true;
        }catch(RuntimeException e){
            report(c,"解除关联失败 · "+e.getClass().getSimpleName());
            return false;
        }
    }
    static boolean accepts(Context c,int id){
        if(id<=0 || !armed(c) || id!=Bridge.prefs(c).getInt(WATCH,0))return false;
        try{
            AssociationInfo info=find(c,AutoConnect.target(c));
            return info!=null && id==info.getId();
        }catch(RuntimeException e){
            report(c,"无法核对系统关联 · "+e.getClass().getSimpleName());
            return false;
        }
    }
    static void appeared(Context c,int id){
        if(!accepts(c,id)){Bridge.log("系统唤醒 · 忽略无效或已暂停的关联");return;}
        if(Store.service!=null)return;
        report(c,"系统发现设备，开始核对蓝牙广播");
        AutoConnect.start(c,id);
    }
}
