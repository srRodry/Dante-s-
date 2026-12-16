package dev.hellsgate.android;
import android.content.*;
import android.graphics.*;
import android.hardware.*;
import android.view.*;
import android.widget.*;
import android.animation.*;
import android.os.*;

final class EmberScene extends FrameLayout implements SensorEventListener {
    final LauncherActivity a;
    final Bitmap landscape, doors;
    final Paint p=new Paint(3);
    // Never reuse a paint with animated alpha for full-screen bitmaps.
    private final Paint backdropPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Paint doorPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Rect backdropBounds=new Rect();
    private final Rect doorSource=new Rect();
    private final RectF doorTarget=new RectF();
    final Path rim=new Path();
    final InfernalParticles particles=new InfernalParticles();
    final SensorManager sm;
    float tilt,base=Float.NaN,progress=1;
    boolean active,launching;
    ValueAnimator anim;
    TextView play,stats;
    final View[] cards=new View[4];
    final Runnable tick=()->invalidate();
    Bitmap load(String file){
        try(java.io.InputStream in=getResources().getAssets().open(file)){
            return BitmapFactory.decodeStream(in);
        }catch(Exception ex){return null;}
    }
    EmberScene(LauncherActivity owner){
        super(owner); a=owner;
        landscape=load("inferno.webp"); doors=load("gates.webp");
        sm=a.getSystemService(SensorManager.class);
        setWillNotDraw(false);
    }
    boolean motion(){
        PowerManager pm=a.getSystemService(PowerManager.class);
        return GamePaths.prefs(a).getBoolean("motion",true)&&ValueAnimator.areAnimatorsEnabled()&&(pm==null||!pm.isPowerSaveMode());
    }
    void running(boolean run){
        run=run&&motion();
        if(active==run)return;
        active=run;
        if(sm!=null){
            if(run){
                base=Float.NaN;
                Sensor s=sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
                if(s==null)s=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if(s!=null)sm.registerListener(this,s,50000);
            }else sm.unregisterListener(this);
        }
        removeCallbacks(tick);invalidate();
    }
    public void onSensorChanged(SensorEvent e){
        if(Float.isNaN(base))base=e.values[1];
        tilt+=.15f*(Math.max(-1,Math.min(1,(e.values[1]-base)/3))-tilt);
    }
    public void onAccuracyChanged(Sensor s,int i){}
    void transition(Runnable go){
        if(!motion()||doors==null){if(go!=null)go.run();return;}
        launching=go!=null;
        anim=ValueAnimator.ofFloat(0,1);
        anim.setDuration(launching?620:1000);
        anim.addUpdateListener(v->{
            progress=(float)v.getAnimatedValue();
            if(!launching){
                for(int i=0;i<4;i++){
                    float k=Math.min(1,Math.max(0,(progress-.26f-i*.095f)*2.2f));
                    cards[i].setAlpha(k); cards[i].setTranslationX((1-k)*getWidth()*.05f);
                }
            }
            invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter(){
            public void onAnimationEnd(Animator v){
                anim=null;
                if(go!=null)go.run();
            }
        });
        anim.start();
    }
    void reset(){
        if(anim!=null){anim.removeAllListeners();anim.end();anim=null;}
        progress=1;launching=false;invalidate();
    }
    public boolean dispatchTouchEvent(MotionEvent event){
        if(launching)return true;
        if(anim!=null){anim.end();return true;}
        return super.dispatchTouchEvent(event);
    }
    protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight();
        drawBackdrop(c,w,h);
        if(launching)return;
        c.save();c.scale(w/1800f,h/810f);
        p.setTextAlign(Paint.Align.CENTER);p.setTypeface(a.titleFont);
        p.setShadowLayer(16,0,3,0xffdb4a08);
        title(c,"HELL’S",278,144,480);
        title(c,"GATE",420,187,552);
        p.clearShadowLayer();p.setColor(0xffd6a45f);
        c.drawLine(275,446,755,446,p);
        c.save();c.rotate(45,515,446);c.drawRect(506,437,524,455,p);c.restore();
        p.setTextSize(24);p.setLetterSpacing(.22f);c.drawText("DANTE’S INFERNO",515,486,p);
        p.setLetterSpacing(0);p.setTypeface(null);p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(22);p.setColor(0xffffdeb2);p.setLetterSpacing(.17f);
        c.drawText("PIXEL CODE",104,57,p);
        p.setLetterSpacing(.09f);p.setTextSize(16);c.drawText("ANDROID  ·  TESTE 17",104,87,p);
        p.setLetterSpacing(0);
        int[] mark={30,17,21,17,30,16};
        p.setColor(0xffeab066);
        for(int y=0;y<6;y++)for(int x=0;x<5;x++)if((mark[y]&(16>>x))!=0)
            c.drawRect(36+10*x,32+10*y,45+10*x,41+10*y,p);
        float wave=active?(float)Math.sin(SystemClock.uptimeMillis()*.003):0;
        rim.reset();
        rim.moveTo(247,585);rim.lineTo(285,535);rim.lineTo(745,535);rim.lineTo(783,585);
        rim.lineTo(745,635);rim.lineTo(285,635);rim.close();
        p.setColor(play.isPressed()?0xffad490a:0xe63b0e04);c.drawPath(rim,p);
        p.setStyle(Paint.Style.STROKE);
        for(int i=5;i>=1;i--){
            p.setStrokeWidth(i*6);p.setColor(Color.argb((int)(80+40*wave)/i,255,65,0));c.drawPath(rim,p);
        }
        p.setStrokeWidth(play.isFocused()?6:2);p.setColor(0xffffc379);c.drawPath(rim,p);
        p.setStrokeWidth(1);p.setStyle(Paint.Style.FILL);
        if(active){
            float time=SystemClock.uptimeMillis()*.001f;
            for(int i=0;i<22;i++){
                float phase=(time*(.38f+(i%4)*.08f)+i*.173f)%1f;
                float x=291+i*21+(float)Math.sin(time*2+i)*8;
                float y=631-phase*(19+i%5*5);
                p.setColor(Color.argb((int)(145*(1-phase)),255,72+i%4*25,12));
                c.drawLine(x,631,x+(float)Math.sin(i+time)*7,y,p);
                c.drawCircle(x,y,1.5f,p);
            }
        }
        c.restore();
    }
    void drawBackdrop(Canvas c,int w,int h){
        if(landscape==null)return;
        backdropPaint.setAlpha(255);
        backdropBounds.set(0,0,w,h);
        c.drawBitmap(landscape,null,backdropBounds,backdropPaint);
    }
    void title(Canvas c,String s,int y,int size,int width){
        p.setTextSize(size);p.setTextScaleX(width/p.measureText(s));
        p.setColor(Color.WHITE);p.setShader(new LinearGradient(0,y-size*.7f,0,y,new int[]{0xffffdda2,0xffc47e3f,0xffffd48d,0xffc9782f},null,Shader.TileMode.CLAMP));
        p.setAlpha((int)(255*Math.min(1,progress*1.55f)));
        c.drawText(s,515,y,p);p.setShader(null);p.setTextScaleX(1);p.setAlpha(255);
    }
    protected void dispatchDraw(Canvas c){
        super.dispatchDraw(c);
        int w=getWidth(),h=getHeight();
        if(launching)c.drawColor(Color.argb((int)(255*Math.min(1,progress*3)),0,0,0));
        if(progress<1){particles.draw(c,w,h,0,42,.8f);}
        if(progress<1&&doors!=null){
            float d=w*.5f*progress;
            doorPaint.setAlpha(launching?(int)(255*Math.min(1,progress*6)):255);
            for(int i=0;i<2;i++){
                int m=doors.getWidth()/2;
                float x=i==0?-d:w*.5f+d;
                doorSource.set(i*m,0,(i+1)*m,doors.getHeight());
                doorTarget.set(x,0,x+w*.5f,h);
                c.drawBitmap(doors,doorSource,doorTarget,doorPaint);
            }
            doorPaint.setAlpha(255);
        }
        if(!active||launching)return;
        particles.draw(c,w,h,tilt,64,1f);
        removeCallbacks(tick);postDelayed(tick,42);
    }
    protected void onDetachedFromWindow(){running(false);reset();super.onDetachedFromWindow();}
    void place(View v,float x,float y,float w,float h){
        v.setTag(new float[]{x,y,w,h});addView(v);
    }
    protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
        setMeasuredDimension(w,h);
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);float[] b=(float[])v.getTag();
            v.measure(MeasureSpec.makeMeasureSpec((int)(w*b[2]),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec((int)(h*b[3]),MeasureSpec.EXACTLY));
        }
    }
    protected void onLayout(boolean changed,int l,int t,int r,int b){
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);float[] f=(float[])v.getTag();
            int x=(int)(getWidth()*f[0]),y=(int)(getHeight()*f[1]);
            v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
        }
    }
}
