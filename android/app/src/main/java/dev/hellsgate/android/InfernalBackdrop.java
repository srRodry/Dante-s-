package dev.hellsgate.android;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;

/** Low-resolution scenic backplate, independent of the interactive settings panel. */
final class InfernalBackdrop extends View {
    private final LauncherActivity owner;
    private final Bitmap picture;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF dst=new RectF();
    private final InfernalParticles particles=new InfernalParticles();
    private final int page;
    private boolean active;
    private long flareAt;
    InfernalBackdrop(LauncherActivity a,int page){
        super(a);owner=a;this.page=page;
        Bitmap b=null;
        try(java.io.InputStream in=a.getAssets().open("inferno.webp")){
            BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=4;
            b=BitmapFactory.decodeStream(in,null,o);
        }catch(java.io.IOException ignored){}
        picture=b;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    boolean motion(){
        PowerManager pm=owner.getSystemService(PowerManager.class);
        return GamePaths.prefs(owner).getBoolean("motion",true)&&ValueAnimator.areAnimatorsEnabled()&&(pm==null||!pm.isPowerSaveMode());
    }
    void running(boolean run){active=run&&motion();invalidate();}
    void flare(){if(active){flareAt=SystemClock.uptimeMillis();invalidate();}}
    @Override protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight();c.drawColor(0xff160d09);
        if(picture!=null){
            float scale=Math.max(w/(float)picture.getWidth(),h/(float)picture.getHeight());
            float bw=picture.getWidth()*scale,bh=picture.getHeight()*scale;
            dst.set((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2);
            c.drawBitmap(picture,null,dst,p);
        }
        c.drawColor(page==8?0xcb200b09:0xb8100b09);
        if(active){
            particles.draw(c,w,h,0,38,.62f);
            float f=1-(SystemClock.uptimeMillis()-flareAt)/280f;
            if(f>0&&flareAt>0)c.drawColor(Color.argb((int)(45*f),255,68,8));
            postInvalidateDelayed(42);
        }
    }
    @Override protected void onDetachedFromWindow(){active=false;super.onDetachedFromWindow();}
}
