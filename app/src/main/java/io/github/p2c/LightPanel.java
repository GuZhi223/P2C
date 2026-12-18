package io.github.p2c;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

// A resource-independent sheet shared by the MIUIX app, its preview and the LSPosed host.
@SuppressLint("ViewConstructor")
final class LightPanel extends LinearLayout {
    private final int ink,muted,surface,fill,accent,tint;
    private final Consumer<Bundle> send;
    private final Runnable close;
    private Bundle state;
    private DisplayState data;
    // Plain UI values only; tab changes must never retain a View, an Activity or a command.
    static final class Draft {
        int effect,option,slot,brightness,speed;
        final Integer[] colors=new Integer[3];
        boolean choosing,initialized;
        boolean paused;

        private void chooseOffline(int n){
            if(effect!=n){
                effect=n;option=Lights.options(n)[0];slot=0;
            }
            for(int i=0;i<colors.length;i++)if(colors[i]==null)
                colors[i]=new int[]{0x31d8c9,0x8870ff,0xff7eb5}[i];
            initialized=true;choosing=false;
        }
        // Reopen a mounted editor without losing colors or unsaved levels.
        Draft open(boolean showList){
            Draft next=new Draft();
            System.arraycopy(colors,0,next.colors,0,colors.length);
            next.effect=effect;next.option=option;next.slot=slot;
            next.brightness=brightness;next.speed=speed;
            next.initialized=initialized;next.choosing=showList;next.paused=paused;
            return next;
        }
        Draft preview(int n){
            Draft next=open(false);
            next.chooseOffline(n);
            return next;
        }
    }
    private final Draft draft;
    private TextView hex,apply;
    private ColorWheel wheel;
    private final LightPreview preview;
    private LightPreview colorPreview;
    private TextView previewHint,pause;
    private boolean pageActive=true;
    private final TextView[] swatches=new TextView[3];

    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private void gap(int h){addView(new Space(getContext()),new LayoutParams(1,dp(h)));}
    private LinearLayout row(){
        LinearLayout r=new LinearLayout(getContext());r.setGravity(Gravity.CENTER_VERTICAL);
        addView(r,new LayoutParams(-1,-2));return r;
    }
    private TextView text(LinearLayout parent,String s,int size,int color,boolean expand){
        TextView v=new TextView(getContext());
        v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);v.setIncludeFontPadding(false);
        parent.addView(v,expand?new LayoutParams(0,-2,1):new LayoutParams(-2,-2));return v;
    }
    private TextView chip(LinearLayout parent,String name,boolean active,boolean enabled,Runnable press){
        TextView b=text(parent,name,14,enabled?(active?accent:ink):muted,true);
        LayoutParams lp=(LayoutParams)b.getLayoutParams();
        lp.setMargins(dp(3),dp(3),dp(3),dp(3));
        b.setBackground(bg(active?tint:fill,14));b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(43));b.setSelected(active);
        b.setOnClickListener(v->press.run());b.setEnabled(enabled);return b;
    }
    LightPanel(Context c,Consumer<Bundle> send,Runnable close){
        this(c,send,close,new Draft());
    }
    LightPanel(Context c,Consumer<Bundle> send,Runnable close,Draft draft){
        super(c);this.send=send;this.close=close;this.draft=draft;
        setOrientation(VERTICAL);setGravity(Gravity.CENTER_HORIZONTAL);
        boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=dark?0xfff3f4f7:0xff17191e;muted=dark?0xffb2b5bd:0xff69707e;
        surface=dark?0xff1b1b1e:Color.WHITE;fill=dark?0xff303035:0xfff1f3f6;
        accent=dark?0xff87b9ff:0xff0c64d6;tint=dark?0xff20374d:0xffe5f0ff;
        setPadding(dp(18),dp(14),dp(18),dp(20));
        setBackground(bg(surface,26));
        preview=new LightPreview(c);
    }
    static Bundle request(Bundle b,int command,int... payload){
        Bundle r=new Bundle();
        r.putString("id",b.getString("id"));r.putLong("session",b.getLong("session"));
        r.putByteArray("base",b.getByteArray("led"));r.putInt("command",command);
        r.putIntArray("payload",payload);
        return r;
    }
    void render(Bundle b){
        DisplayState next=new DisplayState(b);
        boolean openList=data==null && draft.choosing;
        boolean reset=!draft.initialized || data!=null && ( b.getLong("session")!=state.getLong("session") ||
            !Objects.equals(data.led,next.led) || data.powered!=next.powered || data.ready!=next.ready);
        boolean redraw=data==null || reset || data.lighting!=next.lighting || data.timing!=next.timing || data.pending!=next.pending ||
            !data.ledHint.equals(next.ledHint);
        state=new Bundle(b);data=next;
        if(reset){
            draft.initialized=true;
            Lights.State led=data.led;
            draft.effect=led!=null && led.on()?led.effect():0;
            draft.option=draft.effect>0?(Lights.supports(draft.effect,led.option())?led.option():Lights.options(draft.effect)[0]):0;
            draft.brightness=led==null?3:led.brightness();draft.speed=led==null?2:led.speed();
            for(int i=0;i<3;i++)draft.colors[i]=led==null?null:led.color(i);
            draft.slot=0;draft.choosing=openList || draft.effect==0;
            if(!data.ready && led==null){draft.chooseOffline(4);draft.choosing=true;}
        }
        if(redraw)build();
    }
    private void select(int n){
        draft.choosing=false;
        if(!data.ready){
            draft.chooseOffline(n);
        }else if(data.canEdit() && n!=draft.effect){
            send.accept(request(state,Lights.EFFECT,n));
        }
        build();
    }
    private void grid(){
        int n=1;
        for(int count:new int[]{4,4,4,1}){
            LinearLayout r=row();
            for(int j=0;j<count;j++){
                int id=n++;
                boolean available=!data.ready || data.canEdit();
                boolean selected=draft.effect==id && (!data.ready || data.led!=null && data.led.on());
                TextView tile=chip(r,Lights.NAMES[id],selected,available,()->select(id));
                LightArt icon=new LightArt();
                icon.miniature();
                icon.configure(id,Lights.options(id)[0],4,null,true);
                icon.phase(.43f);icon.setBounds(0,0,dp(count==1?26:32),dp(count==1?26:32));
                tile.setTextSize(13);
                tile.setPadding(dp(4),dp(5),dp(4),dp(5));
                tile.setCompoundDrawablePadding(dp(4));
                if(count==1){
                    tile.setGravity(Gravity.CENTER);
                    tile.setCompoundDrawables(icon,null,null,null);
                    // Center the short final choice without stretching a lone icon to the edge.
                    tile.setPadding(dp(18),dp(7),dp(18),dp(7));
                }else tile.setCompoundDrawables(null,icon,null,null);
                if(!available)tile.setAlpha(.45f);
            }
        }
    }
    void setPageActive(boolean active){
        pageActive=active;preview.active(active);
        if(colorPreview!=null)colorPreview.active(active);
    }
    private boolean draftChanged(){
        if(!data.ready || data.led==null || draft.effect==0)return false;
        Lights.State led=data.led;
        if(draft.option!=led.option() || draft.brightness!=led.brightness() ||
            Lights.speed(draft.effect) && draft.speed!=led.speed())return true;
        for(int i=0;i<draft.option;i++)if(!Objects.equals(draft.colors[i],led.color(i)))return true;
        return false;
    }
    private void updatePreview(){
        boolean lit=!data.ready || data.powered && data.led!=null && data.led.on();
        preview.configure(draft.effect,draft.option,draft.brightness,draft.speed,draft.colors,lit);
        preview.active(pageActive);preview.paused(draft.paused);
        if(colorPreview!=null){
            colorPreview.configure(draft.effect,draft.option,draft.brightness,draft.speed,draft.colors,lit);
            colorPreview.active(pageActive);colorPreview.paused(draft.paused);
        }
        if(previewHint!=null)previewHint.setText(!data.ready?"离线试色":!lit?data.ledHint:
            draftChanged()?"配色预览 · 未应用":data.lighting?"等待设备回读":"设备配色示意");
        if(pause!=null){
            boolean canAnimate=lit && draft.effect>0 && draft.effect!=13 && android.animation.ValueAnimator.areAnimatorsEnabled();
            pause.setVisibility(canAnimate?VISIBLE:GONE);
            pause.setText(draft.paused?"播放预览":"暂停预览");
        }
    }
    private void hero(){
        LinearLayout stage=row();
        stage.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff1d2b41,0xff101a2b}));
        if(stage.getBackground() instanceof GradientDrawable bg)bg.setCornerRadius(dp(21));
        stage.setClipToOutline(true);stage.setPadding(dp(17),dp(12),dp(3),dp(12));
        LinearLayout words=new LinearLayout(getContext());words.setOrientation(VERTICAL);
        stage.addView(words,new LayoutParams(0,-2,1));
        TextView eyebrow=text(words,"灯光预览",12,0xffb7c5db,false);
        eyebrow.setPadding(0,0,0,dp(8));
        String name=data.ready && (data.led==null || !data.powered)?"等待设备":draft.effect==0?"灯光已关闭":Lights.NAMES[draft.effect];
        TextView title=text(words,name,25,Color.WHITE,false);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        String description=data.ready && !data.powered?"制冷未开启":data.ready && data.led==null?"等待状态回读":
            data.ready && !data.led.on()?"开灯后可调节":LightArt.NOTES[draft.effect];
        TextView note=text(words,description,12,0xffb5c6e0,false);
        note.setPadding(0,dp(6),0,dp(10));
        previewHint=text(words,"",11,0xff8fd9df,false);
        pause=text(words,"暂停预览",12,0xffd5e4ff,false);
        pause.setMinHeight(dp(44));pause.setGravity(Gravity.CENTER_VERTICAL);
        pause.setOnClickListener(v->{draft.paused=!draft.paused;updatePreview();});
        if(preview.getParent() instanceof ViewGroup parent)parent.removeView(preview);
        stage.addView(preview,new LayoutParams(0,dp(180),1.35f));
        updatePreview();
        TextView disclaimer=text(row(),"屏幕效果示意，实际灯光以散热器为准",11,muted,true);
        disclaimer.setPadding(dp(3),dp(8),0,dp(15));
    }
    private void header(){
        LinearLayout header=row();
        TextView title=text(header,"灯效设置",20,ink,true);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ImageButton x=new ImageButton(getContext());
        x.setContentDescription("关闭灯效设置");x.setImageDrawable(new Glyph(Glyph.CLOSE,ink));
        x.setScaleType(ImageView.ScaleType.FIT_CENTER);x.setBackground(bg(fill,20));x.setPadding(dp(8),dp(8),dp(8),dp(8));
        x.setOnClickListener(v->close.run());
        header.addView(x,new LayoutParams(dp(38),dp(38)));
        LinearLayout info=row();
        String summary=!data.ready?"离线试色 · 不会写入设备":"设备灯效 · "+data.ledHint;
        text(info,summary,13,muted,true);
        if(data.led!=null && data.powered){
            boolean on=data.led.on();
            TextView toggle=text(info,on?"关灯":"开灯",15,data.canToggle()?accent:muted,false);
            toggle.setPadding(dp(12),dp(8),dp(10),dp(8));toggle.setBackground(bg(fill,18));
            toggle.setOnClickListener(v->send.accept(request(state,Lights.POWER,on?0:1)));
            toggle.setEnabled(data.canToggle());
        }
        gap(12);
    }
    private void build(){
        removeAllViews();apply=null;wheel=null;hex=null;previewHint=null;pause=null;colorPreview=null;
        if(close!=null)header();
        hero();
        LinearLayout modes=row();
        modes.setPadding(dp(3),dp(5),dp(3),dp(7));
        text(modes,"灯效模式",16,ink,true);
        TextView choice=text(modes,(draft.choosing?"收起":draft.effect==0?"全部 13 种":Lights.NAMES[draft.effect])+
            (draft.choosing?"  ﹀":"  ›"),14,accent,false);
        choice.setMinHeight(dp(40));
        modes.setOnClickListener(v->{draft.choosing=!draft.choosing;build();});
        if(draft.choosing){grid();return;}
        if(data.ready && (!data.powered || data.led==null || !data.led.on())){
            text(row(),data.powered && data.led!=null?"开灯后可调整模式和颜色":"收到有效灯效状态后可调整设置",14,muted,true);
            gap(10);grid();
            return;
        }
        if(draft.effect==0)return;
        if(data.ready && !data.led.levelsValid()){
            gap(14);text(row(),"设备返回的参数超出范围，请重新查询。",14,muted,true);return;
        }
        boolean editable=!data.ready || data.canEdit();
        gap(14);
        int[] options=Lights.options(draft.effect);
        LinearLayout choices=row();
        TextView caption=text(choices,"配色选择",15,ink,options.length==1);
        caption.setPadding(0,0,dp(6),0);
        if(options.length==1)text(choices,Lights.COLORS[draft.option],14,muted,false);
        else for(int n:options){
            chip(choices,Lights.COLORS[n],n==draft.option,editable,()->{
                draft.option=n;draft.slot=0;build();
            });
        }
        if(Lights.speed(draft.effect))level(0,"灯效速度");
        level(1,"灯效亮度");
        if(draft.option>0){
            gap(14);
            LinearLayout picker=row();
            text(picker,"颜色选取",15,ink,true);
            hex=text(picker,"",14,muted,false);hex.setTypeface(Typeface.MONOSPACE);
            gap(8);
            LinearLayout blocks=row();
            for(int i=0;i<draft.option;i++){
                int index=i;
                TextView b=swatches[i]=chip(blocks,"",false,editable,()->{draft.slot=index;paintColors();});
                b.setContentDescription("颜色 "+(i+1));
            }
            wheel=new ColorWheel(getContext(),rgb->{draft.colors[draft.slot]=rgb;paintColors();});
            wheel.setEnabled(editable);
            LinearLayout workbench=row();workbench.setGravity(Gravity.CENTER_VERTICAL);
            workbench.addView(wheel,new LayoutParams(0,-2,2));
            LinearLayout sample=new LinearLayout(getContext());sample.setOrientation(VERTICAL);
            sample.setGravity(Gravity.CENTER);
            workbench.addView(sample,new LayoutParams(0,-2,1));
            colorPreview=new LightPreview(getContext());
            sample.addView(colorPreview,new LayoutParams(-1,dp(106)));
            TextView previewLabel=text(sample,"配色预览",11,muted,false);
            previewLabel.setGravity(Gravity.CENTER);previewLabel.setLayoutParams(new LayoutParams(-1,-2));
            paintColors();
        }else{
            gap(16);text(row(),"炫彩由散热器自动变色",14,muted,true);
        }
        if(!data.ready){
            gap(6);text(row(),"离线调整只在这里预览，连接后重新读取设备",12,muted,true);
        }
        if(data.ready){
            gap(6);
            LinearLayout actions=row();
            chip(actions,"还原",false,editable,()->{draft.initialized=false;render(state);});
            apply=chip(actions,"应用设置",true,editable,()->{
                int[] p=payload();
                if(canApply(p))send.accept(request(state,Lights.PARAMS,p));
            });
            updateApply();
        }
    }
    private int[] payload(){
        Lights.State led=data.led;
        int[] p=led.payload();
        p[1]=draft.brightness;p[2]=draft.speed;p[3]=draft.option;
        for(int i=0;i<draft.option;i++){
            int c=draft.colors[i];p[4+i*3]=c>>>16;p[5+i*3]=(c>>>8)&255;p[6+i*3]=c&255;
        }
        return p;
    }
    private boolean canApply(int[] p){
        return data.canEdit() && Lights.Change.create(data.led,true,Lights.PARAMS,p)!=null;
    }
    private void updateApply(){
        if(apply==null)return;
        boolean enabled=canApply(payload());
        apply.setEnabled(enabled);apply.setTextColor(enabled?Color.WHITE:muted);
        apply.setBackground(bg(enabled?0xff176ce4:fill,16));
    }
    private void paintColors(){
        for(int i=0;i<draft.option;i++){
            Integer rgb=draft.colors[i];
            GradientDrawable d=bg(rgb==null?fill:0xff000000|rgb,14);
            d.setStroke(dp(draft.slot==i?3:1),draft.slot==i?accent:0x34808080);
            TextView b=swatches[i];
            b.setBackground(d);b.setSelected(draft.slot==i);b.setText(rgb==null?String.valueOf(i+1):"");
        }
        Integer c=draft.colors[draft.slot];
        hex.setText(c==null?"HEX  —":String.format(Locale.ROOT,"HEX  #%06X",c));
        wheel.display(c);updateApply();updatePreview();
    }
    private void level(int which,String name){
        gap(8);LinearLayout r=row();
        text(r,name,15,ink,false);
        int value=which==0?draft.speed:draft.brightness;
        SeekBar slider=new SeekBar(getContext());slider.setMax(4);slider.setProgress(value);
        slider.setContentDescription(name);slider.setEnabled(!data.ready || data.canEdit());
        slider.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        slider.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        r.addView(slider,new LayoutParams(0,dp(44),1));
        TextView number=text(r,Integer.toString(value+1),14,muted,false);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){}
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(!user)return;
                if(which==0)draft.speed=n;else draft.brightness=n;
                number.setText(String.format(Locale.ROOT,"%d",n+1));updateApply();updatePreview();
            }
        });
    }
}
