package io.github.p2c;

import android.graphics.*;
import android.graphics.drawable.Drawable;

// Shared 24-unit line drawings. They need no resources from either package.
final class Glyph extends Drawable {
    static final int FLAME=11, TEMP=12, LIGHT=13;
    static final int HOME=14, SETTINGS=15, TIMER=16;
    static int modeIcon(int choice){
        return switch(choice){case Protocol.RAGE -> FLAME;case Protocol.SMART -> TEMP;default -> choice;};
    }
    static final int MOON=1, LEAF=2, ICE=3, BLUETOOTH=4, CLOSE=5, BACK=6, PULSE=7, ARROW=8, CARDS=9, PANEL=10;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int kind;
    Glyph(int kind,int color){
        this.kind=kind;
        pen.setColor(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1.7f);
        pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
    }
    private void line(Canvas c,float... v){
        Path p=new Path();p.moveTo(v[0],v[1]);
        for(int i=2;i<v.length;i+=2)p.lineTo(v[i],v[i+1]);
        c.drawPath(p,pen);
    }
    @Override public void draw(Canvas c){
        c.save();
        Rect r=getBounds();c.translate(r.left,r.top);c.scale(r.width()/24f,r.height()/24f);
        Path p=new Path();
        switch(kind){
            case TIMER:
                c.drawCircle(12,13,8.3f,pen);
                line(c,10,1.7f,14,1.7f);line(c,12,8.5f,12,13,15.2f,14.8f);
                line(c,18,6.8f,19.6f,5.2f);break;
            case HOME:
                p.moveTo(3,10);p.quadTo(3,9,4,8);p.lineTo(10,3);
                p.quadTo(12,1.5f,14,3);p.lineTo(20,8);p.quadTo(21,9,21,10);
                p.lineTo(21,18);p.quadTo(21,21,18,21);p.lineTo(6,21);
                p.quadTo(3,21,3,18);p.close();c.drawPath(p,pen);
                line(c,9,16.5f,15,16.5f);break;
            case SETTINGS:
                p.moveTo(10,2.5f);p.quadTo(12,1.5f,14,2.5f);
                p.lineTo(19.5f,5.7f);p.quadTo(21,6.6f,21,8.5f);
                p.lineTo(21,15.5f);p.quadTo(21,17.4f,19.5f,18.3f);
                p.lineTo(14,21.5f);p.quadTo(12,22.5f,10,21.5f);
                p.lineTo(4.5f,18.3f);p.quadTo(3,17.4f,3,15.5f);
                p.lineTo(3,8.5f);p.quadTo(3,6.6f,4.5f,5.7f);p.close();
                c.drawPath(p,pen);c.drawCircle(12,12,3.6f,pen);break;
            case LIGHT:
                p.moveTo(9,16);p.cubicTo(9,13,5,13,5,9);p.cubicTo(5,0,19,0,19,9);
                p.cubicTo(19,13,15,13,15,16);p.close();c.drawPath(p,pen);
                line(c,9,19,15,19);line(c,11,22,13,22);break;
            case FLAME:
                p.moveTo(10,2);p.cubicTo(11,8,4,9,5,15);p.cubicTo(6,24,19,24,19,14);
                p.quadTo(19,11,17,8);p.quadTo(17,11,14,12);p.quadTo(16,6,10,2);
                c.drawPath(p,pen);
                p.reset();p.moveTo(10,21);p.quadTo(8,18,12,14);p.quadTo(16,18,14,21);c.drawPath(p,pen);break;
            case TEMP:
                p.moveTo(7,13);p.lineTo(7,5);p.cubicTo(7,1,13,1,13,5);p.lineTo(13,13);
                p.cubicTo(21,24,-1,24,7,13);c.drawPath(p,pen);
                line(c,10,9,10,17);c.drawCircle(10,17,1,pen);
                line(c,17,5,21,5);line(c,17,9,19,9);break;
            case MOON:
                p.moveTo(20.5f,14);p.cubicTo(17,25,1,21,3.5f,10);p.quadTo(5,4,11,3);
                p.cubicTo(7,9,13,17,20.5f,14);p.close();c.drawPath(p,pen);
                line(c,17,3,17,8);line(c,14.5f,5.5f,19.5f,5.5f);break;
            case LEAF:
                p.moveTo(5,18);p.cubicTo(0,6,14,7,20,3);p.cubicTo(22,16,14,23,5,18);c.drawPath(p,pen);
                p.reset();p.moveTo(3,21);p.quadTo(7,14,15,10);c.drawPath(p,pen);break;
            case ICE:
                for(int i=0;i<6;i++){
                    line(c,12,12,12,2);line(c,9,4,12,7,15,4);c.rotate(60,12,12);
                }break;
            case BLUETOOTH:line(c,6,7,17,17,11,22,11,2,17,7,6,17);break;
            case CLOSE:line(c,6,6,18,18);line(c,6,18,18,6);break;
            case BACK:line(c,12,4,4,12,12,20);line(c,4,12,21,12);break;
            case PULSE:line(c,2,12,6,12,9,4,14,20,17,12,22,12);break;
            case ARROW:line(c,9,5,16,12,9,19);break;
            case CARDS:c.drawRoundRect(3,4,21,20,3,3,pen);line(c,3,10,21,10);line(c,11,10,11,20);break;
            case PANEL:c.drawRoundRect(2,4,22,20,3,3,pen);line(c,3,12,21,12);line(c,10,16,14,16);break;
        }
        c.restore();
    }
    @Override public void setAlpha(int alpha){pen.setAlpha(alpha);}
    @Override public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
