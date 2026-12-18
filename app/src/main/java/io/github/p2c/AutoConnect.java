package io.github.p2c;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

// The switch is a preference. A deliberate disconnect pauses it until a manual connect.
public final class AutoConnect extends BroadcastReceiver {
    static boolean enabled(Context context){
        return Bridge.prefs(context).getBoolean("autoConnect",true);
    }
    static boolean paused(Context context){
        return Bridge.prefs(context).getBoolean("autoPaused",false);
    }
    static void pause(Context context,boolean paused){
        Bridge.prefs(context).edit().putBoolean("autoPaused",paused).apply();
        SystemWake.sync(context);
    }
    static String target(Context context){
        SharedPreferences p=Bridge.prefs(context);
        String mac=p.getString("mac",null);
        if(!enabled(context) || paused(context) || !Bridge.owns(p.getString("id",null))
                || !BluetoothAdapter.checkBluetoothAddress(mac))return null;
        return mac;
    }
    static void restore(Context context){
        if(SystemWake.sync(context))return;
        start(context,0);
    }
    static void start(Context context,int wakeId){
        if(Store.service!=null || target(context)==null || !CoolerService.permitted(context))return;
        try{
            context.startForegroundService(new Intent(context,CoolerService.class).putExtra("automatic",true)
                    .putExtra("targetId",Bridge.prefs(context).getString("id",null)).putExtra("wakeId",wakeId));
        }catch(RuntimeException e){
            SystemWake.report(context,"后台启动受限，点「重新连接」 · "+e.getClass().getSimpleName());
        }
    }
    static void setEnabled(Context context,boolean on){
        Bridge.prefs(context).edit().putBoolean("autoConnect",on).remove("autoPaused").apply();
        Bridge.log(on?"已开启自动连接":"已关闭自动连接");
        if(on)restore(context);
        else{
            SystemWake.sync(context);
            if(Store.service!=null)Store.service.cancelAutomatic();
        }
    }
    @Override public void onReceive(Context context,Intent intent){
        if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) ||
                Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))restore(context);
    }
}
