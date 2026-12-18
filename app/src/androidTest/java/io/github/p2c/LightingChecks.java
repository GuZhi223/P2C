package io.github.p2c;

import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Arrays;

final class LightingChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static int[] pixels(int effect,int option,int brightness,float phase,boolean on){
        LightArt art=new LightArt();
        art.configure(effect,option,brightness,new Integer[]{0x2bddc8,0x855eff,0xff718d},on);
        art.phase(phase);art.setBounds(0,0,240,240);
        Bitmap image=Bitmap.createBitmap(240,240,Bitmap.Config.ARGB_8888);
        art.draw(new Canvas(image));
        int[] out=new int[240*240];image.getPixels(out,0,240,0,0,240,240);image.recycle();return out;
    }
    static void render(Activity a){
        for(int effect=1;effect<=13;effect++){
            int option=Lights.options(effect)[0];
            boolean same=Arrays.equals(pixels(effect,option,3,.14f,true),pixels(effect,option,3,1.04f,true));
            check(same==(effect==13),"motion shape "+effect);
            check(Arrays.equals(pixels(effect,option,3,.14f,false),pixels(effect,option,3,1.04f,false)),
                "an unlit device moved");
        }
        check(!Arrays.equals(pixels(13,1,3,0,true),pixels(13,3,3,0,true)),"colors not shown");
        check(!Arrays.equals(pixels(13,1,0,0,true),pixels(13,1,4,0,true)),"brightness not shown");
        // Use an attached view and the actual Android animator, never a synthetic device.
        ViewGroup root=a.findViewById(android.R.id.content);
        LightPreview preview=new LightPreview(a);
        root.addView(preview,new ViewGroup.LayoutParams(240,240));
        preview.layout(0,0,240,240);
        preview.configure(9,0,3,2,null,true);
        if(android.animation.ValueAnimator.areAnimatorsEnabled())check(preview.running(),"visible preview did not start");
        preview.paused(true);check(!preview.running(),"pause failed");
        preview.paused(false);preview.active(false);check(!preview.running(),"off-page animation");
        preview.active(true);preview.configure(13,1,3,2,null,true);check(!preview.running(),"steady animation");
        root.removeView(preview);check(!preview.running(),"detached animator");
    }
}
