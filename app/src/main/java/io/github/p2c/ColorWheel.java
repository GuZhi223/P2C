package io.github.p2c;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.function.IntConsumer;

// Match the PIVA editor: hue clockwise from twelve o'clock, saturation radial.
@SuppressLint("ViewConstructor")
final class ColorWheel extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] hsv=new float[3];
    private final float unit;
    private final IntConsumer choose;
    private float radius;
    private Shader hue,white;
    private boolean selected;
    ColorWheel(Context context,IntConsumer choose){
        super(context);
        unit=getResources().getDisplayMetrics().density;
        this.choose=choose;
        setContentDescription("调色盘，上方红色，中心白色");
        setFocusable(true);
    }
    void display(Integer rgb){
        selected=rgb!=null;
        if(selected)Color.colorToHSV(0xff000000|rgb,hsv);
        invalidate();
    }
    @Override protected void onMeasure(int w,int h){
        int size=Math.min(MeasureSpec.getSize(w),Math.round(250*unit));
        setMeasuredDimension(size,size);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        radius=Math.max(1,Math.min(w,h)/2f-12*unit);
        hue=new SweepGradient(0,0,new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED},null);
        white=new RadialGradient(0,0,radius,Color.WHITE,0x00ffffff,Shader.TileMode.CLAMP);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        c.save();c.translate(getWidth()/2f,getHeight()/2f);c.rotate(-90);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(hue);c.drawCircle(0,0,radius,paint);
        paint.setShader(white);c.drawCircle(0,0,radius,paint);
        paint.setShader(null);
        if(selected){
            c.rotate(hsv[0]);
            float x=hsv[1]*radius;
            paint.setColor(Color.HSVToColor(hsv));c.drawCircle(x,0,10*unit,paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0x77000000);paint.setStrokeWidth(3*unit);c.drawCircle(x,0,10*unit,paint);
            paint.setColor(Color.WHITE);paint.setStrokeWidth(2*unit);c.drawCircle(x,0,10*unit,paint);
        }
        c.restore();
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(!isEnabled())return false;
        float x=event.getX()-getWidth()/2f,y=event.getY()-getHeight()/2f;
        float distance=(float)Math.hypot(x,y);
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN && distance>radius+10*unit)return false;
        getParent().requestDisallowInterceptTouchEvent(action!=MotionEvent.ACTION_UP && action!=MotionEvent.ACTION_CANCEL);
        if(action==MotionEvent.ACTION_CANCEL)return true;
        hsv[0]=(float)((Math.toDegrees(Math.atan2(y,x))+450)%360);
        hsv[1]=Math.min(1,distance/radius);hsv[2]=1;
        choose.accept(Color.HSVToColor(hsv)&0xffffff);
        if(action==MotionEvent.ACTION_UP)performClick();
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
