package io.github.p2c;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.view.animation.LinearInterpolator;

// No radio, Store access or commands. Stop drawing when hidden, scrolled away or paused.
@SuppressLint("ViewConstructor")
final class LightPreview extends View {
    private final LightArt art=new LightArt();
    private final Rect visible=new Rect();
    private final ValueAnimator animator=ValueAnimator.ofFloat(0,1);
    private final ViewTreeObserver.OnScrollChangedListener scrolled=this::sync;
    private float phase;
    private long last;
    private int speed=2,effect=4;
    private boolean lit=true,active=true,paused;

    LightPreview(Context c){
        super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        animator.setDuration(1000);animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(v->{
            long now=SystemClock.uptimeMillis();
            phase+=(Math.min(80,now-last)/1000f)*(.28f+speed*.18f);
            last=now;art.phase(phase);invalidate();
            if(!canRun())animator.cancel();
        });
    }
    void configure(int effect,int option,int brightness,int speed,Integer[] colors,boolean lit){
        this.effect=effect;this.speed=Math.max(0,Math.min(4,speed));this.lit=lit;
        art.configure(effect,option,brightness,colors,lit);invalidate();sync();
    }
    void active(boolean active){this.active=active;sync();}
    void paused(boolean paused){this.paused=paused;sync();}
    boolean running(){return animator.isRunning();}
    private boolean canRun(){
        return active && !paused && lit && effect>0 && effect!=13 && isAttachedToWindow() &&
            getWindowVisibility()==VISIBLE && isShown() && ValueAnimator.areAnimatorsEnabled() &&
            getGlobalVisibleRect(visible);
    }
    private void sync(){
        if(canRun()){
            if(!animator.isStarted()){last=SystemClock.uptimeMillis();animator.start();}
        }else animator.cancel();
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();getViewTreeObserver().addOnScrollChangedListener(scrolled);post(syncTask);
    }
    @Override protected void onDetachedFromWindow(){
        animator.cancel();getViewTreeObserver().removeOnScrollChangedListener(scrolled);
        removeCallbacks(syncTask);super.onDetachedFromWindow();
    }
    private final Runnable syncTask=this::sync;
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(animator!=null)sync();}
    @Override public void onVisibilityAggregated(boolean visible){super.onVisibilityAggregated(visible);if(animator!=null)sync();}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        art.setBounds(0,0,w,h);post(syncTask);
    }
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);art.draw(canvas);}
}
