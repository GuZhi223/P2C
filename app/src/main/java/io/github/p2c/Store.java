package io.github.p2c;

import android.content.*;
import android.os.*;
import java.util.UUID;

// Only the module process holds state. No measurements survive service/process death.
final class Store {
    static volatile Bundle current=new Bundle();
    static volatile CoolerService service;
    static volatile String hostReport="尚未收到设备空间回报";
    static volatile String routeReport="";
    static void publish(Context c,Bundle state){
        Bundle b=new Bundle(state);
        b.putLong("revision",SystemClock.elapsedRealtimeNanos());
        b.putLong("timestamp",System.currentTimeMillis());
        current=b;
        notifyHost(c);
    }
    static void notifyHost(Context c){
        try{c.getContentResolver().notifyChange(Bridge.URI,null);}
        catch(RuntimeException e){Bridge.log("变更通知失败 "+e.getClass().getSimpleName());}
    }
    static String remember(Context c,String mac){
        SharedPreferences p=Bridge.prefs(c);
        if(!mac.equals(p.getString("mac",null)) || !Bridge.owns(p.getString("id",""))){
            if(p.contains("mac"))SystemWake.remove(c);
            p.edit().putString("mac",mac).putString("id","p2c_"+UUID.randomUUID().toString().replace("-","")).apply();
        }
        return p.getString("id","");
    }
    static Bundle read(Context c){
        Bundle b=new Bundle(current);
        SharedPreferences p=Bridge.prefs(c);
        b.putString("id",p.getString("id",""));
        b.putString("mac",p.getString("mac",""));
        b.putBoolean("enabled",Bridge.enabled(c));
        b.putBoolean("running",service!=null);
        b.putBoolean("autoConnect",AutoConnect.enabled(c));
        b.putBoolean("autoPaused",AutoConnect.paused(c));
        if(service==null && SystemWake.armed(c))b.putString("phase","系统等待中");
        b.putBoolean("native",p.getBoolean("native",true));
        return b;
    }
    static void request(String id,long session,int gear){
        CoolerService s=service;
        if(s!=null && Bridge.owns(id) && id.equals(current.getString("id"))
           && session==current.getLong("session") && Protocol.allowed(gear,current.getBoolean("on"))) s.change(gear);
        else Bridge.log("请求已过期或服务未连接");
    }
    static void light(Bundle request){
        String id=request.getString("id");
        CoolerService s=service;
        if(s!=null && Bridge.owns(id) && id.equals(current.getString("id"))
            && request.getLong("session")==current.getLong("session"))
            s.light(request.getInt("command"),request.getIntArray("payload"),request.getByteArray("base"));
        else Bridge.log("灯效请求已过期或服务未连接");
    }
    static void timedOff(Bundle request){
        String id=request.getString("id");
        CoolerService s=service;
        if(s!=null && Bridge.owns(id) && id.equals(current.getString("id"))
            && request.getLong("session")==current.getLong("session"))
            s.timedOff(request.getInt("option",-1),request.getInt("duration",-1),request.getInt("from",-1));
        else Bridge.log("定时请求已过期或服务未连接");
    }
}
