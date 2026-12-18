package io.github.p2c;

import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.InputStream;
import java.util.function.IntConsumer;
import java.util.function.Consumer;

// The host never loads Compose, MIUIX or its resource IDs.
final class Controls extends LinearLayout {
    private final TextView status,hint;
    private final TextView[] values=new TextView[3];
    private final Button[] gears=new Button[Protocol.SMART];
    private final ImageView photo;
    private final LinearLayout body;
    private final LinearLayout offline;
    private final TextView connect,help;
    private final LinearLayout effects,timerRow;
    private final boolean preview;
    private Boolean lastReady;
    private final TextView lightSummary,timerSummary;
    private Bundle last;
    private LightPanel editor;
    private TimerPanel timerEditor;
    private Dialog secondary;
    private final int ink,subtle,fill,accent;
    private final boolean dark;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView label(ViewGroup row,String text,int sp,int color,boolean medium){
        TextView v=new TextView(getContext());
        v.setText(text);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.CENTER);
        if(medium)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setIncludeFontPadding(false);row.addView(v);return v;
    }
    private LinearLayout row(){return row(body);}
    private LinearLayout row(LinearLayout parent){
        LinearLayout r=new LinearLayout(getContext());r.setGravity(Gravity.CENTER);
        parent.addView(r,new LayoutParams(-1,-2));return r;
    }
    private void gap(int n){body.addView(new Space(getContext()),new LayoutParams(1,dp(n)));}
    Controls(Context c,IntConsumer change,Consumer<Bundle> light,Consumer<Bundle> timedOff,Runnable close,Runnable launch,boolean preview){
        super(c);this.preview=preview;setOrientation(VERTICAL);setGravity(Gravity.CENTER_HORIZONTAL);
        dark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=dark?0xfff3f4f7:0xff17191e;subtle=dark?0xffb2b5bd:0xff71767f;
        fill=dark?0xff2c2c2f:0xfff2f3f5;accent=dark?0xff78adff:0xff0868e7;
        setClipToOutline(true);
        setPadding(dp(18),dp(15),dp(18),dp(19));
        FrameLayout header=new FrameLayout(c);
        addView(header,new LayoutParams(-1,-2));
        LinearLayout stack=new LinearLayout(c);stack.setOrientation(VERTICAL);stack.setGravity(Gravity.CENTER);
        stack.setPadding(dp(44),dp(3),dp(44),dp(3));
        header.addView(stack,new FrameLayout.LayoutParams(-1,-2));
        label(stack,"派威 X35 Pro",20,ink,true);
        status=label(stack,"未连接",13,subtle,false);status.setPadding(0,dp(5),0,0);
        ImageButton dismiss=new ImageButton(c);dismiss.setContentDescription("关闭面板");
        dismiss.setImageDrawable(new Glyph(Glyph.CLOSE,ink));dismiss.setBackground(bg(dark?0x18ffffff:0x0d000000,22));
        dismiss.setPadding(dp(8),dp(8),dp(8),dp(8));dismiss.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dismiss.setOnClickListener(v->close.run());
        header.addView(dismiss,new FrameLayout.LayoutParams(dp(38),dp(38),Gravity.END|Gravity.CENTER_VERTICAL));
        photo=new ImageView(c);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setAdjustViewBounds(true);
        LayoutParams picture=new LayoutParams(-1,-2);picture.setMargins(0,dp(10),0,dp(14));
        addView(photo,picture);
        LinearLayout stats=row(this);
        for(int i=0;i<3;i++){
            if(i>0){View line=new View(c);line.setBackgroundColor(dark?0x26ffffff:0x16000000);
                stats.addView(line,new LayoutParams(dp(1),dp(28)));}
            LinearLayout col=new LinearLayout(c);col.setOrientation(VERTICAL);col.setGravity(Gravity.CENTER);
            stats.addView(col,new LayoutParams(0,-2,1));
            values[i]=label(col,"—",22,ink,true);
            boolean compact=getResources().getConfiguration().fontScale>1.12f || getResources().getConfiguration().screenWidthDp<350;
            String caption=compact?new String[]{"冷端","功率","转速"}[i]:DisplayState.NAMES[i];
            TextView title=label(col,caption+" "+DisplayState.UNITS[i],12,subtle,false);
            title.setPadding(0,dp(5),0,0);
        }
        FrameLayout deck=new FrameLayout(c);addView(deck,new LayoutParams(-1,-2));
        body=new LinearLayout(c);body.setOrientation(VERTICAL);
        deck.addView(body,new FrameLayout.LayoutParams(-1,-2));
        gap(21);
        LinearLayout modes=row();
        TextView heading=label(modes,"散热模式",16,ink,true);
        heading.setGravity(Gravity.START);heading.setLayoutParams(new LayoutParams(0,-2,1));
        hint=label(modes,"",13,subtle,false);hint.setGravity(Gravity.END);
        gap(12);
        LinearLayout segment=null;
        for(int i=0;i<gears.length;i++){
            if(i==0 || i==3){
                if(i==3)gap(9);
                segment=row();segment.setBackground(bg(fill,17));segment.setPadding(dp(4),dp(4),dp(4),dp(4));
            }
            int target=i+1;
            Button b=new Button(c);b.setText(Protocol.LABELS[target]);b.setTextSize(14);
            b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,dp(10),0,dp(9));
            b.setBackgroundTintList(null);b.setStateListAnimator(null);b.setElevation(0);
            b.setCompoundDrawablePadding(dp(5));b.setOnClickListener(v->change.accept(target));
            segment.addView(b,new LayoutParams(0,-2,1));gears[i]=b;
        }
        gap(12);
        effects=row();effects.setBackground(bg(fill,16));effects.setPadding(dp(14),dp(14),dp(14),dp(14));
        TextView lamp=label(effects,"灯效设置",15,ink,true);
        lamp.setLayoutParams(new LayoutParams(0,-2,1));lamp.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        Glyph bulb=new Glyph(Glyph.LIGHT,accent);bulb.setBounds(0,0,dp(22),dp(22));
        lamp.setCompoundDrawables(bulb,null,null,null);lamp.setCompoundDrawablePadding(dp(7));
        lightSummary=label(effects,"",14,subtle,false);
        effects.setOnClickListener(v->openEditor(light,false));
        gap(8);
        timerRow=row();timerRow.setBackground(bg(fill,16));timerRow.setPadding(dp(14),dp(14),dp(14),dp(14));
        TextView title=label(timerRow,"定时关机",15,ink,true);
        title.setLayoutParams(new LayoutParams(0,-2,1));title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        Glyph clock=new Glyph(Glyph.TIMER,accent);clock.setBounds(0,0,dp(22),dp(22));
        title.setCompoundDrawables(clock,null,null,null);title.setCompoundDrawablePadding(dp(7));
        timerSummary=label(timerRow,"",14,subtle,false);
        timerRow.setOnClickListener(v->openEditor(timedOff,true));
        offline=new LinearLayout(c);offline.setOrientation(VERTICAL);offline.setGravity(Gravity.CENTER);
        offline.setClickable(true);
        int veil=dark?0xff212226:0xfff2f3f6, edge=veil&0xffffff;
        offline.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{edge,edge,veil,veil,veil,edge,edge}));
        deck.addView(offline,new FrameLayout.LayoutParams(-1,-1));
        help=label(offline,"",14,subtle,false);help.setPadding(dp(10),0,dp(10),dp(12));
        connect=label(offline,"开始扫描",16,Color.WHITE,true);
        connect.setLayoutParams(new LayoutParams(-2,-2));
        connect.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44ffffff),bg(0xff146cf0,40),null));
        connect.setMinHeight(dp(52));
        connect.setPadding(dp(36),dp(12),dp(36),dp(12));
        Glyph bluetooth=new Glyph(Glyph.BLUETOOTH,Color.WHITE);
        bluetooth.setBounds(0,0,dp(20),dp(20));
        connect.setCompoundDrawables(bluetooth,null,null,null);connect.setCompoundDrawablePadding(dp(6));
        connect.setOnClickListener(v->launch.run());
        Bundle initial=new Bundle();
        if(!preview)initial.putBoolean("loading",true);
        render(initial);
    }
    @Override protected void onMeasure(int width,int height){
        int available=Math.max(0,MeasureSpec.getSize(width)-getPaddingLeft()-getPaddingRight());
        int screen=dp(getResources().getConfiguration().screenHeightDp);
        int size=Math.min(dp(192),Math.min(Math.round(available*.49f),Math.round(screen*.205f)));
        photo.getLayoutParams().height=Math.max(dp(82),size);
        hint.setMaxWidth((int)(available*.58f));
        super.onMeasure(width,height);
    }
    ScrollView scrollContainer(){
        ScrollView scroll=new ScrollView(getContext());
        scroll.setBackground(bg(Color.TRANSPARENT,32));
        scroll.setOutlineProvider(new ViewOutlineProvider(){
            @Override public void getOutline(View v,Outline o){
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(32));
            }
        });
        scroll.setClipToOutline(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(this,new ScrollView.LayoutParams(-1,-2));
        return scroll;
    }
    private void openEditor(Consumer<Bundle> send,boolean timer){
        if(secondary!=null)return;
        try{
            Dialog dialog=new Dialog(getContext(),android.R.style.Theme_Material_Light_Dialog_NoActionBar);
            View panel;
            if(timer){
                timerEditor=new TimerPanel(getContext(),send,dialog::dismiss);
                timerEditor.render(last);panel=timerEditor;
            }else{
                editor=new LightPanel(getContext(),send,dialog::dismiss);
                editor.render(last);panel=editor;
            }
            ScrollView scroller=new ScrollView(getContext());scroller.addView(panel);
            scroller.setPadding(dp(9),dp(9),dp(9),dp(9));
            scroller.setOutlineProvider(new ViewOutlineProvider(){
                @Override public void getOutline(View v,Outline o){
                    o.setRoundRect(dp(9),dp(9),v.getWidth()-dp(9),v.getHeight()-dp(9),dp(timer?28:26));
                }
            });
            scroller.setClipToOutline(true);
            dialog.setContentView(scroller);
            Window w=dialog.getWindow();
            w.setBackgroundDrawableResource(android.R.color.transparent);w.setGravity(Gravity.BOTTOM);
            dialog.setOnDismissListener(d->{secondary=null;editor=null;timerEditor=null;});
            dialog.show();
            w.setLayout(Math.min(dp(560),getResources().getDisplayMetrics().widthPixels),-2);
            secondary=dialog;
        }catch(RuntimeException e){
            editor=null;timerEditor=null;
            Bridge.log((timer?"定时":"灯效")+"弹窗失败 "+e.getClass().getSimpleName());
            Toast.makeText(getContext(),timer?"请打开 P2C 首页设置定时":"请打开 P2C 的「灯效」页",Toast.LENGTH_SHORT).show();
        }
    }
    @Override protected void onDetachedFromWindow(){
        if(secondary!=null)secondary.dismiss();
        super.onDetachedFromWindow();
    }
    void setPhoto(Bitmap bitmap){photo.setImageBitmap(bitmap);}
    void render(Bundle state){
        last=state;
        DisplayState data=new DisplayState(state);
        lightSummary.setText(String.format(java.util.Locale.ROOT,"%s  ›",data.ledHint));
        timerSummary.setText(String.format(java.util.Locale.ROOT,"%s  ›",data.timerHint));
        if(editor!=null)editor.render(state);
        if(timerEditor!=null)timerEditor.render(state);
        boolean running=state.getBoolean("running");
        if(lastReady==null || lastReady!=data.ready){
            lastReady=data.ready;
            setBackground(bg(data.ready?(dark?0xff1b1b1e:Color.WHITE):(dark?0xff212226:0xfff2f3f6),32));
            offline.setVisibility(data.ready?GONE:VISIBLE);
            body.setAlpha(data.ready?1f:(dark?.27f:.26f));
            body.setImportantForAccessibility(data.ready?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            effects.setEnabled(data.ready);
            timerRow.setEnabled(data.ready);
            photo.setAlpha(data.ready?1f:.74f);
            if(data.ready)photo.clearColorFilter();
            else {
                ColorMatrix matrix=new ColorMatrix();matrix.setSaturation(.42f);
                photo.setColorFilter(new ColorMatrixColorFilter(matrix));
                if(secondary!=null)secondary.dismiss();
            }
        }
        boolean waiting=running && state.getBoolean("automatic");
        boolean loading=state.getBoolean("loading"),unavailable=state.getBoolean("unavailable");
        status.setText(loading?"正在读取状态":unavailable?"无法读取状态":data.ready?data.status:waiting?"自动连接中":running?"连接中":"未连接");
        status.setTextColor(data.ready?accent:subtle);
        hint.setText(data.ready?data.hint:"");
        boolean idle="未连接".equals(data.status) || "已断开".equals(data.status);
        help.setText(loading?"正在同步 P2C":unavailable?"请打开 P2C 恢复连接":idle?"请确认散热器已通电":data.status.startsWith("未发现目标")?"未发现设备，请检查供电":data.status);
        connect.setVisibility(loading?INVISIBLE:VISIBLE);
        connect.setEnabled(!loading);
        connect.setText(unavailable?"打开 P2C":running?(preview?(waiting?"暂停自动连接":"取消连接"):"查看连接进度"):"开始扫描");
        for(int k=0;k<3;k++){
            values[k].setText(data.values[k]);
            values[k].setTextColor(data.ready?ink:subtle);
        }
        for(int k=0;k<gears.length;k++){
            boolean active=data.selected==k+1;
            Button b=gears[k];b.setEnabled(data.enabled(k+1));b.setSelected(active);
            int color=active?accent:b.isEnabled()?ink:subtle;
            b.setBackground(bg(active?(dark?0xff414349:Color.WHITE):Color.TRANSPARENT,16));
            b.setTextColor(color);
            Glyph icon=new Glyph(Glyph.modeIcon(k+1),color);icon.setBounds(0,0,dp(25),dp(25));
            if(k<3)b.setCompoundDrawables(null,icon,null,null);
            else {
                b.setCompoundDrawables(icon,null,null,null);
                b.setGravity(Gravity.CENTER);
                int inset=Math.max(dp(4),(b.getWidth()-dp(38)-Math.round(b.getPaint().measureText(b.getText().toString())))/2);
                b.setPadding(inset,dp(10),inset,dp(10));
            }
        }
    }
    static ScrollView remote(Activity a,String id,Handler worker){
        class Client implements Runnable,View.OnAttachStateChangeListener {
            volatile boolean attached;
            boolean loaded;
            int failures;
            Controls ui;
            long session;
            void scan(){
                Bundle request=new Bundle();request.putString("id",id);request.putLong("session",session);
                boolean running=ui.last.getBoolean("running");
                boolean unavailable=ui.last.getBoolean("unavailable");
                worker.post(()->{
                    if(!attached)return;
                    try{
                        if(!unavailable && !running && Bridge.rpc(a,"scan",request).getBoolean("started"))return;
                    }catch(RuntimeException e){Bridge.log("面板扫描降级 "+e.getClass().getSimpleName());}
                    Bridge.MAIN.post(()->{
                        if(!attached)return;
                        try{
                            if(unavailable)PanelRoute.launch(a,id,false);
                            else a.startActivity(new Intent(Intent.ACTION_MAIN).setClassName(Bridge.APP,Bridge.APP+".DebugActivity")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));
                            a.finish();
                        }catch(RuntimeException e){Toast.makeText(a,"请打开 P2C 检查权限和连接",Toast.LENGTH_SHORT).show();}
                    });
                });
            }
            void send(int target){
                Bundle request=new Bundle();request.putString("id",id);
                request.putInt("target",target);request.putLong("session",session);
                sendRequest("gear",request);
            }
            void sendRequest(String method,Bundle request){
                worker.post(()->{
                    try{if(attached)Bridge.rpc(a,method,request);}
                    catch(RuntimeException e){Bridge.MAIN.post(()->{if(attached)Toast.makeText(a,"指令被拒绝，请检查连接",Toast.LENGTH_SHORT).show();});}
                });
            }
            @Override public void run(){
                if(!attached)return;
                Bundle state;
                try{
                    state=Bridge.rpc(a,"state",null);
                    if(state==null || !id.equals(state.getString("id")) || !state.getBoolean("enabled") || !state.getBoolean("native"))
                        throw new IllegalStateException();
                    if(failures>0)Bridge.log("面板 · 已恢复状态读取");
                    failures=0;
                    if(!loaded){
                        try(InputStream stream=a.getContentResolver().openInputStream(Bridge.ICON)){
                            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=2;
                            Bitmap image=BitmapFactory.decodeStream(stream,null,opts);
                            if(image!=null)Bridge.MAIN.post(()->{if(attached){ui.setPhoto(image);loaded=true;}});
                        }catch(Exception e){Bridge.log("产品图读取失败 "+e.getClass().getSimpleName());}
                    }
                }catch(RuntimeException e){
                    if(failures++==0)Bridge.log("面板 · 读取 P2C 失败 "+e.getClass().getSimpleName());
                    state=new Bundle();state.putBoolean("unavailable",true);
                }
                Bundle received=state;
                int delay=failures==0?800:Math.min(8000,1000<<Math.min(failures,3));
                Bridge.MAIN.post(()->{
                    if(!attached)return;
                    session=received.getLong("session");ui.render(received);
                    worker.postDelayed(this,delay);
                });
            }
            public void onViewAttachedToWindow(View v){attached=true;worker.post(this);}
            public void onViewDetachedFromWindow(View v){attached=false;worker.removeCallbacks(this);}
        }
        Client client=new Client();
        client.ui=new Controls(a,client::send,r->client.sendRequest("light",r),
            r->client.sendRequest("timedOff",r),a::finish,client::scan,false);
        ScrollView view=client.ui.scrollContainer();
        view.addOnAttachStateChangeListener(client);
        return view;
    }
}
