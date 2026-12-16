package dev.hellsgate.android;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original vector pictograms, shared by the launcher and the touch overlay. */
final class InfernalIcon extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final int kind;
    InfernalIcon(Context c,int kind){super(c);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    @Override protected void onDraw(Canvas c){
        float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.24f;
        p.setStyle(Paint.Style.FILL);p.setColor(0x604e2110);c.drawCircle(x,y,r*1.35f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);p.setColor(0x80ef9850);c.drawCircle(x,y,r*1.35f,p);
        c.save();c.translate(x,y);c.scale(r,r);drawGlyph(c,kind,p,path,0xffffcc87);c.restore();
    }
    static void drawGlyph(Canvas c,int k,Paint p,Path q,int color){
        p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.105f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);q.reset();
        switch(k){
            case 0: c.drawLine(0,-.8f,0,.3f,p);q.moveTo(-.37f,-.03f);q.lineTo(0,.35f);q.lineTo(.37f,-.03f);c.drawPath(q,p);q.reset();q.moveTo(-.75f,.2f);q.lineTo(-.75f,.72f);q.lineTo(.75f,.72f);q.lineTo(.75f,.2f);break;
            case 1: c.drawRect(-.64f,-.64f,.64f,.64f,p);c.drawRect(-.34f,-.34f,.34f,.34f,p);for(int i=-1;i<=1;i++){float v=i*.39f;c.drawLine(v,-.64f,v,-.87f,p);c.drawLine(v,.64f,v,.87f,p);c.drawLine(-.64f,v,-.87f,v,p);c.drawLine(.64f,v,.87f,v,p);}break;
            case 2: c.drawRect(-.66f,-.74f,.66f,.74f,p);c.drawRect(-.42f,-.74f,.42f,-.12f,p);c.drawRect(-.37f,.2f,.37f,.74f,p);break;
            case 3: c.drawCircle(0,0,.65f,p);c.drawCircle(0,0,.25f,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45);c.drawLine(0,-.65f,0,-.87f,p);c.restore();}break;
            case 4: case 5: case 10:
                c.drawLine(-.64f,.82f,.45f,-.63f,p);q.moveTo(.45f,-.63f);q.cubicTo(-.15f,-1f,-.7f,-.7f,-.83f,-.11f);q.cubicTo(-.36f,-.46f,.03f,-.52f,.45f,-.63f);c.drawPath(q,p);q.reset();
                if(k==5){c.drawLine(.05f,.7f,.83f,-.28f,p);c.drawLine(.3f,.81f,.9f,.09f,p);}if(k==10){c.drawArc(-.8f,-.7f,.8f,.8f,5,105,false,p);}break;
            case 6: q.moveTo(-.54f,.06f);q.lineTo(0,-.64f);q.lineTo(.54f,.06f);c.drawPath(q,p);q.reset();c.drawLine(0,-.64f,0,.65f,p);c.drawLine(-.7f,.78f,.7f,.78f,p);break;
            case 7: c.drawLine(0,-.83f,0,.83f,p);c.drawLine(-.58f,-.25f,.58f,-.25f,p);c.drawCircle(0,-.25f,.78f,p);break;
            case 8: q.moveTo(0,-.87f);q.lineTo(.66f,-.55f);q.lineTo(.57f,.22f);q.quadTo(.42f,.63f,0,.84f);q.quadTo(-.42f,.63f,-.57f,.22f);q.lineTo(-.66f,-.55f);q.close();c.drawLine(0,-.45f,0,.43f,p);break;
            case 9: q.moveTo(.1f,-.9f);q.cubicTo(.72f,-.3f,.83f,.48f,0,.81f);q.cubicTo(-.76f,.65f,-.8f,.02f,-.2f,-.42f);q.quadTo(-.26f,-.02f,.05f,.06f);q.quadTo(.33f,-.38f,.1f,-.9f);break;
            case 11: c.drawCircle(0,0,.68f,p);c.drawLine(-.9f,0,-.43f,0,p);c.drawLine(.43f,0,.9f,0,p);c.drawLine(0,-.9f,0,-.43f,p);c.drawLine(0,.43f,0,.9f,p);c.drawCircle(0,0,.2f,p);break;
            case 12: q.moveTo(0,-.8f);q.lineTo(-.25f,-.4f);q.moveTo(0,-.8f);q.lineTo(.25f,-.4f);q.moveTo(0,.8f);q.lineTo(-.25f,.4f);q.moveTo(0,.8f);q.lineTo(.25f,.4f);q.moveTo(-.8f,0);q.lineTo(-.4f,-.25f);q.moveTo(-.8f,0);q.lineTo(-.4f,.25f);q.moveTo(.8f,0);q.lineTo(.4f,-.25f);q.moveTo(.8f,0);q.lineTo(.4f,.25f);break;
            case 13: q.moveTo(-.8f,-.5f);q.lineTo(-.2f,0);q.lineTo(-.8f,.5f);q.moveTo(-.05f,-.5f);q.lineTo(.55f,0);q.lineTo(-.05f,.5f);break;
        }
        c.drawPath(q,p);p.setStyle(Paint.Style.FILL);
    }
}
