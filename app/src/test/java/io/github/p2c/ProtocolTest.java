package io.github.p2c;

import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.p2c.Protocol.*;

public class ProtocolTest {
    // Hand-specified fixtures from the recovered layout. Never delivered to a BLE service.
    private static byte[] bytes(String text){
        String[] parts=text.split(" ");
        byte[] b=new byte[parts.length];
        for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(parts[i],16);
        return b;
    }
    @Test public void advertisement(){
        assertTrue(candidate("Piva X35 Pro-01"));
        assertTrue(candidate("x35pro"));
        assertFalse(candidate("X35-Pro"));
        assertFalse(candidate("PIVA X15 Pro"));
        assertFalse(candidate(null));
    }
    @Test public void shutdownCommands(){
        String[] expected={"20 03 05 00 00 00 00 00 28","20 03 05 01 01 00 1E 00 48",
            "20 03 05 01 02 01 00 00 2C","20 03 05 01 03 02 00 00 2E","20 03 05 01 04 03 00 00 30"};
        int[] durations={0,1800,3600,7200,10800};
        for(int i=0;i<expected.length;i++){
            assertArrayEquals(bytes(expected[i]),TimedOff.Change.create(i,durations[i]).frame());
            assertNull(TimedOff.Change.create(i,durations[i]+1));
        }
        assertArrayEquals(bytes("20 03 05 01 05 01 02 03 34"),TimedOff.Change.create(5,3723).frame());
        assertArrayEquals(bytes("20 A4 00 C4"),frame(TimedOff.QUERY));
        assertNotNull(TimedOff.Change.create(5,1));
        assertNotNull(TimedOff.Change.create(5,86399));
        for(int n:new int[]{-1,0,86400,Integer.MAX_VALUE})assertNull(TimedOff.Change.create(5,n));
        assertNull(TimedOff.Change.create(6,30));
        assertNull(TimedOff.Change.create(-1,0));
    }
    @Test public void shutdownConfirmation(){
        var change=TimedOff.Change.create(5,3723);
        var base=TimedOff.decode(frame(0x20a4,1,5,1,2,3));
        assertFalse(change.confirms(base));
        change.querySent();
        assertTrue(change.confirms(base));
        assertFalse(change.confirms(TimedOff.decode(frame(0x20a4,1,5,1,2,4))));
        assertFalse(change.confirms(TimedOff.decode(frame(0x20a4,1,2,1,2,3))));
        assertFalse(change.confirms(TimedOff.decode(frame(0x20a4,0,5,1,2,3))));
        assertFalse(change.confirms(null));
        var extended=TimedOff.decode(frame(0x20a4,1,5,0,3,44,1,2,3));
        assertTrue(change.confirms(extended));
        assertEquals("01:02:03",extended.label());
        assertEquals(224,extended.primary());
        var conflicting=TimedOff.decode(frame(0x20a4,1,5,1,2,3,0,30,0));
        assertEquals("00:30:00",conflicting.label());
        assertFalse(change.confirms(conflicting));
        assertTrue(change.confirms(TimedOff.decode(frame(0x20a4,1,5,1,2,3,0,0,0))));
        assertEquals(base,TimedOff.decode(frame(0x20a4,1,5,1,2,3,4,5)));
        var cancel=TimedOff.Change.create(0,0);
        cancel.querySent();
        assertTrue(cancel.confirms(TimedOff.decode(bytes("20 A4 05 00 00 00 00 00 C9"))));
    }
    @Test public void gears(){
        String[] frames={"20 04 01 01 26","20 04 01 02 27","20 04 01 03 28"};
        for(int i=1;i<=3;i++){
            byte[][] cmds=new Change(i).sequence(true);
            assertEquals(3,cmds.length);
            assertArrayEquals(bytes("20 09 01 00 2A"),cmds[0]);
            assertArrayEquals(bytes(frames[i-1]),cmds[1]);
            assertArrayEquals(bytes("20 A6 00 C6"),cmds[2]);
        }
    }
    @Test public void rejectInvalidShutdown(){
        for(byte[] bad:new byte[][]{null,frame(0x2003,1,1,0,30,0),frame(0x20a4),frame(0x20a4,1,1,0,30),
            frame(0x20a4,2,1,0,30,0),frame(0x20a4,1,0,0,30,0),frame(0x20a4,1,6,0,0,0),
            frame(0x20a4,1,5,24,0,0),frame(0x20a4,1,5,1,60,0),frame(0x20a4,1,5,1,1,60),
            frame(0x20a4,1,5,1,2,0,0,0,80),bytes("20 A4 05 00 00 00 00 00 CA")})
            assertNull(TimedOff.decode(bad));
    }
    @Test public void offRestore(){
        byte[][] cmds=new Change(2).sequence(false);
        assertEquals(4,cmds.length);
        assertArrayEquals(bytes("20 0A 01 01 2C"),cmds[0]);
        assertArrayEquals(bytes("20 09 01 00 2A"),cmds[1]);
        assertArrayEquals(bytes("20 04 01 02 27"),cmds[2]);
    }
    @Test public void readbackOnly(){
        Change request=new Change(3);
        Status report=status(bytes("20 A6 04 01 00 03 55 23"));
        assertEquals("极冷",report.label());
        assertFalse(request.confirms(report));
        request.awaiting=true;
        assertFalse(request.confirms(status(bytes("20 A6 04 00 00 03 55 22"))));
        assertFalse(request.confirms(status(bytes("20 A6 04 01 02 03 55 25"))));
        assertFalse(request.confirms(status(bytes("20 A6 04 01 00 02 55 22"))));
        assertTrue(request.confirms(report));
    }
    @Test public void badNotifications(){
        assertNull(status(bytes("20 A6 04 01 00 03 55 24")));
        assertNull(status(bytes("20 A6 00 C6")));
        assertNull(status(bytes("20 A6 05 01 00 03 55 24")));
        assertNull(metrics(bytes("20 A6 04 01 00 03 55 23")));
        assertFalse(status(bytes("20 A6 04 01 7F 7E 55 1D")).known());
    }
    @Test public void telemetry(){
        Metrics m=metrics(bytes("20 A5 07 1B FB 28 34 12 78 02 CA"));
        assertEquals(27,m.watts());assertEquals(-5,m.cold());assertEquals(40,m.hot());assertEquals(4660,m.rpm());
    }
    @Test public void rageIsAModeNotAGear(){
        Change request=new Change(RAGE);
        byte[][] cmds=request.sequence(true);
        assertEquals(2,cmds.length);
        assertArrayEquals(bytes("20 09 01 01 2B"),cmds[0]);
        assertArrayEquals(bytes("20 A6 00 C6"),cmds[1]);
        Status rage=status(bytes("20 A6 04 01 01 03 55 24"));
        assertEquals("狂暴模式",rage.label());
        assertFalse(request.confirms(rage));
        request.written(0x2009);
        assertFalse(request.confirms(status(bytes("20 A6 04 01 00 03 55 23"))));
        assertTrue(request.confirms(rage));
        assertFalse(request.confirms(status(bytes("20 A6 04 00 01 03 55 23"))));
    }
    @Test public void smartUsesPivaPowerPolicy(){
        Change request=new Change(SMART);
        byte[][] cmds=request.sequence(true);
        assertEquals(3,cmds.length);
        assertArrayEquals(bytes("20 0A 01 01 2C"),cmds[0]);
        assertArrayEquals(bytes("20 09 01 02 2C"),cmds[1]);
        assertArrayEquals(bytes("20 A6 00 C6"),cmds[2]);
        Status smart=status(bytes("20 A6 04 01 02 00 55 22"));
        assertEquals("智能温控",smart.label());
        request.written(0x200a);
        assertFalse(request.confirms(smart));
        request.written(0x2009);
        assertTrue(request.confirms(smart));
        assertFalse(request.confirms(status(bytes("20 A6 04 01 01 03 55 24"))));
    }
    @Test public void specialModesRequirePower(){
        for(int target:new int[]{RAGE,SMART})
            assertThrows(IllegalStateException.class,()->new Change(target).sequence(false));
    }
    @Test public void leaveSpecialMode(){
        Change fixed=new Change(3);
        fixed.written(0x2009);
        Status high=status(bytes("20 A6 04 01 00 03 55 23"));
        assertFalse(fixed.confirms(high));
        fixed.written(0x2004);
        assertFalse(fixed.confirms(status(bytes("20 A6 04 01 01 03 55 24"))));
        assertTrue(fixed.confirms(high));
    }
    @Test(expected=IllegalArgumentException.class) public void unknownGear(){new Change(6);}

    private static final String LED="0D 04 03 03 FF 00 00 00 FF 00 00 00 FF ";
    private static final Lights.State steady=Lights.decode(bytes("20 A8 0D "+LED+"E9"));
    @Test public void lightingLayoutsAndChecksum(){
        assertEquals(new Lights.State(true,13,4,3,3,0xff0000,0xff00,0xff),steady);
        Lights.State off=Lights.decode(bytes("20 A8 0E 00 "+LED+"EA"));
        assertFalse(off.on());
        assertArrayEquals(steady.payload(),off.payload());
        assertEquals(steady,Lights.decode(bytes("20 AA 0D "+LED+"EB")));
        assertNull(Lights.decode(bytes("20 A8 0D "+LED+"00")));
        assertNull(Lights.decode(frame(0x20a8,1,2,3)));
        assertNull(Lights.decode(frame(0x20a8,17,1,2,3,1,2,3,1,2,3,1,2,3)));
        assertFalse(Lights.decode(frame(0x20a8,new int[13])).on());
    }
    @Test public void independentPowerAndEffect(){
        Lights.Change off=Lights.Change.create(steady,true,Lights.POWER,new int[]{0});
        assertArrayEquals(bytes("20 06 01 00 27"),off.frame());
        Lights.State dark=Lights.decode(bytes("20 A8 0E 00 "+LED+"EA"));
        assertFalse(off.confirms(dark));
        off.querySent();
        assertTrue(off.confirms(dark));
        assertNull(Lights.Change.create(dark,true,Lights.EFFECT,new int[]{1}));
        assertNull(Lights.Change.create(dark,false,Lights.POWER,new int[]{1}));
        Lights.Change change=Lights.Change.create(steady,true,Lights.EFFECT,new int[]{9});
        assertArrayEquals(bytes("20 07 01 09 31"),change.frame());
        assertArrayEquals(bytes("20 A8 00 C8"),frame(Lights.QUERY));
        change.querySent();
        assertFalse(change.confirms(steady));
        assertTrue(change.confirms(new Lights.State(true,9,3,3,0,0,0,0)));
    }
    @Test public void fullColorParamsAndConfirmation(){
        Lights.State before=new Lights.State(true,13,4,3,3,1,2,3);
        Lights.Change edit=Lights.Change.create(before,true,Lights.PARAMS,steady.payload());
        assertArrayEquals(bytes("20 08 0D "+LED+"49"),edit.frame());
        assertTrue(edit.written(0x2008));
        assertFalse(edit.confirms(steady));
        edit.querySent();
        assertFalse(edit.confirms(before));
        assertFalse(edit.confirms(new Lights.State(true,13,4,3,3,0xff0000,0xff00,0xfe)));
        assertTrue(edit.confirms(steady));
    }
    @Test public void rejectInvalidOrHiddenParameters(){
        for(int[] bad:new int[][]{{0,12},{1,5},{2,1},{3,0},{4,-1},{5,256}}){
            int[] p=steady.payload();p[bad[0]]=bad[1];
            assertNull(Lights.Change.create(steady,true,Lights.PARAMS,p));
        }
        int[] p=steady.payload();p[3]=1;
        assertNotNull(Lights.Change.create(steady,true,Lights.PARAMS,p));
        p[9]=99;
        assertNull(Lights.Change.create(steady,true,Lights.PARAMS,p));
        assertNull(Lights.Change.create(steady,true,0x2004,new int[]{1}));
        assertNull(Lights.Change.create(steady,true,Lights.EFFECT,new int[]{14}));
        assertNull(Lights.Change.create(steady,true,Lights.PARAMS,new int[12]));
    }
    @Test public void eachEffectHasItsOwnPalette(){
        String[] modes={"","1","2","1","2","2","1","1","1","0","1","2","20","123"};
        for(int id=1;id<modes.length;id++){
            StringBuilder actual=new StringBuilder();
            for(int n:Lights.options(id))actual.append(n);
            assertEquals(modes[id],actual.toString());
            assertEquals(id!=13,Lights.speed(id));
        }
    }
}
