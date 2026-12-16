package dev.hellsgate.android;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;

/** Procedural, bounded ember field. No per-particle objects or frame allocations. */
final class InfernalParticles {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    void draw(Canvas c,int w,int h,float tilt,int count,float opacity){
        float t=(SystemClock.uptimeMillis()%600000L)*.001f;
        for(int i=0;i<count;i++){
            float z=.32f+(i%9)*.10f, life=(i*.317f+t*z*.075f)%1f;
            float x=w*((i*.6180339f)%1f+z*(tilt*.025f+.018f*(float)Math.sin(i+t*z)));
            float y=h*(1-life), radius=Math.max(.7f,z*h*.0027f);
            float fade=Math.min(1f,Math.min(life,1-life)*7f)*opacity;
            int a=(int)(fade*(i%5==0?65:185));
            if(i%5==0){p.setColor(Color.argb(a,153,130,118));c.drawCircle(x,y,radius*1.5f,p);}
            else{
                p.setColor(Color.argb(a/4,255,55,8));c.drawCircle(x,y,radius*2.5f,p);
                p.setColor(Color.argb(a,255,65+i%4*36,14));c.drawCircle(x,y,radius,p);
                if(i%7==0){p.setStrokeWidth(radius*.55f);c.drawLine(x,y,x-radius*1.4f,y+radius*4,p);}
            }
        }
    }
}
