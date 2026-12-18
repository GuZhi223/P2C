package io.github.p2c;

import android.app.*;
import android.content.*;
import android.database.*;
import android.os.*;
import android.widget.ScrollView;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class HostHook implements IXposedHookLoadPackage {
    private static final String CORE="com.heytap.mydevices.core.";
    private static final String CONFIG="com.oplus.mydevices.domain.entities.config.";
    private Context host;
    private ClassLoader loader;
    private Handler worker;
    private Object observer;
    private String seen="";
    private String shown="";
    private int failures;
    private final CardWatch watch=new CardWatch();
    private IBinder lifetime;
    private final IBinder.DeathRecipient died=()->worker.post(()->{
        if(lifetime!=null && !lifetime.isBinderAlive()){
            lifetime=null;
            Bridge.log("卡片 · P2C 进程已退出，重新核对");
            sync();
        }
    });
    private volatile boolean usePanel=true;
    private volatile boolean enabled=true;
    private Method add,update,remove;
    private boolean initialized;
    private final Runnable sync=this::sync;

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if(QuickIcon.SYSTEM.equals(p.packageName) && QuickIcon.SYSTEM.equals(p.processName)){
            try{installQuickIcon(p.classLoader);}
            catch(Throwable e){Bridge.log("控制中心图标未加载 · "+e.getClass().getSimpleName());}
            return;
        }
        if(!Bridge.HOST.equals(p.packageName) ||
           !(Bridge.HOST.equals(p.processName) || (Bridge.HOST+":cards").equals(p.processName))) return;
        try{
            XposedHelpers.findAndHookMethod(Application.class,"attach",Context.class,new XC_MethodHook(){
                @Override protected void afterHookedMethod(MethodHookParam param){
                    if(initialized || !Bridge.HOST.equals(((Context)param.args[0]).getPackageName()))return;
                    initialized=true;
                    try{install((Application)param.thisObject,p.processName);}
                    catch(Throwable t){error("初始化",t);}
                }
            });
        }catch(Throwable t){error("attach",t);}
    }
    private void installQuickIcon(ClassLoader cl)throws ReflectiveOperationException {
        QuickIcon adapter=new QuickIcon(cl);
        XC_MethodHook hook=new XC_MethodHook(){
            @Override protected void afterHookedMethod(MethodHookParam p){
                if(p.hasThrowable() || !Boolean.TRUE.equals(p.args[2]))return;
                try{adapter.bind((android.view.View)p.args[0],p.args[1]);}
                catch(Throwable e){adapter.failed(e);}
            }
        };
        for(Method m:adapter.bindings)XposedBridge.hookMethod(m,hook);
    }
    private Class<?> type(String name)throws ClassNotFoundException{return Class.forName(name,false,loader);}
    private void error(String where,Throwable e){
        String msg=where+" · "+e.getClass().getSimpleName();
        Bridge.log(msg);
        XposedBridge.log("P2C "+msg);
        if(worker!=null)report(msg);
    }
    private void report(String msg){
        worker.post(()->{
            try{
                Bundle b=new Bundle();b.putString("msg",msg);
                Bridge.rpc(host,"report",b);
            }catch(Throwable e){Bridge.log("上报失败 "+e.getClass().getSimpleName());}
        });
    }
    private void install(Application app,String process)throws Exception {
        host=app;loader=app.getClassLoader();
        HandlerThread thread=new HandlerThread("P2C-cards");thread.start();
        worker=new Handler(thread.getLooper());
        long version=app.getPackageManager().getPackageInfo(Bridge.HOST,0).getLongVersionCode();
        if(version!=1701005){report("未适配宿主 "+version);thread.quitSafely();return;}
        boolean main=process.equals(Bridge.HOST);
        boolean panelReady=false;
        try{
            Class<?> details=type(PanelRoute.DETAIL);
            // Validate the target in both processes before emitting a host-directed ClickEvent.
            details.getDeclaredMethod("L0",boolean.class);
            details.getDeclaredMethod("H0");
            details.getDeclaredMethod("P0",Boolean.class);
            details.getDeclaredMethod("G0");
            if(!main) installPanel(details);
            panelReady=true;
        }catch(Throwable t){error("面板定位",t);}
        if(main){
            try{installRegistry();}catch(Throwable t){error("设备注册",t);}
            try{installOfflineRead();}catch(Throwable t){error("离线读取",t);}
            try{installObserver();}catch(Throwable t){error("注册观察者",t);}
        }
        if(panelReady){
            try{installRoute();}catch(Throwable t){error("路由定位",t);}
            if(!main)try{installHomeRoute();}catch(Throwable t){error("首页路由定位",t);}
        }
        report((main?"主进程":"面板进程")+" 17.1.5 已加载");
        worker.post(()->{
            try{
                host.getContentResolver().registerContentObserver(Bridge.URI,false,new ContentObserver(worker){
                    @Override public void onChange(boolean self){schedule();}
                });
            }catch(Throwable t){error("监听变更",t);}
            sync();
        });
    }

    private void installRegistry()throws Exception {
        Class<?> manager=type(CORE+"config.DeviceAppConfigManager");
        Class<?> deviceApp=type(CONFIG+"DeviceApp"), del=type(CONFIG+"DelDeviceMethod");
        Object entry=deviceApp.getConstructor(String.class,String.class,long.class,int.class,boolean.class,
            boolean.class,Boolean.class,del).newInstance("P2C",Bridge.APP,0L,0,true,true,Boolean.TRUE,del.getField("NONE").get(null));
        Method cache=manager.getDeclaredMethod("j");
        if(cache.getReturnType()!=CopyOnWriteArrayList.class)throw new NoSuchMethodException();
        Method pkg=deviceApp.getMethod("getPackageName");
        XposedBridge.hookMethod(cache,new XC_MethodHook(){
            @Override @SuppressWarnings("unchecked") protected void afterHookedMethod(MethodHookParam p){
                if(p.hasThrowable())return;
                try{
                    CopyOnWriteArrayList<Object> entries=(CopyOnWriteArrayList<Object>)p.getResult();
                    if(!enabled){entries.remove(entry);return;}
                    for(Object item:entries)if(Bridge.APP.equals(pkg.invoke(item)))return;
                    if(entries.addIfAbsent(entry)) report("已加入设备应用列表");
                }catch(Throwable t){error("设备列表",t);}
            }
        });
    }

    private void installOfflineRead()throws Exception {
        Method read=type(CORE+"device.DeviceAppScannerImpl").getDeclaredMethod("H",String.class);
        if(read.getReturnType()!=List.class)throw new NoSuchMethodException("DeviceAppScannerImpl.H");
        XposedBridge.hookMethod(read,new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p){
                String row=watch.fallback((String)p.args[0]);
                if(row!=null)p.setResult(Collections.singletonList(row));
            }
        });
    }
    private void installObserver()throws Exception {
        Class<?> manager=type(CORE+"agent.AppAgentManager"), listener=type("aa.Ww");
        add=listener.getMethod("b",String.class);
        update=listener.getMethod("c",String.class);
        remove=listener.getMethod("a",String.class,boolean.class,String.class);
        Method register=manager.getDeclaredMethod("f",String.class,listener);
        Method unregister=manager.getDeclaredMethod("g",String.class);
        XC_MethodHook hook=new XC_MethodHook(){
            @Override protected void afterHookedMethod(MethodHookParam p){
                if(p.hasThrowable() || !Bridge.APP.equals(p.args[0]))return;
                Object next=p.args.length==2?p.args[1]:null;
                worker.post(()->{
                    observer=next;seen="";shown="";
                    report(next==null?"已解除观察":"已获取卡片观察者");
                    schedule();
                });
            }
        };
        XposedBridge.hookMethod(register,hook);XposedBridge.hookMethod(unregister,hook);
    }

    private void schedule(){
        worker.removeCallbacks(sync);
        worker.postDelayed(sync,100);
    }
    private void publishCard(String next,String key)throws ReflectiveOperationException {
        if(observer==null)return;
        if(!seen.isEmpty() && !seen.equals(next)){
            remove.invoke(observer,seen,false,Bridge.APP);seen="";shown="";report("已请求移除卡片");
        }
        if(!next.isEmpty() && (!key.equals(shown) || !next.equals(seen))){
            boolean initial=seen.isEmpty();
            (initial?add:update).invoke(observer,next);
            seen=next;shown=key;
            if(watch.unavailable())Bridge.log("卡片 · P2C 不可用，已请求转为离线");
            else report(initial?"已请求新增卡片":"已请求更新卡片");
        }
    }
    private void sync(){
        worker.removeCallbacks(sync);
        try{
            Bundle b;
            try{
                Bundle request=new Bundle(); request.putBoolean("watch",true);
                b=Objects.requireNonNull(Bridge.rpc(host,"state",request));
                IBinder token=b.getBinder("lifetime");
                if(token!=lifetime){
                    if(lifetime!=null && lifetime.isBinderAlive())lifetime.unlinkToDeath(died,0);
                    lifetime=null;
                    if(token!=null){token.linkToDeath(died,0);lifetime=token;}
                }
            }catch(RuntimeException | RemoteException e){
                watch.lost();
                if(failures==0)Bridge.log("卡片 · 无法读取 P2C · "+e.getClass().getSimpleName());
                failures++;
                publishCard(watch.device(),"unavailable");
                return;
            }
            enabled=b.getBoolean("enabled");
            usePanel=b.getBoolean("native");
            watch.accept(b);
            // Both the identity and the connection decision come from this single snapshot.
            String id=watch.device();
            String key=watch.live(id)?"connected:"+b.getString("label",""):"disconnected";
            publishCard(id,key+":"+usePanel);
            failures=0;
        }catch(Throwable t){
            if(failures++<3)error("同步卡片",t);
        }finally{
            long delay=failures==0?watch.nextCheck():(failures<4?2000:15000);
            worker.postDelayed(sync,delay);
        }
    }

    private void installHomeRoute()throws Exception {
        PanelRoute home=new PanelRoute(type("com.oplus.mydevices.quickapp.action.QuickAppCardAction"),type("aa.Tw"));
        XposedBridge.hookMethod(home.click,new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p){
                try{
                    String id=(String)p.args[0];
                    if(!home.home(host,p.thisObject,id,enabled,usePanel && watch.live(id)))return;
                    p.setResult(new Bundle());
                    report("路由已启动 · 设备空间首页");
                }catch(Throwable t){error("首页路由",t);}
            }
        });
        report("首页点击已接入");
    }

    private void installRoute()throws Exception {
        Class<?> tw=type("aa.Tw");
        Method owner=tw.getMethod("getDeviceAppPackage"),id=tw.getMethod("getMyDeviceId");
        Method connection=tw.getMethod("getDeviceConnectState");
        Method route=type("aa.Nc").getDeclaredMethod("c",tw);
        Class<?> event=type("com.oplus.mydevices.domain.entities.plugin.ClickEvent");
        Method copy=event.getMethod("copy",String.class,String.class,String.class,int.class,
            String.class,String.class,String.class,List.class);
        XposedBridge.hookMethod(route,new XC_MethodHook(){
            @Override protected void afterHookedMethod(MethodHookParam p){
                if(!enabled || !usePanel || p.hasThrowable())return;
                try{
                    Object device=p.args[0];
                    if(!Bridge.APP.equals(owner.invoke(device)) || !Bridge.owns((String)id.invoke(device)))return;
                    List<?> events=(List<?>)p.getResult();
                    if(events==null || events.isEmpty()){report("路由 · 未收到点击事件");return;}
                    Object first=events.get(0);
                    if(!"activity".equals(event.getMethod("getType").invoke(first))
                       || !Bridge.APP.equals(event.getMethod("getPackageName").invoke(first)))return;
                    ArrayList<Object> out=new ArrayList<>(events);
                    // Offline launches need the module's own permission and device picker flow.
                    Object state=connection.invoke(device);
                    boolean online=state instanceof Enum<?> value && "CONNECTED".equals(value.name()) && watch.live((String)id.invoke(device));
                    out.set(0,copy.invoke(first,"activity",online?Bridge.HOST:Bridge.APP,Bridge.PANEL,
                        event.getMethod("getFlags").invoke(first),"","","",event.getMethod("getParams").invoke(first)));
                    p.setResult(out);
                    report(online?"路由已生成 · 设备空间":"路由已生成 · 离线扫描面板");
                }catch(Throwable t){error("路由生成",t);}
            }
        });
        // The second path dispatches inside the host, without a ClickEvent.
        Method direct=type("com.oplus.mydevices.remotecards.utils.CardsUtils").getDeclaredMethod("m",Context.class,tw);
        XposedBridge.hookMethod(direct,new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p){
                if(!enabled || !usePanel || p.args[0]==null || p.args[1]==null)return;
                try{
                    Object device=p.args[1];
                    String key=(String)id.invoke(device);
                    if(!Bridge.APP.equals(owner.invoke(device)) || !Bridge.owns(key))return;
                    PanelRoute.launch((Context)p.args[0],key,watch.live(key));
                    p.setResult(null);
                    report("路由已启动 · 设备空间");
                }catch(Throwable t){error("路由直达",t);}
            }
        });
    }

    private Dialog dialog;
    private Activity showing;
    private boolean installed;
    private String panelId(Intent intent){
        if(intent==null || !Bridge.PANEL.equals(intent.getAction()))return null;
        try{
            String id=intent.getStringExtra("device_id");
            return Bridge.owns(id)?id:null;
        }catch(RuntimeException e){return null;}
    }

    private void installPanel(Class<?> cls)throws Exception {
        Method create=cls.getDeclaredMethod("onCreate",Bundle.class);
        Method incoming=cls.getDeclaredMethod("onNewIntent",Intent.class);
        Method destroy=cls.getDeclaredMethod("onDestroy");
        Method config=cls.getDeclaredMethod("onConfigurationChanged",android.content.res.Configuration.class);
        XC_MethodHook intercept=new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p){
                if(installed && panelId(((Activity)p.thisObject).getIntent())!=null)p.setResult(null);
            }
        };
        XposedBridge.hookMethod(cls.getDeclaredMethod("H0"),intercept);
        XposedBridge.hookMethod(cls.getDeclaredMethod("G0"),intercept);
        XposedBridge.hookMethod(cls.getDeclaredMethod("L0",boolean.class),intercept);
        XposedBridge.hookMethod(cls.getDeclaredMethod("P0",Boolean.class),intercept);
        XC_MethodHook display=new XC_MethodHook(){
            @Override protected void afterHookedMethod(MethodHookParam p){
                Activity activity=(Activity)p.thisObject;
                if(!installed || p.hasThrowable() || panelId(activity.getIntent())==null)return;
                if(p.method.equals(config))clear(activity);
                open(activity);
            }
        };
        XposedBridge.hookMethod(create,display);
        XposedBridge.hookMethod(config,display);
        XposedBridge.hookMethod(incoming,new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p){
                Activity a=(Activity)p.thisObject;
                Intent next=(Intent)p.args[0];
                if(!installed || (panelId(next)==null && panelId(a.getIntent())==null))return;
                // singleInstance: finish the old detail entirely before launching a different device.
                if(panelId(next)!=null && panelId(next).equals(panelId(a.getIntent()))){
                    p.setResult(null);report("面板 · 再次收到同一设备请求");open(a);return;
                }
                if(next==null)return;
                Intent relaunch=new Intent(next).setComponent(a.getComponentName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                clear(a);a.finish();p.setResult(null);
                Bridge.MAIN.post(()->{try{a.startActivity(relaunch);}catch(Throwable t){error("面板切换",t);}});
            }
        });
        XposedBridge.hookMethod(destroy,new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p){clear((Activity)p.thisObject);}
        });
        installed=true;
    }
    private void clear(Activity a){
        if(showing!=a)return;
        Dialog old=dialog;
        dialog=null;showing=null;
        if(old!=null){old.setOnDismissListener(null);old.dismiss();}
    }
    private void open(Activity a){
        if(a.isFinishing() || a.isDestroyed() || (showing==a && dialog!=null && dialog.isShowing()))return;
        try{
            Dialog sheet=null;
            boolean coui=true;
            String id=panelId(a.getIntent());
            // A cached Quick Center intent may still point at this Activity after P2C was stopped.
            if(watch.unavailable()){
                PanelRoute.launch(a,id,false);
                a.finish();
                return;
            }
            ScrollView content=Controls.remote(a,id,worker);
            try{
                sheet=(Dialog)type("com.coui.appcompat.panel.COUIBottomSheetDialog")
                    .getConstructor(Context.class).newInstance(a);
                PanelSheet.bind(sheet,content);
                sheet.show();
            }catch(Throwable t){
                if(sheet!=null && sheet.isShowing())sheet.dismiss();
                error("面板 COUI 降级",t);
                coui=false;
                content=Controls.remote(a,id,worker);
                sheet=PanelSheet.fallback(a,content);
                sheet.show();
            }
            showing=a;dialog=sheet;
            sheet.setOnDismissListener(d->{if(dialog==d){dialog=null;showing=null;a.finish();}});
            ScrollView viewport=content;
            viewport.post(()->{
                if(viewport.isAttachedToWindow())
                    report("面板尺寸 · 可视 "+viewport.getWidth()+"×"+viewport.getHeight()
                        +" · 内容高 "+viewport.getChildAt(0).getHeight());
            });
            report(coui?"面板已打开 · COUI":"面板已打开 · Android");
        }catch(Throwable t){
            error("面板打开",t);
            try{a.startActivity(new Intent(Bridge.PAGE).setPackage(Bridge.APP));}catch(Throwable ignored){}
            a.finish();
        }
    }
}
