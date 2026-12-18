package io.github.p2c;

import androidx.annotation.RequiresApi;
import android.companion.AssociationInfo;
import android.companion.CompanionDeviceService;
import android.companion.DevicePresenceEvent;

// Only Android may bind this service. Presence is a reason to scan, never a reading.
public final class PresenceService extends CompanionDeviceService {
    @SuppressWarnings("deprecation")
    @Override public void onDeviceAppeared(AssociationInfo info){
        SystemWake.appeared(this,info.getId());
    }
    @RequiresApi(36)
    @Override public void onDevicePresenceEvent(DevicePresenceEvent event){
        int type=event.getEvent();
        if(type==DevicePresenceEvent.EVENT_BLE_APPEARED || type==DevicePresenceEvent.EVENT_BT_CONNECTED)
            SystemWake.appeared(this,event.getAssociationId());
        // A connected peripheral may stop advertising. Only GATT/expiry can end a session.
    }
}
