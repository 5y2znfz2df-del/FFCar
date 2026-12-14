package com.ffcar.shell;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * 程序化壁纸。
 *
 * 照参考图的结构：浅蓝渐变底 + 两条**大弧线**扫过屏幕 + 几团柔光。
 * 弧线是这张壁纸的辨识点 —— 只有渐变和光斑的话，玻璃"模糊的是什么"看不出来，
 * 整个界面会显得又平又空（踩过）。
 */
public final class Wallpaper {

    private static Bitmap cache;
    private static int cacheW, cacheH;

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();

    private Wallpaper() {
    }

    public static Bitmap get(int w, int h) {
        if (cache != null && cacheW == w && cacheH == h) return cache;
        if (cache != null) cache.recycle();

        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        paint(c, w, h);
        cache = bmp;
        cacheW = w;
        cacheH = h;
        return cache;
    }

    public static void draw(Canvas c, int w, int h) {
        Bitmap b = get(w, h);
        if (b.getWidth() == w && b.getHeight() == h) {
            c.drawBitmap(b, 0, 0, null);
        } else {
            c.drawBitmap(b, null, new android.graphics.Rect(0, 0, w, h), P);
        }
    }

    private static void paint(Canvas c, int w, int h) {
        // 1) 底：竖向渐变（上偏青白，下偏蓝）
        P.reset();
        P.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFFDCEBF4, 0xFFC9E0EF, 0xFFB3D2E8, 0xFF9CC2E0},
                new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, P);
        P.setShader(null);

        // 2) 第一条大弧线以下：压深一点，形成"扫过"的分界
        curveFill(c, w, h, 0.58f, 0.34f, 0x556BA9D8);
        // 3) 第二条更低的弧线：再压一层
        curveFill(c, w, h, 0.88f, 0.20f, 0x44518FC6);

        // 4) 弧线上方补一片暖白，做出参考图那种"云"的感觉
        P.reset();
        P.setShader(new LinearGradient(0, 0, w * 0.9f, h * 0.62f,
                new int[]{0x66FFFAF0, 0x00FFFAF0, 0x22FFFAF0},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, P);
        P.setShader(null);

        // 5) 几团柔光
        blob(c, w * 0.20f, h * 0.06f, Math.max(w, h) * 0.40f, 0x88FFF6E0);
        blob(c, w * 0.82f, h * 0.16f, Math.max(w, h) * 0.44f, 0x7797C4EC);
        blob(c, w * 0.66f, h * 1.04f, Math.max(w, h) * 0.52f, 0x77548CC4);
        blob(c, w * 0.06f, h * 0.92f, Math.max(w, h) * 0.34f, 0x66FFFFFF);
    }

    /**
     * 画一条从左侧低处升到右侧高处的弧线，把线以下的部分染色。
     * baseY/amp 都是相对高度，换个屏幕比例也不会跑形。
     */
    private static void curveFill(Canvas c, int w, int h, float baseY, float amp, int color) {
        PATH.reset();
        PATH.moveTo(-w * 0.05f, h * baseY);
        PATH.cubicTo(w * 0.30f, h * (baseY - amp), w * 0.58f, h * (baseY - amp * 0.55f),
                w * 1.05f, h * (baseY - amp * 1.25f));
        PATH.lineTo(w * 1.05f, h * 1.25f);
        PATH.lineTo(-w * 0.05f, h * 1.25f);
        PATH.close();

        P.reset();
        P.setAntiAlias(true);
        // 用竖向渐变把"分界线"柔化，避免出现一条硬边
        P.setShader(new LinearGradient(0, h * (baseY - amp * 1.2f), 0, h * (baseY + amp * 0.6f),
                new int[]{(color & 0x00FFFFFF) | (color & 0xFF000000), color},
                new float[]{0f, 0.45f}, Shader.TileMode.CLAMP));
        c.drawPath(PATH, P);
        P.setShader(null);
    }

    private static void blob(Canvas c, float cx, float cy, float radius, int color) {
        P.reset();
        P.setShader(new RadialGradient(cx, cy, radius,
                new int[]{color, (color & 0x00FFFFFF)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, P);
        P.setShader(null);
    }
}
