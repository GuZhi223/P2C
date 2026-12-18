package io.github.p2c;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import java.util.*;

final class Bridge {
    static final String APP="io.github.p2c", HOST="com.heytap.mydevices", AUTH=APP+".devices";
    static final Uri URI=Uri.parse("content://"+AUTH+"/device_info_table_new");
    static final Uri ICON=Uri.parse("content://"+AUTH+"/icons/p2c-cooler.png");
    static final String PANEL="com.oplus.mydevices.ACTION_DEVICE_DETAILED_PANEL";
    static final String PAGE="com.oplus.mydevices.ACTION_DEVICE_DETAILED_PAGE";
    static final long FRESH=10000;
    static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ArrayDeque<String> history=new ArrayDeque<>();
    static synchronized void log(String s){
        if(history.size()>=100) history.removeFirst();
        history.addFirst(android.text.format.DateFormat.format("HH:mm:ss",System.currentTimeMillis())+"  "+s);
        Log.i("P2C",s);
    }
    static synchronized String logs(){return String.join("\n",history);}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("p2c",0);}
    static boolean enabled(Context c){return prefs(c).getBoolean("integration",true);}
    static boolean owns(String id){return id!=null && id.matches("p2c_[0-9a-f]{32}");}
    static boolean fresh(Bundle state,String key){
        long delta=SystemClock.elapsedRealtime()-state.getLong(key,-FRESH);
        return delta>=0 && delta<FRESH;
    }
    static boolean connected(Bundle b){return b.getBoolean("known") && fresh(b,"statusAt");}
    static String shortAddress(String s){return s==null||s.length()<5?"":s.substring(s.length()-5);}
    static Bundle rpc(Context c,String action,Bundle extras){
        return c.getContentResolver().call(URI,action,null,extras);
    }
}
