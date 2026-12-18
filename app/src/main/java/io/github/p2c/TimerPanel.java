package io.github.p2c;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

// An editor draft is never a device reading. Both entry points use this same sheet.
@SuppressLint("ViewConstructor")
final class TimerPanel extends LinearLayout {
    private final int ink,muted,fill,accent,tint;
    private final TextView summary,apply;
    private final TextView[] choices=new TextView[6];
    private final NumberPicker[] wheels=new NumberPicker[3];
    private final LinearLayout custom;
    private final Consumer<Bundle> send;
    private Bundle snapshot;
    private DisplayState data;
    private int choice=-1;
    private boolean dirty;
    private int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
    private GradientDrawable box(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private LinearLayout row(){
        LinearLayout r=new LinearLayout(getContext());r.setGravity(Gravity.CENTER);
        addView(r,new LayoutParams(-1,-2));return r;
    }
    private TextView text(LinearLayout row,String s,int sp,int color){
        TextView v=new TextView(getContext());
        v.setText(s);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.CENTER_VERTICAL);
        v.setIncludeFontPadding(false);row.addView(v,new LayoutParams(0,-2,1));return v;
    }
    TimerPanel(Context c,Consumer<Bundle> send,Runnable close){
        super(c);this.send=send;setOrientation(VERTICAL);
        boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=dark?0xfff3f4f7:0xff17191e;muted=dark?0xffb2b5bd:0xff69707e;
        fill=dark?0xff303035:0xfff1f3f6;accent=dark?0xff91bdff:0xff1264de;tint=dark?0xff20374d:0xffe5f0ff;
        setBackground(box(dark?0xff1b1b1e:Color.WHITE,28));
        setPadding(dp(17),dp(14),dp(17),dp(18));
        LinearLayout header=row();
        TextView title=text(header,"定时关机",20,ink);
        title.setPadding(dp(4),0,0,0);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ImageButton x=new ImageButton(c);x.setContentDescription("关闭定时面板");
        x.setImageDrawable(new Glyph(Glyph.CLOSE,ink));x.setBackground(box(fill,22));
        x.setScaleType(ImageView.ScaleType.FIT_CENTER);x.setPadding(dp(10),dp(10),dp(10),dp(10));
        x.setOnClickListener(v->close.run());
        header.addView(x,new LayoutParams(dp(42),dp(42)));
        summary=text(row(),"",14,muted);
        summary.setPadding(dp(4),dp(4),dp(4),dp(14));
        for(int i=0;i<2;i++){
            LinearLayout r=row();
            for(int j=0;j<3;j++){
                int n=i*3+j;
                TextView v=text(r,TimedOff.LABELS[n],15,ink);
                choices[n]=v;v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));
                v.setPadding(dp(3),dp(7),dp(3),dp(7));
                ((LayoutParams)v.getLayoutParams()).setMargins(dp(3),dp(4),dp(3),dp(4));
                v.setOnClickListener(view->{choice=n;dirty=true;update();});
            }
        }
        custom=row();custom.setPadding(0,dp(10),0,0);
        for(int i=0;i<3;i++){
            LinearLayout col=new LinearLayout(c);col.setOrientation(VERTICAL);
            custom.addView(col,new LayoutParams(0,-2,1));
            String unit=new String[]{"时","分","秒"}[i];
            TextView label=text(col,unit,13,muted);label.setGravity(Gravity.CENTER);
            label.setLayoutParams(new LayoutParams(-1,-2));
            NumberPicker picker=new NumberPicker(c);
            picker.setSelectionDividerHeight(0);
            LayerDrawable highlight=new LayerDrawable(new GradientDrawable[]{box(fill,14)});
            highlight.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
            highlight.setLayerHeight(0,dp(44));highlight.setLayerInset(0,dp(3),0,dp(3),0);
            picker.setBackground(highlight);
            picker.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            picker.setMinValue(0);picker.setMaxValue(i==0?23:59);
            picker.setTextColor(ink);picker.setFormatter(n->String.format(Locale.ROOT,"%02d",n));
            picker.setContentDescription(unit);picker.setOnValueChangedListener((v,old,n)->{dirty=true;update();});
            col.addView(picker,new LayoutParams(-1,dp(142)));wheels[i]=picker;
        }
        LinearLayout footer=row();footer.setPadding(dp(3),dp(14),dp(3),0);
        apply=text(footer,"应用定时",16,Color.WHITE);apply.setGravity(Gravity.CENTER);apply.setMinHeight(dp(50));
        apply.setOnClickListener(v->submit());
    }
    private int duration(){
        return choice==TimedOff.CUSTOM?wheels[0].getValue()*3600+wheels[1].getValue()*60+wheels[2].getValue()
            :TimedOff.preset(choice);
    }
    void render(Bundle b){
        DisplayState next=new DisplayState(b);
        boolean reset=snapshot==null || snapshot.getLong("session")!=b.getLong("session") ||
            !Objects.equals(snapshot.getString("id"),b.getString("id")) || data.ready!=next.ready || data.powered!=next.powered ||
            (data.timer==null)!=(next.timer==null) ||
            (next.timer!=null && data.timer.option()!=next.timer.option());
        if(reset)dirty=false;
        // The host can miss an entire write between two refreshes. Always reconcile a submitted draft.
        if(reset || (!dirty && !next.timing)){
            choice=next.timer==null?-1:next.timer.option();
            int s=choice==TimedOff.CUSTOM?next.timer.duration():0;
            wheels[0].setValue(s/3600);wheels[1].setValue(s/60%60);wheels[2].setValue(s%60);
        }
        // Keep the exact session and timestamps this draft was shown for, even if a caller reuses b.
        snapshot=new Bundle(b);data=next;update();
    }
    private void update(){
        boolean editable=data.idle();
        for(int i=0;i<choices.length;i++){
            TextView v=choices[i];
            v.setEnabled(editable);v.setAlpha(editable?1f:.58f);
            if(v.getBackground()==null || v.isSelected()!=(i==choice)){
                v.setSelected(i==choice);
                v.setBackground(box(v.isSelected()?tint:fill,15));v.setTextColor(v.isSelected()?accent:ink);
            }
        }
        custom.setVisibility(choice==TimedOff.CUSTOM?VISIBLE:GONE);
        for(NumberPicker wheel:wheels)wheel.setEnabled(editable);
        boolean zero=choice==TimedOff.CUSTOM && duration()==0;
        boolean valid=data.canTime() && dirty && choice>=0 && !zero && (choice!=0 || data.timer.option()!=0);
        apply.setEnabled(valid);
        apply.setTextColor(valid?Color.WHITE:muted);
        apply.setBackground(box(valid?0xff146cf0:fill,26));
        apply.setText(data.timing?"等待设备确认":zero?"请选择非零时长":choice==0?"关闭定时":"应用定时");
        String hint;
        if(!data.ready)hint="连接散热器后可设置";
        else if(!data.powered)hint="请先开启制冷";
        else if(data.timing || data.timer==null)hint=data.timerHint;
        else hint=(data.timerHint.contains("未确认")?"定时未确认 · ":"")+"当前定时："+data.timer.label();
        summary.setText(hint);
    }
    private void submit(){
        if(!apply.isEnabled() || !data.canTime() || !Bridge.connected(snapshot) || !Bridge.fresh(snapshot,"timerAt"))return;
        int seconds=duration();
        if(TimedOff.Change.create(choice,seconds)==null)return;
        Bundle r=new Bundle();
        r.putString("id",snapshot.getString("id"));r.putLong("session",snapshot.getLong("session"));
        r.putInt("from",data.timer.option());r.putInt("option",choice);r.putInt("duration",seconds);
        dirty=false;apply.setEnabled(false);send.accept(r);
    }
}
