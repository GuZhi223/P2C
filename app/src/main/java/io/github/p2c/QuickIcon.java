package io.github.p2c;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;
import android.widget.ImageView;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

// SystemUI 16.99.12 draws a local icon for OTHER, ignoring the product picture URI.
// The stock binder runs first on every bind, including recycled rows and theme changes.
final class QuickIcon {
    static final String SYSTEM="com.android.systemui";
    private static final String SDK="com.oplus.deviceplugin.sdk.";
    final Method[] bindings=new Method[2];
    private final Class<?> square;
    private final Method id,kind,state,events,action,pkg,params,key,value;
    private boolean checked,compatible,reported,warned;
    private int imageId,fanId,blueId;

    QuickIcon(ClassLoader loader)throws ReflectiveOperationException {
        this(loader.loadClass(SDK+"entity.PanelDevice"),loader.loadClass(SDK+"entity.ClickEvent"),
            loader.loadClass(SDK+"entity.ClickParam"),loader.loadClass(SDK+"ui.view.separatecardview.SquareDeviceCardView"));
        Class<?> bind=loader.loadClass(SDK+"utils.ViewExtKt");
        Class<?> layout=loader.loadClass(SDK+"ui.view.progressbar.BatteryCircularProgressLayout");
        if(!View.class.isAssignableFrom(layout))throw new NoSuchMethodException("layout");
        for(int i=0;i<2;i++){
            Method m=bind.getDeclaredMethod(i==0?"bindDeviceIcon":"bindDeviceIconGlobalTheme",
                layout,id.getDeclaringClass(),boolean.class);
            if(!Modifier.isStatic(m.getModifiers()) || m.getReturnType()!=void.class)throw new NoSuchMethodException(m.getName());
            bindings[i]=m;
        }
    }
    QuickIcon(Class<?> device,Class<?> event,Class<?> param,Class<?> square)throws NoSuchMethodException {
        this.square=square;
        id=device.getMethod("getDeviceId");kind=device.getMethod("getDeviceType");
        state=device.getMethod("getDeviceState");events=device.getMethod("getClickEvents");
        action=event.getMethod("getAction");pkg=event.getMethod("getPackageName");params=event.getMethod("getParams");
        key=param.getMethod("getKey");value=param.getMethod("getValue");
    }
    boolean matches(Object data)throws ReflectiveOperationException {
        if(data==null || !Bridge.owns((String)id.invoke(data)) ||
           !(kind.invoke(data) instanceof Enum<?> type) || !"OTHER".equals(type.name()))return false;
        if(!(events.invoke(data) instanceof List<?> clicks))return false;
        for(Object click:clicks){
            if(!Bridge.PANEL.equals(action.invoke(click)))continue;
            Object owner=pkg.invoke(click);
            if(!Bridge.APP.equals(owner) && !Bridge.HOST.equals(owner))continue;
            if(params.invoke(click) instanceof List<?> args)
                for(Object arg:args)
                    if("model_id".equals(key.invoke(arg)) && "P2C_X35PRO".equals(value.invoke(arg)))return true;
        }
        return false;
    }
    @SuppressLint("DiscouragedApi") // Resolve the host's resources by name, never by the module's R IDs.
    private boolean supported(Context c)throws Exception {
        if(!checked){
            checked=true;
            if(c.getPackageManager().getPackageInfo(SYSTEM,0).getLongVersionCode()!=169912){
                Bridge.log("控制中心版本未适配，保留系统图标");return false;
            }
            Resources r=c.getResources();
            imageId=r.getIdentifier("device_image","id",SYSTEM);
            fanId=r.getIdentifier("ic_device_fan_on","drawable",SYSTEM);
            blueId=r.getIdentifier("coui_color_primary_blue","color",SYSTEM);
            compatible=imageId!=0 && fanId!=0 && blueId!=0;
            if(!compatible)Bridge.log("缺少控制中心风扇资源");
        }
        return compatible;
    }
    void bind(View layout,Object data)throws Exception {
        if(layout==null || !matches(data))return;
        ViewParent parent=layout.getParent();
        while(parent!=null && !square.isInstance(parent))parent=parent.getParent();
        if(parent==null || !supported(layout.getContext()))return;
        int mode=(Integer)state.invoke(data);
        if(mode<1 || mode>3 || !(layout.findViewById(imageId) instanceof ImageView image))return;
        Drawable fan=image.getContext().getDrawable(fanId);
        if(fan==null)return;
        boolean dark=(image.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        show(image,fan,image.getContext().getColor(blueId),mode==1,dark);
        if(!reported){reported=true;Bridge.log("控制中心 · 已使用系统风扇剪影");}
    }
    static void show(ImageView image,Drawable fan,int blue,boolean online,boolean dark){
        // Only mutate our drawable. Leave the view's theme filter, alpha, bounds and listeners alone.
        Drawable icon=fan.mutate();
        icon.setTint(online?blue:(dark?0xfff2f4fa:0xffffffff));
        icon.setAlpha(online?255:160);
        image.setImageDrawable(icon);
    }
    void failed(Throwable e){
        if(!warned){warned=true;Bridge.log("控制中心保留原图 · "+e.getClass().getSimpleName());}
    }
}
