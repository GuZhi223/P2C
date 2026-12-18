package io.github.p2c;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import org.json.*;
import java.io.*;
import java.util.*;

public final class CardProvider extends ContentProvider {
    // An inert lifetime token. Recipients get death notifications, no control interface.
    private final Binder lifetime=new Binder();
    private static final String[] COLUMNS={"device_id","device_mac","device_data","authority"};
    private static final Uri ICON=Bridge.ICON;
    @Override public boolean onCreate(){return true;}
    private Context checked(){
        Context c=Objects.requireNonNull(getContext());
        int uid=Binder.getCallingUid();
        if(uid==android.os.Process.myUid())return c;
        try{
            if(Bridge.HOST.equals(getCallingPackage()) &&
                c.getPackageManager().getPackageUid(Bridge.HOST,0)==uid) return c;
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        throw new SecurityException("P2C caller rejected");
    }
    @Override public String getType(Uri u){
        return ICON.equals(u)?"image/png":Bridge.URI.equals(u)?"vnd.android.cursor.dir/vnd.p2c.device":null;
    }
    static String json(Bundle b) throws JSONException {
        boolean active=Bridge.connected(b);
        String connection=active?"CONNECTED":"DISCONNECTED";
        long time=b.getLong("timestamp",System.currentTimeMillis());
        String label="派威 X35 Pro"+(active?" · "+b.getString("label"):"");
        return new JSONObject().put("mDeviceId",b.getString("id")).put("mMacAddress",b.getString("mac"))
            .put("mDeviceName",label).put("modelId","P2C_X35PRO").put("mDeviceType","OTHER")
            .put("mAuthority",Bridge.AUTH).put("mConnectState",connection).put("isActive",active)
            .put("connection",new JSONObject().put("connectState",connection)
                .put("coordinationState","DEFAULT").put("lastConnectTime",b.getLong("connectedAt"))
                .put("lastDisconnectTime",b.getLong("disconnectedAt")))
            .put("mBatteryInfoList",new JSONArray()).put("mBatteryList",new JSONArray())
            .put("iconUrl",ICON.toString()).put("mIconUrl",ICON.toString())
            .put("cardStyle",1).put("versionCode",1).put("feature",0)
            .put("timestamp",time).put("revision",b.getLong("revision")).toString();
    }
    @Override public Cursor query(Uri u,String[] columns,String where,String[] args,String sort){
        Context c=checked();
        if(!Bridge.URI.equals(u) || sort!=null)throw new IllegalArgumentException();
        String[] selected=columns==null?COLUMNS:columns;
        for(String k:selected) if(!Arrays.asList(COLUMNS).contains(k))throw new IllegalArgumentException();
        MatrixCursor rows=new MatrixCursor(selected,1);
        rows.setNotificationUri(c.getContentResolver(),Bridge.URI);
        Bundle b=Store.read(c);
        String id=b.getString("id");
        if(!b.getBoolean("enabled") || !Bridge.owns(id))return rows;
        Map<String,String> data=new HashMap<>();
        data.put("device_id",id);data.put("device_mac",b.getString("mac"));data.put("authority",Bridge.AUTH);
        if(where!=null && !where.isBlank()){
            String expr=where.replace(" ","");
            if(!expr.matches("(device_id|device_mac|authority)=\\?") || args==null || args.length!=1)
                throw new IllegalArgumentException();
            if(!data.get(expr.split("=")[0]).equals(args[0]))return rows;
        }
        try{data.put("device_data",json(b));}catch(JSONException e){throw new IllegalStateException(e);}
        MatrixCursor.RowBuilder row=rows.newRow();
        for(String k:selected) row.add(data.get(k));
        return rows;
    }
    @Override public Bundle call(String method,String arg,Bundle extras){
        Context c=checked();
        Bundle b=Store.read(c);
        if("state".equals(method)){
            if(extras!=null && extras.getBoolean("watch"))b.putBinder("lifetime",lifetime);
            return b;
        }
        if("report".equals(method) && extras!=null){
            String msg=extras.getString("msg","");
            if(msg.length()<=140){
                if(msg.startsWith("面板") || msg.startsWith("路由")) Store.routeReport=msg;
                else Store.hostReport=msg;
                Bridge.log("宿主 · "+msg);
            }
            return Bundle.EMPTY;
        }
        if(!b.getBoolean("enabled") || !b.getBoolean("native") || extras==null)throw new SecurityException();
        String id=extras.getString("id","");
        int target=extras.getInt("target");
        long session=extras.getLong("session");
        if(!Bridge.owns(id) || !id.equals(b.getString("id")) || session!=b.getLong("session"))
            throw new IllegalArgumentException();
        if("scan".equals(method)){
            if(b.getBoolean("running") || new DisplayState(b).ready || !CoolerService.permitted(c))
                return Bundle.EMPTY;
            Bundle response=new Bundle();
            try{
                Intent start=new Intent(c,CoolerService.class).putExtra("scanId",id);
                response.putBoolean("started",c.startForegroundService(start)!=null);
            }catch(RuntimeException e){Bridge.log("面板扫描受限 "+e.getClass().getSimpleName());}
            return response;
        }
        if(!("gear".equals(method) || "light".equals(method) || "timedOff".equals(method)))throw new SecurityException();
        DisplayState d=new DisplayState(b);
        if(!d.ready || !d.idle())throw new IllegalArgumentException();
        if("timedOff".equals(method)){
            if(!d.canTime() || d.timer.option()!=extras.getInt("from",-1) ||
               TimedOff.Change.create(extras.getInt("option",-1),extras.getInt("duration",-1))==null)
                throw new IllegalArgumentException();
            Bridge.MAIN.post(()->{if(Bridge.enabled(c) && Bridge.prefs(c).getBoolean("native",true))
                Store.timedOff(extras);});
            return Bundle.EMPTY;
        }
        if("light".equals(method)){
            if(!Arrays.equals(b.getByteArray("led"),extras.getByteArray("base")) ||
                Lights.Change.create(d.led,d.powered,extras.getInt("command"),extras.getIntArray("payload"))==null)
                throw new IllegalArgumentException();
            Bridge.MAIN.post(()->{if(Bridge.enabled(c) && Bridge.prefs(c).getBoolean("native",true))
                Store.light(extras);});
            return Bundle.EMPTY;
        }
        if(!Protocol.allowed(target,b.getBoolean("on")))throw new IllegalArgumentException();
        Bridge.MAIN.post(()->{if(Bridge.enabled(c) && Bridge.prefs(c).getBoolean("native",true))
            Store.request(id,session,target);});
        return Bundle.EMPTY;
    }
    @Override public synchronized ParcelFileDescriptor openFile(Uri u,String mode) throws FileNotFoundException {
        Context c=checked();
        if(!ICON.equals(u) || !"r".equals(mode) || !Bridge.enabled(c))throw new FileNotFoundException();
        File icon=new File(c.getCacheDir(),"p2c-card.png");
        if(!icon.isFile()){
            File temp=new File(c.getCacheDir(),"p2c-card.tmp");
            try(InputStream in=c.getResources().openRawResource(R.raw.p2c_card);
                FileOutputStream out=new FileOutputStream(temp)){
                byte[] buf=new byte[16384];
                for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);
            }
            catch(IOException e){throw new FileNotFoundException();}
            if(!temp.renameTo(icon))throw new FileNotFoundException();
        }
        return ParcelFileDescriptor.open(icon,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
