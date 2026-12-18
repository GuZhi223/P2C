package io.github.p2c;

import android.os.Bundle;

// Shared display rules for the app and the resource-independent host view.
final class DisplayState {
    final boolean ready,metrics,powered,lighting,timing;
    final TimedOff.State timer;
    final String timerHint;
    final Lights.State led;
    final String ledHint;
    boolean idle(){return pending==0 && !lighting && !timing;}
    boolean enabled(int choice){return ready && idle() && Protocol.allowed(choice,powered);}
    boolean canToggle(){return powered && led!=null && idle();}
    boolean canTime(){return powered && timer!=null && idle();}
    boolean canEdit(){return canToggle() && led.on();}
    final int pending,selected;
    final String status,hint;
    final String[] values=new String[3];
    static final String[] NAMES={"冷端温度","功率","风扇转速"};
    static final String[] UNITS={"°C","W","RPM"};
    DisplayState(Bundle b) {
        ready=Bridge.connected(b);
        metrics=Bridge.fresh(b,"metricsAt");
        pending=b.getInt("pending");
        powered=ready && b.getBoolean("on");
        lighting=b.getBoolean("lighting");
        timing=b.getBoolean("timing");
        timer=ready && Bridge.fresh(b,"timerAt")?TimedOff.decode(b.getByteArray("timer")):null;
        String timerResult=b.getString("timerResult","");
        if(!ready)timerHint="未连接";
        else if(timing)timerHint="等待设备确认";
        else if(timerResult.contains("未确认"))timerHint="定时未确认";
        else if(timer==null)timerHint=timerResult.contains("不支持")?timerResult:"等待定时回读";
        else timerHint=timer.label();
        led=ready && Bridge.fresh(b,"ledAt")?Lights.decode(b.getByteArray("led")):null;
        String feedback=b.getString("ledResult","");
        if(!ready)ledHint="未连接";
        else if(!powered)ledHint="请先开启制冷";
        else if(lighting)ledHint="等待灯效回读";
        else if(feedback.contains("未确认"))ledHint="灯效未确认";
        else if(led==null)ledHint=feedback.contains("不支持")?feedback:"等待灯效回读";
        else if(!led.on())ledHint="已关闭";
        else ledHint=led.effect()==0?"已开启":Lights.NAMES[led.effect()];
        selected=Protocol.selection(powered,b.getInt("mode"),b.getInt("gear"));
        status=ready?"已连接":b.containsKey("statusAt")?"状态未知或已过期":b.getString("phase","未连接");
        String result=b.getString("result","");
        if (!ready) hint="连接后可切换";
        else if (pending>0) hint="正在确认"+Protocol.LABELS[pending];
        else if (!powered) hint="先选上排档位开启制冷";
        else if (result.contains("未确认")) hint="切换未确认";
        else hint=b.getString("label","");
        String[] keys={"cold","watts","rpm"};
        for(int i=0;i<3;i++) values[i]=metrics && b.containsKey(keys[i])?Integer.toString(b.getInt(keys[i])):"—";
    }
}
