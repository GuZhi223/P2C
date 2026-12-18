package io.github.p2c;

import android.graphics.*;
import android.graphics.drawable.Drawable;

// Screen illustrations, not a simulation of firmware timing or the physical LED layout.
final class LightArt extends Drawable {
    static final String[] NOTES={"灯光已关闭","柔光轻转","两束光相遇","光点绕行","双色交叠",
        "光尾渐隐","光点跃动","光环扩散","渐变流转","彩虹环绕","明暗呼吸","双光追逐","光色渐变","柔和常亮"};
    private static final int[] DEMO={0x31d8c9,0x8870ff,0xff7eb5};
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring=new RectF();
    private final float[] hsv=new float[3];
    private final int[] colors=new int[3];
    private int effect=4,option=2,brightness=3,alpha=255;
    private float phase;
    private boolean lit=true;
    private boolean miniature;
    private ColorFilter filter;

    void configure(int effect,int option,int brightness,Integer[] palette,boolean lit){
        this.effect=Math.max(0,Math.min(13,effect));
        this.option=option;this.brightness=Math.max(0,Math.min(4,brightness));this.lit=lit;
        for(int i=0;i<3;i++)colors[i]=0xff000000|(palette!=null && palette[i]!=null?palette[i]:DEMO[i]);
        invalidateSelf();
    }
    void phase(float phase){this.phase=phase;invalidateSelf();}
    void miniature(){miniature=true;}
    private static float wave(float n){return .5f+.5f*(float)Math.cos(n*Math.PI*2);}
    private static float trail(float p,float head,float length){
        float d=(head-p)%1f;if(d<0)d++;
        return Math.max(0,1-d/length);
    }
    private int mix(int a,int b,float f){
        f=Math.max(0,Math.min(1,f));
        return Color.rgb(Math.round(Color.red(a)*(1-f)+Color.red(b)*f),
            Math.round(Color.green(a)*(1-f)+Color.green(b)*f),Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));
    }
    private int hue(float position){
        hsv[0]=((position%1f+1)%1f)*360;hsv[1]=.78f;hsv[2]=1;
        return Color.HSVToColor(hsv);
    }
    private int color(float p){
        if(option==0)return hue(p-phase*.14f);
        if(option<=1){
            if(effect==8)return mix(colors[0],Color.WHITE,.45f*wave(p-phase*.20f));
            return colors[0];
        }
        if(option==3){
            float segment=(p*3)%3;int i=(int)segment;
            return mix(colors[i],colors[(i+1)%3],segment-i);
        }
        return mix(colors[0],colors[1],wave(p-phase*.18f));
    }
    private float intensity(float p){
        float t=phase;
        return switch(effect){
            case 1 -> .40f+.60f*wave(p-t*.30f);
            case 2 -> .22f+.78f*Math.max(trail(p,t*.35f,.23f),trail(1-p,t*.35f,.23f));
            case 3 -> .12f+.88f*(float)Math.pow(wave(p-t*.30f),12);
            case 4 -> .50f+.50f*wave(p*2-t*.35f);
            case 5 -> .10f+.90f*trail(p,t*.40f,.55f);
            case 6 -> .18f+.82f*(float)Math.pow(wave(p*3+t*.45f),5);
            case 7 -> .25f+.75f*wave(t*.35f);
            case 8,9,13 -> 1f;
            case 10 -> .14f+.86f*wave(t*.30f);
            case 11 -> .08f+.92f*Math.max(trail(p,t*.45f,.27f),trail(p,t*.45f+.5f,.27f));
            case 12 -> .55f+.45f*wave(p-t*.15f);
            default -> 0f;
        };
    }
    @Override public void draw(Canvas c){
        Rect b=getBounds();float s=Math.min(b.width(),b.height()),r=s*.365f;
        float cx=b.exactCenterX(),cy=b.exactCenterY();
        if(s<=0)return;
        c.save();c.translate(cx,cy);
        pen.setColorFilter(filter);pen.setStyle(Paint.Style.FILL);
        if(!miniature){
            pen.setColor(0xff101826);pen.setAlpha(alpha);c.drawCircle(0,s*.025f,r*1.12f,pen);
            pen.setColor(0xff202b3d);c.drawCircle(0,0,r*1.11f,pen);
            pen.setColor(0xff121c2c);c.drawCircle(0,0,r*.84f,pen);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(s*.006f);
            pen.setColor(0xff344156);c.drawCircle(0,0,r*1.09f,pen);
            // Quiet static grille: the animation describes light, never fan RPM.
            pen.setColor(0xff2c394d);pen.setStrokeWidth(s*.009f);
            for(int i=-5;i<=5;i++){
                float y=i*r*.125f,x=(float)Math.sqrt(Math.max(0,r*r*.57f-y*y));
                c.drawLine(-x,y,x,y,pen);
            }
            pen.setColor(0xff172131);pen.setStyle(Paint.Style.FILL);c.drawCircle(0,0,r*.29f,pen);
            pen.setColor(0xff64738b);pen.setAlpha(Math.round(alpha*.7f));
            c.drawCircle(0,0,r*.07f,pen);
        }else{
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(s*.085f);
            pen.setColor(0x1f7c91b3);c.drawCircle(0,0,r,pen);
        }
        ring.set(-r,-r,r,r);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStyle(Paint.Style.STROKE);
        for(int i=0;i<64;i++){
            float p=i/64f;
            float amount=lit?(.22f+.78f*brightness/4f)*intensity(p):.10f;
            int rgb=lit?color(effect==8?p+phase*.12f:effect==12?phase*.10f:p):0xff6d7990;
            pen.setColor(rgb);
            pen.setStrokeWidth(s*.095f);pen.setAlpha(Math.round(alpha*amount*.055f));
            c.drawArc(ring,-90+i*5.625f,4f,false,pen);
            pen.setStrokeWidth(s*.061f);pen.setAlpha(Math.round(alpha*amount*.16f));
            c.drawArc(ring,-90+i*5.625f,3.7f,false,pen);
            pen.setStrokeWidth(s*(miniature?.082f:.026f));pen.setAlpha(Math.round(alpha*amount));
            c.drawArc(ring,-90+i*5.625f,3.5f,false,pen);
        }
        if(lit && effect==7){
            float pulse=(phase*.35f)%1;
            pen.setColor(colors[0]);pen.setAlpha(Math.round(alpha*(1-pulse)*.35f));
            pen.setStrokeWidth(s*.008f);c.drawCircle(0,0,r*(1.08f+.22f*pulse),pen);
        }
        pen.setAlpha(alpha);pen.setColorFilter(null);c.restore();
    }
    @Override public void setAlpha(int alpha){this.alpha=alpha;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){this.filter=filter;invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
