package io.github.p2c;

import android.content.Context;
import android.content.Intent;
import java.lang.reflect.Method;

// Bound only in the 17.1.5 cards process. No global Intent or Bluetooth interception.
final class PanelRoute {
    static final String DETAIL="com.oplus.mydevices.bluetooth.BlueToothDetailActivity";
    private final Method lookup,owner,deviceId,connection;
    final Method click;

    PanelRoute(Class<?> action,Class<?> device)throws ReflectiveOperationException {
        click=action.getDeclaredMethod("w",String.class);
        lookup=action.getDeclaredMethod("n",String.class);
        if(click.getReturnType()!=android.os.Bundle.class || lookup.getReturnType()!=device)
            throw new NoSuchMethodException("QuickAppCardAction contract");
        owner=device.getMethod("getDeviceAppPackage");
        deviceId=device.getMethod("getMyDeviceId");
        connection=device.getMethod("getDeviceConnectState");
    }

    boolean home(Context context,Object action,String id,boolean enabled,boolean nativePanel)
            throws ReflectiveOperationException {
        if(!enabled || !Bridge.owns(id))return false;
        Object device=lookup.invoke(action,id);
        if(device==null || !Bridge.APP.equals(owner.invoke(device)) || !id.equals(deviceId.invoke(device)))
            return false;
        Object state=connection.invoke(device);
        boolean connected=state instanceof Enum<?> value && "CONNECTED".equals(value.name());
        launch(context,id,nativePanel && connected);
        return true;
    }

    static void launch(Context context,String id,boolean hostPanel){
        Intent intent=new Intent(Bridge.PANEL).putExtra("device_id",id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if(hostPanel){
            try{
                context.startActivity(intent.setClassName(Bridge.HOST,DETAIL));
                return;
            }catch(android.content.ActivityNotFoundException | SecurityException e){
                Bridge.log("路由 · 宿主启动受限，转到 P2C · "+e.getClass().getSimpleName());
            }
        }
        context.startActivity(intent.setClassName(Bridge.APP,Bridge.APP+".DebugActivity"));
    }
}
