package io.github.p2c;

import java.util.Locale;
import java.util.UUID;

final class Protocol {
    static final UUID SERVICE=UUID.fromString("49535343-fe7d-4ae5-8fa9-9fafd205e455");
    static final UUID WRITE=UUID.fromString("49535343-8841-43f4-a8d4-ecbe34729bb3");
    static final UUID NOTIFY=UUID.fromString("49535343-1e4d-4bd9-ba61-23c647249616");
    static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static final int STATUS=0x20a6, METRICS=0x20a5;
    // UI/IPC choices only. 4 and 5 must never be sent as 2004 gear bytes.
    static final int RAGE=4, SMART=5;
    static final String[] LABELS={"关闭","静音","节能","极冷","狂暴模式","智能温控"};
    static boolean allowed(int target,boolean powered){
        return target>=1 && target<=SMART && (target<RAGE || powered);
    }
    static int selection(boolean on,int mode,int gear){
        if(!on)return 0;
        return switch(mode){case 1 -> RAGE; case 2 -> SMART; case 0 -> gear; default -> 0;};
    }

    static boolean candidate(String name) {
        if(name==null) return false;
        String s=name.replace(" ","").replace('-','_').toUpperCase(Locale.ROOT);
        return s.contains("X35PRO") && !s.contains("B2MAX") && !s.contains("B21")
            && !s.contains("T30");
    }

    private static byte check(byte[] data) {
        int sum=0;
        for(int i=0;i<data.length-1;i++) sum+=data[i];
        return (byte)sum;
    }

    static byte[] frame(int cmd,int... payload) {
        if(payload.length>255 || (cmd>>>8)!=0x20) throw new IllegalArgumentException();
        byte[] b=new byte[payload.length+4];
        b[0]=0x20;
        b[1]=(byte)cmd;
        b[2]=(byte)payload.length;
        for(int i=0;i<payload.length;i++){
            if((payload[i]&255)!=payload[i]) throw new IllegalArgumentException();
            b[i+3]=(byte)payload[i];
        }
        b[b.length-1]=check(b);
        return b;
    }

    static int command(byte[] data) {
        if(data==null || data.length<4 || (data[2]&255)!=data.length-4
           || data[0]!=0x20 || check(data)!=data[data.length-1]) return -1;
        return 0x2000|(data[1]&255);
    }

    record Status(boolean on,int mode,int gear,int percent) {
        boolean known(){return mode>=0 && mode<=2 && gear>=0 && gear<=3;}
        String label(){
            if(!known()) return "未知档位";
            if(!on) return "已关闭";
            return LABELS[selection(on,mode,gear)];
        }
    }
    record Metrics(int watts,int cold,int hot,int rpm) {}

    static Status status(byte[] b){
        if(command(b)!=STATUS || b.length<8) return null;
        return new Status(b[3]!=0,b[4]&255,b[5]&255,b[6]&255);
    }

    static Metrics metrics(byte[] b){
        if(command(b)!=METRICS || b.length<11) return null;
        return new Metrics(b[3]&255,b[4],b[5],(b[6]&255)|((b[7]&255)<<8));
    }

    // Each instance belongs to one GATT session. Only an A6 after the final setting can confirm.
    static final class Change {
        final int target;
        boolean awaiting;
        Change(int choice){
            if(!allowed(choice,true)) throw new IllegalArgumentException();
            target=choice;
        }
        byte[][] sequence(boolean on){
            if(!allowed(target,on))throw new IllegalStateException("请先开启制冷");
            if(target==RAGE)return new byte[][]{frame(0x2009,1),frame(STATUS)};
            if(target==SMART)return new byte[][]{frame(0x200a,1),frame(0x2009,2),frame(STATUS)};
            byte[] mode=frame(0x2009,0), gear=frame(0x2004,target);
            return on ? new byte[][]{mode,gear,frame(STATUS)}
                : new byte[][]{frame(0x200a,1),mode,gear,frame(STATUS)};
        }
        void written(int command){
            if(command==(target>=RAGE?0x2009:0x2004))awaiting=true;
        }
        boolean confirms(Status s){
            return awaiting && s!=null && s.known() && selection(s.on,s.mode,s.gear)==target;
        }
    }
}
