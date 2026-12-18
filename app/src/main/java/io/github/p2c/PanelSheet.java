package io.github.p2c;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ScrollView;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class PanelSheet {
    private static int dp(View view,int size){
        return Math.round(view.getResources().getDisplayMetrics().density*size);
    }

    // COUI 17.1.5 defaults to maximum height and replaces the child's layout params.
    // Keep its dimming, drag and back handling, but let only our rounded surface paint.
    static void bind(Dialog sheet,ScrollView content)throws ReflectiveOperationException {
        Class<?> type=sheet.getClass();
        type.getMethod("setIsShowInMaxHeight",boolean.class).invoke(sheet,false);
        sheet.setContentView(content);
        type.getMethod("setPanelBackground",Drawable.class).invoke(sheet,new ColorDrawable(Color.TRANSPARENT));
        ViewGroup.LayoutParams params=content.getLayoutParams();
        params.height=WRAP_CONTENT;
        if(params instanceof ViewGroup.MarginLayoutParams margin){
            margin.leftMargin=margin.rightMargin=dp(content,6);
            margin.bottomMargin=dp(content,6);
        }
        content.setLayoutParams(params);
    }

    static Dialog fallback(Activity activity,ScrollView content){
        Dialog sheet=new Dialog(activity,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        sheet.setContentView(content);
        sheet.setCanceledOnTouchOutside(true);
        Window window=java.util.Objects.requireNonNull(sheet.getWindow());
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams p=window.getAttributes();
        int width=activity.getWindowManager().getCurrentWindowMetrics().getBounds().width();
        p.width=Math.min(dp(content,568),width-dp(content,32));
        p.height=WRAP_CONTENT;
        p.y=dp(content,14);
        p.dimAmount=.36f;
        window.setAttributes(p);
        return sheet;
    }
}
