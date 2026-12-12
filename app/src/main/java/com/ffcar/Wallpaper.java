package com.ffcar;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * 程序化壁纸：浅蓝渐变 + 几团柔和的色光 + 两道大弧线。
 *
 * 参考图里 CarPlay 的壁纸就是这种"淡青到淡蓝 + 大面积柔光"的感觉。
 * 用 Canvas 现画并缓存成 Bitmap（尺寸变了才重画），不塞图片资源。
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

    /** 直接画到指定画布上（尺寸不同就用临时位图缩放） */
    public static void draw(Canvas c, int w, int h) {
        Bitmap b = get(w, h);
        if (b.getWidth() == w && b.getHeight() == h) {
            c.drawBitmap(b, 0, 0, null);
        } else {
            c.drawBitmap(b, null, new android.graphics.Rect(0, 0, w, h), P);
        }
    }

    private static void paint(Canvas c, int w, int h) {
        // 1) 底：竖向渐变
        P.reset();
        P.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFFD2E6F2, 0xFFBFD9EC, 0xFFA8C8E4, 0xFF8FB6DC},
                new float[]{0f, 0.38f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, P);
        P.setShader(null);

        // 2) 几团柔光（大的径向渐变，模拟壁纸里的光晕）
        blob(c, w * 0.20f, h * 0.10f, Math.max(w, h) * 0.42f, 0x66FFF6E0);
        blob(c, w * 0.78f, h * 0.18f, Math.max(w, h) * 0.46f, 0x5589B9E8);
        blob(c, w * 0.66f, h * 1.02f, Math.max(w, h) * 0.52f, 0x556596CE);
        blob(c, w * 0.95f, h * 0.62f, Math.max(w, h) * 0.36f, 0x4DFFE6C4);

        // 3) 两道大弧线（参考图里那两条流动的色带）
        band(c, w, h, 0.52f, 0.30f, 0x2E7FB3E0);
        band(c, w, h, 0.68f, 0.24f, 0x1F5E9BD0);

        // 4) 顶部再来一层很淡的白，模拟环境光
        P.reset();
        P.setShader(new LinearGradient(0, 0, 0, h * 0.45f,
                0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.45f, P);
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

    private static void band(Canvas c, int w, int h, float baseY, float amp, int color) {
        P.reset();
        P.setStyle(Paint.Style.FILL);
        P.setColor(color);
        PATH.reset();
        PATH.moveTo(-w * 0.1f, h * baseY);
        PATH.cubicTo(w * 0.25f, h * (baseY - amp), w * 0.62f, h * (baseY + amp * 0.7f),
                w * 1.1f, h * (baseY - amp * 0.35f));
        PATH.lineTo(w * 1.1f, h * 1.2f);
        PATH.lineTo(-w * 0.1f, h * 1.2f);
        PATH.close();
        // 用一层渐变把边缘软化掉
        P.setShader(new LinearGradient(0, h * (baseY - amp), 0, h * (baseY + amp * 1.5f),
                new int[]{color, (color & 0x00FFFFFF)}, new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        c.drawPath(PATH, P);
        P.setShader(null);
    }
}
