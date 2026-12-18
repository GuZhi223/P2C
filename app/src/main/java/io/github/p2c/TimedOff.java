package io.github.p2c;

import java.util.Locale;

// X35 Pro schedules shutdown in firmware. Never synthesize a countdown on the phone.
final class TimedOff {
    static final int QUERY=0x20a4, SET=0x2003, CUSTOM=5;
    static final String[] LABELS={"关闭","30 分钟","1 小时","2 小时","3 小时","自定义"};
    private static final int[] PRESETS={0,1800,3600,7200,10800};

    static int preset(int option){
        return option>=0 && option<PRESETS.length?PRESETS[option]:-1;
    }
    static String clock(int seconds){
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60);
    }
    record State(int option,int primary,int extra){
        int duration(){return extra>0?extra:primary;}
        String label(){
            if(option==0)return "已关闭";
            if(option!=CUSTOM)return LABELS[option];
            return duration()>0?clock(duration()):"自定义";
        }
    }
    private static int seconds(byte[] b,int i){
        int h=b[i]&255,m=b[i+1]&255,s=b[i+2]&255;
        return h<24 && m<60 && s<60?h*3600+m*60+s:-1;
    }
    static State decode(byte[] frame){
        if(Protocol.command(frame)!=QUERY || frame.length<9)return null;
        int enabled=frame[3]&255,option=frame[4]&255;
        int primary=seconds(frame,5),extra=frame.length>=12?seconds(frame,8):0;
        if(enabled>1 || option>CUSTOM || (enabled==1 && option==0) || primary<0 || extra<0)return null;
        return new State(enabled==1?option:0,primary,extra);
    }
    static final class Change {
        final int option,duration;
        private boolean queried;
        private Change(int option,int duration){this.option=option;this.duration=duration;}
        static Change create(int option,int duration){
            if(option<0 || option>CUSTOM || duration<0 || duration>=86400)return null;
            if(option==CUSTOM?duration==0:duration!=preset(option))return null;
            return new Change(option,duration);
        }
        byte[] frame(){
            return Protocol.frame(SET,option==0?0:1,option,duration/3600,duration/60%60,duration%60);
        }
        void querySent(){queried=true;}
        boolean confirms(State report){
            if(!queried || report==null || report.option!=option)return false;
            if(option==0)return true;
            // A custom setting must match the actual duration shown by the editor.
            if(option==CUSTOM)return report.duration()==duration;
            // Presets have a fixed label; require their duration in at least one complete field.
            return report.primary==duration || report.extra==duration;
        }
    }
}
