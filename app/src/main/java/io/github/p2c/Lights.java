package io.github.p2c;

import java.util.Arrays;

// X35 Pro only. Decoded values are immutable; the editor works on a separate draft.
final class Lights {
    static final int QUERY=0x20a8, COMPAT=0x20aa, POWER=0x2006, EFFECT=0x2007, PARAMS=0x2008;
    static final String[] NAMES={"关闭","琉璃","碰撞","星巡","极光","拖影","灵动","星环","霓虹","流光","呼吸","追逐","缓冲","常亮"};
    static final String[] COLORS={"炫彩","单色","双色","三色"};
    static int[] options(int effect){
        return switch(effect){
            case 1,3,6,7,8,10 -> new int[]{1};
            case 2,4,5,11 -> new int[]{2};
            case 9 -> new int[]{0};
            case 12 -> new int[]{2,0};
            case 13 -> new int[]{1,2,3};
            default -> new int[0];
        };
    }
    static boolean supports(int effect,int option){
        for(int n:options(effect))if(n==option)return true;
        return false;
    }
    static boolean speed(int effect){return effect>=1 && effect<=12;}
    private static int rgb(byte[] raw,int p){
        return ((raw[p]&255)<<16)|((raw[p+1]&255)<<8)|(raw[p+2]&255);
    }
    record State(boolean on,int effect,int brightness,int speed,int option,int first,int second,int third){
        int color(int slot){
            return switch(slot){case 0->first;case 1->second;case 2->third;default->throw new IllegalArgumentException();};
        }
        boolean levelsValid(){return brightness>=0 && brightness<=4 && speed>=0 && speed<=4 && option>=0 && option<=3;}
        int[] payload(){
            int[] p={effect,brightness,speed,option,0,0,0,0,0,0,0,0,0};
            for(int i=0;i<3;i++){
                int c=color(i);
                p[4+i*3]=c>>>16;p[5+i*3]=(c>>>8)&255;p[6+i*3]=c&255;
            }
            return p;
        }
    }
    static State decode(byte[] raw){
        int cmd=Protocol.command(raw);
        if((cmd!=QUERY && cmd!=COMPAT) || raw.length<17)return null;
        int i=raw.length==17?3:4;
        int effect=raw[i]&255;
        if(effect>=NAMES.length || (i==4 && (raw[3]&255)>1))return null;
        return new State(i==3?effect!=0:raw[3]==1,effect,raw[i+1]&255,raw[i+2]&255,raw[i+3]&255,
            rgb(raw,i+4),rgb(raw,i+7),rgb(raw,i+10));
    }

    // Validate the narrow UI request against a fresh readback, not just its byte length.
    static final class Change {
        private final int cmd;
        private final int[] data;
        private boolean queried;
        private Change(int cmd,int[] data){this.cmd=cmd;this.data=data.clone();}
        static Change create(State before,boolean powered,int command,int[] p){
            if(!powered || before==null || p==null)return null;
            if(command==POWER)
                return p.length==1 && p[0]==(before.on?0:1)?new Change(command,p):null;
            if(!before.on)return null;
            if(command==EFFECT)
                return p.length==1 && p[0]>0 && p[0]<NAMES.length && p[0]!=before.effect?new Change(command,p):null;
            if(command!=PARAMS || !before.levelsValid() || p.length!=13 || p[0]!=before.effect ||
                !supports(p[0],p[3]) || p[1]>4 || p[2]>4 || (!speed(p[0]) && p[2]!=before.speed))return null;
            for(int v:p)if(v<0 || v>255)return null;
            int[] original=before.payload();
            for(int i=4+3*p[3];i<13;i++)if(original[i]!=p[i])return null;
            return Arrays.equals(original,p)?null:new Change(command,p);
        }
        byte[] frame(){return Protocol.frame(cmd,data);}
        boolean written(int written){return written==cmd;}
        void querySent(){queried=true;}
        boolean confirms(State after){
            if(!queried || after==null)return false;
            if(cmd==POWER)return after.on==(data[0]==1);
            if(!after.on || after.effect!=data[0])return false;
            if(cmd==EFFECT)return true;
            // Unused color slots and the speed of a steady light need not be echoed.
            int[] read=after.payload();
            for(int i=1;i<4+3*data[3];i++)if((i!=2 || speed(data[0])) && read[i]!=data[i])return false;
            return true;
        }
    }
}
