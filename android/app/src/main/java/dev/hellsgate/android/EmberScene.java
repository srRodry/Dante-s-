package dev.hellsgate.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/** Original launcher illustration. Static display list, no animation loop or texture assets. */
final class EmberScene extends View {
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path terrain = new Path();
    private final Random random = new Random();

    EmberScene(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private Paint paint(int color) {
        ink.setShader(null);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(color);
        return ink;
    }

    private Paint pen(int color, float stroke) {
        paint(color);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(stroke);
        return ink;
    }

    private void glow(Canvas c, float x, float y, float r, int center, int edge) {
        paint(0xffffffff).setShader(new RadialGradient(x, y, r, center, edge, CLAMP));
        c.drawCircle(x, y, r, ink);
    }

    private void shard(Canvas c, float x, float y, float w, float h, int color) {
        path.reset();
        path.moveTo(x - w, y);
        path.lineTo(x - .45f * w, y - h * .73f);
        path.lineTo(x, y - h);
        path.lineTo(x + w * .55f, y - h * .63f);
        path.lineTo(x + w, y);
        path.close();
        c.drawPath(path, paint(color));
    }

    private void ridge(Canvas c, int layer, int color) {
        float base = 65 + layer * 27;
        terrain.reset();
        terrain.moveTo(-580, 430);
        for (int x = -580; x <= 580; x += 4) {
            float y = (float) (base + Math.max(0, 72 - Math.abs(x)) * .48 - Math.abs(x) * (.32 + layer * .052)
                    + 15 * Math.sin(x * .062 + layer) + 7 * Math.sin(x * .17) - random.nextInt(12));
            terrain.lineTo(x, y);
            if (random.nextFloat() < .32f && Math.abs(x) > 64 + layer * 30)
                shard(c, x, y + 17, 4 + random.nextInt(12), 22 + random.nextInt(58), color);
        }
        terrain.lineTo(580, 430);
        terrain.close();
        c.drawPath(terrain, paint(color));
    }

    private void spire(Canvas c, float x, float ground, float h, float w, int color) {
        c.drawRect(x - w, ground - h * .65f, x + w, ground, paint(color));
        shard(c, x, ground - h * .56f, w * 1.08f, h * .44f, color);
        for (int dir : new int[]{-1, 1}) {
            float edge = x + dir * w * .86f;
            shard(c, edge, ground - h * .53f, w * .23f, h * .28f, color);
            c.drawRect(edge - .5f, ground - h * .57f, edge + .5f, ground, paint(0x47df4c27));
        }
        for (int i = 0; i < 3; ++i) {
            float y = ground - h * .6f + i * h * .16f;
            c.drawRect(x - 1.17f * w, y, x + 1.17f * w, y + 1.3f, paint(color));
            shard(c, x, y + h * .12f, w * .15f, h * .095f, 0xa8fc6434);
        }
    }

    private void arch(Canvas c, float radius, float top, int color) {
        path.reset();
        path.moveTo(-radius, 79);
        path.lineTo(-radius, 12);
        path.quadTo(-radius, top + 23, 0, top);
        path.quadTo(radius, top + 23, radius, 12);
        path.lineTo(radius, 79);
        path.close();
        c.drawPath(path, paint(color));
    }

    private void gate(Canvas c) {
        for (int sign : new int[]{-1, 1}) {
            c.save();
            c.scale(sign, 1);
            for (int i = 0; i < 40; ++i) {
                float x = 36 + random.nextInt(115);
                spire(c, x, 89, 26 + 5500 / (x + 16) + random.nextInt(39), 2 + random.nextInt(4), 0xff752524);
            }
            for (int i = 0; i < 21; ++i)
                spire(c, 38 + random.nextInt(54), 82, 45 + random.nextInt(60), 3 + random.nextInt(5), 0xff36131b);
            for (int i = 0; i < 2; ++i) {
                path.reset();
                path.moveTo(38, -25 + 21 * i);
                path.quadTo(140, 76 + 10 * i, 275, -102 + 45 * i);
                c.drawPath(path, pen(0xff36131b, 1.6f - .5f * i));
            }
            spire(c, 53, 77, 162, 8, 0xff210f18);
            spire(c, 69, 77, 117, 6, 0xff190e16);
            spire(c, 82, 85, 104, 4, 0xff241018);
            c.restore();
        }
        arch(c, 49, -77, 0xff2c1018);
        arch(c, 43, -69, 0xff8a281d);
        arch(c, 42, -68, 0xff130d14);
        arch(c, 36, -58, 0xff54151b);
        arch(c, 34, -56, 0xff220e16);
        arch(c, 30, -50, 0xffff6427);
        arch(c, 28, -48, 0xffffbb59);
        c.save();
        c.clipPath(path);
        glow(c, 0, 66, 117, 0xfffff6ba, 0xffff4117);
        c.restore();
        spire(c, 0, -61, 58, 4, 0xff301119);
        for (int dir : new int[]{-1, 1}) {
            spire(c, dir * 40, 78, 181, 5, 0xff160d15);
            spire(c, dir * 26, -29, 52, 3, 0xff2c1018);
            spire(c, dir * 13, -53, 35, 2, 0xff2c1018);
        }
    }

    @Override protected void onDraw(Canvas c) {
        final int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        random.setSeed(454108);
        c.drawColor(0xff110e13);
        c.save();
        c.translate(w * .735f, h * .465f);
        float scale = Math.max(.1f, Math.min(w / 680f, h / 310f));
        c.scale(scale, scale);
        paint(0xffffffff).setShader(new RadialGradient(0, 28, 323,
                new int[]{0xffffad55, 0xffdd4124, 0xff8c211e, 0xff40131a, 0xff110e13},
                new float[]{0, .32f, .51f, .74f, 1}, CLAMP));
        c.drawRect(-500, -500, 500, 500, ink);
        for (int i = 0; i < 130; ++i) {
            float x = random.nextInt(520) - 260, y = random.nextInt(290) - 160;
            c.drawOval(x - random.nextInt(105), y, x + 30, y + random.nextInt(5), paint(0x0eed582b));
        }
        glow(c, 0, -6, 175, 0xffffa044, 0x00ff7425);
        c.drawCircle(0, -6, 103, paint(0xffffa347));
        c.drawCircle(0, -6, 100, paint(0xffffd284));
        c.drawCircle(0, -6, 97.5f, paint(0xffda3417));
        paint(0xffffffff).setShader(new LinearGradient(0, -102, 0, 73,
                new int[]{0xff58121b, 0xffb42111, 0xffff722c, 0xffffbc5c}, null, CLAMP));
        c.drawCircle(0, -6, 96, ink);
        for (int r : new int[]{108, 114, 134}) c.drawCircle(0, -6, r, pen(0xb0ffad62, .65f));
        c.save();
        c.translate(0, -6);
        for (int i = 0; i < 120; ++i) {
            float len = i % 10 == 0 ? 16 : i % 5 == 0 ? 10 : 4;
            c.drawLine(0, -116, 0, -116 - len, pen(0xb6ffc57c, i % 10 == 0 ? 1.5f : .8f));
            if (i % 10 == 0) c.drawCircle(0, -134, 1.8f, paint(0xffffc482));
            c.rotate(3);
        }
        c.restore();
        ridge(c, 0, 0xff9d281f);
        ridge(c, 1, 0xff7a1e1d);
        gate(c);
        glow(c, 0, 67, 125, 0xffffbc53, 0x00ff6021);
        glow(c, 0, 69, 60, 0xffffee96, 0x00ff7e22);
        for (int sign : new int[]{-1,1}) {
            c.save();
            c.scale(sign, 1);
            c.drawRect(35, 80, 175, 92, paint(0xff4b141a));
            for (int i = 0; i < 6; ++i) {
                float x = 50 + i * 22;
                c.drawRect(x, 90, x + 5, 144, paint(0xff4b141a));
                shard(c, x + 2, 81, 3, random.nextInt(15) + 6, 0xff4b141a);
            }
            c.restore();
        }
        ridge(c, 2, 0xff421319);
        ridge(c, 3, 0xff241018);
        ridge(c, 4, 0xff110c14);
        for (int i = 0; i < 32; ++i) {
            float y = 72 + i * 1.35f + i * i * .133f;
            float x = 25 + (y - 72) * .70f + random.nextInt(4);
            c.drawRect(-x, y, x, y + 2 + i * .30f, paint(0xff1a1014));
            c.drawRect(-x + random.nextInt(6), y, x - random.nextInt(6), y + .8f,
                    paint(((220 - i * 6) << 24) | 0xff7541));
            c.drawRect(-x * .52f, y, x * .56f, y + .75f, paint(((250 - i * 7) << 24) | 0xffac5e));
        }
        for (int i = 0; i < 300; ++i) {
            float x = random.nextInt(780) - 480, y = random.nextInt(355) - 174;
            float radius = .24f + random.nextFloat() * .92f;
            if (i % 6 == 0) glow(c, x, y, 5 * radius, 0xaaff4618, 0x00ff3300);
            c.drawLine(x, y, x + .75f * radius, y - 2 * radius, pen(0xbfff9557, radius));
        }
        c.restore();
        paint(0xffffffff).setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0xff0d0d12,0xeb0d0d12,0x990d0d12,0x000d0d12,0x000d0d12,0x6b100b12},
                new float[]{0,.19f,.405f,.625f,.86f,1}, CLAMP));
        c.drawRect(0,0,w,h,ink);
        paint(0xffffffff).setShader(new LinearGradient(0, h * .76f, 0, h, 0x0009090c, 0xc809090c, CLAMP));
        c.drawRect(0,0,w,h,ink);
    }
}
