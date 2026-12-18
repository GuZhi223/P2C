package io.github.p2c;

import android.os.Bundle;
import android.os.SystemClock;
import org.json.JSONException;

// Each MyDevices process owns one watch. Only the worker writes it.
// A failed provider read must never leave a previously green card online.
final class CardWatch {
    private volatile String offline;
    private volatile String device="";
    private volatile long validUntil;
    private String address;
    private volatile boolean unavailable;

    void accept(Bundle b){
        String id=b.getString("id","");
        boolean enabled=b.getBoolean("enabled") && Bridge.owns(id);
        validUntil=0;
        offline=null;
        address=enabled?b.getString("mac"):null;
        device=enabled?id:"";
        if(enabled && Bridge.connected(b))validUntil=b.getLong("statusAt")+Bridge.FRESH;
        unavailable=false;
    }
    boolean live(String id){
        return !unavailable && device.equals(id) && SystemClock.elapsedRealtime()<validUntil;
    }
    long nextCheck(){
        long expiry=validUntil;
        return expiry==0?15000:Math.max(1,expiry-SystemClock.elapsedRealtime());
    }
    boolean unavailable(){return unavailable;}
    String device(){return device;}
    void lost() throws JSONException {
        validUntil=0;
        unavailable=true;
        if(device.isEmpty() || offline!=null)return;
        // Build from identity only. Never retain a reading, mode or control session in the host.
        Bundle identity=new Bundle();
        identity.putString("id",device);
        identity.putString("mac",address);
        offline=CardProvider.json(identity);
    }
    String fallback(String uri){
        return Bridge.URI.toString().equals(uri)?offline:null;
    }
}
